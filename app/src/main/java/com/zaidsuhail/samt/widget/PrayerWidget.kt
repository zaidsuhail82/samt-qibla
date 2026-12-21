package com.zaidsuhail.samt.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.zaidsuhail.samt.MainActivity
import com.zaidsuhail.samt.R
import com.zaidsuhail.samt.alerts.PrayerAlarms
import com.zaidsuhail.samt.core.NightRule
import com.zaidsuhail.samt.core.PrayerEvent
import com.zaidsuhail.samt.core.PrayerTimes
import com.zaidsuhail.samt.core.SkyColours
import com.zaidsuhail.samt.core.SunCalc
import com.zaidsuhail.samt.core.Upcoming
import com.zaidsuhail.samt.data.Prefs
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.pow

/** The wide widget: the next prayer with a live countdown, and the day's six times side by side. */
class PrayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = PrayerWidget.updateAll(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = PrayerWidget.updateAll(context)

    override fun onDisabled(context: Context) = PrayerWidget.updateAll(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == PrayerWidget.ACTION_TICK) PrayerWidget.updateAll(context)
    }
}

/** The tall widget: the next prayer with a live countdown, and the day's times one per row. */
class PrayerListWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = PrayerWidget.updateAll(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = PrayerWidget.updateAll(context)

    override fun onDisabled(context: Context) = PrayerWidget.updateAll(context)
}

/** The small widget, for the lock screen too: only the next prayer's name and time. */
class NextPrayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = PrayerWidget.updateAll(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = PrayerWidget.updateAll(context)

    override fun onDisabled(context: Context) = PrayerWidget.updateAll(context)
}

/**
 * Draws all three widgets. Each is painted the colour of the clear sky over the place now, from the same sky model
 * as the Prayer tab, and redrawn every few minutes while the sky is changing, at each prayer, and at midnight.
 */
object PrayerWidget {
    const val ACTION_TICK = "com.zaidsuhail.samt.WIDGET_TICK"
    const val EXTRA_OPEN = "open"
    private const val REQUEST_TICK = 31
    private const val REQUEST_OPEN = 32
    private const val MINUTE = 60_000L

    /** For pictures in tests: the sky for this sun altitude instead of the real one. */
    @Volatile
    var fixedAltitude: Double? = null
    private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val SHOWN = listOf(PrayerEvent.FAJR, PrayerEvent.SUNRISE, PrayerEvent.DHUHR, PrayerEvent.ASR, PrayerEvent.MAGHRIB, PrayerEvent.ISHA)
    private val NAMES = intArrayOf(R.id.name_0, R.id.name_1, R.id.name_2, R.id.name_3, R.id.name_4, R.id.name_5)
    private val TIMES = intArrayOf(R.id.time_0, R.id.time_1, R.id.time_2, R.id.time_3, R.id.time_4, R.id.time_5)
    private val ROWS = intArrayOf(R.id.row_0, R.id.row_1, R.id.row_2, R.id.row_3, R.id.row_4, R.id.row_5)

    private enum class Kind(val provider: Class<out AppWidgetProvider>, val layout: Int) {
        WIDE(PrayerWidgetProvider::class.java, R.layout.widget_prayer),
        LIST(PrayerListWidgetProvider::class.java, R.layout.widget_prayer_list),
        NEXT(NextPrayerWidgetProvider::class.java, R.layout.widget_next),
    }

    /** Text colours for one part of the widget, light over a dark sky and dark over a bright one. */
    private class Ink(val label: Int, val text: Int, val name: Int, val accent: Int, val bright: Int, val rule: Int, val band: Int)

    private val LIGHT = Ink(
        label = 0xE6F3EAD6.toInt(), text = 0xFFFFFAEE.toInt(), name = 0xF2EFE4CB.toInt(),
        accent = 0xFFF6E3A6.toInt(), bright = 0xFFFFFFFF.toInt(), rule = 0x80F1D896.toInt(), band = 0x2EFFFFFF,
    )
    private val DARK = Ink(
        label = 0xE62A2418.toInt(), text = 0xFF12161F.toInt(), name = 0xF2231C10.toInt(),
        accent = 0xFF5A3F0C.toInt(), bright = 0xFF080A10.toInt(), rule = 0x805A3F0C.toInt(), band = 0x24000000,
    )

