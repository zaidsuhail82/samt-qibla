package com.zaidsuhail.samt.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/**
 * How a method turns twilight into Fajr and Isha. Sunrise, sunset, zawal, Dhuhr and Asr don't depend on it.
 * Angles are how far the sun is below the horizon. The regions are those usually given for each method.
 */
enum class PrayerMethod(
    val title: String,
    val region: String,
    val fajrAngle: Double,
    val ishaAngle: Double,
    val ishaMinutes: Int = 0,
    val maghribAngle: Double = 0.0,
    val seasonal: Boolean = false,
) {
    MWL("Muslim World League", "Europe, Far East, parts of America", 18.0, 17.0),
    MOONSIGHTING("Moonsighting Committee", "Many UK and North American mosques", 18.0, 18.0, seasonal = true),
    ISNA("Islamic Society of North America", "North America", 15.0, 15.0),
    KARACHI("University of Islamic Sciences, Karachi", "Pakistan, India, Bangladesh, Afghanistan", 18.0, 18.0),
    EGYPT("Egyptian General Authority of Survey", "Africa, Syria, Lebanon, Malaysia", 19.5, 17.5),
    UMM_AL_QURA("Umm al-Qura University, Makkah", "Saudi Arabia", 18.5, 0.0, ishaMinutes = 90),
    KUWAIT("Kuwait", "Kuwait", 18.0, 17.5),
    QATAR("Qatar", "Qatar", 18.0, 0.0, ishaMinutes = 90),
    SINGAPORE("Majlis Ugama Islam Singapura", "Singapore, Malaysia, Indonesia", 20.0, 18.0),
    TEHRAN("Institute of Geophysics, Tehran", "Iran", 17.7, 14.0, maghribAngle = 4.5);

    val summary: String
        get() = when {
            seasonal -> "Fajr and Isha follow the seasons"
            ishaMinutes > 0 -> "Fajr ${Angles.fmt(fajrAngle, 1)}°, Isha $ishaMinutes min after Maghrib"
            else -> "Fajr ${Angles.fmt(fajrAngle, 1)}°, Isha ${Angles.fmt(ishaAngle, 1)}°"
        }
}

/** What to do when the sky never gets dark enough for Fajr or Isha (UK summers, for example). */
enum class NightRule(val title: String) {
    SEVENTH("A seventh of the night"),
    MIDDLE("Middle of the night"),
    ANGLE("Share of the night by angle");

    companion object {
        fun recommended(lat: Double) = if (abs(lat) > 48.0) SEVENTH else MIDDLE
    }
}

/** Times that can raise an alert. */
enum class PrayerEvent(val title: String) {
    FAJR("Fajr"), SUNRISE("Sunrise"), ZAWAL("Zawal"), DHUHR("Dhuhr"), ASR("Asr"), MAGHRIB("Maghrib"), ISHA("Isha"),
}

/** The next alert: [at] is the exact moment, [day] the day it belongs to. */
data class Upcoming(val event: PrayerEvent, val at: Long, val day: PrayerDay)

/** One day's times as instants (ms since 1970, UTC). Null when the event does not happen that day. */
data class PrayerDay(
    val date: LocalDate,
    val sunrise: Long?,
    val zawalStart: Long,
    val transit: Long,
    val dhuhr: Long,
    val asrStandard: Long?,
    val asrHanafi: Long?,
    val sunset: Long?,
    val fajr: Long?,
    val maghrib: Long?,
    val isha: Long?,
    val midnight: Long?,
    val lastThird: Long?,
    val fajrByRule: Boolean,
    val ishaByRule: Boolean,
)

object PrayerTimes {
    private const val HOUR = 3_600_000L
    private const val SUN_EDGE = -0.833          // upper edge of the sun on the horizon, with refraction
    private const val SUN_RADIUS = 0.2666        // degrees

