package com.zaidsuhail.samt.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.atanh
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The rhumb line (loxodrome) on the WGS-84 ellipsoid: the path that keeps one fixed compass bearing, a straight
 * line on a Mercator map. Shown only for comparison, to explain why the true Qibla is not the "flat map" direction.
 */
object Rhumb {
    private const val A = 6_378_137.0
    private const val F = 1 / 298.257223563
    private val E2 = F * (2 - F)
    private val E = sqrt(E2)
    private val N = F / (2 - F)

    /** Isometric latitude, radians. */
    private fun psi(latRad: Double): Double = atanh(sin(latRad)) - E * atanh(E * sin(latRad))

    /** Distance along the meridian from the equator, metres (Helmert's series, well under a millimetre). */
    fun meridianM(latRad: Double): Double {
        val n2 = N * N
        val n3 = n2 * N
        val n4 = n2 * n2
        return A / (1 + N) * (1 + n2 / 4 + n4 / 64) * (
            latRad -
                (1.5 * N - 9.0 / 16 * n3) * sin(2 * latRad) +
                (15.0 / 16 * n2 - 15.0 / 32 * n4) * sin(4 * latRad) -
                35.0 / 48 * n3 * sin(6 * latRad) +
                315.0 / 512 * n4 * sin(8 * latRad)
            )
    }

    /** Fixed bearing (degrees from true north) and length (metres) of the rhumb line from point 1 to point 2. */
    fun inverse(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Pair<Double, Double> {
        val p1 = Angles.rad(lat1)
        val p2 = Angles.rad(lat2)
        val dLon = Angles.rad(Angles.norm180(lon2 - lon1))
        val dPsi = psi(p2) - psi(p1)
        val bearing = Angles.norm360(Angles.deg(atan2(dLon, dPsi)))
        val q = if (abs(dPsi) > 1e-12) {
            (meridianM(p2) - meridianM(p1)) / dPsi
        } else {
            A * cos(p1) / sqrt(1 - E2 * sin(p1) * sin(p1))
        }
        return bearing to abs(q) * hypot(dLon, dPsi)
    }
}
