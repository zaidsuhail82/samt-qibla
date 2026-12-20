package com.zaidsuhail.samt.alerts

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.zaidsuhail.samt.MainActivity
import com.zaidsuhail.samt.R
import com.zaidsuhail.samt.core.NightRule
import com.zaidsuhail.samt.core.PrayerEvent
import com.zaidsuhail.samt.core.PrayerTimes
import com.zaidsuhail.samt.core.Upcoming
import com.zaidsuhail.samt.data.AlertSound
import com.zaidsuhail.samt.data.PrayerSettings
import com.zaidsuhail.samt.data.Prefs
import com.zaidsuhail.samt.widget.PrayerWidget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Prayer alerts. Only the next alert is ever set; when it goes off it shows its notification and sets the one
 * after it. Everything is worked out on the phone from the sun's position, so no internet is needed.
 */
object PrayerAlarms {
    private const val REQUEST = 7
    private const val ACTION = "com.zaidsuhail.samt.PRAYER_ALERT"
    private const val EXTRA_EVENT = "event"
    private const val EXTRA_AT = "at"
    private const val CHANNEL_PREFIX = "prayer_"
    private const val LATE_WINDOW = 10 * 60_000L

    data class Where(val name: String, val lat: Double, val lon: Double, val zone: ZoneId)

    fun zoneOf(id: String?): ZoneId = try {
        if (id.isNullOrBlank()) ZoneId.systemDefault() else ZoneId.of(id)
    } catch (e: Exception) {
        ZoneId.systemDefault()
    }

    /** Where the times are for: a chosen mosque, else the place picked in the atlas, else the last GPS fix. */
    fun where(prefs: Prefs, s: PrayerSettings): Where? {
        s.mosque?.let { m -> return Where(m.name, m.lat, m.lon, zoneOf(m.tz)) }
        prefs.loadChosen()?.let { c -> return Where(c.name, c.lat, c.lon, zoneOf(c.tz)) }
        prefs.loadFix()?.let { f -> return Where("", f.lat, f.lon, ZoneId.systemDefault()) }
        return null
    }

