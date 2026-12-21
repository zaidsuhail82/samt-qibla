package com.zaidsuhail.samt.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.Source
import com.zaidsuhail.samt.alerts.PrayerAlarms
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.AtlasFile
import com.zaidsuhail.samt.core.NightRule
import com.zaidsuhail.samt.core.PrayerDay
import com.zaidsuhail.samt.core.PrayerEvent
import com.zaidsuhail.samt.core.PrayerMethod
import com.zaidsuhail.samt.core.PrayerTimes
import com.zaidsuhail.samt.core.TimeSource
import com.zaidsuhail.samt.core.Upcoming
import com.zaidsuhail.samt.data.AlertSound
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.CheckRow
import com.zaidsuhail.samt.ui.components.Chip
import com.zaidsuhail.samt.ui.components.Dot
import com.zaidsuhail.samt.ui.components.FrameIconButton
import com.zaidsuhail.samt.ui.components.GoldSwitch
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.Jadwal
import com.zaidsuhail.samt.ui.components.LineButton
import com.zaidsuhail.samt.ui.components.LineIcon
import com.zaidsuhail.samt.ui.components.Notice
import com.zaidsuhail.samt.ui.components.RadioRow
import com.zaidsuhail.samt.ui.components.SmallCaps
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.SkyPaint
import com.zaidsuhail.samt.ui.theme.ThemeMode
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
private val HMS: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.UK)
private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.UK)

private val HIJRI_MONTHS_AR = listOf(
    "محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
    "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة",
)

private fun arabicDigits(n: Int): String = n.toString().map { "٠١٢٣٤٥٦٧٨٩"[it - '0'] }.joinToString("")

/** Start times are rounded up and end times down, so nobody starts early or thinks there is time left. */
private enum class Round { UP, DOWN }

private fun clock(t: Long?, zone: ZoneId, seconds: Boolean, round: Round): String {
    if (t == null) return "—"
    val ms = when {
        seconds && round == Round.UP -> ((t + 999) / 1000) * 1000
        seconds -> (t / 1000) * 1000
        round == Round.UP -> PrayerTimes.ceilMinute(t)
        else -> PrayerTimes.floorMinute(t)
    }
    return Instant.ofEpochMilli(ms).atZone(zone).format(if (seconds) HMS else HM)
}

private fun countdown(ms: Long, seconds: Boolean): String {
    if (seconds) {
        val s = ms / 1000
        return "%d:%02d:%02d".format(Locale.US, s / 3600, (s % 3600) / 60, s % 60)
    }
    val minutes = (ms + 59_999) / 60_000
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "$h h $m min"
        h > 0 -> "$h h"
        else -> "$m min"
    }
}

