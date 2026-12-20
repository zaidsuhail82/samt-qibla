package com.zaidsuhail.samt.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.Kaaba
import com.zaidsuhail.samt.core.SunCalc
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.Dot
import com.zaidsuhail.samt.ui.components.GoldButton
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.Jadwal
import com.zaidsuhail.samt.ui.components.LineButton
import com.zaidsuhail.samt.ui.components.SmallCaps
import com.zaidsuhail.samt.ui.components.drawKaaba
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK)

fun localTime(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(HM)
fun localDay(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DAY)
fun makkahTime(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneOffset.ofHours(Kaaba.UTC_OFFSET_HOURS)).format(HM)

private data class SunPlan(
    val todayFace: List<Long>,
    val todayBack: List<Long>,
    val nextFace: Long?,
    val culmination: Long,
    val rise: Long?,
    val set: Long?,
)

@Composable
fun SunScreen(vm: SamtViewModel, onSkyFix: () -> Unit) {
    val place by vm.place.collectAsState()
    val hs by vm.heading.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(10_000)
            now = System.currentTimeMillis()
        }
    }
    val q = place.qibla?.bearing
    var plan by remember { mutableStateOf<SunPlan?>(null) }
    val dayKey = now / 3_600_000
    LaunchedEffect(place.lat, place.lon, q, dayKey) {
        if (!place.ready || q == null) return@LaunchedEffect
        val lat = place.lat
        val lon = place.lon
        plan = withContext(Dispatchers.Default) {
            val t = System.currentTimeMillis()
            val day = SunCalc.localDayStartFor(t, lon)
            val (rise, set) = SunCalc.riseSet(day, lat, lon)
            SunPlan(
                todayFace = SunCalc.timesAtAzimuth(day, lat, lon, q),
                todayBack = SunCalc.timesAtAzimuth(day, lat, lon, Angles.norm360(q + 180.0)),
                nextFace = SunCalc.nextTimeAtAzimuth(t, lat, lon, q),
                culmination = SunCalc.nextCulmination(t),
                rise = rise,
                set = set,
            )
        }
    }
    var shadowResult by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        Header(ArtData.titleSun, "الشمس", "THE SUN · NO MAGNET NEEDED")
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!place.ready || q == null) {
                Text("Waiting for your location.", style = Type.body)
            } else {
                val sun = SunCalc.position(now, place.lat, place.lon)
                SunChart(place.lat, place.lon, q, now, plan?.todayFace ?: emptyList())
                val p = plan
                Text(
                    when {
                        p == null -> "Working out today's sun…"
                        p.todayFace.any { it > now } -> "Today the sun stands in the Qibla at ${p.todayFace.first { it > now }.let(::localTime)}. Face the sun then and you face the Kaaba."
                        p.todayBack.any { it > now } -> "Today at ${p.todayBack.first { it > now }.let(::localTime)} the sun is behind the Qibla: your shadow points to the Kaaba."
                        p.todayFace.isEmpty() && p.todayBack.isEmpty() -> "The sun does not line up with the Qibla here today. Use the shadow check or a sky fix."
                        else -> "The sun has passed the Qibla for today. Use the shadow check or a sky fix."
                    },
                    style = Type.bodySmall,
                )

                Jadwal(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sky fix", style = Type.title, modifier = Modifier.weight(1f))
                        val ok = sun.altitude > 1.0
                        Dot(if (ok) Palette.Green else Palette.Text3)
                        Spacer(Modifier.padding(3.dp))
                        Text(if (ok) "Sun is up" else "Use the moon", style = Type.caption)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Point the camera at the sun or the moon. Samt works out where they are to a small fraction of a degree, checks your compass against them, then holds the Qibla with the gyroscope.",
                        style = Type.bodySmall,
                    )
                    Spacer(Modifier.height(10.dp))
                    GoldButton("Start sky fix", onSkyFix, Modifier.fillMaxWidth(), icon = "camera")
                }

                Jadwal(Modifier.fillMaxWidth()) {
                    Text("Shadow check", style = Type.title)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Lay the phone flat in the sun. Turn it so its top edge points the same way as the shadow of something upright (a door frame, a pole, a window bar), away from the sun. Tap Lock.",
                        style = Type.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SmallCaps("Sun now", Modifier.weight(1f))
                        val apparent = sun.altitude + SunCalc.refraction(sun.altitude)
                        Text("${Angles.fmt(sun.azimuth, 1)}° · ${Angles.fmt(apparent, 1)}° high", style = Type.value.copy(fontSize = 18.sp))
                    }
                    val flat = hs.tilt < 8.0
                    val sunUp = sun.altitude > 2.0
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        SmallCaps("Phone", Modifier.weight(1f))
                        Text(if (flat) "Flat" else "Tilted ${Angles.fmt(hs.tilt, 0)}°, lay it flat", style = Type.bodySmall.copy(color = if (flat) Palette.Green else Palette.Text2))
                    }
                    Spacer(Modifier.height(10.dp))
                    GoldButton(
                        if (sunUp) "Lock with the shadow" else "Sun is too low",
                        {
                            val c = vm.heading.holdFromShadow(sun.azimuth, System.currentTimeMillis())
                            shadowResult = when {
                                c == null -> "Hold the phone flat and try again."
                                abs(c) > 45.0 -> "Locked, but that is ${Angles.fmt(abs(c), 0)}° from the compass. Check the top edge points away from the sun, then lock again."
                                else -> "Locked. Your compass was ${Angles.fmt(abs(c), 1)}° off."
                            }
                        },
                        Modifier.fillMaxWidth(),
                        icon = "lock",
                        enabled = sunUp && flat && vm.heading.canHold,
                    )
                    shadowResult?.let { Text(it, style = Type.bodySmall.copy(color = Palette.Green), modifier = Modifier.padding(top = 6.dp)) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Jadwal(Modifier.weight(1f)) {
                        Text("Sun in the Qibla", style = Type.title.copy(fontSize = 17.sp))
                        val nf = p?.nextFace
                        if (nf != null) {
                            Text(if (localDay(nf) == localDay(now)) "Today" else localDay(nf), style = Type.caption)
                            Text(localTime(nf), style = Type.value.copy(fontSize = 24.sp))
                            val alt = SunCalc.position(nf, place.lat, place.lon).altitude
                            Text(if (alt < 6) "Sun low, about ${Angles.fmt(alt, 0)}° up." else "Face the sun at this time.", style = Type.caption)
                        } else {
                            Text(if (p == null) "…" else "Not within a year here.", style = Type.caption)
                        }
                    }
                    Jadwal(Modifier.weight(1f)) {
                        Text("Sun over the Kaaba", style = Type.title.copy(fontSize = 17.sp))
                        val c = p?.culmination
                        if (c != null) {
                            Text(localDay(c), style = Type.caption)
                            Text(localTime(c), style = Type.value.copy(fontSize = 24.sp))
                            val zone = ZoneId.systemDefault()
                            val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), Instant.ofEpochMilli(c).atZone(zone).toLocalDate())
                            val whenText = when (days) {
                                0L -> "Today"
                                1L -> "Tomorrow"
                                else -> "In $days days"
                            }
                            val up = SunCalc.position(c, place.lat, place.lon).altitude > 0.5
                            Text(
                                "Makkah ${makkahTime(c)}. $whenText. " + if (up) "Face the sun then." else "The sun is below your horizon then.",
                                style = Type.caption,
                            )
                        } else {
                            Text("…", style = Type.caption)
                        }
                    }
                }
                p?.let {
                    Text(
                        "Sunrise ${it.rise?.let(::localTime) ?: "none"} · Sunset ${it.set?.let(::localTime) ?: "none"}",
                        style = Type.caption,
                    )
                }
                if (hs.hold != null) LineButton("Back to the compass", { vm.heading.releaseHold() }, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** The sky as an astrolabe engraver would draw it: horizon, height lines, today's sun path, midsummer's, and the Qibla. */
@Composable
private fun SunChart(lat: Double, lon: Double, qibla: Double, now: Long, todayFace: List<Long>) {
    val measurer = rememberTextMeasurer()
    val dayStart = remember(now / 3_600_000, lon) { SunCalc.localDayStartFor(now, lon) }
    val year = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).year
    val summerStart = remember(year, lon, lat) { SunCalc.localDayStart(year, if (lat >= 0) 6 else 12, 21, lon) }
    val today = remember(dayStart, lat, lon) { (0..144).map { SunCalc.position(dayStart + it * 600_000L, lat, lon) } }
    val summer = remember(summerStart, lat, lon) { (0..144).map { SunCalc.position(summerStart + it * 600_000L, lat, lon) } }
    val centre = if (lat >= 0) 180.0 else 0.0
    val maxAlt = max(30.0, kotlin.math.ceil((summer.maxOf { it.altitude } + 4) / 15.0) * 15.0).coerceAtMost(90.0)
    val label = TextStyle(fontFamily = Fonts.Body, fontSize = 10.sp, color = Palette.Text3)
    val gold = TextStyle(fontFamily = Fonts.Body, fontSize = 10.sp, color = Palette.Gold, letterSpacing = 1.2.sp)

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(230.dp),
    ) {
        val left = 26.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 24.dp.toPx()
        val bottom = size.height - 28.dp.toPx()
        fun x(az: Double) = (left + (Angles.norm180(az - centre) + 180.0) / 360.0 * (right - left)).toFloat()
        fun y(alt: Double) = (bottom - alt / maxAlt * (bottom - top)).toFloat()

        var a = 15.0
        while (a < maxAlt) {
            drawLine(Palette.Text.copy(alpha = 0.14f), Offset(left, y(a)), Offset(right, y(a)), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 8f)))
            drawText(measurer, "${a.toInt()}°", Offset(0f, y(a) - 7.dp.toPx()), label)
            a += 15.0
        }
        var gy = bottom
        while (gy < bottom + 14.dp.toPx()) {
            var gx = left
            while (gx < right) {
                drawLine(Palette.Gold.copy(alpha = 0.18f), Offset(gx, gy + 6f), Offset(gx + 6f, gy), 1f)
                gx += 9f
            }
            gy += 7f
        }
        drawLine(Palette.Gold, Offset(left, bottom), Offset(right, bottom), 1.6f)
        for ((az, n) in listOf(0.0 to "N", 45.0 to "NE", 90.0 to "E", 135.0 to "SE", 180.0 to "S", 225.0 to "SW", 270.0 to "W", 315.0 to "NW")) {
            val xx = x(az)
            drawLine(Palette.Gold, Offset(xx, bottom), Offset(xx, bottom + 4.dp.toPx()), 1f)
            val m = measurer.measure(n, label.copy(color = Palette.Text2))
            drawText(m, topLeft = Offset(xx - m.size.width / 2f, bottom + 8.dp.toPx()))
        }

        fun pathFor(list: List<com.zaidsuhail.samt.core.SunPosition>): Path {
            val path = Path()
            var lastX = Float.NaN
            var drawing = false
            for (s in list) {
                if (s.altitude < -0.5) { drawing = false; continue }
                val px = x(s.azimuth)
                val py = y(max(0.0, s.altitude))
                if (!drawing || abs(px - lastX) > (right - left) / 2) path.moveTo(px, py) else path.lineTo(px, py)
                drawing = true
                lastX = px
            }
            return path
        }
        drawPath(pathFor(summer), Palette.Gold.copy(alpha = 0.5f), style = Stroke(1.3f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 7f))))
        drawPath(pathFor(today), Palette.Gold, style = Stroke(2.2f, cap = StrokeCap.Round))

        val qx = x(qibla)
        drawLine(Palette.Gold, Offset(qx, bottom), Offset(qx, top + 4.dp.toPx()), 1.8f)
        drawKaaba(Offset(qx, top - 6.dp.toPx()), 17.dp.toPx())
        val ql = measurer.measure("QIBLA ${Angles.fmt(qibla, 2)}°", gold)
        val lx = if (qx + 14.dp.toPx() + ql.size.width < right) qx + 14.dp.toPx() else qx - 14.dp.toPx() - ql.size.width
        drawText(ql, topLeft = Offset(lx, top - 12.dp.toPx()))

        for (t in todayFace) {
            val s = SunCalc.position(t, lat, lon)
            drawCircle(Palette.Ink, 4.dp.toPx(), Offset(qx, y(s.altitude)))
            drawCircle(Palette.Gold, 4.dp.toPx(), Offset(qx, y(s.altitude)), style = Stroke(1.6f))
            val tl = measurer.measure(localTime(t), label.copy(color = Palette.Text2))
            drawText(tl, topLeft = Offset(qx - tl.size.width - 8.dp.toPx(), y(s.altitude) - tl.size.height / 2f))
        }

        val sunNow = SunCalc.position(now, lat, lon)
        if (sunNow.altitude > -0.5) {
            val c = Offset(x(sunNow.azimuth), y(max(0.0, sunNow.altitude)))
            for (k in 0 until 12) {
                val ang = Math.toRadians(k * 30.0)
                val r1 = 9.5.dp.toPx()
                val r2 = 13.dp.toPx()
                drawLine(
                    Palette.GoldBright,
                    Offset(c.x + (r1 * cos(ang)).toFloat(), c.y + (r1 * sin(ang)).toFloat()),
                    Offset(c.x + (r2 * cos(ang)).toFloat(), c.y + (r2 * sin(ang)).toFloat()),
                    1.4f,
                    cap = StrokeCap.Round,
                )
            }
            drawCircle(
                Brush.radialGradient(0f to Color(0xFFFFF4CF), 0.5f to Color(0xFFE2C175), 1f to Color(0xFFA9813A), center = c, radius = 8.dp.toPx()),
                7.dp.toPx(),
                c,
            )
        }
    }
}
