package com.zaidsuhail.samt.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

class RelativeTest {
    private val london = ZoneId.of("Europe/London")
    private val lat = 51.5105
    private val lon = -0.595
    private val day = 86_400_000L
    private fun hm(t: Long?, z: ZoneId = london) = t?.let { Instant.ofEpochMilli(it).atZone(z).toLocalTime().toString().take(8) } ?: "none"

    @Test
    fun shafaqMatchesAdhan() {
        for (v in ShafaqVectors.all) {
            val d = PrayerTimes.day(v.lat, v.lon, LocalDate.of(v.y, v.m, v.d), ZoneId.of(v.zone), v.method, NightRule.SEVENTH)
            val tag = "${v.name} ${v.y}-${v.m}-${v.d} ${v.method}"
            for ((what, e, a) in listOf(Triple("maghrib", v.maghrib, d.maghrib), Triple("isha", v.isha, d.isha), Triple("fajr", v.fajr, d.fajr))) {
                if (e == null) continue
                assertNotNull("$tag $what missing", a)
                val diff = abs(a!! - e) / 1000
                // Fajr by a share of the night uses the night before it here, the night after it in adhan.
                val tol = if (what == "fajr" && d.fajrSource == TimeSource.SHARE) 240 else 60
                assertTrue("$tag $what off by $diff s", diff <= tol)
            }
        }
    }

    @Test
    fun realTimeWheneverTheSignIsThere() {
        val date = LocalDate.of(2027, 4, 15)
        val rel = PrayerTimes.day(lat, lon, date, london, PrayerMethod.MWL, NightRule.RELATIVE)
        val sev = PrayerTimes.day(lat, lon, date, london, PrayerMethod.MWL, NightRule.SEVENTH)
        println("15 April 2027 Slough MWL: Isha real ${hm(rel.isha)}, a seventh of the night would give ${hm(sev.isha)}; Fajr real ${hm(rel.fajr)}, seventh ${hm(sev.fajr)}")
        assertEquals(TimeSource.SIGN, rel.ishaSource)
        assertEquals(TimeSource.SIGN, rel.fajrSource)
        assertTrue("the seventh brings Isha forward in April", rel.isha!! > sev.isha!!)
    }

    @Test
    fun sloughSummerGap() {
        val year = TwilightYear.of(lat, lon, london, LocalDate.of(2027, 6, 1))
        for (a in listOf(15.0, 17.0, 18.0)) {
            val i = year.summary(a, evening = true)
            val f = year.summary(a, evening = false)
            println("Slough $a°: Isha share ${"%.4f".format(i.share)} over ${i.daysCounted} days, missing ${i.missing}, replaced ${i.replaced}")
            println("Slough $a°: Fajr share ${"%.4f".format(f.share)} over ${f.daysCounted} days, missing ${f.missing}, replaced ${f.replaced}")
            // ICOP: at the same angle the average shares of Isha and Fajr are the same.
            assertTrue("shares differ at $a°", abs(i.share!! - f.share!!) < 0.002)
        }
        val i17 = year.summary(17.0, evening = true)
        assertEquals(1, i17.missing.size)
        // The sun stays above 17° below while its declination is over 90 − 51.51 − 17 = 21.49°: late May to mid July.
        assertTrue(i17.missing[0].start in LocalDate.of(2027, 5, 24)..LocalDate.of(2027, 5, 30))
        assertTrue(i17.missing[0].endInclusive in LocalDate.of(2027, 7, 14)..LocalDate.of(2027, 7, 20))
        assertTrue(year.summary(15.0, evening = true).missing.isEmpty())
    }

    @Test
    fun noJumpsThroughTheYear() {
        for (m in listOf(PrayerMethod.MWL, PrayerMethod.KARACHI, PrayerMethod.SINGAPORE)) {
            var prevI: Long? = null
            var prevF: Long? = null
            var worstI = 0L
            var worstF = 0L
            val sources = HashMap<TimeSource, Int>()
            for (k in 0 until 365) {
                val date = LocalDate.of(2027, 1, 1).plusDays(k.toLong())
                val d = PrayerTimes.day(lat, lon, date, london, m, NightRule.RELATIVE)
                sources.merge(d.ishaSource, 1, Int::plus)
                if (prevI != null) worstI = maxOf(worstI, abs(d.isha!! - prevI - day))
                if (prevF != null) worstF = maxOf(worstF, abs(d.fajr!! - prevF - day))
                prevI = d.isha
                prevF = d.fajr
                if (date.dayOfMonth == 21 && date.monthValue in 5..8 && m == PrayerMethod.MWL) {
                    println("$date MWL: Fajr ${hm(d.fajr)} (${d.fajrSource}), Isha ${hm(d.isha)} (${d.ishaSource}), sunset ${hm(d.sunset)}")
                }
            }
            println("$m: biggest day-to-day move Isha ${worstI / 1000} s, Fajr ${worstF / 1000} s; Isha sources $sources")
            assertTrue("$m Isha jumps ${worstI / 1000} s", worstI <= 600_000)
            assertTrue("$m Fajr jumps ${worstF / 1000} s", worstF <= 600_000)
        }
    }

