package com.zaidsuhail.samt.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import com.zaidsuhail.samt.MainActivity
import com.zaidsuhail.samt.R
import com.zaidsuhail.samt.alerts.PrayerAlarms
import com.zaidsuhail.samt.core.NightRule
import com.zaidsuhail.samt.core.PrayerEvent
import com.zaidsuhail.samt.core.PrayerTimes
import com.zaidsuhail.samt.data.Prefs
import com.zaidsuhail.samt.ui.theme.ThemeMode
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The home screen widget: the next prayer with a live countdown, and the times of its day. */
class PrayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = PrayerWidget.updateAll(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = PrayerWidget.updateAll(context)

    override fun onDisabled(context: Context) = PrayerWidget.cancel(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == PrayerWidget.ACTION_TICK) PrayerWidget.updateAll(context)
    }
}

object PrayerWidget {
    const val ACTION_TICK = "com.zaidsuhail.samt.WIDGET_TICK"
    const val EXTRA_OPEN = "open"
    private const val REQUEST_TICK = 31
    private const val REQUEST_OPEN = 32
    private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val SHOWN = listOf(PrayerEvent.FAJR, PrayerEvent.SUNRISE, PrayerEvent.DHUHR, PrayerEvent.ASR, PrayerEvent.MAGHRIB, PrayerEvent.ISHA)
    private val NAMES = intArrayOf(R.id.name_0, R.id.name_1, R.id.name_2, R.id.name_3, R.id.name_4, R.id.name_5)
    private val TIMES = intArrayOf(R.id.time_0, R.id.time_1, R.id.time_2, R.id.time_3, R.id.time_4, R.id.time_5)

    private class Ink(val bg: Int, val label: Int, val text: Int, val text2: Int, val accent: Int, val bright: Int, val rule: Int)

    private val NIGHT = Ink(R.drawable.widget_bg_night, 0xFFA2977D.toInt(), 0xFFEFE4CB.toInt(), 0xFFBBAF95.toInt(), 0xFFD9B45F.toInt(), 0xFFF6E3A6.toInt(), 0x66C9A04E)
    private val DAY = Ink(R.drawable.widget_bg_day, 0xFF6A5D45.toInt(), 0xFF2B2114.toInt(), 0xFF4F4330.toInt(), 0xFF8A6418.toInt(), 0xFF5A3F0C.toInt(), 0x668A6418)

    /** Draws every placed widget again, then sets an alarm for the next time it needs to change. */
    fun updateAll(context: Context) {
        val app = context.applicationContext
        val mgr = AppWidgetManager.getInstance(app) ?: return
        val ids = mgr.getAppWidgetIds(ComponentName(app, PrayerWidgetProvider::class.java))
        if (ids.isEmpty()) {
            cancel(app)
            return
        }
        val (views, changeAt) = try {
            build(app)
        } catch (e: Exception) {
            RemoteViews(app.packageName, R.layout.widget_prayer) to System.currentTimeMillis() + 15 * 60_000L
        }
        for (id in ids) mgr.updateAppWidget(id, views)
        schedule(app, changeAt)
    }