fun offsetText(zone: ZoneId, at: Long): String {
    val o = zone.rules.getOffset(Instant.ofEpochMilli(at)).totalSeconds
    if (o == 0) return "GMT"
    val h = abs(o) / 3600
    val m = (abs(o) % 3600) / 60
    return "GMT" + (if (o > 0) "+" else "−") + h + (if (m > 0) ":%02d".format(Locale.US, m) else "")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrayerScreen(vm: SamtViewModel, sky: SkyPaint?, onMosques: () -> Unit, onAtlas: () -> Unit, onMaths: () -> Unit) {
    val context = LocalContext.current
    val place by vm.place.collectAsState()
    val s by vm.prayer.collectAsState()
    val nextAlert by vm.nextAlert.collectAsState()

    val mosque = s.mosque
    val ready = mosque != null || place.ready
    val lat = mosque?.lat ?: place.lat
    val lon = mosque?.lon ?: place.lon
    val zone = mosque?.let { PrayerAlarms.zoneOf(it.tz) } ?: place.zone
    val rule = s.rule ?: NightRule.recommended(lat)

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.seconds) {
        while (true) {
            now = System.currentTimeMillis()
            delay(if (s.seconds) 1000 else 10_000)
        }
    }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val date: LocalDate = today.plusDays(offset.toLong())

    var day by remember { mutableStateOf<PrayerDay?>(null) }
    var compare by remember { mutableStateOf<List<Pair<PrayerMethod, PrayerDay>>>(emptyList()) }
    var relative by remember { mutableStateOf<PrayerTimes.Relative?>(null) }
    LaunchedEffect(ready, lat, lon, zone, date, s.method, rule) {
        if (!ready) return@LaunchedEffect
        // The day's own times first, so they show at once; the comparison and the year's summary follow.
        day = withContext(Dispatchers.Default) { PrayerTimes.day(lat, lon, date, zone, s.method, rule) }
        val m = s.method
        relative = withContext(Dispatchers.Default) { m?.let { PrayerTimes.relative(lat, lon, date, zone, it) } }
        compare = withContext(Dispatchers.Default) { PrayerTimes.compare(lat, lon, date, zone, rule) }
    }

    // Over the sky the page has no fixed colour, so loose text and panels follow its brightness.
    val skyLight = (sky?.lightness ?: 0f) > 0.5f
    val loose = when {
        sky == null -> Palette.Text2
        skyLight -> Color(0xFF1C2333)
        else -> Color(0xFFEDE6D3)
    }
    val fill = when {
        sky == null -> Palette.Panel
        Palette.dark -> Color(0xFF080E28).copy(alpha = 0.58f + 0.3f * sky.lightness)
        else -> Color(0xFFFBF6EA).copy(alpha = 0.80f + 0.12f * (1f - sky.lightness))
    }
    var help by rememberSaveable { mutableStateOf(false) }
    val textSize by vm.textSize.collectAsState()
    var upcoming by remember { mutableStateOf<Upcoming?>(null) }
    val passed = upcoming?.let { now >= it.at } ?: false
    LaunchedEffect(ready, lat, lon, zone, s.method, rule, s.asrAlertHanafi, now / 30_000, passed) {
        if (!ready) return@LaunchedEffect
        upcoming = withContext(Dispatchers.Default) {
            PrayerTimes.next(lat, lon, zone, s.method, rule, PrayerEvent.entries.toSet(), s.asrAlertHanafi, System.currentTimeMillis())
        }
    }

    // Permission and settings checks, read again whenever the app comes back to the front.
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed++ }
    val exactOk = remember(resumed, s.alertsOn) { PrayerAlarms.canExact(context) }
    val notifyOk = remember(resumed, s.alertsOn) {
        PrayerAlarms.notificationsAllowed(context) &&
            (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        resumed++
        vm.updatePrayer { it.copy(alertsOn = true) }
    }
    val pickSound = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) {
            r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        }
        if (r.resultCode == Activity.RESULT_OK && uri != null) {
            val name = try {
                RingtoneManager.getRingtone(context, uri)?.getTitle(context)
            } catch (e: Exception) {
                null
            } ?: "Chosen sound"
            vm.updatePrayer { it.copy(sound = AlertSound.CUSTOM, customSound = uri.toString(), customSoundName = name, channelVersion = it.channelVersion + 1) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Header(
            ArtData.titlePrayer, "مواقيت الصلاة", "PRAYER TIMES · FOR THIS SPOT", subtitleColor = loose,
            left = {
                FrameIconButton(if (Palette.dark) "sun" else "moon", if (Palette.dark) "Day look" else "Night look") {
                    vm.setTheme(if (Palette.dark) ThemeMode.DAY else ThemeMode.NIGHT)
                }
            },
            right = {
                FrameIconButton("textsize", "Text size: ${textSize.title}. Tap for ${textSize.next().title.lowercase()}") {
                    vm.setTextSize(textSize.next())
                }
            },
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (sky != null) {
                val evening = day?.let { now > it.transit } ?: true
                Text(skyWords(sky.sunAltitude, evening), style = Type.caption.copy(color = loose), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
            // Where the times are for.
            Jadwal(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp), fill = fill) {
                SmallCaps("Times for")
                if (mosque != null) {
                    Text(mosque.name, style = Type.value)
                    if (mosque.nameAr.isNotBlank()) Text(mosque.nameAr, style = Type.arabic.copy(color = Palette.Text2))
                    val away = if (place.ready) " · ${Angles.group(AtlasFile.haversineKm(place.lat, place.lon, mosque.lat, mosque.lon), if (AtlasFile.haversineKm(place.lat, place.lon, mosque.lat, mosque.lon) < 10) 1 else 0)} km from you" else ""
                    Text(mosque.where + away, style = Type.caption)
                } else {
                    Text(place.displayName ?: if (place.ready) "Your location" else "Waiting for your location", style = Type.value)
                    if (place.ready) {
                        Text(
                            "${Angles.latDec(place.lat, 4)}, ${Angles.lonDec(place.lon, 4)} · " +
                                if (place.source == Source.CHOSEN) "chosen in the atlas" else "from GPS",
                            style = Type.caption,
                        )
                    }
                }
                if (ready) Text("Local clock ${offsetText(zone, now)}", style = Type.caption)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LineButton("Mosques", onMosques, Modifier.weight(1f), icon = "mosque")
                    if (mosque != null) {
                        LineButton("Where I am", { vm.updatePrayer { it.copy(mosque = null) } }, Modifier.weight(1f), icon = "pin")
                    } else {
                        LineButton("A city", onAtlas, Modifier.weight(1f), icon = "search")
                    }
                }
            }

            if (!ready) {
                Text("Prayer times need your position. Allow location, or pick a city or a mosque.", style = Type.bodySmall.copy(color = loose))
                return@Column
            }
            val d = day ?: run {
                Text("Working out the sun's path…", style = Type.bodySmall.copy(color = loose))
                return@Column
            }

            // The day.
            val up = upcoming
            Jadwal(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 6.dp), fill = fill) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DayArrow("left", "Day before") { offset-- }
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(enabled = offset != 0, role = Role.Button) { offset = 0 },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(if (offset == 0) "Today" else "Back to today", style = Type.label.copy(color = if (offset == 0) Palette.Text3 else Palette.Gold))
                    Text(date.format(DATE), style = Type.body.copy(fontFamily = Fonts.Display, fontWeight = FontWeight.SemiBold, fontSize = 18.sp), textAlign = TextAlign.Center)
                    PrayerTimes.hijri(date)?.let { (hd, hm, hy) ->
                        Text("$hd ${PrayerTimes.HIJRI_MONTHS[hm - 1]} $hy AH", style = Type.caption)
                        Text("${arabicDigits(hd)} ${HIJRI_MONTHS_AR[hm - 1]} ${arabicDigits(hy)} هـ", style = Type.arabic.copy(fontSize = 14.sp))
                    }
                }
                DayArrow("right", "Next day") { offset++ }
            }

            if (offset == 0 && up != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Palette.Gold.copy(alpha = 0.10f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Next: ${up.event.title}", style = Type.body.copy(color = Palette.GoldPale), modifier = Modifier.weight(1f))
                    Text("in ${countdown((up.at - now).coerceAtLeast(0), s.seconds)}", style = Type.value.copy(fontSize = 18.sp, color = Palette.Gold))
                }
            }
            }

            // The times.
            val nextEvent = if (offset == 0) up?.takeIf { it.day.date == date }?.event else null
            val m = s.method
            Jadwal(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp), fill = fill) {
                val chooseMethod = "Pick a method below"
                TimeRow("Fajr", "الفجر", clock(d.fajr, zone, s.seconds, Round.UP),
                    when {
                        m == null -> chooseMethod
                        m.combined -> "Every method has begun Fajr (the last: ${d.agreedFajr?.title ?: "—"}). Stop eating for a fast by ${clock(d.fastFrom, zone, s.seconds, Round.DOWN)}, the earliest Fajr"
                        else -> fajrNote(m, d, rule, relative, lat, date) + " · " + m.title
                    },
                    next = nextEvent == PrayerEvent.FAJR)
                TimeRow("Sunrise", "الشروق", clock(d.sunrise, zone, s.seconds, Round.DOWN), "Fajr ends as the sun's edge appears",
                    next = nextEvent == PrayerEvent.SUNRISE)
                TimeRow("Zawal", "الزوال",
                    "${clock(d.zawalStart, zone, s.seconds, Round.DOWN)}–${clock(d.dhuhr, zone, s.seconds, Round.UP)}",
                    "The sun crossing its highest point: no prayer", next = nextEvent == PrayerEvent.ZAWAL, small = true)
                TimeRow("Dhuhr", "الظهر", clock(d.dhuhr, zone, s.seconds, Round.UP), "Once the whole sun has passed its height",
                    next = nextEvent == PrayerEvent.DHUHR)
                TimeRow("Asr", "العصر", clock(d.asrStandard, zone, s.seconds, Round.UP), "Shadow equals the object plus its noon shadow (Shafi'i, Maliki, Hanbali)",
                    next = nextEvent == PrayerEvent.ASR && !s.asrAlertHanafi)
                TimeRow("Asr, Hanafi", "العصر", clock(d.asrHanafi, zone, s.seconds, Round.UP), "Shadow twice the object plus its noon shadow",
                    next = nextEvent == PrayerEvent.ASR && s.asrAlertHanafi)
                TimeRow("Maghrib", "المغرب", clock(d.maghrib, zone, s.seconds, Round.UP),
                    if ((m?.maghribAngle ?: 0.0) > 0) "Sun ${Angles.fmt(m!!.maghribAngle, 1)}° below the horizon" else "The whole sun has set",
                    next = nextEvent == PrayerEvent.MAGHRIB)
                TimeRow("Isha", "العشاء", clock(d.isha, zone, s.seconds, Round.UP),
                    when {
                        m == null -> chooseMethod
                        m.combined -> "Every method has begun Isha (the last: ${d.agreedIsha?.title ?: "—"})"
                        else -> ishaNote(m, d, rule, relative, lat, date) + " · " + m.title
                    },
                    next = nextEvent == PrayerEvent.ISHA, last = true)
                CheckRow("Show the exact second", s.seconds) { on -> vm.updatePrayer { it.copy(seconds = on) } }
                Text(
                    if (s.seconds) "These are the exact moments, worked out from the sun's position for this spot."
                    else "Start times are rounded up to the next minute and sunrise down, so you never start early or think there is time left.",
                    style = Type.caption,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }

            // The night: its middle both ways, Tahajjud, and the prayer of Dawud.
            if (d.midnight != null && d.sunset != null && d.nextFajr != null) {
                Jadwal(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp), fill = fill) {
                    val night = d.nextFajr!! - d.sunset!!
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmallCaps("The night", Modifier.weight(1f))
                        Text("${hoursMinutes(night)} from sunset to Fajr", style = Type.caption)
                    }
                    val agreed = m?.combined == true
                    TimeRow("Middle of the night", "منتصف الليل", clock(d.midnight, zone, s.seconds, Round.DOWN),
                        if (agreed) "The earliest middle of any method. Isha's chosen time ends here (Muslim 612)"
                        else "Halfway from sunset to Fajr. Isha's chosen time ends here (Muslim 612)", small = true)
                    if (d.midnightToSunrise != null) {
                        TimeRow("Middle, counting to sunrise", "", clock(d.midnightToSunrise, zone, s.seconds, Round.DOWN),
                            "Some count the night to sunrise, which puts its middle later", small = true)
                    }
                    TimeRow("Tahajjud · last third", "التهجد", clock(d.lastThird, zone, s.seconds, Round.UP),
                        if (agreed) "The last third by every method, until the earliest Fajr at ${clock(d.nextFajr, zone, s.seconds, Round.DOWN)} (Bukhari 1145, Muslim 758)"
                        else "From here until Fajr: Allah descends to the nearest heaven in the last third of the night (Bukhari 1145, Muslim 758)", small = true)
                    TimeRow("Prayer of Dawud", "صلاة داود",
                        "${clock(d.dawudStart ?: d.midnight, zone, s.seconds, Round.UP)}–${clock(d.dawudEnd, zone, s.seconds, Round.DOWN)}",
                        "He slept half the night, prayed a third and slept a sixth (Bukhari 1131, Muslim 1159)", small = true, last = true)
                    if (agreed && d.lastThird != null && d.lastThird!! >= d.nextFajr!!) {
                        Text(
                            "Tonight the methods are too far apart: the last third by one begins after Fajr by another, so no minute is the last third by all of them.",
                            style = Type.caption.copy(color = Palette.Gold),
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    if (d.isha != null && d.midnight!! < d.isha!!) {
                        Text(
                            if (agreed) "Tonight the methods are too far apart: one starts Isha after the middle of the night by another, so no time for Isha is agreed by all. Follow one method tonight."
                            else "Tonight the middle of the night comes before Isha starts: the twilight lasts so long that the sign for Isha comes late.",
                            style = Type.caption.copy(color = Palette.Gold),
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }
            }

            // The minutes every method agrees on.
            safeWindow(compare, d)?.let { w ->
                Jadwal(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp), fill = fill) {
                    SmallCaps("Safe for every method", Modifier.padding(top = 6.dp))
                    TimeRow("Fajr", "الفجر", "${clock(w.fajrFrom, zone, s.seconds, Round.UP)}–${clock(w.fajrUntil, zone, s.seconds, Round.DOWN)}",
                        "After the latest start of any method, before sunrise", small = true)
                    if (w.ishaFrom < w.ishaUntil) {
                        TimeRow("Isha", "العشاء", "${clock(w.ishaFrom, zone, s.seconds, Round.UP)}–${clock(w.ishaUntil, zone, s.seconds, Round.DOWN)}",
                            "After the latest start of any method, before the earliest middle of the night", small = true)
                    } else {
                        TimeRow("Isha", "العشاء", "none tonight", "One method starts Isha at ${clock(w.ishaFrom, zone, s.seconds, Round.UP)}, after another's middle of the night at ${clock(w.ishaUntil, zone, s.seconds, Round.DOWN)}. Follow one method", small = true)
                    }
                    TimeRow("Fasting", "السحور", "by ${clock(w.eatUntil, zone, s.seconds, Round.DOWN)}", "Stop eating by the earliest Fajr of any method", small = true, last = true)
                }
            }

            // Fajr and Isha by every method, grouped by how they count.
            Jadwal(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 10.dp), fill = fill) {
                SmallCaps("Fajr and Isha · how to count")
                Spacer(Modifier.height(4.dp))
                Text(
                    "Sunrise, zawal, Dhuhr, Asr and Maghrib come straight from the sun, so every method agrees. " +
                        "Fajr and Isha depend on how dark the sky must be, and methods set that differently.",
                    style = Type.caption,
                )
                Spacer(Modifier.height(6.dp))
                val col = timeColumn(s.seconds)
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Spacer(Modifier.weight(1f))
                    Text("Fajr", style = Type.label, modifier = Modifier.width(col), textAlign = TextAlign.End)
                    Text("Isha", style = Type.label, modifier = Modifier.width(col), textAlign = TextAlign.End)
                }
                GroupTitle("All methods together", "Fajr and Isha once every method below has begun them, worked out again each day from all twelve")
                compare.filter { it.first.combined }.forEach { (pm, md) ->
                    MethodRow(pm, md, zone, s.seconds, col, selected = s.method == pm) { vm.updatePrayer { it.copy(method = pm) } }
                }
                GroupTitle("By the seasons", "Minutes from sunset and sunrise that change through the year, built from years of sightings of dawn and dusk")
                compare.filter { it.first.seasonal }.forEach { (pm, md) ->
                    MethodRow(pm, md, zone, s.seconds, col, selected = s.method == pm) { vm.updatePrayer { it.copy(method = pm) } }
                }
                GroupTitle("By a fixed angle of the sun", "Fajr and Isha when the sun is this far below the horizon")
                compare.filter { !it.first.seasonal && !it.first.combined }.forEach { (pm, md) ->
                    MethodRow(pm, md, zone, s.seconds, col, selected = s.method == pm) { vm.updatePrayer { it.copy(method = pm) } }
                }
                if (compare.any { !it.first.seasonal && !it.first.combined && (it.second.fajrByRule || it.second.ishaByRule) }) {
                    Spacer(Modifier.height(6.dp))
                    Text("* The sun doesn't reach that angle tonight, or only just, so the time comes from the summer rule below.", style = Type.caption)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable(role = Role.Button) { help = !help }
                        .semantics { contentDescription = if (help) "Hide which one to follow" else "Which one should I follow?" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Which one should I follow?", style = Type.body.copy(color = Palette.Gold), modifier = Modifier.weight(1f))
                    LineIcon(if (help) "up" else "down", Palette.Gold, 18.dp)
                }
                if (help) {
                    HelpPara("If you pray with a mosque", "use the method on its timetable. Find today's Fajr and Isha on the timetable in the rows above: the row that matches is its method. Then keep that one wherever you go. The app works it out for every place, so each town gets its own minute.")
                    HelpPara("What the hadith gives", "True dawn is the white light that spreads along the horizon, not the thin upright light before it (Muslim 1094). Maghrib lasts until the glow in the west, the shafaq, has gone, and Isha until the middle of the night (Muslim 612).")
                    HelpPara("Red or white glow", "The Shafi'i, Maliki and Hanbali schools, and Abu Yusuf and Muhammad, take the shafaq to be the red glow. Abu Hanifa took the white glow that follows it, which ends later.")
                    HelpPara("Being careful", "An Isha that starts later is safe for prayer in every view. For fasting, the earliest Fajr is the careful time to stop eating; for praying Fajr, the later one.")
                    HelpPara("Every method agrees", "takes Fajr and Isha from whichever of the twelve methods starts them last, so by then every one of them says the time has begun. Eating before a fast stops at the earliest Fajr, Isha's chosen time ends at the earliest middle of the night, and the last third begins with the latest. It is worked out again for each day and place. On long summer nights the methods can be hours apart.")
                    HelpPara("Why the minutes differ", "The sun's path is exact to the second for any day of any year. What differs is how dark the sky must be, and what each method does on summer nights when it never gets that dark.")
                }
                Spacer(Modifier.height(4.dp))
                LineButton("The maths, for the curious", onMaths, Modifier.fillMaxWidth(), icon = "sigma")
            }

            // Summer nights.
            if (abs(lat) >= 40.0 || (s.method?.seasonal != true && (d.fajrByRule || d.ishaByRule))) {
                Jadwal(Modifier.fillMaxWidth(), fill = fill) {
                    SmallCaps("Summer nights, when the sign never comes")
                    Spacer(Modifier.height(4.dp))
                    if (s.method?.seasonal == true) {
                        Text("The Moonsighting Committee's seasonal times already cover the summer, so there is nothing to choose here.", style = Type.caption)
                    } else {
                        Text(
                            "Far from the equator the summer sun may not sink far enough for the chosen angle, so the sign for Fajr or Isha never comes. " +
                                "The Prophet ﷺ said of days that are not normal days: estimate their measure (Muslim 2937).",
                            style = Type.caption,
                        )
                        Spacer(Modifier.height(6.dp))
                        NightRule.entries.forEach { r ->
                            RadioRow(r.title, rule == r, sub = ruleNote(r)) { vm.updatePrayer { it.copy(rule = r) } }
                        }
                        val rel = relative
                        if (rule == NightRule.RELATIVE && rel != null && m != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(relativeWords(rel, m, date), style = Type.caption.copy(color = Palette.Text2))
                        }
                    }
                }
            }

            // The home screen widget.
            Jadwal(Modifier.fillMaxWidth(), fill = fill) {
                SmallCaps("Widgets")
                Spacer(Modifier.height(4.dp))
                Text(
                    "Long-press your home screen, tap Widgets and find Samt Qibla. Prayer times shows the day in a row, Prayer times, list shows it " +
                        "one prayer per row, and Next prayer shows only the next name and time. Each takes the colour of the sky over you now.",
                    style = Type.caption,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Next prayer is small enough for the lock screen, on phones that allow widgets there. On a Pixel 6 or newer since the " +
                        "December 2025 update: Settings, Display and touch, Lock screen, Widgets on lock screen, then swipe left on the lock screen.",
                    style = Type.caption,
                )
                Spacer(Modifier.height(8.dp))
                Text("Asr on the widgets", style = Type.bodySmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Shafi'i, Maliki, Hanbali", !s.widgetAsrHanafi, onClick = { vm.updatePrayer { it.copy(widgetAsrHanafi = false) } })
                    Chip("Hanafi", s.widgetAsrHanafi, onClick = { vm.updatePrayer { it.copy(widgetAsrHanafi = true) } })
                }
            }

            // Alerts.
            Jadwal(Modifier.fillMaxWidth(), fill = fill) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineIcon("bell", Palette.Gold, 22.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Alerts", style = Type.title.copy(fontSize = 19.sp))
                        val na = nextAlert
                        Text(
                            when {
                                !s.alertsOn -> "Off"
                                na != null -> {
                                    val z = s.mosque?.let { PrayerAlarms.zoneOf(it.tz) } ?: place.zone
                                    val dayWord = if (Instant.ofEpochMilli(na.at).atZone(z).toLocalDate() == today) "" else " tomorrow"
                                    "Next: ${na.event.title}$dayWord at ${Instant.ofEpochMilli(na.at).atZone(z).format(HMS)}"
                                }
                                else -> "Nothing to alert yet"
                            },
                            style = Type.caption,
                        )
                    }
                    GoldSwitch(s.alertsOn, "Prayer alerts") { on ->
                        if (on && Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            vm.updatePrayer { it.copy(alertsOn = on) }
                        }
                    }
                }
                if (s.alertsOn) {
                    Spacer(Modifier.height(10.dp))
                    if (!notifyOk) {
                        Notice(Palette.Red, "Notifications are off for this app, so alerts can't show.", "Allow", {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        })
                        Spacer(Modifier.height(8.dp))
                    }
                    if (!exactOk && Build.VERSION.SDK_INT >= 31) {
                        Notice(Palette.Gold, "Alerts can come up to 10 minutes late until you allow exact alarms.", "Allow", {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                            )
                        })
                        Spacer(Modifier.height(8.dp))
                    }
                    if (s.method == null) {
                        Text("Pick a method above to get Fajr and Isha alerts too.", style = Type.caption.copy(color = Palette.Gold))
                        Spacer(Modifier.height(8.dp))
                    }
                    SmallCaps("Alert me at")
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrayerEvent.entries.forEach { e ->
                            Chip(e.title, e in s.events, onClick = {
                                vm.updatePrayer { st -> st.copy(events = if (e in st.events) st.events - e else st.events + e) }
                            })
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Zawal alerts when the sun reaches its height; Dhuhr when it has passed.", style = Type.caption)
                    Spacer(Modifier.height(10.dp))
                    SmallCaps("Asr alert")
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Hanafi time", s.asrAlertHanafi, onClick = { vm.updatePrayer { it.copy(asrAlertHanafi = true) } })
                        Chip("Earlier time", !s.asrAlertHanafi, onClick = { vm.updatePrayer { it.copy(asrAlertHanafi = false) } })
                    }
                    Spacer(Modifier.height(12.dp))
                    SmallCaps("Sound")
                    RadioRow(AlertSound.DEFAULT.title, s.sound == AlertSound.DEFAULT) {
                        vm.updatePrayer { it.copy(sound = AlertSound.DEFAULT, channelVersion = it.channelVersion + 1) }
                    }
                    RadioRow(
                        AlertSound.CUSTOM.title + "…",
                        s.sound == AlertSound.CUSTOM,
                        sub = s.customSoundName?.let { "Now: $it" } ?: "An adhan saved in your phone's Notifications, Alarms or Ringtones folder shows here",
                    ) {
                        pickSound.launch(
                            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Sound for prayer alerts")
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, s.customSound?.let(Uri::parse)),
                        )
                    }
                    RadioRow(AlertSound.VIBRATE.title, s.sound == AlertSound.VIBRATE) {
                        vm.updatePrayer { it.copy(sound = AlertSound.VIBRATE, channelVersion = it.channelVersion + 1) }
                    }
                    RadioRow(AlertSound.SILENT.title, s.sound == AlertSound.SILENT, sub = "The notification shows without a sound") {
                        vm.updatePrayer { it.copy(sound = AlertSound.SILENT, channelVersion = it.channelVersion + 1) }
                    }
                    Spacer(Modifier.height(8.dp))
                    LineButton("Try the alert sound", { PrayerAlarms.test(context) }, Modifier.fillMaxWidth(), icon = "bell")
                }
            }

            Text(
                "Every time here is worked out on your phone from the sun's position, for this exact spot and date. " +
                    "No timetable is downloaded. The background is the colour of the clear sky here now, from the physics of sunlight in air. " +
                    "The Hijri date follows the Umm al-Qura calendar; where the month starts by local moon sighting it can differ by a day.",
                style = Type.caption.copy(color = loose),
                modifier = Modifier.padding(bottom = 18.dp),
            )
        }
    }
}