    /** Everything the widgets show, worked out once for all of them. */
    private class Now(
        val zenith: Int,
        val horizon: Int,
        val altitude: Double?,
        val scale: Float,
        val place: String,
        val noMethod: Boolean,
        val up: Upcoming?,
        val events: Map<PrayerEvent, Long>,
        val zone: ZoneId,
        val hanafi: Boolean,
        val known: Boolean,
        /** The next prayer, or midnight: when the times must change. */
        val nextChange: Long,
    )

    /** Draws every placed widget again, then sets an alarm for the next time one needs to change. */
    fun updateAll(context: Context) {
        val app = context.applicationContext
        val mgr = AppWidgetManager.getInstance(app) ?: return
        val placed = Kind.entries.map { it to mgr.getAppWidgetIds(ComponentName(app, it.provider)) }.filter { it.second.isNotEmpty() }
        if (placed.isEmpty()) {
            cancel(app)
            return
        }
        val time = System.currentTimeMillis()
        val now = try {
            now(app, time)
        } catch (e: Exception) {
            null
        }
        for ((kind, ids) in placed) {
            val views = try {
                if (now != null) build(app, kind, now, time) else RemoteViews(app.packageName, kind.layout)
            } catch (e: Exception) {
                RemoteViews(app.packageName, kind.layout)
            }
            for (id in ids) mgr.updateAppWidget(id, views)
        }
        if (now == null) {
            schedule(app, time + 15 * MINUTE, exact = false)
            return
        }
        // While the sky changes colour quickly, redraw every few minutes; the times themselves change exactly.
        val alt = now.altitude
        val skyStep = when {
            alt == null -> 30 * MINUTE
            alt > -20.0 && alt < 10.0 -> 4 * MINUTE
            alt >= 10.0 && alt < 30.0 -> 12 * MINUTE
            else -> 30 * MINUTE
        }
        val sky = time + skyStep
        if (now.nextChange <= sky) schedule(app, now.nextChange, exact = true) else schedule(app, sky, exact = false)
    }

    /** The wide widget as it would be drawn now, for previews and tests. */
    fun views(context: Context): RemoteViews = drawn(context, Kind.WIDE)

    /** The list widget as it would be drawn now, for tests. */
    fun listViews(context: Context): RemoteViews = drawn(context, Kind.LIST)

    /** The small widget as it would be drawn now, for tests. */
    fun nextViews(context: Context): RemoteViews = drawn(context, Kind.NEXT)

    private fun drawn(context: Context, kind: Kind): RemoteViews {
        val app = context.applicationContext
        val time = System.currentTimeMillis()
        return build(app, kind, now(app, time), time)
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(tick(context))
    }

    private fun now(app: Context, time: Long): Now {
        val prefs = Prefs(app)
        val s = prefs.loadPrayer()
        val scale = prefs.loadTextSize().scale
        val w = PrayerAlarms.where(prefs, s)
        if (w == null) {
            val c = SkyColours.at(fixedAltitude ?: -30.0)
            return Now(c[0], c[2], null, scale, "to find where you are", false, null, emptyMap(), ZoneId.systemDefault(), s.widgetAsrHanafi, false, time + 30 * MINUTE)
        }
        val alt = fixedAltitude ?: SunCalc.position(time, w.lat, w.lon).altitude
        val c = SkyColours.at(alt)
        val rule = s.rule ?: NightRule.recommended(w.lat)
        // Asr as chosen for the widgets in the app: the Hanafi time, or the earlier Shafi'i, Maliki and Hanbali one.
        val hanafi = s.widgetAsrHanafi
        val up = PrayerTimes.next(w.lat, w.lon, w.zone, s.method, rule, SHOWN.toSet(), hanafi, time)
        val day = up?.day ?: PrayerTimes.day(w.lat, w.lon, Instant.ofEpochMilli(time).atZone(w.zone).toLocalDate(), w.zone, s.method, rule)
        val events = PrayerTimes.events(day, hanafi).toMap()
        val place = w.name.ifBlank { prefs.loadLastPlaceName() ?: "Your last position" }
        val midnight = Instant.ofEpochMilli(time).atZone(w.zone).toLocalDate().plusDays(1).atTime(LocalTime.MIDNIGHT).atZone(w.zone).toInstant().toEpochMilli()
        val change = minOf(up?.at?.plus(1_000) ?: midnight, midnight + 1_000)
        return Now(c[0], c[2], alt, scale, place, s.method == null, up, events, w.zone, hanafi, true, change)
    }

