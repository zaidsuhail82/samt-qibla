package com.zaidsuhail.samt.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

class PrayerTest {
    private fun near(what: String, expected: Long?, actual: Long?, tolS: Long) {
        if (expected == null) return
        assertNotNull("$what missing", actual)
        val diff = abs(actual!! - expected) / 1000
        assertTrue("$what off by $diff s", diff <= tolS)
    }

    @Test
    fun matchesAdhanReference() {
        var worst = 0L
        for (v in PrayerVectors.all) {
            // adhan's recommended rule: the middle of the night below 48°, a seventh of it above.
            val rule = if (abs(v.lat) >= 48.0) NightRule.SEVENTH else NightRule.MIDDLE
            val d = PrayerTimes.day(v.lat, v.lon, LocalDate.of(v.y, v.m, v.d), ZoneId.of(v.zone), v.method, rule)
            val tag = "${v.name} ${v.y}-${v.m}-${v.d} ${v.method}"
            near("$tag sunrise", v.sunrise, d.sunrise, 60)
            near("$tag transit", v.transit, d.transit, 30)
            // adhan takes the noon shadow from the sun's position at midnight UTC, this app from noon itself,
            // which moves Asr by up to a minute at high latitudes near the equinoxes. This app also casts shadows
            // from the sun as seen (bent by the air), which moves Asr 10 to 20 s later, more for a low winter sun.
            val asrTol = if (abs(v.lat) > 55) 150L else 90L
            near("$tag asr standard", v.asr1, d.asrStandard, asrTol)
            near("$tag asr hanafi", v.asr2, d.asrHanafi, asrTol)
            near("$tag maghrib", v.maghrib, d.maghrib, 60)
            // Fajr by a night rule uses the night before it here, the night after it in adhan: allow a little more.
            near("$tag fajr", v.fajr, d.fajr, if (d.fajrByRule) 240 else 60)
            near("$tag isha", v.isha, d.isha, 60)
            listOfNotNull(v.sunrise?.let { abs(d.sunrise!! - it) }, v.maghrib?.let { abs(d.maghrib!! - it) }).forEach { worst = maxOf(worst, it) }
        }
        println("worst sunrise/maghrib difference ${worst / 1000.0} s over ${PrayerVectors.all.size} cases")
    }

    @Test
    fun sloughToday() {
        val d = PrayerTimes.day(51.5105, -0.595, LocalDate.of(2026, 12, 20), ZoneId.of("Europe/London"), PrayerMethod.MWL)
        val z = ZoneId.of("Europe/London")
        fun hm(t: Long?) = java.time.Instant.ofEpochMilli(t!!).atZone(z).toLocalTime().toString().substring(0, 5)
        assertEquals("17:53", hm(PrayerTimes.ceilMinute(d.isha!!)))        // Islam 360 shows 5:53 pm
        assertEquals("15:55", hm(PrayerTimes.ceilMinute(d.maghrib!!)))
        assertEquals("08:05", hm(PrayerTimes.floorMinute(d.sunrise!!)))
        assertEquals("12:02", hm(PrayerTimes.ceilMinute(d.dhuhr)))          // the sun's disc has fully crossed at 12:01:07
        val mcw = PrayerTimes.day(51.5105, -0.595, LocalDate.of(2026, 12, 20), z, PrayerMethod.MOONSIGHTING)
        assertEquals("17:34", hm(PrayerTimes.ceilMinute(mcw.isha!!)))      // 17:33:17
        assertTrue(d.zawalStart < d.transit && d.transit < d.dhuhr)
        assertTrue((d.dhuhr - d.zawalStart) in 120_000L..150_000L)
        // Midnight and the last third come after Isha and before Fajr
        assertTrue(d.midnight!! > d.isha!! && d.lastThird!! > d.midnight!!)
    }

    @Test
    fun summerNightRuleInSlough() {
        val d = PrayerTimes.day(51.5105, -0.595, LocalDate.of(2027, 6, 21), ZoneId.of("Europe/London"), PrayerMethod.MWL)
        assertTrue("the sun never reaches 18° below in June", d.fajrByRule && d.ishaByRule)
        val isna = PrayerTimes.day(51.5105, -0.595, LocalDate.of(2027, 6, 21), ZoneId.of("Europe/London"), PrayerMethod.ISNA)
        assertNotNull(isna.isha)
    }

    @Test
    fun hijriDate() {
        // 1 Ramadan 1447 fell on 18 February 2026 in the Umm al-Qura calendar.
        assertEquals(Triple(1, 9, 1447), PrayerTimes.hijri(LocalDate.of(2026, 2, 18)))
    }

    @Test
    fun nextAlertInSlough() {
        val zone = java.time.ZoneId.of("Europe/London")
        val lat = 51.5105
        val lon = -0.5950
        val all = PrayerEvent.entries.toSet()
        val noon = java.time.ZonedDateTime.of(2026, 12, 20, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val a = PrayerTimes.next(lat, lon, zone, PrayerMethod.MOONSIGHTING, NightRule.SEVENTH, all, true, noon)!!
        assertEquals(PrayerEvent.DHUHR, a.event)
        val b = PrayerTimes.next(lat, lon, zone, PrayerMethod.MOONSIGHTING, NightRule.SEVENTH, all, true, a.at)!!
        assertEquals(PrayerEvent.ASR, b.event)
        // Hanafi Asr: 14:09:23 once the shadow comes from the sun as seen; the formula without the bending gives 14:08.
        assertEquals("14:09", java.time.Instant.ofEpochMilli(b.at).atZone(zone).toLocalTime().toString().take(5))
        // After Isha the next alert is tomorrow's Fajr.
        val night = java.time.ZonedDateTime.of(2026, 12, 20, 22, 0, 0, 0, zone).toInstant().toEpochMilli()
        val c = PrayerTimes.next(lat, lon, zone, PrayerMethod.MOONSIGHTING, NightRule.SEVENTH, all, true, night)!!
        assertEquals(PrayerEvent.FAJR, c.event)
        assertEquals(java.time.LocalDate.of(2026, 12, 21), c.day.date)
        // Without a method there is no Fajr or Isha, but the sun's times still come.
        val d = PrayerTimes.next(lat, lon, zone, null, NightRule.SEVENTH, all, true, night)!!
        assertEquals(PrayerEvent.SUNRISE, d.event)
        assertNull(PrayerTimes.next(lat, lon, zone, null, NightRule.SEVENTH, setOf(PrayerEvent.ISHA), true, night))
    }
}