    @Test
    fun belowFortyTheRuleChangesNothing() {
        val z = ZoneId.of("Asia/Riyadh")
        for (k in 0 until 365 step 7) {
            val date = LocalDate.of(2027, 1, 1).plusDays(k.toLong())
            val a = PrayerTimes.day(21.4225, 39.8262, date, z, PrayerMethod.MWL, NightRule.RELATIVE)
            val b = PrayerTimes.day(21.4225, 39.8262, date, z, PrayerMethod.MWL, NightRule.MIDDLE)
            assertEquals(b.fajr, a.fajr)
            assertEquals(b.isha, a.isha)
            assertEquals(TimeSource.SIGN, a.ishaSource)
        }
    }

    @Test
    fun southernSummer() {
        val z = ZoneId.of("America/Argentina/Ushuaia")
        val la = -54.8019
        val lo = -68.303
        var prev: Long? = null
        var worst = 0L
        val sources = HashMap<TimeSource, Int>()
        for (k in 0 until 365) {
            val date = LocalDate.of(2026, 7, 1).plusDays(k.toLong())
            val d = PrayerTimes.day(la, lo, date, z, PrayerMethod.MWL, NightRule.RELATIVE)
            sources.merge(d.ishaSource, 1, Int::plus)
            if (prev != null) worst = maxOf(worst, abs(d.isha!! - prev - day))
            prev = d.isha
        }
        println("Ushuaia MWL: biggest day-to-day move of Isha ${worst / 1000} s; sources $sources")
        val dec = PrayerTimes.day(la, lo, LocalDate.of(2026, 12, 21), z, PrayerMethod.MWL, NightRule.RELATIVE)
        assertTrue(dec.ishaSource == TimeSource.ESTIMATE || dec.ishaSource == TimeSource.EASING)
        assertTrue(worst <= 600_000)
    }

    @Test
    fun theNight() {
        val d = PrayerTimes.day(lat, lon, LocalDate.of(2026, 12, 20), london, PrayerMethod.MOONSIGHTING)
        println("Slough 20 Dec 2026 MCW: sunset ${hm(d.sunset)}, Isha ${hm(d.isha)}, middle (to Fajr) ${hm(d.midnight)}, middle (to sunrise) ${hm(d.midnightToSunrise)}, last third ${hm(d.lastThird)}, Dawud until ${hm(d.dawudEnd)}, next Fajr ${hm(d.nextFajr)}")
        assertTrue(d.isha!! < d.midnight!! && d.midnight!! < d.midnightToSunrise!!)
        assertTrue(d.midnight!! < d.lastThird!! && d.lastThird!! < d.dawudEnd!! && d.dawudEnd!! < d.nextFajr!!)
        // The night from sunset to Fajr, split exactly.
        val night = d.nextFajr!! - d.sunset!!
        assertTrue(abs((d.lastThird!! - d.sunset!!) * 3 - night * 2) < 10)
    }

    @Test
    fun asrFromTheSeenSun() {
        // The shadow comes from the sun as seen. At Asr the sun must stand where the seen shadow is
        // factor + the seen noon shadow: check it directly from the sun's true altitude plus the bending.
        val date = LocalDate.of(2026, 12, 20)
        for (hanafi in listOf(false, true)) {
            val d = PrayerTimes.day(lat, lon, date, london, PrayerMethod.MWL)
            val t = if (hanafi) d.asrHanafi!! else d.asrStandard!!
            val noon = SunCalc.position(d.transit, lat, lon).altitude
            val noonShadow = 1 / kotlin.math.tan(Math.toRadians(noon + SunCalc.refraction(noon)))
            val h = SunCalc.position(t, lat, lon).altitude
            val shadow = 1 / kotlin.math.tan(Math.toRadians(h + SunCalc.refraction(h)))
            val k = if (hanafi) 2.0 else 1.0
            println("Asr ${if (hanafi) "Hanafi" else "standard"} ${hm(t)}: shadow ${"%.5f".format(shadow)} = $k + noon ${"%.5f".format(noonShadow)}")
            assertTrue(abs(shadow - (k + noonShadow)) < 2e-3)
        }
    }

    @Test
    fun crossingIsExact() {
        // The quick hour-angle rounds land on the altitude asked for, to a ten-thousandth of a degree.
        val places = listOf(51.5105 to -0.595, 21.4225 to 39.8262, -33.92 to 18.42, 59.91 to 10.75, 64.14 to -21.94, 0.0 to 0.0)
        var checked = 0
        for ((la, lo) in places) for (k in 0 until 365 step 5) {
            val date = LocalDate.of(2027, 1, 1).plusDays(k.toLong())
            val noon = date.atTime(12, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli() - (lo / 15 * 3_600_000).toLong()
            val transit = PrayerTimes.transitNear(noon, la, lo)
            for (target in listOf(-0.833, -6.0, -12.0, -15.0, -17.0, -18.0, -19.5, 20.0)) for (ev in listOf(true, false)) {
                val t = PrayerTimes.crossing(transit, la, lo, target, ev) ?: continue
                val alt = SunCalc.position(t, la, lo).altitude
                assertTrue("$la $date $target $ev: altitude $alt", abs(alt - target) < 1e-4)
                checked++
            }
        }
        println("crossings checked: $checked")
    }
}