    /** Times for [date] at a place, with that place's clock in [zone]. [method] null: only the times every method shares. */
    fun day(lat: Double, lon: Double, date: LocalDate, zone: ZoneId, method: PrayerMethod?, rule: NightRule = NightRule.recommended(lat)): PrayerDay {
        val noon = date.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
        val transit = transitNear(noon, lat, lon)
        val dec = SunCalc.position(transit, lat, lon).declination
        // The sun's disc takes a minute or so to cross the meridian: zawal lasts from its leading edge to its trailing edge.
        val cross = (Angles.deg(asin(sin(Angles.rad(SUN_RADIUS)) / cos(Angles.rad(dec)))) / 15.0 * HOUR).roundToLong()
        val sunrise = morning(transit, lat, lon, SUN_EDGE)
        val sunset = evening(transit, lat, lon, SUN_EDGE)
        val asr1 = asr(transit, lat, lon, dec, 1.0)
        val asr2 = asr(transit, lat, lon, dec, 2.0)

        var fajr: Long? = null
        var isha: Long? = null
        var maghrib: Long? = sunset
        var fajrByRule = false
        var ishaByRule = false
        var midnight: Long? = null
        var lastThird: Long? = null
        if (method != null && sunrise != null && sunset != null) {
            val f = fajrFor(transit, sunrise, sunset, lat, lon, date, method, rule)
            fajr = f.first
            fajrByRule = f.second
            val i = ishaFor(transit, sunrise, sunset, lat, lon, date, method, rule)
            isha = i.first
            ishaByRule = i.second
            if (method.maghribAngle > 0) {
                val m = evening(transit, lat, lon, -method.maghribAngle)
                if (m != null && m > sunset && (isha == null || m < isha)) maghrib = m
            }
            // The night, for midnight and its last third, runs from sunset to the next Fajr.
            val next = day(lat, lon, date.plusDays(1), zone, method, rule, nightOnly = true)
            if (next != null) {
                midnight = sunset + (next - sunset) / 2
                lastThird = sunset + (next - sunset) * 2 / 3
            }
        }
        return PrayerDay(
            date, sunrise, transit - cross, transit, transit + cross, asr1, asr2, sunset,
            fajr, maghrib, isha, midnight, lastThird, fajrByRule, ishaByRule,
        )
    }

    /** Fajr of [date] only, used for the length of the night before it. */
    private fun day(lat: Double, lon: Double, date: LocalDate, zone: ZoneId, method: PrayerMethod, rule: NightRule, nightOnly: Boolean): Long? {
        val noon = date.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
        val transit = transitNear(noon, lat, lon)
        val sunrise = morning(transit, lat, lon, SUN_EDGE) ?: return null
        val sunset = evening(transit, lat, lon, SUN_EDGE) ?: return null
        return fajrFor(transit, sunrise, sunset, lat, lon, date, method, rule).first
    }

    /** The other ways of counting: every method's Fajr and Isha for one day, for comparing. */
    fun compare(lat: Double, lon: Double, date: LocalDate, zone: ZoneId, rule: NightRule = NightRule.recommended(lat)): List<Pair<PrayerMethod, PrayerDay>> =
        PrayerMethod.entries.map { it to day(lat, lon, date, zone, it, rule) }

    /** Islamic date by the Umm al-Qura calendar (local moon sighting can differ by a day). */
    fun hijri(date: LocalDate): Triple<Int, Int, Int>? = try {
        val h = HijrahDate.from(date)
        Triple(h.get(ChronoField.DAY_OF_MONTH), h.get(ChronoField.MONTH_OF_YEAR), h.get(ChronoField.YEAR))
    } catch (e: Exception) {
        null
    }

    val HIJRI_MONTHS = listOf(
        "Muharram", "Safar", "Rabi al-Awwal", "Rabi al-Thani", "Jumada al-Ula", "Jumada al-Akhirah",
        "Rajab", "Shaban", "Ramadan", "Shawwal", "Dhu al-Qadah", "Dhu al-Hijjah",
    )

    // --- the sun ---

