package com.zaidsuhail.samt.ui.screens

import com.zaidsuhail.samt.ui.theme.WithTextScale
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.zaidsuhail.samt.ui.theme.TextSize
import com.zaidsuhail.samt.ui.components.Chip
import com.zaidsuhail.samt.ui.theme.ThemeMode
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.Source
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.EarthFacts
import com.zaidsuhail.samt.core.Kaaba
import com.zaidsuhail.samt.core.MoonCalc
import com.zaidsuhail.samt.core.Place
import com.zaidsuhail.samt.core.PlusCode
import com.zaidsuhail.samt.core.Qibla
import com.zaidsuhail.samt.core.Rhumb
import com.zaidsuhail.samt.core.SunCalc
import com.zaidsuhail.samt.core.Wmm
import com.zaidsuhail.samt.sensors.HeadingState
import com.zaidsuhail.samt.sensors.HoldSource
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.FrameIconButton
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.InfoRow
import com.zaidsuhail.samt.ui.components.Jadwal
import com.zaidsuhail.samt.ui.components.KaabaGlyph
import com.zaidsuhail.samt.ui.components.LineButton
import com.zaidsuhail.samt.ui.components.SmallCaps
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToLong

/** Things worked out once per position: they never change while you stand still. */
private data class Extras(
    val rhumbBearing: Double,
    val rhumbM: Double,
    val perTenKmEast: Double,
    val perTenKmNorth: Double,
    val halfLat: Double,
    val halfLon: Double,
    val halfNear: Pair<Place, Double>?,
    val declChange: Double,
)

private fun signed(v: Double, decimals: Int): String = (if (v < 0) "−" else "+") + Angles.fmt(abs(v), decimals)

private fun age(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return when {
        s < 5 -> "just now"
        s < 60 -> "$s s ago"
        s < 3600 -> "${s / 60} min ago"
        s < 172_800 -> "${s / 3600} h ago"
        else -> "${s / 86_400} days ago"
    }
}

private fun duration(seconds: Double): String {
    val total = seconds.roundToLong()
    val h = total / 3600
    val m = (total % 3600) / 60
    return if (h > 0) "$h h $m min" else "$m min ${total % 60} s"
}

private fun metres(m: Double): String = if (m >= 1000) "${Angles.group(m / 1000, 1)} km" else "${Angles.fmt(m, 0)} m"

private fun versionName(context: Context): String = try {
    val pm = context.packageManager
    val info = if (Build.VERSION.SDK_INT >= 33) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, 0)
    }
    info.versionName ?: "1.0"
} catch (e: Exception) {
    "1.0"
}

