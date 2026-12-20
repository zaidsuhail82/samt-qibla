package com.zaidsuhail.samt.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.zaidsuhail.samt.core.AtlasFile
import com.zaidsuhail.samt.data.Fix
import com.zaidsuhail.samt.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/** Satellites seen and used, per system (GPS, Galileo, ...). */
data class Satellites(val inView: Int, val used: Int, val bySystem: List<Triple<String, Int, Int>>)

data class LocState(
    val fix: Fix? = null,
    val live: Boolean = false,
    val satellites: Satellites? = null,
    val permission: Boolean = false,
    val gpsEnabled: Boolean = true,
)

/**
 * Location from the phone's GPS (works with no internet) and, when allowed, the network.
 * The last good fix is saved, so the Qibla is ready instantly indoors or underground.
 */
class LocationEngine(private val context: Context, private val prefs: Prefs) {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val main = Handler(Looper.getMainLooper())
    private val altitudeWorker = Executors.newSingleThreadExecutor()

    private val _state = MutableStateFlow(LocState(fix = prefs.loadFix()))
    val state: StateFlow<LocState> = _state.asStateFlow()

    private var running = false
    private var lastSavedMs = 0L

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun hasFine(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = accept(location, live = true)
        override fun onProviderEnabled(provider: String) = refreshEnabled()
        override fun onProviderDisabled(provider: String) = refreshEnabled()

        @Deprecated("Deprecated in Android")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private val gnss = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val inView = HashMap<String, Int>()
            val used = HashMap<String, Int>()
            for (i in 0 until status.satelliteCount) {
                val name = systemName(status.getConstellationType(i))
                inView[name] = (inView[name] ?: 0) + 1
                if (status.usedInFix(i)) used[name] = (used[name] ?: 0) + 1
            }
            val rows = inView.keys.sortedByDescending { inView[it] }.map { Triple(it, inView[it] ?: 0, used[it] ?: 0) }
            _state.value = _state.value.copy(satellites = Satellites(inView.values.sum(), used.values.sum(), rows))
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val ok = hasPermission()
        _state.value = _state.value.copy(permission = ok)
        if (!ok || running) return
        running = true
        refreshEnabled()
        try {
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
                if (lm.allProviders.contains(p)) lm.getLastKnownLocation(p)?.let { accept(it, live = false) }
            }
            if (hasFine() && lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 0f, listener, Looper.getMainLooper())
            }
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, listener, Looper.getMainLooper())
            }
            if (hasFine()) {
                @Suppress("DEPRECATION")
                lm.registerGnssStatusCallback(gnss, main)
            }
        } catch (e: SecurityException) {
            running = false
        } catch (e: IllegalArgumentException) {
            // provider missing on this device
        }
    }

    fun stop() {
        if (!running) return
        running = false
        try {
            lm.removeUpdates(listener)
            lm.unregisterGnssStatusCallback(gnss)
        } catch (e: Exception) {
            // nothing to undo
        }
        _state.value = _state.value.copy(live = false)
    }

    private fun refreshEnabled() {
        val gps = try { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) } catch (e: Exception) { false }
        _state.value = _state.value.copy(gpsEnabled = gps)
    }

    private fun accept(loc: Location, live: Boolean) {
        val cur = _state.value.fix
        val acc = if (loc.hasAccuracy()) loc.accuracy else null
        val better = when {
            cur == null -> true
            cur.provider == "saved" -> true
            loc.time - cur.timeMs > 120_000 -> true
            acc != null && (cur.accuracyM == null || acc <= cur.accuracyM * 1.5f) && loc.time >= cur.timeMs -> true
            loc.provider == LocationManager.GPS_PROVIDER && cur.provider != LocationManager.GPS_PROVIDER && loc.time >= cur.timeMs - 30_000 -> true
            else -> false
        }
        if (!better) return
        val fix = Fix(
            lat = loc.latitude,
            lon = loc.longitude,
            altitudeM = if (loc.hasAltitude()) loc.altitude else null,
            mslAltitudeM = null,
            accuracyM = acc,
            timeMs = loc.time,
            provider = loc.provider ?: "gps",
            speedMs = if (loc.hasSpeed()) loc.speed else null,
        )
        _state.value = _state.value.copy(fix = fix, live = live || _state.value.live)
        val moved = cur?.let { AtlasFile.haversineKm(it.lat, it.lon, fix.lat, fix.lon) * 1000 } ?: Double.MAX_VALUE
        if (System.currentTimeMillis() - lastSavedMs > 30_000 || moved > 50) {
            prefs.saveFix(fix)
            lastSavedMs = System.currentTimeMillis()
        }
        if (Build.VERSION.SDK_INT >= 34 && loc.hasAltitude()) addSeaLevel(loc, fix)
    }

    /** Height above sea level from the phone's built-in geoid model (Android 14 and newer, offline). */
    private fun addSeaLevel(loc: Location, fix: Fix) {
        if (Build.VERSION.SDK_INT < 34) return
        altitudeWorker.execute {
            try {
                val copy = Location(loc)
                android.location.altitude.AltitudeConverter().addMslAltitudeToLocation(context, copy)
                if (copy.hasMslAltitude()) {
                    val msl = copy.mslAltitudeMeters
                    main.post {
                        val now = _state.value.fix
                        if (now != null && now.timeMs == fix.timeMs) _state.value = _state.value.copy(fix = now.copy(mslAltitudeM = msl))
                    }
                }
            } catch (e: Exception) {
                // no geoid data on this phone
            }
        }
    }

    companion object {
        fun systemName(type: Int): String = when (type) {
            GnssStatus.CONSTELLATION_GPS -> "GPS (USA)"
            GnssStatus.CONSTELLATION_GALILEO -> "Galileo (EU)"
            GnssStatus.CONSTELLATION_GLONASS -> "GLONASS (Russia)"
            GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou (China)"
            GnssStatus.CONSTELLATION_QZSS -> "QZSS (Japan)"
            GnssStatus.CONSTELLATION_IRNSS -> "NavIC (India)"
            GnssStatus.CONSTELLATION_SBAS -> "SBAS"
            else -> "Other"
        }
    }
}