    /** When the sun crosses the meridian nearest to [approx]: where its hour angle is zero. */
    fun transitNear(approx: Long, lat: Double, lon: Double): Long {
        var t = approx
        repeat(4) {
            val p = SunCalc.position(t, lat, lon)
            val minutes = Math.floorMod(t, 86_400_000L) / 60_000.0
            val ha = Angles.norm180((minutes + p.equationOfTime + 4 * lon) / 4.0 - 180.0)
            t -= (ha / 15.0 * HOUR).roundToLong()
        }
        return t
    }

    private fun alt(t: Long, lat: Double, lon: Double) = SunCalc.position(t, lat, lon).altitude

    /** Before the transit, when the sun climbs through [target] degrees. */
    private fun morning(transit: Long, lat: Double, lon: Double, target: Double): Long? {
        val a = transit - 12 * HOUR
        if (alt(a, lat, lon) >= target || alt(transit, lat, lon) < target) return null
        return bisect(a, transit) { alt(it, lat, lon) - target }
    }

    /** After the transit, when the sun sinks through [target] degrees. */
    private fun evening(transit: Long, lat: Double, lon: Double, target: Double): Long? {
        val b = transit + 12 * HOUR
        if (alt(transit, lat, lon) < target || alt(b, lat, lon) >= target) return null
        return bisect(transit, b) { alt(it, lat, lon) - target }
    }

    /** Asr: when an object's shadow is [factor] times its length plus its shadow at noon. */
    private fun asr(transit: Long, lat: Double, lon: Double, dec: Double, factor: Double): Long? {
        val target = Angles.deg(atan(1.0 / (factor + tan(Angles.rad(abs(lat - dec))))))
        return evening(transit, lat, lon, target)
    }

    private fun bisect(a0: Long, b0: Long, f: (Long) -> Double): Long {
        var a = a0
        var b = b0
        val aNeg = f(a) < 0
        while (b - a > 100) {
            val m = a + (b - a) / 2
            if ((f(m) < 0) == aNeg) a = m else b = m
        }
        return a + (b - a) / 2
    }

    // --- Fajr and Isha ---

    private fun nightLength(transit: Long, sunset: Long, lat: Double, lon: Double): Long? {
        val next = transitNear(transit + 24 * HOUR, lat, lon)
        val tomorrowSunrise = morning(next, lat, lon, SUN_EDGE) ?: return null
        return tomorrowSunrise - sunset
    }

    private fun portion(rule: NightRule, angle: Double) = when (rule) {
        NightRule.SEVENTH -> 1.0 / 7.0
        NightRule.MIDDLE -> 0.5
        NightRule.ANGLE -> angle / 60.0
    }

    private fun fajrFor(transit: Long, sunrise: Long, sunset: Long, lat: Double, lon: Double, date: LocalDate, m: PrayerMethod, rule: NightRule): Pair<Long?, Boolean> {
        // Fajr ends the night before it: from yesterday's sunset to this sunrise.
        val yesterdaySunset = evening(transitNear(transit - 24 * HOUR, lat, lon), lat, lon, SUN_EDGE)
        val night = yesterdaySunset?.let { sunrise - it } ?: nightLength(transit, sunset, lat, lon)
        var t = morning(transit, lat, lon, -m.fajrAngle)
        if (m.seasonal && lat >= 55.0 && night != null) t = sunrise - night / 7
        val safe: Long? = when {
            m.seasonal -> sunrise - (seasonalMorningMinutes(lat, date) * 60_000).roundToLong()
            night != null -> sunrise - (portion(rule, m.fajrAngle) * night).roundToLong()
            else -> null
        }
        return if (safe != null && (t == null || safe > t)) safe to true else t to false
    }

    private fun ishaFor(transit: Long, sunrise: Long, sunset: Long, lat: Double, lon: Double, date: LocalDate, m: PrayerMethod, rule: NightRule): Pair<Long?, Boolean> {
        if (m.ishaMinutes > 0) return sunset + m.ishaMinutes * 60_000L to false
        val night = nightLength(transit, sunset, lat, lon)
        var t = evening(transit, lat, lon, -m.ishaAngle)
        if (m.seasonal && lat >= 55.0 && night != null) t = sunset + night / 7
        val safe: Long? = when {
            m.seasonal -> sunset + (seasonalEveningMinutes(lat, date) * 60_000).roundToLong()
            night != null -> sunset + (portion(rule, m.ishaAngle) * night).roundToLong()
            else -> null
        }
        return if (safe != null && (t == null || safe < t)) safe to true else t to false
    }