/** The window inside every method: Fajr from the latest start to sunrise, Isha from the latest start to the earliest middle of the night. */
private class SafeWindow(val fajrFrom: Long, val fajrUntil: Long, val ishaFrom: Long, val ishaUntil: Long, val eatUntil: Long)

private fun safeWindow(both: List<Pair<PrayerMethod, PrayerDay>>, d: PrayerDay): SafeWindow? {
    val all = both.filter { !it.first.combined }
    val fajrs = all.mapNotNull { it.second.fajr }
    val ishas = all.mapNotNull { it.second.isha }
    val middles = all.mapNotNull { it.second.midnight }
    val sunrise = d.sunrise ?: return null
    if (fajrs.size < all.size || ishas.size < all.size || middles.isEmpty() || all.isEmpty()) return null
    return SafeWindow(fajrs.max(), sunrise, ishas.max(), middles.min(), fajrs.min())
}

private fun hoursMinutes(ms: Long): String {
    val m = (ms + 30_000) / 60_000
    return "${m / 60} h ${m % 60} min"
}

private fun pct(x: Double?) = x?.let { "%.1f%%".format(Locale.UK, it * 100) } ?: "—"

private val DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.UK)

/** What the sky is doing now, in words, for the line under the title. */
private fun skyWords(alt: Double, evening: Boolean): String {
    val below = "%.1f°".format(Locale.UK, -alt)
    return "Sky now · " + when {
        alt > 0.0 -> "sun %.1f° up".format(Locale.UK, alt)
        alt > -0.833 -> "the sun is on the horizon"
        alt > -6 -> "sun $below down · civil twilight" + if (evening) ", the shafaq glows in the west" else ", dawn light in the east"
        alt > -12 -> "sun $below down · nautical twilight" + if (evening) ", the shafaq fading" else ", the dawn spreading"
        alt > -18 -> "sun $below down · astronomical twilight, the last faint glow"
        else -> "sun $below down · full night"
    }
}

