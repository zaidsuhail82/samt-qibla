package com.zaidsuhail.samt.data

import android.content.Context
import com.zaidsuhail.samt.core.Angles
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

/** A place the user picked from the atlas, used instead of GPS. */
data class ChosenPlace(val name: String, val lat: Double, val lon: Double)

/** A room whose wall direction was measured, with the Qibla relative to that wall. */
data class Room(
    val id: Long,
    val name: String,
    val wallBearing: Double,
    val qiblaBearing: Double,
    val method: String,
    val timeMs: Long,
) {
    /** Positive: the Qibla is to the right of the wall line; negative: to the left. */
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

    fun saveChosen(p: ChosenPlace?) {
        val e = sp.edit()
        if (p == null) {
            e.remove("chosen_name").remove("chosen_lat").remove("chosen_lon")
        } else {
            e.putString("chosen_name", p.name).putString("chosen_lat", p.lat.toString()).putString("chosen_lon", p.lon.toString())
        }
        e.apply()
    }

    fun loadChosen(): ChosenPlace? {
        val n = sp.getString("chosen_name", null) ?: return null
        val lat = sp.getString("chosen_lat", null)?.toDoubleOrNull() ?: return null
        val lon = sp.getString("chosen_lon", null)?.toDoubleOrNull() ?: return null
        return ChosenPlace(n, lat, lon)
    }

    fun rooms(): List<Room> {
        val raw = sp.getString("rooms", null) ?: return emptyList()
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
        sp.edit().putString("rooms", arr.toString()).apply()
    }

    var hapticsOn: Boolean
        get() = sp.getBoolean("haptics", true)
        set(v) { sp.edit().putBoolean("haptics", v).apply() }
}
