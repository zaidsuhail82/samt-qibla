package com.zaidsuhail.samt.core

import kotlin.math.cos
import kotlin.math.sin

/** The Earth seen from far away above one place (orthographic projection), and where the sun is overhead. */
object Globe {
    /**
     * Centred on ([lat0], [lon0]). [project] gives x (east), y (north) and z (towards the viewer) on a unit sphere;
     * points with z > 0 are on the near side. Every straight line through the centre is a great circle, so the
     * shortest path from the centre to the Kaaba is a straight line at the Qibla bearing.
     */
    class Ortho(lat0: Double, lon0: Double) {
        private val sl0 = sin(Angles.rad(lat0))
        private val cl0 = cos(Angles.rad(lat0))
        private val lon0r = Angles.rad(lon0)

        fun project(lat: Double, lon: Double, out: DoubleArray) {
            val la = Angles.rad(lat)
            val dl = Angles.rad(lon) - lon0r
            val cla = cos(la)
            val sla = sin(la)
            val cdl = cos(dl)
            out[0] = cla * sin(dl)
            out[1] = cl0 * sla - sl0 * cla * cdl
            out[2] = sl0 * sla + cl0 * cla * cdl
        }
    }

    /** Latitude and longitude of the point where the sun is straight overhead at [utcMs]. */
    fun subsolar(utcMs: Long): Pair<Double, Double> {
        val p = SunCalc.position(utcMs, 0.0, 0.0)
        val minutes = Math.floorMod(utcMs, 86_400_000L) / 60_000.0
        return p.declination to Angles.norm180((720.0 - minutes - p.equationOfTime) / 4.0)
    }
}