    /** The widget as it would be drawn now, for previews and tests. */
    fun views(context: Context): RemoteViews = build(context.applicationContext).first

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(tick(context))
    }

    private fun ink(context: Context, prefs: Prefs): Ink {
        val nightPhone = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val dark = when (prefs.loadTheme()) {
            ThemeMode.SYSTEM -> nightPhone
            ThemeMode.DAY -> false
            ThemeMode.NIGHT -> true
        }
        return if (dark) NIGHT else DAY
    }

    private fun build(app: Context): Pair<RemoteViews, Long> {
        val prefs = Prefs(app)
        val s = prefs.loadPrayer()
        val ink = ink(app, prefs)
        val v = RemoteViews(app.packageName, R.layout.widget_prayer)
        // The app's text size. The row of six times grows less, so it still fits across a small widget.
        val big = prefs.loadTextSize().scale.coerceAtMost(1.3f)
        val row = big.coerceAtMost(1.15f)
        fun size(id: Int, sp: Float, k: Float) = v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp * k)
        size(R.id.next_label, 11f, big)
        size(R.id.next_time, 26f, big)
        size(R.id.countdown, 20f, big)
        size(R.id.place, 11f, big)
        for (id in NAMES) size(id, 11f, row)
        for (id in TIMES) size(id, 16f, row)
        v.setInt(R.id.widget_root, "setBackgroundResource", ink.bg)
        v.setInt(R.id.rule, "setBackgroundColor", ink.rule)
        v.setTextColor(R.id.next_label, ink.label)
        v.setTextColor(R.id.place, ink.text2)
        v.setOnClickPendingIntent(R.id.widget_root, open(app))
        val now = System.currentTimeMillis()

        val w = PrayerAlarms.where(prefs, s)
        if (w == null) {
            v.setTextViewText(R.id.next_label, "PRAYER TIMES")
            v.setTextViewText(R.id.next_time, "Open Samt Qibla")
            v.setTextColor(R.id.next_time, ink.bright)
            v.setTextViewText(R.id.place, "to find where you are")
            v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime(), "", false)
            for (k in SHOWN.indices) {
                v.setTextColor(NAMES[k], ink.text2)
                v.setTextColor(TIMES[k], ink.text)
            }
            return v to now + 30 * 60_000L
        }
        val rule = s.rule ?: NightRule.recommended(w.lat)
        // Asr as chosen for the widget in the app: the Hanafi time, or the earlier Shafi'i, Maliki and Hanbali one.
        val hanafi = s.widgetAsrHanafi
        val up = PrayerTimes.next(w.lat, w.lon, w.zone, s.method, rule, SHOWN.toSet(), hanafi, now)
        val day = up?.day ?: PrayerTimes.day(w.lat, w.lon, Instant.ofEpochMilli(now).atZone(w.zone).toLocalDate(), w.zone, s.method, rule)
        val events = PrayerTimes.events(day, hanafi).toMap()

        for ((k, e) in SHOWN.withIndex()) {
            val t = events[e]
            val next = up != null && up.event == e && up.day.date == day.date
            v.setTextViewText(NAMES[k], if (e == PrayerEvent.ASR) (if (hanafi) "Asr H" else "Asr") else e.title)
            v.setTextViewText(TIMES[k], clock(t, w.zone, up = e != PrayerEvent.SUNRISE))
            v.setTextColor(NAMES[k], if (next) ink.accent else ink.text2)
            v.setTextColor(TIMES[k], if (next) ink.bright else ink.text)
        }
        val place = when {
            w.name.isNotBlank() -> w.name
            else -> prefs.loadLastPlaceName() ?: "Your last position"
        }
        v.setTextViewText(R.id.place, if (s.method == null) "$place · pick a method in the app" else place)

        if (up != null) {
            v.setTextViewText(R.id.next_label, "NEXT · " + up.event.title.uppercase(Locale.UK))
            v.setTextViewText(R.id.next_time, clock(up.at, w.zone, up = up.event != PrayerEvent.SUNRISE))
            v.setTextColor(R.id.next_time, ink.bright)
            v.setTextColor(R.id.countdown, ink.accent)
            v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + (up.at - now), "in %s", true)
            v.setChronometerCountDown(R.id.countdown, true)
        } else {
            v.setTextViewText(R.id.next_label, "PRAYER TIMES")
            v.setTextViewText(R.id.next_time, "—")
            v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime(), "", false)
        }
        // Change again when the next prayer comes, or at midnight for the new day, whichever is first.
        val midnight = Instant.ofEpochMilli(now).atZone(w.zone).toLocalDate().plusDays(1).atTime(LocalTime.MIDNIGHT).atZone(w.zone).toInstant().toEpochMilli()
        val changeAt = minOf(up?.at?.plus(1_000) ?: midnight, midnight + 1_000)
        return v to changeAt
    }

    private fun clock(t: Long?, zone: ZoneId, up: Boolean): String {
        if (t == null) return "—"
        val ms = if (up) PrayerTimes.ceilMinute(t) else PrayerTimes.floorMinute(t)
        return Instant.ofEpochMilli(ms).atZone(zone).format(HM)
    }

    private fun schedule(context: Context, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = tick(context)
        try {
            if (PrayerAlarms.canExact(context)) am.setExact(AlarmManager.RTC, at, pi)
            else am.setWindow(AlarmManager.RTC, at, 60_000L, pi)
        } catch (e: SecurityException) {
            am.setWindow(AlarmManager.RTC, at, 60_000L, pi)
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