    private fun build(app: Context, kind: Kind, n: Now, time: Long): RemoteViews {
        val v = RemoteViews(app.packageName, kind.layout)
        val zenith = 0xFF000000.toInt() or n.zenith
        val horizon = 0xFF000000.toInt() or n.horizon
        // The sky: the horizon colour below, the zenith colour fading down over it.
        v.setInt(R.id.sky_base, "setColorFilter", horizon)
        v.setInt(R.id.sky_top, "setColorFilter", zenith)
        // Text colours for the upper and lower parts, whichever of light or dark reads better on the sky there.
        val top = ink(mix(zenith, horizon, 0.3))
        val low = ink(mix(zenith, horizon, 0.75))
        val whole = ink(mix(zenith, horizon, 0.5))
        v.setInt(R.id.sky_frame, "setColorFilter", whole.rule or 0xFF000000.toInt())
        v.setInt(R.id.sky_frame, "setImageAlpha", 0x70)
        v.setOnClickPendingIntent(android.R.id.background, open(app))

        val up = n.up
        val nextTime = up?.let { clock(it.at, n.zone, roundUp = it.event != PrayerEvent.SUNRISE) }
        if (kind == Kind.NEXT) {
            val k = n.scale.coerceAtMost(1.3f)
            v.setTextViewTextSize(R.id.next_name, TypedValue.COMPLEX_UNIT_SP, 13f * k)
            v.setTextViewTextSize(R.id.next_time, TypedValue.COMPLEX_UNIT_SP, 30f * k)
            v.setTextColor(R.id.next_name, whole.label)
            v.setTextColor(R.id.next_time, whole.bright)
            when {
                !n.known -> {
                    v.setTextViewText(R.id.next_name, "SAMT QIBLA")
                    v.setTextViewText(R.id.next_time, "Open")
                }
                up == null -> {
                    v.setTextViewText(R.id.next_name, "NEXT PRAYER")
                    v.setTextViewText(R.id.next_time, "—")
                }
                else -> {
                    v.setTextViewText(R.id.next_name, name(up.event, n.hanafi).uppercase(Locale.UK))
                    v.setTextViewText(R.id.next_time, nextTime)
                }
            }
            v.setContentDescription(android.R.id.background, if (up != null) "Next prayer ${name(up.event, n.hanafi)} at $nextTime" else "Samt Qibla prayer times")
            return v
        }

        // The app's text size. The row of six side by side grows less, so it still fits a small widget.
        val big = n.scale.coerceAtMost(1.3f)
        val row = if (kind == Kind.WIDE) big.coerceAtMost(1.15f) else big.coerceAtMost(1.2f)
        fun size(id: Int, sp: Float, k: Float) = v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp * k)
        size(R.id.next_label, 11f, big)
        size(R.id.next_time, if (kind == Kind.WIDE) 26f else 28f, big)
        size(R.id.countdown, if (kind == Kind.WIDE) 20f else 17f, big)
        size(R.id.place, 11f, big)
        for (id in NAMES) size(id, if (kind == Kind.WIDE) 12f else 15f, row)
        for (id in TIMES) size(id, if (kind == Kind.WIDE) 16f else 17f, row)
        v.setInt(R.id.rule, "setBackgroundColor", whole.rule)
        v.setTextColor(R.id.next_label, top.label)
        v.setTextColor(R.id.next_time, top.bright)
        v.setTextColor(R.id.countdown, top.accent)
        v.setTextColor(R.id.place, top.label)

