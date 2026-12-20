package com.zaidsuhail.samt.core

import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Moon as seen from a place: azimuth, altitude (no refraction), lit fraction 0..1, waxing or waning. */
data class MoonPosition(val azimuth: Double, val altitude: Double, val illumination: Double, val waxing: Boolean) {
    val phaseName: String
        get() = when {
            illumination < 0.03 -> "New moon"
            illumination > 0.97 -> "Full moon"
            illumination in 0.45..0.55 -> if (waxing) "First quarter" else "Last quarter"
            illumination < 0.5 -> if (waxing) "Waxing crescent" else "Waning crescent"
            else -> if (waxing) "Waxing gibbous" else "Waning gibbous"
        }
}

/**
 * Moon position after Paul Schlyter's method (orbital elements with the main perturbations), then corrected
 * for where you stand on the Earth. Unit tests check it against astropy: within about 0.2 degrees.
 */
object MoonCalc {
    private fun rev(x: Double): Double = ((x % 360.0) + 360.0) % 360.0
    private fun sd(x: Double) = sin(Angles.rad(x))
    private fun cd(x: Double) = cos(Angles.rad(x))

    private fun gmstDeg(jd: Double): Double {
        val t = (jd - 2451545.0) / 36525.0
        return rev(280.46061837 + 360.98564736629 * (jd - 2451545.0) + 0.000387933 * t * t - t * t * t / 38710000.0)
    }

    fun position(utcMs: Long, lat: Double, lon: Double): MoonPosition {
        val jd = SunCalc.julianDay(utcMs)
        val d = jd - 2451543.5

        // Sun
        val ws = 282.9404 + 4.70935e-5 * d
        val es = 0.016709 - 1.151e-9 * d
        val ms = rev(356.0470 + 0.9856002585 * d)
        val esA = ms + es * Angles.deg(1.0) * sd(ms) * (1 + es * cd(ms))
        val xs = cd(esA) - es
        val ys = sqrt(1 - es * es) * sd(esA)
        val sunLon = rev(Angles.deg(atan2(ys, xs)) + ws)

        // Moon
        val nn = rev(125.1228 - 0.0529538083 * d)
        val i = 5.1454
        val w = rev(318.0634 + 0.1643573223 * d)
        val a = 60.2666
        val e = 0.054900
        val m = rev(115.3654 + 13.0649929509 * d)
        var ea = m + e * Angles.deg(1.0) * sd(m) * (1 + e * cd(m))
        repeat(8) { ea -= (ea - e * Angles.deg(1.0) * sd(ea) - m) / (1 - e * cd(ea)) }
        val xv = a * (cd(ea) - e)
        val yv = a * sqrt(1 - e * e) * sd(ea)
        val v = Angles.deg(atan2(yv, xv))
        var r = hypot(xv, yv)
        val vw = v + w
        val xh = r * (cd(nn) * cd(vw) - sd(nn) * sd(vw) * cd(i))
        val yh = r * (sd(nn) * cd(vw) + cd(nn) * sd(vw) * cd(i))
        val zh = r * sd(vw) * sd(i)
        var lonEc = Angles.deg(atan2(yh, xh))
        var latEc = Angles.deg(atan2(zh, hypot(xh, yh)))

        val ls = rev(ms + ws)
        val lm = rev(m + w + nn)
        val dd = rev(lm - ls)
        val f = rev(lm - nn)
        lonEc += -1.274 * sd(m - 2 * dd) + 0.658 * sd(2 * dd) - 0.186 * sd(ms) - 0.059 * sd(2 * m - 2 * dd) -
            0.057 * sd(m - 2 * dd + ms) + 0.053 * sd(m + 2 * dd) + 0.046 * sd(2 * dd - ms) + 0.041 * sd(m - ms) -
            0.035 * sd(dd) - 0.031 * sd(m + ms) - 0.015 * sd(2 * f - 2 * dd) + 0.011 * sd(m - 4 * dd)
        latEc += -0.173 * sd(f - 2 * dd) - 0.055 * sd(m - f - 2 * dd) - 0.046 * sd(m + f - 2 * dd) +
            0.033 * sd(f + 2 * dd) + 0.017 * sd(2 * m + f)
        r += -0.58 * cd(m - 2 * dd) - 0.46 * cd(2 * dd)
        lonEc = rev(lonEc)

        // Ecliptic to equatorial
        val ecl = Angles.rad(23.4393 - 3.563e-7 * d)
        val xe = cd(lonEc) * cd(latEc)
        val ye = sd(lonEc) * cd(latEc) * cos(ecl) - sd(latEc) * sin(ecl)
        val ze = sd(lonEc) * cd(latEc) * sin(ecl) + sd(latEc) * cos(ecl)
        val ra = atan2(ye, xe)
        val dec = atan2(ze, hypot(xe, ye))

        // Shift from the Earth's centre to the observer (WGS-84), in Earth radii
        val lst = Angles.rad(gmstDeg(jd) + lon)
        val phi = Angles.rad(lat)
        val flat = 1 / 298.257223563
        val e2 = flat * (2 - flat)
        val nRad = 1 / sqrt(1 - e2 * sin(phi) * sin(phi))
        val rhoCos = nRad * cos(phi)
        val rhoSin = nRad * (1 - e2) * sin(phi)
        val x = r * cos(dec) * cos(ra) - rhoCos * cos(lst)
        val y = r * cos(dec) * sin(ra) - rhoCos * sin(lst)
        val z = r * sin(dec) - rhoSin
        val tra = atan2(y, x)
        val tdec = atan2(z, hypot(x, y))
        val ha = lst - tra
        val alt = asin((sin(phi) * sin(tdec) + cos(phi) * cos(tdec) * cos(ha)).coerceIn(-1.0, 1.0))
        val az = Angles.deg(atan2(sin(ha), cos(ha) * sin(phi) - tan(tdec) * cos(phi))) + 180

        val elong = acos((cd(latEc) * cd(lonEc - sunLon)).coerceIn(-1.0, 1.0))
        val illum = (1 - cos(elong)) / 2
        val waxing = rev(lonEc - sunLon) < 180
        return MoonPosition(rev(az), Angles.deg(alt), illum, waxing)
    }
}