private fun ruleNote(r: NightRule) = when (r) {
    NightRule.RELATIVE -> "Recommended. The real time whenever the sign is there, however late. Only on nights it never comes, this place's own share of the night (Muslim World League Fiqh Council with the International Astronomical Center, 2009)"
    NightRule.SEVENTH -> "Used by many apps. Fajr no earlier than a seventh of the night before sunrise, Isha no later than a seventh after sunset, even on nights the sign is there"
    NightRule.MIDDLE -> "Fajr and Isha no further apart than the middle of the night"
    NightRule.ANGLE -> "A share of the night of angle ÷ 60: 18° gives three tenths"
}

private fun span(r: List<ClosedRange<LocalDate>>) = r.joinToString(" and ") { "${it.start.format(DAY_MONTH)} to ${it.endInclusive.format(DAY_MONTH)}" }

/** The year's numbers behind the local relative estimation, in words. */
private fun relativeWords(rel: PrayerTimes.Relative, m: PrayerMethod, date: LocalDate): String {
    val parts = ArrayList<String>()
    rel.isha?.let { i ->
        val ang = Angles.fmt(m.ishaAngle, 1)
        parts += if (i.missing.isEmpty() && i.replaced.isEmpty()) "Here the sun reaches $ang° below every night, so Isha is always the real time."
        else (if (i.missing.isNotEmpty()) "Here Isha's sign ($ang°) never comes from ${span(i.missing)}. " else "Here Isha's sign ($ang°) jumps more than 10 minutes a day around ${span(i.replaced)}. ") +
            "Then Isha is sunset + ${pct(i.share)} of the night: the average share on the ${i.daysCounted} nights it is seen this year. " +
            "Before and after, it steps 5 minutes a day, so there is no jump."
    }
    rel.fajr?.let { f ->
        val ang = Angles.fmt(m.fajrAngle, 1)
        parts += if (f.missing.isEmpty() && f.replaced.isEmpty()) "Fajr's sign ($ang°) comes every night."
        else "Fajr ($ang°): " + (if (f.missing.isNotEmpty()) "missing ${span(f.missing)}" else "unsteady ${span(f.replaced)}") + ", share ${pct(f.share)}."
    }
    return parts.joinToString(" ")
}

