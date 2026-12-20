package com.zaidsuhail.samt.core

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** Angle helpers. Bearings are degrees clockwise from true north. */
object Angles {
    fun norm360(d: Double): Double {
        var x = d % 360.0
        if (x < 0) x += 360.0
        return if (x >= 360.0) 0.0 else x
    }

    /** Wraps to (-180, 180]. */
    fun norm180(d: Double): Double {
        var x = norm360(d)
        if (x > 180.0) x -= 360.0
        return x
    }

    fun rad(d: Double) = d * PI / 180.0
    fun deg(r: Double) = r * 180.0 / PI

    private val POINTS16 = arrayOf(
        "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
        "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW",
    )

    fun compassPoint(bearing: Double): String = POINTS16[(floor((norm360(bearing) + 11.25) / 22.5).toInt()) % 16]

    private val NAMES16 = arrayOf(
        "north", "north-north-east", "north-east", "east-north-east", "east", "east-south-east", "south-east",
        "south-south-east", "south", "south-south-west", "south-west", "west-south-west", "west",
        "west-north-west", "north-west", "north-north-west",
    )

    fun compassName(bearing: Double): String = NAMES16[(floor((norm360(bearing) + 11.25) / 22.5).toInt()) % 16]

    /**
     * The bearing measured from the east or west line (the line parallel to the equator).
     * 118.36 gives 28.36 degrees "south of east"; 260.46 gives 9.54 degrees "south of west".
     */
    fun fromEastWest(bearing: Double): String {
        val b = norm360(bearing)
        return when {
            b == 0.0 -> "due north"
            b == 180.0 -> "due south"
            b < 180.0 -> {
                val a = b - 90.0
                if (abs(a) < 0.005) "due east" else "${fmt(abs(a), 2)}° ${if (a > 0) "south" else "north"} of east"
            }
            else -> {
                val a = 270.0 - b
                if (abs(a) < 0.005) "due west" else "${fmt(abs(a), 2)}° ${if (a > 0) "south" else "north"} of west"
            }
        }
    }

    fun mils(bearing: Double) = norm360(bearing) * 6400.0 / 360.0
    fun gradians(bearing: Double) = norm360(bearing) * 400.0 / 360.0

    /** Degrees, minutes and seconds, e.g. 118° 21′ 24.7″. */
    fun dms(value: Double, secondsDecimals: Int = 1): String {
        val v = abs(value)
        var d = floor(v).toLong()
        val mFull = (v - d) * 60.0
        var m = floor(mFull).toLong()
        val p = Math.pow(10.0, secondsDecimals.toDouble())
        var s = ((mFull - m) * 60.0 * p).roundToLong() / p
        if (s >= 60.0) { s -= 60.0; m += 1 }
        if (m >= 60) { m -= 60; d += 1 }
        return "$d° $m′ ${fmt(s, secondsDecimals)}″"
    }

    fun latDms(lat: Double) = "${dms(lat)} ${if (lat >= 0) "N" else "S"}"
    fun lonDms(lon: Double) = "${dms(lon)} ${if (lon >= 0) "E" else "W"}"
    fun latDec(lat: Double, dp: Int = 5) = "${fmt(abs(lat), dp)}° ${if (lat >= 0) "N" else "S"}"
    fun lonDec(lon: Double, dp: Int = 5) = "${fmt(abs(lon), dp)}° ${if (lon >= 0) "E" else "W"}"

    /** Fixed decimals with a dot, whatever the phone's language. */
    fun fmt(v: Double, decimals: Int): String = String.format(Locale.US, "%.${decimals}f", v)

    /** Thousands separators with a dot for decimals, e.g. 4,823.4 */
    fun group(v: Double, decimals: Int): String = String.format(Locale.US, "%,.${decimals}f", v)
}
