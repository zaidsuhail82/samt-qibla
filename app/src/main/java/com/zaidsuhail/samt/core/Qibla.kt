package com.zaidsuhail.samt.core

import net.sf.geographiclib.Geodesic
import net.sf.geographiclib.GeodesicMask

/**
 * Qibla on the real shape of the Earth (WGS-84 ellipsoid), using Charles Karney's geodesic algorithms
 * (GeographicLib). The shortest path over the Earth, not a straight line on a flat map.
 */
data class QiblaResult(
    /** Bearing from true north at your position, degrees. */
    val bearing: Double,
    /** Direction you would be travelling when arriving at the Kaaba, degrees. */
    val arrivalBearing: Double,
    /** Bearing from the Kaaba back to you, degrees. */
    val bearingFromKaaba: Double,
    /** Distance along the Earth's surface, metres. */
    val distanceM: Double,
)

object Qibla {
    private val wgs84: Geodesic = Geodesic.WGS84

    fun compute(lat: Double, lon: Double): QiblaResult {
        val g = wgs84.Inverse(lat, lon, Kaaba.LAT, Kaaba.LON)
        return QiblaResult(
            bearing = Angles.norm360(g.azi1),
            arrivalBearing = Angles.norm360(g.azi2),
            bearingFromKaaba = Angles.norm360(g.azi2 + 180.0),
            distanceM = g.s12,
        )
    }

    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        wgs84.Inverse(lat1, lon1, lat2, lon2, GeodesicMask.DISTANCE).s12

    /** Bearing and distance from point 1 to point 2. */
    fun inverse(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Pair<Double, Double> {
        val g = wgs84.Inverse(lat1, lon1, lat2, lon2)
        return Angles.norm360(g.azi1) to g.s12
    }

    /** Point reached by going [distanceM] along a geodesic that starts at [bearing]. */
    fun destination(lat: Double, lon: Double, bearing: Double, distanceM: Double): Pair<Double, Double> {
        val g = wgs84.Direct(lat, lon, bearing, distanceM)
        return g.lat2 to g.lon2
    }
}