private fun fajrNote(m: PrayerMethod, d: PrayerDay, rule: NightRule, rel: PrayerTimes.Relative?, lat: Double, date: LocalDate): String = when (d.fajrSource) {
    TimeSource.SIGN -> "Sun ${Angles.fmt(m.fajrAngle, 1)}° below the horizon"
    TimeSource.SEASONAL -> "${Math.round(PrayerTimes.seasonalMorningMinutes(lat, date))} min before sunrise this time of year"
    TimeSource.SHARE -> if (m.seasonal) "A seventh of the night before sunrise" else "${rule.title} (the sun stays above ${Angles.fmt(m.fajrAngle, 1)}° tonight)"
    TimeSource.ESTIMATE -> "No sign tonight: ${pct(rel?.fajr?.share)} of the night before sunrise"
    TimeSource.EASING -> "Stepping 5 min a day toward ${pct(rel?.fajr?.share)} of the night"
}

private fun ishaNote(m: PrayerMethod, d: PrayerDay, rule: NightRule, rel: PrayerTimes.Relative?, lat: Double, date: LocalDate): String = when {
    m.ishaMinutes > 0 -> "${m.ishaMinutes} min after sunset"
    else -> when (d.ishaSource) {
        TimeSource.SIGN -> "Sun ${Angles.fmt(m.ishaAngle, 1)}° below the horizon"
        TimeSource.SEASONAL -> "${Math.round(PrayerTimes.seasonalEveningMinutes(lat, date, m.shafaq))} min after sunset this time of year"
        TimeSource.SHARE -> if (m.seasonal) "A seventh of the night after sunset" else "${rule.title} (the sun stays above ${Angles.fmt(m.ishaAngle, 1)}° tonight)"
        TimeSource.ESTIMATE -> "No sign tonight: sunset + ${pct(rel?.isha?.share)} of the night"
        TimeSource.EASING -> "Stepping 5 min a day toward ${pct(rel?.isha?.share)} of the night"
    }
}