        if (!n.known) {
            v.setTextViewText(R.id.next_label, "PRAYER TIMES")
            v.setTextViewText(R.id.next_time, "Open Samt Qibla")
            v.setTextViewText(R.id.place, n.place)
            v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime(), "", false)
            for (k in SHOWN.indices) {
                v.setTextColor(NAMES[k], low.name)
                v.setTextColor(TIMES[k], low.text)
                if (kind == Kind.LIST) v.setInt(ROWS[k], "setBackgroundColor", 0)
            }
            return v
        }
        val nextDay = up?.day?.date
        for ((k, e) in SHOWN.withIndex()) {
            val t = n.events[e]
            val next = up != null && up.event == e && nextDay == up.day.date
            // In the list the rows below the header sit lower on the sky; the wide widget's row is near the bottom.
            val ink = if (kind == Kind.LIST && k < 2) whole else low
            v.setTextViewText(NAMES[k], name(e, n.hanafi))
            v.setTextViewText(TIMES[k], clock(t, n.zone, roundUp = e != PrayerEvent.SUNRISE))
            v.setTextColor(NAMES[k], if (next) ink.accent else ink.name)
            v.setTextColor(TIMES[k], if (next) ink.bright else ink.text)
            if (kind == Kind.LIST) v.setInt(ROWS[k], "setBackgroundColor", if (next) ink.band else 0)
        }
        v.setTextViewText(R.id.place, if (n.noMethod) "${n.place} · pick a method in the app" else n.place)
        if (up != null) {
            v.setTextViewText(R.id.next_label, "NEXT · " + name(up.event, n.hanafi).uppercase(Locale.UK))
            v.setTextViewText(R.id.next_time, nextTime)
            v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + (up.at - time), "in %s", true)
            v.setChronometerCountDown(R.id.countdown, true)
            v.setViewVisibility(R.id.countdown, View.VISIBLE)
        } else {
            v.setTextViewText(R.id.next_label, "PRAYER TIMES")
            v.setTextViewText(R.id.next_time, "—")
            v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime(), "", false)
        }
        return v
    }

    private fun name(e: PrayerEvent, hanafi: Boolean) = if (e == PrayerEvent.ASR && hanafi) "Asr H" else e.title

    /** Light text on a dark sky, dark on a bright one: whichever has more contrast (WCAG) on [bg]. */
    private fun ink(bg: Int): Ink {
        val l = luminance(bg)
        return if ((l + 0.05) / 0.06 > 0.99 / (l + 0.05)) DARK else LIGHT
    }

    private fun luminance(c: Int): Double {
        fun lin(x: Int): Double {
            val s = x / 255.0
            return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin((c shr 16) and 0xFF) + 0.7152 * lin((c shr 8) and 0xFF) + 0.0722 * lin(c and 0xFF)
    }

    private fun mix(a: Int, b: Int, f: Double): Int {
        fun ch(c: Int, s: Int) = (c shr s) and 0xFF
        fun m(s: Int) = (ch(a, s) + (ch(b, s) - ch(a, s)) * f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0)
    }

    private fun clock(t: Long?, zone: ZoneId, roundUp: Boolean): String {
        if (t == null) return "—"
        val ms = if (roundUp) PrayerTimes.ceilMinute(t) else PrayerTimes.floorMinute(t)
        return Instant.ofEpochMilli(ms).atZone(zone).format(HM)
    }

    /** Prayer changes come on the minute; sky changes need no precision, so they wait for the phone to wake. */
    private fun schedule(context: Context, at: Long, exact: Boolean) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = tick(context)
        try {
            when {
                !exact -> am.set(AlarmManager.RTC, at, pi)
                PrayerAlarms.canExact(context) -> am.setExact(AlarmManager.RTC, at, pi)
                else -> am.setWindow(AlarmManager.RTC, at, MINUTE, pi)
            }
        } catch (e: SecurityException) {
            am.setWindow(AlarmManager.RTC, at, MINUTE, pi)
        }
    }

    private fun tick(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST_TICK,
        Intent(context, PrayerWidgetProvider::class.java).setAction(ACTION_TICK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun open(context: Context): PendingIntent = PendingIntent.getActivity(
        context, REQUEST_OPEN,
        Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN, "prayer").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
