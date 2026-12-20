package com.zaidsuhail.samt.core

import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Sun position: azimuth from true north, geometric altitude (no refraction), declination, equation of time (minutes). */
data class SunPosition(val azimuth: Double, val altitude: Double, val declination: Double, val equationOfTime: Double)

/**
 * NOAA solar position algorithm (from Meeus, Astronomical Algorithms).
 * Unit tests check it against astropy: azimuth within 0.02 degrees.
 */
object SunCalc {
    private const val DELTA_T_SECONDS = 69.0
    private const val DAY_MS = 86_400_000L

    fun julianDay(utcMs: Long) = utcMs / 86_400_000.0 + 2440587.5

    fun position(utcMs: Long, lat: Double, lon: Double): SunPosition {
        val jd = julianDay(utcMs)
        val t = (jd + DELTA_T_SECONDS / 86400.0 - 2451545.0) / 36525.0
        val l0 = Angles.norm360(280.46646 + t * (36000.76983 + 0.0003032 * t))
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val mr = Angles.rad(m)
        val c = sin(mr) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
            sin(2 * mr) * (0.019993 - 0.000101 * t) + sin(3 * mr) * 0.000289
        val trueLong = l0 + c
        val omega = Angles.rad(125.04 - 1934.136 * t)
        val lambda = Angles.rad(trueLong - 0.00569 - 0.00478 * sin(omega))
        val eps0 = 23 + (26 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60) / 60
        val eps = Angles.rad(eps0 + 0.00256 * cos(omega))
        val dec = asin(sin(eps) * sin(lambda))
        val y = tan(eps / 2) * tan(eps / 2)
        val l0r = Angles.rad(l0)
        val eot = 4 * Angles.deg(
            y * sin(2 * l0r) - 2 * e * sin(mr) + 4 * e * y * sin(mr) * cos(2 * l0r) -
                0.5 * y * y * sin(4 * l0r) - 1.25 * e * e * sin(2 * mr),
        )
        val minutes = Math.floorMod(utcMs, DAY_MS) / 60_000.0
        val tst = ((minutes + eot + 4 * lon) % 1440.0 + 1440.0) % 1440.0
        val ha = Angles.rad(tst / 4 - 180)
        val la = Angles.rad(lat)
        val cz = (sin(la) * sin(dec) + cos(la) * cos(dec) * cos(ha)).coerceIn(-1.0, 1.0)
        val alt = 90 - Angles.deg(acos(cz))
        val az = Angles.deg(atan2(sin(ha), cos(ha) * sin(la) - tan(dec) * cos(la))) + 180
        return SunPosition(Angles.norm360(az), alt, Angles.deg(dec), eot)
    }

    /** Atmospheric refraction in degrees (Sæmundsson, from the true altitude), to show the altitude as seen. Azimuth is unaffected. */
    fun refraction(altitude: Double): Double {
        if (altitude < -1.0) return 0.0
        return 1.02 / tan(Angles.rad(altitude + 10.3 / (altitude + 5.11))) / 60.0
    }