@Composable
private fun GroupTitle(title: String, sub: String) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp)) {
        Text(title, style = Type.body.copy(fontFamily = Fonts.Display, fontWeight = FontWeight.Bold, color = Palette.Gold))
        Text(sub, style = Type.caption.copy(fontSize = 11.sp))
    }
}

@Composable
private fun HelpPara(lead: String, text: String) {
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            pushStyle(androidx.compose.ui.text.SpanStyle(color = Palette.GoldPale, fontWeight = FontWeight.Medium))
            append(lead)
            pop()
            append(": ")
            append(text)
        },
        style = Type.bodySmall,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
private fun DayArrow(icon: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { LineIcon(icon, Palette.Gold, 24.dp) }
}

@Composable
private fun TimeRow(name: String, arabic: String, time: String, note: String, next: Boolean = false, small: Boolean = false, last: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (small) 44.dp else 54.dp)
            .drawBehind {
                if (!last) drawLine(Palette.Gold.copy(alpha = 0.16f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                if (next) drawRect(Palette.Gold.copy(alpha = 0.09f))
            }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (next) {
                    Dot(Palette.Gold, 7.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(name, style = Type.value.copy(fontSize = if (small) 16.sp else 19.sp, color = if (next) Palette.GoldPale else Palette.Text))
                if (arabic.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(arabic, style = Type.arabic.copy(fontSize = if (small) 13.sp else 15.sp, color = Palette.Gold.copy(alpha = 0.85f)))
                }
            }
            Text(note, style = Type.caption.copy(fontSize = 11.5.sp))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            time,
            style = Type.value.copy(fontSize = if (small) 17.sp else 22.sp, color = if (next) Palette.GoldBright else Palette.Gold),
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun MethodRow(m: PrayerMethod, d: PrayerDay, zone: ZoneId, seconds: Boolean, col: Dp, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(if (selected) Palette.Gold.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = "${m.title}${if (selected) ", selected" else ""}" }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(m.title, style = Type.bodySmall.copy(color = if (selected) Palette.GoldPale else Palette.Text, fontSize = 13.5.sp))
            Text("${m.summary} · ${m.region}", style = Type.caption.copy(fontSize = 10.5.sp, lineHeight = 13.sp))
        }
        val tStyle = methodTimeStyle(seconds).copy(color = if (selected) Palette.GoldBright else Palette.Text)
        // A star marks a time from the summer rule. Seasonal times are always by rule, so they get none; the agreed
        // row takes its star from the method that set its time.
        val fajrStar = d.fajrByRule && !(if (m.combined) d.agreedFajr?.seasonal ?: true else m.seasonal)
        val ishaStar = d.ishaByRule && !(if (m.combined) d.agreedIsha?.seasonal ?: true else m.seasonal)
        Text(clock(d.fajr, zone, seconds, Round.UP) + if (fajrStar) "*" else "", style = tStyle, modifier = Modifier.width(col), textAlign = TextAlign.End, maxLines = 1)
        Text(clock(d.isha, zone, seconds, Round.UP) + if (ishaStar) "*" else "", style = tStyle, modifier = Modifier.width(col), textAlign = TextAlign.End, maxLines = 1)
    }
}

private fun methodTimeStyle(seconds: Boolean) = Type.value.copy(fontSize = if (seconds) 13.sp else 16.sp)

/** Width of the Fajr and Isha columns: room for the widest time, measured, so it holds at any text size. */
@Composable
private fun timeColumn(seconds: Boolean): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val px = measurer.measure(if (seconds) "00:00:00*" else "00:00*", methodTimeStyle(seconds), maxLines = 1).size.width
    return maxOf(66.dp, with(density) { px.toDp() } + 6.dp)
}
