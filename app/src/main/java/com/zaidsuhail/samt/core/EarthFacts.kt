package com.zaidsuhail.samt.core

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Numbers for the curious. These use a round Earth of mean radius, which is plenty for fun facts. */
object EarthFacts {
    const val MEAN_RADIUS_M = 6_371_008.8
    private const val LIGHT_M_PER_S = 299_792_458.0
    private const val SOUND_M_PER_S = 343.0
    private const val EQUATOR_SPEED_M_PER_S = 465.10

    fun centralAngleDeg(distanceM: Double) = Angles.deg(distanceM / MEAN_RADIUS_M)

    /** A straight line to the Kaaba points this many degrees below your horizon. */
    fun belowHorizonDeg(distanceM: Double) = centralAngleDeg(distanceM) / 2.0

    /** Height of the Earth's bulge in the middle of the way, metres. */
    fun bulgeM(distanceM: Double): Double {
        val half = distanceM / MEAN_RADIUS_M / 2.0
        return MEAN_RADIUS_M * (1 - cos(half))
    }

    /** Length of a straight tunnel through the Earth to the Kaaba, metres. */
    fun tunnelM(distanceM: Double): Double = 2 * MEAN_RADIUS_M * sin(distanceM / MEAN_RADIUS_M / 2.0)

    fun lightTimeMs(distanceM: Double) = distanceM / LIGHT_M_PER_S * 1000.0
    fun soundTimeS(distanceM: Double) = distanceM / SOUND_M_PER_S

    /** How fast the Earth's spin carries you eastwards, km/h. */
    fun spinSpeedKmh(lat: Double) = EQUATOR_SPEED_M_PER_S * cos(Angles.rad(lat)) * 3.6

    /** How far to the side of the Kaaba you would point with an error of [errorDeg]. */
    fun sidewaysM(distanceM: Double, errorDeg: Double) = distanceM * tan(Angles.rad(errorDeg))
}