    /** Start of the local solar day (local mean midnight) in UTC, for a given calendar day. */
    fun localDayStart(year: Int, month: Int, day: Int, lon: Double): Long {
        val utcMidnight = ZonedDateTime.of(year, month, day, 0, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        return utcMidnight - (lon / 15.0 * 3_600_000).toLong()
    }

    fun localDayStartFor(utcMs: Long, lon: Double): Long {
        val local = Instant.ofEpochMilli(utcMs + (lon / 15.0 * 3_600_000).toLong()).atZone(ZoneOffset.UTC)
        return localDayStart(local.year, local.monthValue, local.dayOfMonth, lon)
    }

    /** Sunrise and sunset (sun centre at -0.833 degrees) within 24 hours from [dayStartMs]. Null if none. */
    fun riseSet(dayStartMs: Long, lat: Double, lon: Double): Pair<Long?, Long?> {
        val f = { t: Long -> position(t, lat, lon).altitude + 0.833 }
        var rise: Long? = null
        var set: Long? = null
        val step = 10 * 60_000L
        var t0 = dayStartMs
        var v0 = f(t0)
        while (t0 < dayStartMs + DAY_MS) {
            val t1 = t0 + step
            val v1 = f(t1)
            if (v0 < 0 && v1 >= 0 && rise == null) rise = bisect(t0, t1, f)
            if (v0 >= 0 && v1 < 0 && set == null) set = bisect(t0, t1, f)
            t0 = t1
            v0 = v1
        }
        return rise to set
    }

    /** Time of the sun's highest point (solar noon) within 24 hours from [dayStartMs]. */
    fun transit(dayStartMs: Long, lat: Double, lon: Double): Long {
        val noonGuess = dayStartMs + DAY_MS / 2
        return goldenMax(noonGuess - 2 * 3_600_000L, noonGuess + 2 * 3_600_000L) { position(it, lat, lon).altitude }
    }

    /**
     * Times within 24 hours from [dayStartMs] when the sun's azimuth equals [targetAz] while it is at least
     * [minAltitude] degrees up. Used for "sun in the Qibla" moments.
     */
    fun timesAtAzimuth(dayStartMs: Long, lat: Double, lon: Double, targetAz: Double, minAltitude: Double = 2.0): List<Long> {
        val out = ArrayList<Long>()
        val g = { t: Long -> Angles.norm180(position(t, lat, lon).azimuth - targetAz) }
        val step = 2 * 60_000L
        var t0 = dayStartMs
        var v0 = g(t0)
        while (t0 < dayStartMs + DAY_MS) {
            val t1 = t0 + step
            val v1 = g(t1)
            if ((v0 < 0) != (v1 < 0) && abs(v0 - v1) < 90) {
                val tc = bisect(t0, t1, g)
                if (position(tc, lat, lon).altitude >= minAltitude) out.add(tc)
            }
            t0 = t1
            v0 = v1
        }
        return out
    }

    /** Next moment (from [fromMs], up to [maxDays] ahead) when the sun stands at [targetAz] and is above [minAltitude]. */
    fun nextTimeAtAzimuth(fromMs: Long, lat: Double, lon: Double, targetAz: Double, minAltitude: Double = 2.0, maxDays: Int = 370): Long? {
        var day = localDayStartFor(fromMs, lon)
        repeat(maxDays) {
            val hit = timesAtAzimuth(day, lat, lon, targetAz, minAltitude).firstOrNull { it > fromMs }
            if (hit != null) return hit
            day += DAY_MS
        }
        return null
    }

    /**
     * The sun stands over the Kaaba twice a year (late May and mid July). Returns the moment of the highest sun
     * at the Kaaba on the best day of [month] (5 or 7) in [year], with its altitude.
     */
    fun culmination(year: Int, month: Int): Pair<Long, Double> {
        val days = if (month == 5) 24..31 else 11..19
        var best = 0L
        var bestAlt = -99.0
        for (d in days) {
            val start = ZonedDateTime.of(year, month, d, 8, 30, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
            val t = goldenMax(start, start + 2 * 3_600_000L) { position(it, Kaaba.LAT, Kaaba.LON).altitude }
            val alt = position(t, Kaaba.LAT, Kaaba.LON).altitude
            if (alt > bestAlt) {
                bestAlt = alt
                best = t
            }
        }
        return best to bestAlt
    }

    /** The next sun-over-the-Kaaba moment after [fromMs]. */
    fun nextCulmination(fromMs: Long): Long {
        val year = Instant.ofEpochMilli(fromMs).atZone(ZoneOffset.UTC).year
        for (y in year..year + 1) {
            for (m in intArrayOf(5, 7)) {
                val (t, _) = culmination(y, m)
                if (t > fromMs) return t
            }
        }
        return culmination(year + 2, 5).first
    }

    private fun bisect(a0: Long, b0: Long, f: (Long) -> Double): Long {
        var a = a0
        var b = b0
        val fa0 = f(a)
        var aNeg = fa0 < 0
        while (b - a > 200) {
            val mid = a + (b - a) / 2
            val fm = f(mid)
            if ((fm < 0) == aNeg) {
                a = mid
                aNeg = fm < 0
            } else {
                b = mid
            }
        }
        return a + (b - a) / 2
    }

    private fun goldenMax(a0: Long, b0: Long, f: (Long) -> Double): Long {
        var a = a0.toDouble()
        var b = b0.toDouble()
        val gr = (sqrt(5.0) - 1) / 2
        var c = b - gr * (b - a)
        var d = a + gr * (b - a)
        var fc = f(c.toLong())
        var fd = f(d.toLong())
        while (b - a > 200) {
            if (fc > fd) {
                b = d; d = c; fd = fc
                c = b - gr * (b - a); fc = f(c.toLong())
            } else {
                a = c; c = d; fc = fd
                d = a + gr * (b - a); fd = f(d.toLong())
            }
        }
        return ((a + b) / 2).toLong()
    }
}