    /** Moonsighting Committee: minutes before sunrise for Fajr, through the year (Khalid Shaukat's table). */
    fun seasonalMorningMinutes(lat: Double, date: LocalDate): Double {
        val l = abs(lat)
        return season(date, lat, 75 + 28.65 / 55.0 * l, 75 + 19.44 / 55.0 * l, 75 + 32.74 / 55.0 * l, 75 + 48.1 / 55.0 * l)
            .let { Math.round(it * 60.0) / 60.0 }
    }

    /** Moonsighting Committee: minutes after sunset for Isha (general twilight). */
    fun seasonalEveningMinutes(lat: Double, date: LocalDate): Double {
        val l = abs(lat)
        return season(date, lat, 75 + 25.6 / 55.0 * l, 75 + 2.05 / 55.0 * l, 75 - 9.21 / 55.0 * l, 75 + 6.14 / 55.0 * l)
            .let { Math.round(it * 60.0) / 60.0 }
    }

    private fun season(date: LocalDate, lat: Double, a: Double, b: Double, c: Double, d: Double): Double {
        val leap = date.isLeapYear
        val daysInYear = if (leap) 366 else 365
        val doy = date.dayOfYear
        var dyy = if (lat >= 0) doy + 10 else doy - (if (leap) 173 else 172)
        if (lat >= 0 && dyy >= daysInYear) dyy -= daysInYear
        if (lat < 0 && dyy < 0) dyy += daysInYear
        return when {
            dyy < 91 -> a + (b - a) / 91.0 * dyy
            dyy < 137 -> b + (c - b) / 46.0 * (dyy - 91)
            dyy < 183 -> c + (d - c) / 46.0 * (dyy - 137)
            dyy < 229 -> d + (c - d) / 46.0 * (dyy - 183)
            dyy < 275 -> c + (b - c) / 46.0 * (dyy - 229)
            else -> b + (a - b) / 91.0 * (dyy - 275)
        }
    }

    /** The exact moment of each event on [d]. Asr is the Hanafi time when [asrHanafi], else the earlier one. */
    fun events(d: PrayerDay, asrHanafi: Boolean): List<Pair<PrayerEvent, Long>> = listOfNotNull(
        d.fajr?.let { PrayerEvent.FAJR to it },
        d.sunrise?.let { PrayerEvent.SUNRISE to it },
        PrayerEvent.ZAWAL to d.zawalStart,
        PrayerEvent.DHUHR to d.dhuhr,
        (if (asrHanafi) d.asrHanafi else d.asrStandard)?.let { PrayerEvent.ASR to it },
        d.maghrib?.let { PrayerEvent.MAGHRIB to it },
        d.isha?.let { PrayerEvent.ISHA to it },
    )

    /** The first of the [enabled] events after [after], looking up to two days ahead. */
    fun next(
        lat: Double,
        lon: Double,
        zone: ZoneId,
        method: PrayerMethod?,
        rule: NightRule,
        enabled: Set<PrayerEvent>,
        asrHanafi: Boolean,
        after: Long,
    ): Upcoming? {
        if (enabled.isEmpty()) return null
        val today = java.time.Instant.ofEpochMilli(after).atZone(zone).toLocalDate()
        for (k in -1L..2L) {
            val d = day(lat, lon, today.plusDays(k), zone, method, rule)
            val hit = events(d, asrHanafi).filter { it.first in enabled && it.second > after }.minByOrNull { it.second }
            if (hit != null) return Upcoming(hit.first, hit.second, d)
        }
        return null
    }

    /** Start times shown to the minute are rounded up, so nobody starts early. */
    fun ceilMinute(t: Long): Long = ((t + 59_999) / 60_000) * 60_000

    /** End times are rounded down, so nobody thinks there is still time. */
    fun floorMinute(t: Long): Long = (t / 60_000) * 60_000
}