    fun canExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    fun notificationsAllowed(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true

    /** Sets the next alert after [after] (or clears it if alerts are off). Returns what was set. */
    fun reschedule(context: Context, after: Long = System.currentTimeMillis()): Upcoming? {
        val app = context.applicationContext
        val prefs = Prefs(app)
        val s = prefs.loadPrayer()
        val am = app.getSystemService(AlarmManager::class.java) ?: return null
        am.cancel(pending(app, null, 0L))
        if (!s.alertsOn) return null
        val w = where(prefs, s) ?: return null
        val rule = s.rule ?: NightRule.recommended(w.lat)
        val up = PrayerTimes.next(w.lat, w.lon, w.zone, s.method, rule, s.events, s.asrAlertHanafi, after) ?: return null
        val pi = pending(app, up.event, up.at)
        try {
            if (canExact(app)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, up.at, pi)
            else am.setWindow(AlarmManager.RTC_WAKEUP, up.at, LATE_WINDOW, pi)
        } catch (e: SecurityException) {
            am.setWindow(AlarmManager.RTC_WAKEUP, up.at, LATE_WINDOW, pi)
        }
        return up
    }

    private fun pending(context: Context, event: PrayerEvent?, at: Long): PendingIntent {
        val i = Intent(context, PrayerAlarmReceiver::class.java).setAction(ACTION)
        if (event != null) i.putExtra(EXTRA_EVENT, event.name).putExtra(EXTRA_AT, at)
        return PendingIntent.getBroadcast(context, REQUEST, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun channelId(s: PrayerSettings) = CHANNEL_PREFIX + s.channelVersion

    /** Android keeps a channel's sound once it is made, so a new sound means a new channel. */
    fun ensureChannel(context: Context, s: PrayerSettings) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val id = channelId(s)
        nm.notificationChannels.filter { it.id.startsWith(CHANNEL_PREFIX) && it.id != id }.forEach { nm.deleteNotificationChannel(it.id) }
        if (nm.getNotificationChannel(id) != null) return
        val ch = NotificationChannel(
            id,
            "Prayer times",
            if (s.sound == AlertSound.SILENT) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_HIGH,
        )
        ch.description = "An alert at each prayer time you choose"
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        when (s.sound) {
            AlertSound.DEFAULT -> {
                ch.setSound(Settings.System.DEFAULT_NOTIFICATION_URI, attrs)
                ch.enableVibration(true)
            }
            AlertSound.CUSTOM -> {
                ch.setSound(s.customSound?.let(Uri::parse) ?: Settings.System.DEFAULT_NOTIFICATION_URI, attrs)
                ch.enableVibration(true)
            }
            AlertSound.VIBRATE -> {
                ch.setSound(null, null)
                ch.enableVibration(true)
                ch.vibrationPattern = longArrayOf(0, 450, 250, 450)
            }
            AlertSound.SILENT -> {
                ch.setSound(null, null)
                ch.enableVibration(false)
            }
        }
        nm.createNotificationChannel(ch)
    }

    /** The words of each alert. Times are given to the second because the alert comes at the exact moment. */
    fun words(event: PrayerEvent, at: Long, s: PrayerSettings, w: Where): Pair<String, String> {
        val f = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.UK).withZone(w.zone)
        fun t(ms: Long?) = ms?.let { f.format(Instant.ofEpochMilli(it)) } ?: "—"
        val rule = s.rule ?: NightRule.recommended(w.lat)
        val date = Instant.ofEpochMilli(at).atZone(w.zone).toLocalDate()
        val d = PrayerTimes.day(w.lat, w.lon, date, w.zone, s.method, rule)
        return when (event) {
            PrayerEvent.FAJR -> "Fajr has begun · ${t(at)}" to "Fajr lasts until sunrise at ${t(d.sunrise)}."
            PrayerEvent.SUNRISE -> "Sunrise · ${t(at)}" to "The sun's edge is on the horizon. Fajr time has ended."
            PrayerEvent.ZAWAL -> "Zawal · ${t(at)}" to "The sun is at its height. Don't start a prayer now. Dhuhr begins at ${t(d.dhuhr)}."
            PrayerEvent.DHUHR -> "Dhuhr has begun · ${t(at)}" to "The sun has passed its height. Asr begins at ${t(d.asrStandard)} (Hanafi ${t(d.asrHanafi)})."
            PrayerEvent.ASR ->
                if (s.asrAlertHanafi) "Asr has begun (Hanafi) · ${t(at)}" to "Shadows are now twice their length plus the noon shadow. Maghrib at ${t(d.maghrib)}."
                else "Asr has begun · ${t(at)}" to "Shadows are now their own length plus the noon shadow. Hanafi Asr at ${t(d.asrHanafi)}."
            PrayerEvent.MAGHRIB -> "Maghrib · ${t(at)}" to "The sun has fully set. Isha begins at ${t(d.isha)}."
            PrayerEvent.ISHA -> "Isha has begun · ${t(at)}" to (s.method?.title ?: "")
        }
    }

    fun notify(context: Context, event: PrayerEvent, at: Long) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        val s = prefs.loadPrayer()
        val w = where(prefs, s) ?: return
        val (title, text) = words(event, at, s, w)
        ensureChannel(app, s)
        val open = PendingIntent.getActivity(
            app, 1, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(app, channelId(s))
            .setSmallIcon(R.drawable.ic_stat_prayer)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setSubText(w.name.ifBlank { null })
            .setWhen(at)
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setColor(0xFFD9B45F.toInt())
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            app.getSystemService(NotificationManager::class.java)?.notify(100 + event.ordinal, n)
        } catch (e: SecurityException) {
            // Notifications not allowed: nothing to show.
        }
    }

    /** Shows a sample alert now, so the sound can be heard. */
    fun test(context: Context) {
        val app = context.applicationContext
        val s = Prefs(app).loadPrayer()
        ensureChannel(app, s)
        val n = Notification.Builder(app, channelId(s))
            .setSmallIcon(R.drawable.ic_stat_prayer)
            .setContentTitle("This is how an alert sounds")
            .setContentText(s.sound.title)
            .setColor(0xFFD9B45F.toInt())
            .setAutoCancel(true)
            .build()
        try {
            app.getSystemService(NotificationManager::class.java)?.notify(99, n)
        } catch (e: SecurityException) {
        }
    }

    internal fun fired(context: Context, intent: Intent) {
        val ev = intent.getStringExtra(EXTRA_EVENT)?.let { n -> PrayerEvent.entries.firstOrNull { it.name == n } }
        val at = intent.getLongExtra(EXTRA_AT, 0L)
        val now = System.currentTimeMillis()
        // An alert that comes very late (the phone was off) is skipped rather than shown at the wrong time.
        if (ev != null && now - at < 30 * 60_000L) notify(context, ev, at)
        reschedule(context, maxOf(now, at) + 500)
        PrayerWidget.updateAll(context)
    }
}

class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        PrayerAlarms.fired(context, intent)
    }
}

/** After a restart, a clock or time zone change, an app update, or when exact alarms are allowed. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        PrayerAlarms.reschedule(context)
        PrayerWidget.updateAll(context)
    }
}
