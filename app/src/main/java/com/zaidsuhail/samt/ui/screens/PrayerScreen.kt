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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.zaidsuhail.samt.core.Upcoming
import com.zaidsuhail.samt.data.AlertSound
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.CheckRow
import com.zaidsuhail.samt.ui.components.Chip
import com.zaidsuhail.samt.ui.components.Dot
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
fun PrayerScreen(vm: SamtViewModel, onMosques: () -> Unit, onAtlas: () -> Unit) {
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
    LaunchedEffect(ready, lat, lon, zone, date, s.method, rule) {
        if (!ready) return@LaunchedEffect
        val r = withContext(Dispatchers.Default) {
            PrayerTimes.day(lat, lon, date, zone, s.method, rule) to PrayerTimes.compare(lat, lon, date, zone, rule)
        }
        day = r.first
        compare = r.second
    }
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
        Header(ArtData.titlePrayer, "مواقيت الصلاة", "PRAYER TIMES · FROM THE SUN, FOR THIS SPOT")
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Where the times are for.
            Jadwal(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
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
                Text("Prayer times need your position. Allow location, or pick a city or a mosque.", style = Type.bodySmall)
                return@Column
            }
            val d = day ?: run {
                Text("Working out the sun's path…", style = Type.bodySmall)
                return@Column
            }

            // The day.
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

            val up = upcoming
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

            // The times.
            val nextEvent = if (offset == 0) up?.takeIf { it.day.date == date }?.event else null
            Jadwal(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                val chooseMethod = "Pick a method below"
                TimeRow("Fajr", "الفجر", clock(d.fajr, zone, s.seconds, Round.UP),
                    if (s.method == null) chooseMethod else s.method!!.title + if (d.fajrByRule && !s.method!!.seasonal) " · by the night rule" else "",
                    next = nextEvent == PrayerEvent.FAJR)
                TimeRow("Sunrise", "الشروق", clock(d.sunrise, zone, s.seconds, Round.DOWN), "Fajr ends as the sun's edge appears",
                    next = nextEvent == PrayerEvent.SUNRISE)
                TimeRow("Zawal", "الزوال",
                    "${clock(d.zawalStart, zone, s.seconds, Round.DOWN)}–${clock(d.dhuhr, zone, s.seconds, Round.UP)}",
                    "The sun crossing its highest point: no prayer", next = nextEvent == PrayerEvent.ZAWAL, small = true)
                TimeRow("Dhuhr", "الظهر", clock(d.dhuhr, zone, s.seconds, Round.UP), "Once the whole sun has passed its height",
                    next = nextEvent == PrayerEvent.DHUHR)
                TimeRow("Asr", "العصر", clock(d.asrStandard, zone, s.seconds, Round.UP), "Shadow equals the object (Shafi'i, Maliki, Hanbali)",
                    next = nextEvent == PrayerEvent.ASR && !s.asrAlertHanafi)
                TimeRow("Asr, Hanafi", "العصر", clock(d.asrHanafi, zone, s.seconds, Round.UP), "Shadow twice the object",
                    next = nextEvent == PrayerEvent.ASR && s.asrAlertHanafi)
                TimeRow("Maghrib", "المغرب", clock(d.maghrib, zone, s.seconds, Round.UP),
                    if ((s.method?.maghribAngle ?: 0.0) > 0) "Sun ${Angles.fmt(s.method!!.maghribAngle, 1)}° below the horizon" else "The whole sun has set",
                    next = nextEvent == PrayerEvent.MAGHRIB)
                TimeRow("Isha", "العشاء", clock(d.isha, zone, s.seconds, Round.UP),
                    if (s.method == null) chooseMethod else s.method!!.title + if (d.ishaByRule && !s.method!!.seasonal) " · by the night rule" else "",
                    next = nextEvent == PrayerEvent.ISHA)
                if (d.midnight != null) {
                    TimeRow("Midnight", "منتصف الليل", clock(d.midnight, zone, s.seconds, Round.DOWN), "Halfway from sunset to Fajr", small = true)
                    TimeRow("Last third", "الثلث الأخير", clock(d.lastThird, zone, s.seconds, Round.UP), "The last third of the night begins", small = true, last = true)
                }
                CheckRow("Show the exact second", s.seconds) { on -> vm.updatePrayer { it.copy(seconds = on) } }
            }
            Text(
                if (s.seconds) "These are the exact moments, worked out from the sun's position for this spot."
                else "Start times are rounded up to the next minute and sunrise down, so you never start early or think there is time left.",
                style = Type.caption,
            )

            // Fajr and Isha by every method.
            Jadwal(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
                SmallCaps("Fajr and Isha · choose how to count")
                Spacer(Modifier.height(4.dp))
                Text(
                    "Sunrise, zawal, Dhuhr, Asr and Maghrib come straight from the sun, so every method agrees. " +
                        "Fajr and Isha depend on how far below the horizon the sun must be for dawn's first light and dusk's last. " +
                        "Scholars set this differently, which is why mosques and apps differ.",
                    style = Type.caption,
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Spacer(Modifier.weight(1f))
                    Text("Fajr", style = Type.label, modifier = Modifier.width(66.dp), textAlign = TextAlign.End)
                    Text("Isha", style = Type.label, modifier = Modifier.width(66.dp), textAlign = TextAlign.End)
                }
                compare.forEach { (m, md) ->
                    MethodRow(m, md, zone, s.seconds, selected = s.method == m) {
                        vm.updatePrayer { it.copy(method = m) }
                    }
                }
                if (compare.any { !it.first.seasonal && (it.second.fajrByRule || it.second.ishaByRule) }) {
                    Spacer(Modifier.height(6.dp))
                    Text("* The sun doesn't reach that angle today, so the time comes from the night rule below.", style = Type.caption)
                }
            }

            // High latitudes.
            if (abs(lat) >= 40.0 || (s.method?.seasonal != true && (d.fajrByRule || d.ishaByRule))) {
                Jadwal(Modifier.fillMaxWidth()) {
                    SmallCaps("When the sky never gets dark enough")
                    Spacer(Modifier.height(4.dp))
                    if (s.method?.seasonal == true) {
                        Text("The Moonsighting Committee method has its own seasonal rule for this, so nothing to choose here.", style = Type.caption)
                    } else {
                        Text(
                            "In summer here the sun may not sink far enough for the chosen angle. Then Fajr and Isha come from a share of the night instead.",
                            style = Type.caption,
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NightRule.entries.forEach { r ->
                                Chip(r.title, rule == r, onClick = { vm.updatePrayer { it.copy(rule = r) } })
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Usual at this latitude: ${NightRule.recommended(lat).title.lowercase()}.", style = Type.caption)
                    }
                }
            }

            // Alerts.
            Jadwal(Modifier.fillMaxWidth()) {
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                "Every time here is worked out on your phone from the sun's position (NOAA's solar equations), for this exact spot and date. " +
                    "No timetable is downloaded. The Hijri date follows the Umm al-Qura calendar; where the month starts by local moon sighting it can differ by a day.",
                style = Type.caption,
                modifier = Modifier.padding(bottom = 18.dp),
            )
        }
    }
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
                Spacer(Modifier.width(8.dp))
                Text(arabic, style = Type.arabic.copy(fontSize = if (small) 13.sp else 15.sp, color = Palette.Gold.copy(alpha = 0.85f)))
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
private fun MethodRow(m: PrayerMethod, d: PrayerDay, zone: ZoneId, seconds: Boolean, selected: Boolean, onClick: () -> Unit) {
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
        val tStyle = Type.value.copy(fontSize = if (seconds) 13.sp else 16.sp, color = if (selected) Palette.GoldBright else Palette.Text)
        val star = !m.seasonal
        Text(clock(d.fajr, zone, seconds, Round.UP) + if (star && d.fajrByRule) "*" else "", style = tStyle, modifier = Modifier.width(66.dp), textAlign = TextAlign.End)
        Text(clock(d.isha, zone, seconds, Round.UP) + if (star && d.ishaByRule) "*" else "", style = tStyle, modifier = Modifier.width(66.dp), textAlign = TextAlign.End)
    }
}
