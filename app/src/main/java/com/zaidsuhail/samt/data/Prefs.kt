package com.zaidsuhail.samt.data

import android.content.Context
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.NightRule
import com.zaidsuhail.samt.core.PrayerEvent
import com.zaidsuhail.samt.core.PrayerMethod
import com.zaidsuhail.samt.ui.theme.TextSize
import com.zaidsuhail.samt.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject

/** A GPS or network position. */
data class Fix(
    val lat: Double,
    val lon: Double,
    val altitudeM: Double?,
    val mslAltitudeM: Double?,
    val accuracyM: Float?,
    val timeMs: Long,
    val provider: String,
    val speedMs: Float?,
)

/** A place the user picked from the atlas, used instead of GPS. [tz] is its IANA time zone. */
data class ChosenPlace(val name: String, val lat: Double, val lon: Double, val tz: String? = null)

/** One of the world's main mosques (from Wikidata), with the time zone of its town. */
data class Mosque(
    val name: String,
    val nameAr: String,
    val lat: Double,
    val lon: Double,
    val country: String,
    val place: String,
    val tz: String,
    val capacity: Int?,
) {
    val key: String get() = "$name|${"%.5f".format(java.util.Locale.US, lat)}|${"%.5f".format(java.util.Locale.US, lon)}"
    val where: String get() = listOf(place, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
}

enum class AlertSound(val title: String) {
    DEFAULT("Phone's notification sound"),
    CUSTOM("A sound from your phone"),
    VIBRATE("Vibrate only"),
    SILENT("Silent"),
}

data class PrayerSettings(
    val method: PrayerMethod? = null,
    /** Null: the rule usually used at this latitude. */
    val rule: NightRule? = null,
    val alertsOn: Boolean = false,
    val events: Set<PrayerEvent> = PrayerEvent.entries.toSet(),
    val sound: AlertSound = AlertSound.DEFAULT,
    val customSound: String? = null,
    val customSoundName: String? = null,
    /** Bumped whenever the sound changes, because Android keeps a channel's sound once it exists. */
    val channelVersion: Int = 1,
    /** Times for this mosque instead of where you are. */
    val mosque: Mosque? = null,
    /** The Asr alert comes at the Hanafi time (shadow twice the length) unless this is false. */
    val asrAlertHanafi: Boolean = true,
    /** Show times to the second instead of to the minute. */
    val seconds: Boolean = false,
    /** The home screen widget shows the Hanafi Asr (shadow twice the length) instead of the earlier one. */
    val widgetAsrHanafi: Boolean = true,
)

/**
 * A room wall that was measured by pressing the back of the phone flat against it.
 * [wallBearing] is the direction you face when you face that wall.
 */
data class Room(
    val id: Long,
    val name: String,
    val wallBearing: Double,
    val qiblaBearing: Double,
    val method: String,
    val timeMs: Long,
) {
    /** Turn this many degrees from facing the wall to face the Qibla: positive to the right, negative to the left. */
    val relative: Double get() = Angles.norm180(qiblaBearing - wallBearing)
}

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("samt", Context.MODE_PRIVATE)

    fun saveFix(f: Fix) {
        sp.edit()
            .putString("fix_lat", f.lat.toString())
            .putString("fix_lon", f.lon.toString())
            .putString("fix_alt", f.altitudeM?.toString())
            .putString("fix_msl", f.mslAltitudeM?.toString())
            .putFloat("fix_acc", f.accuracyM ?: -1f)
            .putLong("fix_time", f.timeMs)
            .putString("fix_provider", f.provider)
            .apply()
    }

    fun loadFix(): Fix? {
        val lat = sp.getString("fix_lat", null)?.toDoubleOrNull() ?: return null
        val lon = sp.getString("fix_lon", null)?.toDoubleOrNull() ?: return null
        val acc = sp.getFloat("fix_acc", -1f)
        return Fix(
            lat = lat,
            lon = lon,
            altitudeM = sp.getString("fix_alt", null)?.toDoubleOrNull(),
            mslAltitudeM = sp.getString("fix_msl", null)?.toDoubleOrNull(),
            accuracyM = if (acc >= 0) acc else null,
            timeMs = sp.getLong("fix_time", 0L),
            provider = "saved",
            speedMs = null,
        )
    }

    /** The name of the town nearest the last GPS position, for the widget. */
    fun loadLastPlaceName(): String? = sp.getString("last_place_name", null)

    fun saveLastPlaceName(name: String) {
        if (sp.getString("last_place_name", null) != name) sp.edit().putString("last_place_name", name).apply()
    }

    fun loadTextSize(): TextSize = sp.getString("text_size", null)?.let { n -> TextSize.entries.firstOrNull { it.name == n } } ?: TextSize.NORMAL

    fun saveTextSize(t: TextSize) {
        sp.edit().putString("text_size", t.name).apply()
    }

    /** Day, night, or like the phone. The app's own look, night, until changed. */
    fun loadTheme(): ThemeMode = sp.getString("theme", null)?.let { n -> ThemeMode.entries.firstOrNull { it.name == n } } ?: ThemeMode.NIGHT

    fun saveTheme(m: ThemeMode) {
        sp.edit().putString("theme", m.name).apply()
    }

    fun saveChosen(p: ChosenPlace?) {
        val e = sp.edit()
        if (p == null) {
            e.remove("chosen_name").remove("chosen_lat").remove("chosen_lon").remove("chosen_tz")
        } else {
            e.putString("chosen_name", p.name).putString("chosen_lat", p.lat.toString()).putString("chosen_lon", p.lon.toString())
                .putString("chosen_tz", p.tz)
        }
        e.apply()
    }

    fun loadChosen(): ChosenPlace? {
        val n = sp.getString("chosen_name", null) ?: return null
        val lat = sp.getString("chosen_lat", null)?.toDoubleOrNull() ?: return null
        val lon = sp.getString("chosen_lon", null)?.toDoubleOrNull() ?: return null
        return ChosenPlace(n, lat, lon, sp.getString("chosen_tz", null))
    }

    fun loadPrayer(): PrayerSettings {
        val events = sp.getStringSet("prayer_events", null)?.mapNotNull { n -> PrayerEvent.entries.firstOrNull { it.name == n } }?.toSet()
        val mosque = sp.getString("prayer_mosque", null)?.let { raw ->
            try {
                val o = JSONObject(raw)
                Mosque(
                    o.getString("name"), o.optString("ar"), o.getDouble("lat"), o.getDouble("lon"), o.optString("country"),
                    o.optString("place"), o.getString("tz"), if (o.has("cap")) o.getInt("cap") else null,
                )
            } catch (e: Exception) {
                null
            }
        }
        return PrayerSettings(
            method = sp.getString("prayer_method", null)?.let { n -> PrayerMethod.entries.firstOrNull { it.name == n } },
            // A rule picked before the relative estimation existed (version 1) gives way to it once.
            rule = if (sp.getInt("prayer_rule_version", 1) < 2) null else sp.getString("prayer_rule", null)?.let { n -> NightRule.entries.firstOrNull { it.name == n } },
            alertsOn = sp.getBoolean("prayer_alerts", false),
            events = events ?: PrayerEvent.entries.toSet(),
            sound = sp.getString("prayer_sound", null)?.let { n -> AlertSound.entries.firstOrNull { it.name == n } } ?: AlertSound.DEFAULT,
            customSound = sp.getString("prayer_sound_uri", null),
            customSoundName = sp.getString("prayer_sound_name", null),
            channelVersion = sp.getInt("prayer_channel", 1),
            mosque = mosque,
            asrAlertHanafi = sp.getBoolean("prayer_asr_hanafi", true),
            widgetAsrHanafi = sp.getBoolean("prayer_widget_asr_hanafi", sp.getBoolean("prayer_asr_hanafi", true)),
            seconds = sp.getBoolean("prayer_seconds", false),
        )
    }

    fun savePrayer(p: PrayerSettings) {
        sp.edit()
            .putString("prayer_method", p.method?.name)
            .putString("prayer_rule", p.rule?.name)
            .putInt("prayer_rule_version", 2)
            .putBoolean("prayer_alerts", p.alertsOn)
            .putStringSet("prayer_events", p.events.map { it.name }.toSet())
            .putString("prayer_sound", p.sound.name)
            .putString("prayer_sound_uri", p.customSound)
            .putString("prayer_sound_name", p.customSoundName)
            .putInt("prayer_channel", p.channelVersion)
            .putBoolean("prayer_asr_hanafi", p.asrAlertHanafi)
            .putBoolean("prayer_widget_asr_hanafi", p.widgetAsrHanafi)
            .putBoolean("prayer_seconds", p.seconds)
            .putString(
                "prayer_mosque",
                p.mosque?.let { m ->
                    JSONObject().put("name", m.name).put("ar", m.nameAr).put("lat", m.lat).put("lon", m.lon)
                        .put("country", m.country).put("place", m.place).put("tz", m.tz)
                        .apply { if (m.capacity != null) put("cap", m.capacity) }.toString()
                },
            )
            .apply()
    }

    fun rooms(): List<Room> {
        val raw = sp.getString(ROOMS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Room(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    wallBearing = o.getDouble("wall"),
                    qiblaBearing = o.getDouble("qibla"),
                    method = o.optString("method", "compass"),
                    timeMs = o.optLong("time", 0L),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveRooms(rooms: List<Room>) {
        val arr = JSONArray()
        rooms.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("name", r.name)
                    .put("wall", r.wallBearing)
                    .put("qibla", r.qiblaBearing)
                    .put("method", r.method)
                    .put("time", r.timeMs),
            )
        }
        sp.edit().putString(ROOMS, arr.toString()).apply()
    }

    private companion object {
        // Rooms saved by early test builds measured along the wall, so they are not read back.
        const val ROOMS = "rooms_facing"
    }

    var hapticsOn: Boolean
        get() = sp.getBoolean("haptics", true)
        set(v) { sp.edit().putBoolean("haptics", v).apply() }
}
