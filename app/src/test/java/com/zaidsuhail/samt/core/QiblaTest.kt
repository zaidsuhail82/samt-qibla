package com.zaidsuhail.samt.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class QiblaTest {

    @Test
    fun qiblaMatchesGeographicLibReference() {
        for (v in TestVectors.geodesic) {
            val q = Qibla.compute(v.lat, v.lon)
            assertTrue("${v.name} bearing ${q.bearing} vs ${v.azi1}", abs(Angles.norm180(q.bearing - v.azi1)) < 1e-6)
            assertTrue("${v.name} arrival ${q.arrivalBearing} vs ${v.azi2}", abs(Angles.norm180(q.arrivalBearing - v.azi2)) < 1e-6)
            assertEquals("${v.name} distance", v.s12, q.distanceM, 0.01)
        }
    }

    @Test
    fun sloughAndHydeParkAreUnderHalfADegreeApart() {
        val slough = Qibla.compute(51.5105, -0.5950)
        val hyde = Qibla.compute(51.5073, -0.1657)
        assertEquals(118.36, slough.bearing, 0.01)
        assertEquals(118.83, hyde.bearing, 0.01)
        assertTrue(hyde.bearing - slough.bearing < 0.5)
        assertEquals(4_823_000.0, slough.distanceM, 2_000.0)
    }

    @Test
    fun destinationRoundTrips() {
        val (lat, lon) = Qibla.destination(51.5105, -0.5950, 118.357, 1_000_000.0)
        val (back, dist) = Qibla.inverse(51.5105, -0.5950, lat, lon)
        assertEquals(118.357, back, 1e-6)
        assertEquals(1_000_000.0, dist, 1e-3)
    }
}