/** The Arabic words in the app, so anyone can check them. */
private val ARABIC_WORDS = listOf(
    "سمت القبلة" to "samt al-qibla: the direction of the Qibla",
    "سمت" to "samt: direction. The word azimuth comes from its plural, as-sumut",
    "القبلة" to "al-qibla: the direction of the Kaaba",
    "مستقبل القبلة" to "mustaqbil al-qibla: facing the Qibla",
    "الشمس" to "ash-shams: the sun",
    "الشمس والقمر" to "ash-shams wal-qamar: the sun and the moon",
    "الغرفة" to "al-ghurfa: the room",
    "الأطلس" to "al-atlas: the atlas",
    "الدقة" to "ad-diqqa: accuracy",
    "المعايرة" to "al-mu’ayara: calibration",
    "شمال، شرق، جنوب، غرب" to "north, east, south, west",
    "١٠ ٢٠ ٣٠" to "10, 20, 30: the dial's numerals, in Arabic-Indic digits",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailsScreen(vm: SamtViewModel, onBack: () -> Unit, onMaths: () -> Unit = {}) {
    val context = LocalContext.current
    val place by vm.place.collectAsState()
    val loc by vm.location.state.collectAsState()
    val atlas by vm.atlas.collectAsState()

    // Sensor values change many times a second; twice a second is plenty for reading them.
    var hs by remember { mutableStateOf(vm.heading.state.value) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            hs = vm.heading.state.value
            now = System.currentTimeMillis()
            delay(500)
        }
    }

    var extras by remember { mutableStateOf<Extras?>(null) }
    LaunchedEffect(place.lat, place.lon, place.ready, atlas) {
        if (!place.ready) return@LaunchedEffect
        val lat = place.lat
        val lon = place.lon
        val year = place.decimalYear
        val a = atlas
        extras = withContext(Dispatchers.Default) {
            val q = Qibla.compute(lat, lon)
            val (rb, rm) = Rhumb.inverse(lat, lon, Kaaba.LAT, Kaaba.LON)
            val (eLat, eLon) = Qibla.destination(lat, lon, 90.0, 10_000.0)
            val (nLat, nLon) = Qibla.destination(lat, lon, 0.0, 10_000.0)
            val (hLat, hLon) = Qibla.destination(lat, lon, q.bearing, q.distanceM / 2)
            Extras(
                rhumbBearing = rb,
                rhumbM = rm,
                perTenKmEast = Angles.norm180(Qibla.compute(eLat, eLon).bearing - q.bearing),
                perTenKmNorth = Angles.norm180(Qibla.compute(nLat, nLon).bearing - q.bearing),
                halfLat = hLat,
                halfLon = hLon,
                halfNear = a?.nearest(hLat, hLon),
                declChange = Wmm.declinationChangePerYear(lat, lon, 0.0, year),
            )
        }
    }
    var licences by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Header(
            ArtData.titleAccuracy, "الدقة", "THE NUMBERS",
            left = { FrameIconButton("back", "Back", onBack) },
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val theme by vm.theme.collectAsState()
            val textSize by vm.textSize.collectAsState()
            Section("Look") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { m -> Chip(m.title, theme == m, onClick = { vm.setTheme(m) }) }
                }
                Spacer(Modifier.height(10.dp))
                Text("Text size", style = Type.bodySmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextSize.entries.forEach { t -> Chip(t.title, textSize == t, onClick = { vm.setTextSize(t) }) }
                }
                Spacer(Modifier.height(10.dp))
                LineButton("The maths behind every number", onMaths, Modifier.fillMaxWidth(), icon = "sigma")
            }
            val q = place.qibla
            val field = place.field
            val ex = extras
            if (!place.ready || q == null) {
                Text("Waiting for your location. The numbers appear as soon as Samt knows where you are.", style = Type.body)
            } else {
                val decl = field?.declination ?: 0.0
                Section("Qibla") {
                    InfoRow("From true north", "${Angles.fmt(q.bearing, 2)}°", valueStyle = Type.value.copy(color = Palette.Gold))
                    InfoRow("Degrees, minutes, seconds", Angles.dms(q.bearing))
                    InfoRow("On a magnetic compass", "${Angles.fmt(Angles.norm360(q.bearing - decl), 2)}°")
                    InfoRow("In words", Angles.fromEastWest(q.bearing))
                    InfoRow("Compass point", Angles.compassName(q.bearing))
                    InfoRow("Mils (6400 to a circle)", "${Angles.fmt(Angles.mils(q.bearing), 0)} mil")
                    InfoRow("Gradians", "${Angles.fmt(Angles.gradians(q.bearing), 2)} gon")
                    InfoRow("Heading as you arrive at the Kaaba", "${Angles.fmt(q.arrivalBearing, 2)}°")
                    InfoRow("From the Kaaba back to you", "${Angles.fmt(q.bearingFromKaaba, 2)}°", last = true)
                }

                if (ex != null) {
                    Section("Why not the map direction") {
                        Text(
                            "A straight line on a flat map keeps one compass course. To you it would point at ${Angles.fmt(ex.rhumbBearing, 2)}°. " +
                                "The Earth is round, so the shortest path to the Kaaba starts at ${Angles.fmt(q.bearing, 2)}° and curves on a flat map.",
                            style = Type.bodySmall,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                        InfoRow("Flat map course (rhumb line)", "${Angles.fmt(ex.rhumbBearing, 2)}°")
                        InfoRow("Difference", "${Angles.fmt(abs(Angles.norm180(ex.rhumbBearing - q.bearing)), 2)}°")
                        InfoRow("Its length", "${Angles.group(ex.rhumbM / 1000, 0)} km, ${Angles.group((ex.rhumbM - q.distanceM) / 1000, 0)} km longer", last = true)
                    }
                }

                Section("Distance") {
                    val d = q.distanceM
                    InfoRow("Over the Earth", "${Angles.group(d / 1000, 1)} km", valueStyle = Type.value.copy(color = Palette.Gold))
                    InfoRow("In miles", "${Angles.group(d / 1609.344, 1)} mi")
                    InfoRow("In nautical miles", "${Angles.group(d / 1852.0, 1)} nmi")
                    InfoRow("Straight through the Earth", "${Angles.group(EarthFacts.tunnelM(d) / 1000, 0)} km")
                    InfoRow("Earth's bulge in between", "${Angles.group(EarthFacts.bulgeM(d) / 1000, 0)} km high")
                    InfoRow("That straight line dips below your horizon by", "${Angles.fmt(EarthFacts.belowHorizonDeg(d), 2)}°")
                    InfoRow("Light would take", "${Angles.fmt(EarthFacts.lightTimeMs(d), 2)} ms")
                    InfoRow("Sound would take", duration(EarthFacts.soundTimeS(d)))
                    if (ex != null) {
                        InfoRow("Halfway point", "${Angles.latDec(ex.halfLat, 3)}, ${Angles.lonDec(ex.halfLon, 3)}")
                        val near = ex.halfNear
                        InfoRow(
                            "Nearest town to it",
                            if (near == null) "Open land or sea" else "${near.first.shortName}, ${Angles.fmt(near.second, 0)} km",
                            last = true,
                        )
                    }
                }

                Section("How exact") {
                    val d = q.distanceM
                    InfoRow("1° off misses the Kaaba by", metres(EarthFacts.sidewaysM(d, 1.0)))
                    InfoRow("0.01° off (the last digit shown)", metres(EarthFacts.sidewaysM(d, 0.01)))
                    if (ex != null) {
                        InfoRow("Move 10 km east: the Qibla changes", "${signed(ex.perTenKmEast, 3)}°")
                        InfoRow("Move 10 km north: the Qibla changes", "${signed(ex.perTenKmNorth, 3)}°")
                    }
                    val acc = place.fix?.accuracyM
                    if (place.source != Source.CHOSEN && acc != null && ex != null) {
                        val perM = hypot(ex.perTenKmEast, ex.perTenKmNorth) / 10_000.0
                        val effect = perM * acc
                        InfoRow("GPS accuracy", "±${Angles.fmt(acc.toDouble(), 0)} m")
                        InfoRow("Effect of that on the Qibla", if (effect < 0.0001) "under 0.0001°" else "±${Angles.fmt(effect, 4)}°")
                    }
                    if (!hs.accuracyDeg.isNaN() && hs.hold == null) InfoRow("Phone's own compass error estimate", "±${Angles.fmt(hs.accuracyDeg, 0)}°")
                    InfoRow("Kaaba point moved 10 m: Qibla changes by", "${Angles.fmt(Angles.deg(10.0 / d), 5)}°", last = true)
                }
            }

            Section("The Kaaba") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                    KaabaGlyph(30.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("The point used for every number here: the centre of the Kaaba with the Hatim.", style = Type.bodySmall)
                }
                InfoRow("Latitude", Angles.latDec(Kaaba.LAT, 7))
                InfoRow("Longitude", Angles.lonDec(Kaaba.LON, 7))
                InfoRow("Degrees, minutes, seconds", "${Angles.latDms(Kaaba.LAT)}\n${Angles.lonDms(Kaaba.LON)}")
                InfoRow("Plus Code", Kaaba.PLUS_CODE)
                InfoRow("Time in Makkah", makkahTime(now), last = true)
            }

            if (place.ready) {
                Section("Where you are") {
                    val src = when (place.source) {
                        Source.GPS -> if (loc.live) "GPS, live" else "GPS"
                        Source.NETWORK -> "Phone network (approximate)"
                        Source.SAVED -> "Last saved position"
                        Source.CHOSEN -> "Chosen from the atlas (town centre)"
                        Source.NONE -> "—"
                    }
                    InfoRow("Position from", src)
                    InfoRow("Latitude", Angles.latDec(place.lat, 5))
                    InfoRow("Longitude", Angles.lonDec(place.lon, 5))
                    InfoRow("Degrees, minutes, seconds", "${Angles.latDms(place.lat)}\n${Angles.lonDms(place.lon)}")
                    InfoRow("Plus Code", PlusCode.encode(place.lat, place.lon, 11))
                    val fix = place.fix
                    if (place.source != Source.CHOSEN && fix != null) {
                        if (fix.timeMs > 0) InfoRow("Fix taken", age(now - fix.timeMs))
                        fix.accuracyM?.let { InfoRow("Accuracy", "±${Angles.fmt(it.toDouble(), 0)} m") }
                        fix.mslAltitudeM?.let { InfoRow("Height above sea level", "${Angles.fmt(it, 0)} m") }
                        fix.altitudeM?.let { InfoRow("Height above the WGS-84 ellipsoid", "${Angles.fmt(it, 0)} m") }
                        fix.speedMs?.let { if (it > 0.5f) InfoRow("Speed", "${Angles.fmt(it * 3.6, 1)} km/h") }
                    }
                    loc.satellites?.let { s ->
                        InfoRow("Satellites in use", "${s.used} of ${s.inView} in view")
                        s.bySystem.forEach { (name, inView, used) -> InfoRow(name, "$used of $inView") }
                    }
                    InfoRow("The Earth's spin carries you at", "${Angles.group(EarthFacts.spinSpeedKmh(place.lat), 0)} km/h", last = true)
                }
            }

            if (place.ready && field != null) {
                Section("Magnetic field · WMM2025") {
                    val decl = field.declination
                    InfoRow("Declination", "${signed(decl, 2)}° (${if (decl >= 0) "east" else "west"})")
                    Text(
                        "Magnetic north here is ${Angles.fmt(abs(decl), 2)}° ${if (decl >= 0) "east" else "west"} of true north. Samt corrects for it.",
                        style = Type.caption,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                    ex?.let { InfoRow("Changing by", "${signed(it.declChange, 3)}° a year") }
                    val expF = field.f / 1000.0
                    val expDip = field.inclination
                    val okF = !hs.fieldUt.isNaN() && abs(hs.fieldUt - expF) / expF < 0.08
                    val okDip = !hs.dipDeg.isNaN() && abs(hs.dipDeg - expDip) < 4.0
                    InfoRow("Field strength expected", "${Angles.fmt(expF, 1)} µT")
                    InfoRow(
                        "Field strength measured",
                        if (hs.fieldUt.isNaN()) "—" else "${Angles.fmt(hs.fieldUt, 1)} µT",
                        dot = if (hs.fieldUt.isNaN()) null else if (okF) Palette.Green else Palette.Red,
                    )
                    InfoRow("Dip (inclination) expected", "${Angles.fmt(expDip, 1)}°")
                    InfoRow(
                        "Dip measured",
                        if (hs.dipDeg.isNaN()) "—" else "${Angles.fmt(hs.dipDeg, 1)}°",
                        dot = if (hs.dipDeg.isNaN()) null else if (okDip) Palette.Green else Palette.Red,
                    )
                    InfoRow("Model", "WMM2025 · ${if (Wmm.isValid(place.decimalYear)) "valid to 2030" else "out of date"}")
                    InfoRow("Model date used", Angles.fmt(place.decimalYear, 2), last = true)
                }
            }

            Section("Sensors") {
                SensorRows(hs, now)
            }

            if (place.ready) {
                Section("Sky now") {
                    val sun = SunCalc.position(now, place.lat, place.lon)
                    val sunApparent = sun.altitude + SunCalc.refraction(sun.altitude)
                    InfoRow("Sun", "${Angles.fmt(sun.azimuth, 1)}° · ${Angles.fmt(sunApparent, 1)}° ${if (sunApparent >= 0) "up" else "below the horizon"}")
                    val moon = MoonCalc.position(now, place.lat, place.lon)
                    val moonApparent = moon.altitude + SunCalc.refraction(moon.altitude)
                    InfoRow("Moon", "${Angles.fmt(moon.azimuth, 1)}° · ${Angles.fmt(moonApparent, 1)}° ${if (moonApparent >= 0) "up" else "below the horizon"}")
                    InfoRow("Moon phase", "${moon.phaseName}, ${Angles.fmt(moon.illumination * 100, 0)}% lit", last = true)
                }
            }

            Section("About") {
                Text("Samt Qibla", style = Type.title)
                Text("Version ${versionName(context)}", style = Type.caption)
                Spacer(Modifier.height(6.dp))
                Text("Developed by Muhammad Zaid Suhail", style = Type.body)
                Text("© 2026 Muhammad Zaid Suhail", style = Type.caption)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Works fully offline. Samt has no internet permission, so nothing you do in it leaves your phone.",
                    style = Type.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "How it works: the Qibla is the start of the shortest path over the WGS-84 Earth to the Kaaba, solved with " +
                        "Charles Karney's geodesic method. The compass reading is turned from magnetic to true north with the World " +
                        "Magnetic Model 2025. The sun and moon positions are worked out on the phone.",
                    style = Type.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                SmallCaps("Arabic in this app")
                Spacer(Modifier.height(4.dp))
                ARABIC_WORDS.forEachIndexed { i, (ar, meaning) ->
                    InfoRow(meaning, ar, valueStyle = Type.arabic.copy(fontSize = 17.sp, textAlign = TextAlign.End), last = i == ARABIC_WORDS.size - 1)
                }
                Spacer(Modifier.height(12.dp))
                SmallCaps("Credits")
                Spacer(Modifier.height(4.dp))
                Text(
                    "GeographicLib by Charles Karney (MIT licence). World Magnetic Model 2025 by NOAA and the British Geological Survey " +
                        "(public domain). Place names from GeoNames (geonames.org), CC BY 4.0. Mosques from OpenStreetMap " +
                        "(© OpenStreetMap contributors, ODbL) and Wikidata (CC0). Sky colours from a physical model after Bruneton and " +
                        "Hillaire, with the ASTM G-173 sun and ozone data from the University of Bremen. Fonts: Reem Kufi, Amiri, Cormorant Garamond " +
                        "and EB Garamond (SIL Open Font Licence).",
                    style = Type.caption,
                )
                Spacer(Modifier.height(10.dp))
                LineButton("Licences", { licences = true }, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (licences) LicencesDialog(onDismiss = { licences = false })
}

@Composable
private fun SensorRows(hs: HeadingState, now: Long) {
    InfoRow("Heading now (true)", if (hs.heading.isNaN()) "—" else "${Angles.fmt(hs.heading, 1)}°")
    InfoRow("Magnetic heading", if (hs.magnetic.isNaN() || hs.hold != null) "—" else "${Angles.fmt(hs.magnetic, 1)}°")
    InfoRow("Phone held", if (hs.upright) "Upright (camera direction)" else "Flat (top edge)")
    InfoRow("Tilt from flat", "${Angles.fmt(hs.tilt, 0)}°")
    InfoRow(
        "Compass status",
        when (hs.magAccuracy) {
            3 -> "High"
            2 -> "Medium"
            1 -> "Low"
            0 -> "Unreliable"
            else -> "Unknown"
        },
        dot = when (hs.magAccuracy) {
            3, 2 -> Palette.Green
            1, 0 -> Palette.Gold
            else -> null
        },
    )
    InfoRow("Compass sensor", hs.sensorName.ifBlank { "—" })
    InfoRow("Gyroscope", if (hs.hasGyro) "Yes" else "No")
    val h = hs.hold
    InfoRow(
        "Gyro hold",
        if (h == null) {
            "Off"
        } else {
            val from = when (h.source) {
                HoldSource.COMPASS -> "compass"
                HoldSource.SUN -> "sun"
                HoldSource.MOON -> "moon"
                HoldSource.SHADOW -> "shadow"
            }
            "From the $from, ${age(now - h.sinceMs)}" + (h.correctionDeg?.let { ", compass was ${Angles.fmt(abs(it), 1)}° off" } ?: "")
        },
        last = true,
    )
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    SmallCaps(title, Modifier.padding(top = 10.dp, bottom = 2.dp))
    Jadwal(Modifier.fillMaxWidth(), content = content)
}

@Composable
private fun LicencesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val files = remember { context.assets.list("licenses")?.sorted() ?: emptyList() }
    var open by remember { mutableStateOf<String?>(null) }
    val text = remember(open) {
        open?.let { name -> runCatching { context.assets.open("licenses/$name").bufferedReader().use { it.readText() } }.getOrDefault("") }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) { WithTextScale {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 620.dp)
                .background(Palette.Ink)
                .padding(16.dp),
        ) {
            Text(open?.removeSuffix(".txt") ?: "Licences", style = Type.title)
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (text == null) {
                    files.forEach { f ->
                        Text(
                            f.removeSuffix(".txt"),
                            style = Type.body.copy(color = Palette.Gold),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button) { open = f }
                                .padding(vertical = 12.dp),
                        )
                    }
                } else {
                    Text(text, style = Type.caption.copy(color = Palette.Text2, fontSize = 11.sp, lineHeight = 15.sp))
                }
            }
            Spacer(Modifier.height(10.dp))
            LineButton(if (text == null) "Close" else "Back", { if (text == null) onDismiss() else open = null }, Modifier.fillMaxWidth())
        }
    } }
}
