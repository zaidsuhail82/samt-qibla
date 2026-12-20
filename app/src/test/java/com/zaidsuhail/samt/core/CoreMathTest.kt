package com.zaidsuhail.samt.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class CoreMathTest {

    private fun angleDiff(a: Double, b: Double) = abs(Angles.norm180(a - b))

    @Test
    fun wmm2025MatchesAllNoaaTestValues() {
        for (v in TestVectors.wmmNoaa) {
            val m = Wmm.field(v.lat, v.lon, v.hKm, v.year)
            val where = "${v.year} ${v.hKm}km ${v.lat},${v.lon}"
            assertEquals("X $where", v.x, m.x, 0.15)
            assertEquals("Y $where", v.y, m.y, 0.15)
            assertEquals("Z $where", v.z, m.z, 0.15)
            assertEquals("F $where", v.f, m.f, 0.15)
            assertEquals("I $where", v.incl, m.inclination, 0.006)
            assertEquals("D $where", v.decl, m.declination, 0.006)
        }
    }

    @Test
    fun declinationInSloughIsSmallAndEast() {
        val year = Wmm.decimalYear(1797724800000L) // 20 Dec 2026
        val d = Wmm.field(51.5105, -0.5950, 0.0, year).declination
        assertTrue("declination $d", d > 0.8 && d < 1.4)
        assertTrue(Wmm.isValid(year))
    }

    @Test
    fun sunPositionMatchesAstropy() {
        for (v in TestVectors.sun) {
            val s = SunCalc.position(v.utcMs, v.lat, v.lon)
            assertTrue("sun az ${s.azimuth} vs ${v.az} at ${v.lat},${v.lon}", angleDiff(s.azimuth, v.az) < 0.03)
            assertEquals("sun alt at ${v.lat},${v.lon}", v.alt, s.altitude, 0.03)
        }
    }

    @Test
    fun moonPositionMatchesAstropy() {
        for (v in TestVectors.moon) {
            val m = MoonCalc.position(v.utcMs, v.lat, v.lon)
            assertTrue("moon az ${m.azimuth} vs ${v.az} at ${v.lat},${v.lon}", angleDiff(m.azimuth, v.az) < 0.25)
            assertEquals("moon alt", v.alt, m.altitude, 0.15)
            assertEquals("moon lit fraction", v.illum, m.illumination, 0.003)
        }
    }

    @Test
    fun sunriseAndSunsetMatchAstropy() {
        for (v in TestVectors.sunEvents) {
            val (rise, set) = SunCalc.riseSet(v.dayStartMs, v.lat, v.lon)
            assertNotNull(rise)
            assertNotNull(set)
            assertTrue("rise off by ${(rise!! - v.riseMs) / 1000}s", abs(rise - v.riseMs) < 60_000)
            assertTrue("set off by ${(set!! - v.setMs) / 1000}s", abs(set - v.setMs) < 60_000)
        }
    }

    @Test
    fun sunInQiblaMomentsMatchAstropy() {
        for (v in TestVectors.sunInQibla) {
            val q = TestVectors.geodesic.first { it.lat == v.lat && it.lon == v.lon }.azi1
            val hits = SunCalc.timesAtAzimuth(v.dayStartMs, v.lat, v.lon, q)
            assertTrue("no moment found for ${v.lat},${v.lon}", hits.isNotEmpty())
            val best = hits.minByOrNull { abs(it - v.faceMs) }!!
            assertTrue("sun-in-Qibla off by ${(best - v.faceMs) / 1000}s", abs(best - v.faceMs) < 30_000)
        }
    }

    @Test
    fun sunOverTheKaabaMatchesAstropy() {
        for (v in TestVectors.culminations) {
            val (t, alt) = SunCalc.culmination(v.year, v.month)
            assertTrue("culmination ${v.year}-${v.month} off by ${(t - v.utcMs) / 1000}s", abs(t - v.utcMs) < 30_000)
            assertEquals(v.altitude, alt, 0.02)
        }
    }

    @Test
    fun plusCodesMatchGoogle() {
        for (v in TestVectors.plusCodes) {
            assertEquals("10 digits ${v.lat},${v.lon}", v.code10, PlusCode.encode(v.lat, v.lon, 10))
            assertEquals("11 digits ${v.lat},${v.lon}", v.code11, PlusCode.encode(v.lat, v.lon, 11))
        }
        assertEquals(Kaaba.PLUS_CODE, PlusCode.encode(Kaaba.LAT, Kaaba.LON, 11))
    }

    @Test
    fun angleWordsAndFormats() {
        assertEquals("28.36° south of east", Angles.fromEastWest(118.36))
        assertEquals("9.54° south of west", Angles.fromEastWest(260.46))
        assertEquals("31.50° north of east", Angles.fromEastWest(58.5))
        assertEquals("ESE", Angles.compassPoint(118.36))
        assertEquals("N", Angles.compassPoint(359.0))
        assertEquals("118° 21′ 36.0″", Angles.dms(118.36))
        assertEquals(1.0, Angles.norm360(361.0), 1e-12)
        assertEquals(-1.0, Angles.norm180(359.0), 1e-12)
        assertEquals(180.0, Angles.norm180(-180.0), 1e-12)
        assertEquals("4,823.4", Angles.group(4823.4, 1))
    }

    @Test
    fun earthFactsAreSane() {
        val d = 4_823_000.0
        assertEquals(21.69, EarthFacts.belowHorizonDeg(d), 0.05)
        assertEquals(451e3, EarthFacts.bulgeM(d), 2e3)
        assertEquals(4709e3, EarthFacts.tunnelM(d), 3e3)
        assertEquals(84.2e3, EarthFacts.sidewaysM(d, 1.0), 0.5e3)
        assertEquals(16.09, EarthFacts.lightTimeMs(d), 0.01)
        assertTrue(EarthFacts.tunnelM(d) < d)
    }

    @Test
    fun oneEuroFollowsAcrossNorthWithoutJumping() {
        val f = AngleOneEuro()
        var t = 0L
        var out = 0.0
        for (i in 0 until 200) {
            val raw = Angles.norm360(355.0 + i * 0.1)
            out = f.filter(raw, t)
            t += 20_000_000L
        }
        assertTrue("filter output $out", angleDiff(out, Angles.norm360(355.0 + 19.9)) < 3.0)
        val g = AngleOneEuro()
        var last = Double.NaN
        t = 0L
        for (i in 0 until 500) {
            val noisy = 90.0 + (if (i % 2 == 0) 1.5 else -1.5)
            last = g.filter(noisy, t)
            t += 20_000_000L
        }
        assertTrue("still output should calm the shaking: $last", angleDiff(last, 90.0) < 0.6)
    }

    @Test
    fun needleSettlesOnTarget() {
        val s = NeedleSpring()
        s.snap(350.0)
        var a = 0.0
        repeat(240) { a = s.step(10.0, 1.0 / 60.0) }
        assertTrue("needle at $a", angleDiff(a, 10.0) < 0.2)
    }

    @Test
    fun sphereFitFindsHardIron() {
        val n = 400
        val xs = DoubleArray(n)
        val ys = DoubleArray(n)
        val zs = DoubleArray(n)
        for (i in 0 until n) {
            val th = i * 0.37
            val ph = i * 0.11
            xs[i] = 12.0 + 49.0 * cos(th) * cos(ph)
            ys[i] = -7.0 + 49.0 * sin(th) * cos(ph)
            zs[i] = 3.0 + 49.0 * sin(ph)
        }
        val r = SphereFit.fit(xs, ys, zs, n)!!
        assertEquals(12.0, r.cx, 0.01)
        assertEquals(-7.0, r.cy, 0.01)
        assertEquals(3.0, r.cz, 0.01)
        assertEquals(49.0, r.radius, 0.01)
    }

    @Test
    fun atlasFixtureFindsPlaces() {
        val bytes = javaClass.getResourceAsStream("/atlas_fixture.bin")!!.readBytes()
        val atlas = AtlasFile(ByteBuffer.wrap(bytes))
        assertEquals(17, atlas.count)
        assertEquals("Europe/London", atlas.search("slough").first().timeZone)
        assertEquals("Asia/Riyadh", atlas.search("mecca").first().timeZone)
        assertEquals("London", atlas.biggest(5_000_000).let { list -> list.first { it.countryCode == "GB" }.name })
        assertTrue(atlas.countryCentres().any { it.first == "Saudi Arabia" && it.second.first in 21.0..25.0 })
        val (near, km) = atlas.nearest(51.5105, -0.5950)!!
        assertEquals("Slough", near.name)
        assertEquals("Slough, England, United Kingdom", near.fullName)
        assertTrue(km < 1.0)
        assertEquals("Slough", atlas.search("slo").first().name)
        assertEquals("Sloane Square", atlas.search("sloa").first().name)
        assertEquals("São Paulo", atlas.search("sao p").first().name)
        assertEquals("Lahore", atlas.search("LAH").first().name)
        assertTrue(atlas.search("zzz").isEmpty())
        // Accents, special letters, apostrophes and well-known other names
        assertEquals("Zürich", atlas.search("zurich").first().name)
        assertEquals("Zürich", atlas.search("Zuerich").first().name)
        assertEquals("Zürich", atlas.search("ZÜRICH").first().name)
        assertEquals("Łódź", atlas.search("lodz").first().name)
        assertEquals("Łódź", atlas.search("Łódź").first().name)
        assertEquals("N'Djamena", atlas.search("ndjamena").first().name)
        assertEquals("N'Djamena", atlas.search("N’Djamena").first().name)
        assertEquals("Makkah", atlas.search("mecca").first().name)
        assertEquals("Makkah", atlas.search("Makkah").first().name)
        assertEquals("Medina", atlas.search("madinah").first().name)
        assertEquals("London", atlas.search("londres").first().name)
        // A place found by several of its names is listed once
        assertEquals(listOf("London"), atlas.search("lond").map { it.name })
        assertEquals(listOf("London", "Longyearbyen"), atlas.search("lon").map { it.name })
        assertEquals(1, atlas.search("zu").size)
        // A place's own name ranks above a bigger place's old name
        assertEquals(listOf("Islamabad", "Chattogram"), atlas.search("islamabad").map { it.name })
        assertEquals("Chattogram", atlas.search("chittagong").first().name)
        assertEquals("strasse", AtlasFile.normalize("Straße"))
        assertEquals("o hare", AtlasFile.normalize("O Hare"))
        assertEquals("ohare", AtlasFile.normalize("O’Hare"))
        // Across the date line: Apia is closer to a point just west of 180 than Suva is to it
        val (dateline, _) = atlas.nearest(-14.0, -171.0)!!
        assertEquals("Apia", dateline.name)
        val nearby = atlas.nearby(51.5, -0.6, 30.0, 10).map { it.first.name }
        assertTrue(nearby.containsAll(listOf("Slough", "Windsor", "Maidenhead")))
    }

    @Test
    fun rhumbLineMatchesNumericalMarch() {
        for (v in TestVectors.rhumb) {
            val (b, s) = Rhumb.inverse(v.lat, v.lon, Kaaba.LAT, Kaaba.LON)
            assertTrue("rhumb bearing ${v.name} $b vs ${v.bearing}", angleDiff(b, v.bearing) < 1e-4)
            assertEquals("rhumb length ${v.name}", v.distanceM, s, 1.0)
        }
        // Due east along a parallel, and due north along a meridian
        val (be, se) = Rhumb.inverse(30.0, 10.0, 30.0, 11.0)
        assertEquals(90.0, be, 1e-9)
        assertEquals(96_486.0, se, 1.0)
        val (bn, sn) = Rhumb.inverse(0.0, 0.0, 1.0, 0.0)
        assertEquals(0.0, bn, 1e-9)
        assertEquals(110_574.4, sn, 0.5)
    }

    @Test
    fun globeShowsTheKaabaAtTheQiblaBearing() {
        val o = Globe.Ortho(51.5105, -0.5950)
        val v = DoubleArray(3)
        o.project(Kaaba.LAT, Kaaba.LON, v)
        assertTrue(v[2] > 0)
        val bearing = Angles.norm360(Math.toDegrees(Math.atan2(v[0], v[1])))
        assertEquals(118.357, bearing, 0.3)
        // Distance from the centre on the picture is the sine of the angle along the Earth: 4,823 km is 43.4 degrees.
        val r = Math.hypot(v[0], v[1])
        assertEquals(Math.sin(4823.0 / 6371.0), r, 0.01)
        // The centre itself.
        o.project(51.5105, -0.5950, v)
        assertEquals(0.0, v[0], 1e-12)
        assertEquals(1.0, v[2], 1e-12)
    }

    @Test
    fun sunIsOverheadAtLocalNoon() {
        // Slough's sun crossed the meridian at 11:59:57 UTC on 20 December 2026.
        val t = java.time.ZonedDateTime.of(2026, 12, 20, 11, 59, 57, 0, java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        val (lat, lon) = Globe.subsolar(t)
        assertEquals(-0.595, lon, 0.05)
        assertEquals(-23.43, lat, 0.05)
    }
}
