package com.zaidsuhail.samt.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** "Every method agrees": the times all twelve methods share, worked out from them each day. */
class AgreeTest {
    private val london = ZoneId.of("Europe/London")
    private val slough = 51.5105 to -0.5950
    private val hms = DateTimeFormatter.ofPattern("HH:mm:ss")

    private fun t(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(london).format(hms) } ?: "none"

    @Test
    fun agreedTimesAreTheLatestStartsAndEarliestEnds() {
        for (date in listOf(LocalDate.of(2026, 12, 21), LocalDate.of(2027, 3, 20), LocalDate.of(2027, 6, 21), LocalDate.of(2027, 9, 23))) {
            val all = PrayerTimes.compare(slough.first, slough.second, date, london)
            assertEquals(PrayerMethod.AGREED, all.first().first)
            val each = all.drop(1)
            assertEquals(12, each.size)
            val a = all.first().second
            assertEquals(each.maxOf { it.second.fajr!! }, a.fajr)
            assertEquals(each.maxOf { it.second.isha!! }, a.isha)
            assertEquals(each.minOf { it.second.fajr!! }, a.fastFrom)
            assertEquals(each.minOf { it.second.midnight!! }, a.midnight)
            assertEquals(each.maxOf { it.second.lastThird!! }, a.lastThird)
            assertEquals(each.minOf { it.second.nextFajr!! }, a.nextFajr)
            assertEquals(each.maxOf { it.second.midnight!! }, a.dawudStart)
            assertEquals(each.minOf { it.second.dawudEnd!! }, a.dawudEnd)
            assertEquals(a.sunset, a.maghrib)
            assertEquals(a.fajr, each.first { it.first == a.agreedFajr }.second.fajr)
            assertEquals(a.isha, each.first { it.first == a.agreedIsha }.second.isha)
            // The same day straight from day(), as the alerts and the widget get it.
            val direct = PrayerTimes.day(slough.first, slough.second, date, london, PrayerMethod.AGREED)
            assertEquals(a, direct)
            println("Slough $date agreed: Fajr ${t(a.fajr)} (${a.agreedFajr}), stop eating ${t(a.fastFrom)}, Isha ${t(a.isha)} (${a.agreedIsha}), middle ${t(a.midnight)}, last third ${t(a.lastThird)}, night ends ${t(a.nextFajr)}")
        }
    }

    @Test
    fun sloughTodayMatchesTheSafeWindow() {
        val a = PrayerTimes.day(slough.first, slough.second, LocalDate.of(2026, 12, 21), london, PrayerMethod.AGREED)
        // Worked out by hand from the twelve methods (see the safe-window answer): Fajr by the Moonsighting
        // Committee, Isha at 18°, eating stops at Singapore's 20°.
        assertEquals("06:23", t(a.fajr).take(5))
        assertEquals("17:59", t(a.isha).take(5))
        assertEquals("05:47", t(a.fastFrom).take(5))
        assertNotNull(a.midnight)
        assertTrue(a.isha!! < a.midnight!!)
    }

    @Test
    fun aSingleMethodHasNoAgreedFields() {
        val d = PrayerTimes.day(slough.first, slough.second, LocalDate.of(2026, 12, 21), london, PrayerMethod.MWL)
        assertNull(d.fastFrom)
        assertNull(d.agreedFajr)
        assertNull(PrayerTimes.relative(slough.first, slough.second, LocalDate.of(2026, 12, 21), london, PrayerMethod.AGREED))
    }
}
