package com.zaidsuhail.samt.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/**
 * Which glow in the west ends Maghrib (the shafaq, الشفق), for the Moonsighting Committee's seasonal times.
 * The hadith (Muslim 612) says Maghrib lasts until the shafaq has gone; the schools differ on which glow that is.
 */
enum class Shafaq(val title: String) {
    /** The committee's own mix: the white glow in winter, the red glow in summer at high latitudes. */
    GENERAL("General"),
    /** The red glow: the Shafi'i, Maliki and Hanbali schools, and Abu Yusuf and Muhammad among the Hanafis. */
    RED("Red"),
    /** The white glow that follows the red: the view of Abu Hanifa. */
    WHITE("White"),
}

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
    val shafaq: Shafaq = Shafaq.GENERAL,
    /** Not a method of its own: the times all the others agree on, worked out from them each day. */
    val combined: Boolean = false,
) {
    AGREED("Every method agrees", "Fajr and Isha once all twelve below have begun", 0.0, 0.0, combined = true),
    MOONSIGHTING("Moonsighting Committee", "Many UK and North American mosques", 18.0, 18.0, seasonal = true),
    MOONSIGHTING_RED("Moonsighting Committee, red glow", "The Shafi'i, Maliki and Hanbali view of Isha", 18.0, 18.0, seasonal = true, shafaq = Shafaq.RED),
    MOONSIGHTING_WHITE("Moonsighting Committee, white glow", "Abu Hanifa's view of Isha", 18.0, 18.0, seasonal = true, shafaq = Shafaq.WHITE),
    MWL("Muslim World League", "Europe, Far East, parts of America", 18.0, 17.0),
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
            combined -> "The latest Fajr and Isha of every method"
            seasonal && shafaq == Shafaq.RED -> "Seasonal, Isha after the red glow"
            seasonal && shafaq == Shafaq.WHITE -> "Seasonal, Isha after the white glow"
            seasonal -> "Fajr and Isha follow the seasons"
            ishaMinutes > 0 -> "Fajr ${Angles.fmt(fajrAngle, 1)}°, Isha $ishaMinutes min after Maghrib"
            else -> "Fajr ${Angles.fmt(fajrAngle, 1)}°, Isha ${Angles.fmt(ishaAngle, 1)}°"
        }
}

/** What to do when the sky never gets dark enough for Fajr or Isha (UK summers, for example). */
enum class NightRule(val title: String) {
    /**
     * The real time whenever the sign is there, however late. Only when it is missing (or jumps more than 10 minutes
     * a day) this place's own share of the night is used, averaged over the year, with 5-minute daily steps between.
     * Muslim World League Fiqh Council with ICOP, Makkah 2009.
     */
    RELATIVE("This place's own share of the night"),
    SEVENTH("A seventh of the night"),
    MIDDLE("Middle of the night"),
    ANGLE("Share of the night by angle");

    companion object {
        /** The relative estimation only ever steps in on nights without the sign, so it suits every latitude. */
        @Suppress("UNUSED_PARAMETER")
        fun recommended(lat: Double) = RELATIVE
    }
}

/** Where a Fajr or Isha time came from. */
enum class TimeSource {
    /** The sun really reaches the method's angle that night. */
    SIGN,
    /** The Moonsighting Committee's seasonal minutes. */
    SEASONAL,
    /** A fixed share of the night (seventh, middle, or by angle), because the real time would be later. */
    SHARE,
    /** This place's own share of the night: the sign is missing or unsteady. */
    ESTIMATE,
    /** Stepping 5 minutes a day between the last real time and the estimate. */
    EASING,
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
    /** Halfway from sunset to the next Fajr: the end of Isha's chosen time (Muslim 612). */
    val midnight: Long?,
    /** Two thirds of the way from sunset to the next Fajr: the last third, the best time for Tahajjud (Bukhari 1145). */
    val lastThird: Long?,
    val fajrSource: TimeSource = TimeSource.SIGN,
    val ishaSource: TimeSource = TimeSource.SIGN,
    /** Halfway from sunset to the next sunrise, the other way some count the night. */
    val midnightToSunrise: Long? = null,
    /** Five sixths of the night: the prayer of Dawud runs from the middle to here (Bukhari 1131, Muslim 1159). */
    val dawudEnd: Long? = null,
    /** The next morning's Fajr, where the night ends. */
    val nextFajr: Long? = null,
    /** Every method agreeing: the earliest Fajr, when eating must stop before a fast. Null for a single method. */
    val fastFrom: Long? = null,
    /** Every method agreeing: the method whose Fajr starts last, which sets the agreed Fajr. */
    val agreedFajr: PrayerMethod? = null,
    /** Every method agreeing: the method whose Isha starts last, which sets the agreed Isha. */
    val agreedIsha: PrayerMethod? = null,
    /** Where Dawud's prayer starts when it isn't the middle of the night: the latest middle of all methods. */
    val dawudStart: Long? = null,
) {
    val fajrByRule: Boolean get() = fajrSource != TimeSource.SIGN
    val ishaByRule: Boolean get() = ishaSource != TimeSource.SIGN
}

object PrayerTimes {
    private const val HOUR = 3_600_000L
    internal const val SUN_EDGE = -0.833         // upper edge of the sun on the horizon, with refraction
    private const val SUN_RADIUS = 0.2666        // degrees

    /** Below this latitude every method's sign is there every night of the year, steady, so no estimate is needed. */
    private const val RELATIVE_FROM = 40.0

    /** Times for [date] at a place, with that place's clock in [zone]. [method] null: only the times every method shares. */
    fun day(lat: Double, lon: Double, date: LocalDate, zone: ZoneId, method: PrayerMethod?, rule: NightRule = NightRule.recommended(lat)): PrayerDay {
        if (method != null && method.combined) return agree(each(lat, lon, date, zone, rule))
        val transit = transitNear(noonOf(date, zone), lat, lon)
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
        var fajrSource = TimeSource.SIGN
        var ishaSource = TimeSource.SIGN
        var midnight: Long? = null
        var lastThird: Long? = null
        var midnightToSunrise: Long? = null
        var dawudEnd: Long? = null
        var nextFajr: Long? = null
        if (method != null && sunrise != null && sunset != null) {
            val f = fajrFor(transit, sunrise, lat, lon, date, zone, method, rule)
            fajr = f.first
            fajrSource = f.second
            val i = ishaFor(transit, sunset, lat, lon, date, zone, method, rule)
            isha = i.first
            ishaSource = i.second
            if (method.maghribAngle > 0) {
                val m = evening(transit, lat, lon, -method.maghribAngle)
                if (m != null && m > sunset && (isha == null || m < isha)) maghrib = m
            }
            // The night of the shariah runs from sunset to the next Fajr: its middle ends Isha's chosen time,
            // and its last third is when Allah descends to the nearest heaven (Bukhari 1145, Muslim 758).
            nextFajr = fajrOf(lat, lon, date.plusDays(1), zone, method, rule)
            if (nextFajr != null) {
                val night = nextFajr - sunset
                midnight = sunset + night / 2
                lastThird = sunset + night * 2 / 3
                dawudEnd = sunset + night * 5 / 6
            }
            val nextSunrise = morning(transitNear(transit + 24 * HOUR, lat, lon), lat, lon, SUN_EDGE)
            if (nextSunrise != null) midnightToSunrise = sunset + (nextSunrise - sunset) / 2
        }
        return PrayerDay(
            date, sunrise, transit - cross, transit, transit + cross, asr1, asr2, sunset,
            fajr, maghrib, isha, midnight, lastThird, fajrSource, ishaSource, midnightToSunrise, dawudEnd, nextFajr,
        )
    }

    private fun noonOf(date: LocalDate, zone: ZoneId) = date.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()

    /** Fajr of [date] only, for where the night before it ends. */
    private fun fajrOf(lat: Double, lon: Double, date: LocalDate, zone: ZoneId, method: PrayerMethod, rule: NightRule): Long? {
        val transit = transitNear(noonOf(date, zone), lat, lon)
        val sunrise = morning(transit, lat, lon, SUN_EDGE) ?: return null
        return fajrFor(transit, sunrise, lat, lon, date, zone, method, rule).first
    }

    /** The other ways of counting: every method's Fajr and Isha for one day, for comparing, with what all agree on first. */
    fun compare(lat: Double, lon: Double, date: LocalDate, zone: ZoneId, rule: NightRule = NightRule.recommended(lat)): List<Pair<PrayerMethod, PrayerDay>> {
        val each = each(lat, lon, date, zone, rule)
        return listOf(PrayerMethod.AGREED to agree(each)) + each
    }

    /** Every method on its own for one day: the twelve the agreed times come from. */
    private fun each(lat: Double, lon: Double, date: LocalDate, zone: ZoneId, rule: NightRule) =
        PrayerMethod.entries.filter { !it.combined }.map { it to day(lat, lon, date, zone, it, rule) }

    /**
     * The times every method agrees on. Fajr and Isha are prayed once the last method has started them. Isha's
     * chosen time ends at the earliest middle of the night. The last third begins with the latest method's and the
     * night ends with the earliest Fajr, which is also when eating must stop before a fast. Dawud's prayer runs from
     * the latest middle to the earliest five sixths. Maghrib stays at sunset. Where any method has no time, nothing
     * is agreed, so that time is left out.
     */
    fun agree(all: List<Pair<PrayerMethod, PrayerDay>>): PrayerDay {
        val parts = all.filter { !it.first.combined }
        val base = (parts.firstOrNull { it.first.maghribAngle == 0.0 } ?: parts.first()).second
        fun latest(f: (PrayerDay) -> Long?): Pair<PrayerMethod, PrayerDay>? =
            if (parts.any { f(it.second) == null }) null else parts.maxBy { f(it.second)!! }
        fun latestTime(f: (PrayerDay) -> Long?): Long? = latest(f)?.let { f(it.second) }
        fun earliest(f: (PrayerDay) -> Long?): Long? =
            if (parts.any { f(it.second) == null }) null else parts.minOf { f(it.second)!! }
        val fajr = latest { it.fajr }
        val isha = latest { it.isha }
        return base.copy(
            fajr = fajr?.second?.fajr,
            isha = isha?.second?.isha,
            maghrib = base.sunset,
            midnight = earliest { it.midnight },
            lastThird = latestTime { it.lastThird },
            dawudEnd = earliest { it.dawudEnd },
            nextFajr = earliest { it.nextFajr },
            fajrSource = fajr?.second?.fajrSource ?: TimeSource.SIGN,
            ishaSource = isha?.second?.ishaSource ?: TimeSource.SIGN,
            fastFrom = earliest { it.fajr },
            agreedFajr = fajr?.first,
            agreedIsha = isha?.first,
            dawudStart = latestTime { it.midnight },
        )
    }

    /** This year's relative estimation for a method at a place: the shares, and when the signs go missing. */
    data class Relative(val fajr: TwilightYear.Summary?, val isha: TwilightYear.Summary?)

    fun relative(lat: Double, lon: Double, date: LocalDate, zone: ZoneId, method: PrayerMethod): Relative? {
        if (method.seasonal || method.combined || abs(lat) < RELATIVE_FROM) return null
        val year = TwilightYear.of(lat, lon, zone, date)
        return Relative(
            year.summary(method.fajrAngle, evening = false),
            if (method.ishaMinutes > 0) null else year.summary(method.ishaAngle, evening = true),
        )
    }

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

    /**
     * When the sun's centre passes [target] degrees: after the transit if [evening], before it if not.
     *
     * From sin h = sin φ sin δ + cos φ cos δ cos H, the hour angle at the crossing is
     * H₀ = arccos((sin h − sin φ sin δ) / (cos φ cos δ)). The sun's declination and the equation of time are taken
     * at the guess and the guess moved to H₀; three or four rounds settle it to well under a tenth of a second,
     * because the formula is the same one the sun's altitude is computed with. Near the edge, where the sun only
     * just reaches the angle, it falls back to halving the interval.
     */
    fun crossing(transit: Long, lat: Double, lon: Double, target: Double, evening: Boolean): Long? {
        val la = Angles.rad(lat)
        val sinT = sin(Angles.rad(target))
        var t = transit
        for (round in 0 until 8) {
            val p = SunCalc.position(t, lat, lon)
            val dec = Angles.rad(p.declination)
            val c = (sinT - sin(la) * sin(dec)) / (cos(la) * cos(dec))
            if (c <= -0.9999 || c >= 0.9999) break
            val h0 = Angles.deg(acos(c))
            val minutes = Math.floorMod(t, 86_400_000L) / 60_000.0
            val ha = Angles.norm180((minutes + p.equationOfTime + 4 * lon) / 4.0 - 180.0)
            val step = (Angles.norm180((if (evening) h0 else -h0) - ha) / 15.0 * HOUR).roundToLong()
            t += step
            if (abs(step) < 20) {
                val inside = if (evening) t > transit && t < transit + 12 * HOUR else t < transit && t > transit - 12 * HOUR
                return if (inside) t else null
            }
        }
        return if (evening) eveningByHalving(transit, lat, lon, target) else morningByHalving(transit, lat, lon, target)
    }

    /** Before the transit, when the sun climbs through [target] degrees. */
    private fun morning(transit: Long, lat: Double, lon: Double, target: Double): Long? = crossing(transit, lat, lon, target, evening = false)

    /** After the transit, when the sun sinks through [target] degrees. */
    private fun evening(transit: Long, lat: Double, lon: Double, target: Double): Long? = crossing(transit, lat, lon, target, evening = true)

    private fun morningByHalving(transit: Long, lat: Double, lon: Double, target: Double): Long? {
        val a = transit - 12 * HOUR
        if (alt(a, lat, lon) >= target || alt(transit, lat, lon) < target) return null
        return bisect(a, transit) { alt(it, lat, lon) - target }
    }

    private fun eveningByHalving(transit: Long, lat: Double, lon: Double, target: Double): Long? {
        val b = transit + 12 * HOUR
        if (alt(transit, lat, lon) < target || alt(b, lat, lon) >= target) return null
        return bisect(transit, b) { alt(it, lat, lon) - target }
    }

    /**
     * Asr: when an object's shadow is [factor] times its length plus its shadow at noon (1 for most schools, 2 for
     * the Hanafi). Shadows are cast by the sun as seen, which the air lifts by a few arcminutes: the noon shadow and
     * the Asr shadow are both taken from the seen sun, then turned back into the true altitude the sun must reach.
     * That moves Asr by 10 to 20 seconds against the usual formula, which leaves the bending out.
     */
    private fun asr(transit: Long, lat: Double, lon: Double, dec: Double, factor: Double): Long? {
        val noonTrue = 90.0 - abs(lat - dec)
        if (noonTrue <= 0) return null
        val noonSeen = noonTrue + SunCalc.refraction(noonTrue)
        val seen = Angles.deg(atan(1.0 / (factor + 1.0 / tan(Angles.rad(noonSeen)))))
        var target = seen
        repeat(4) { target = seen - SunCalc.refraction(target) }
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

    private fun sunsetBefore(transit: Long, lat: Double, lon: Double) = evening(transitNear(transit - 24 * HOUR, lat, lon), lat, lon, SUN_EDGE)
    private fun sunriseAfter(transit: Long, lat: Double, lon: Double) = morning(transitNear(transit + 24 * HOUR, lat, lon), lat, lon, SUN_EDGE)

    private fun portion(rule: NightRule, angle: Double) = when (rule) {
        NightRule.MIDDLE -> 0.5
        NightRule.ANGLE -> angle / 60.0
        else -> 1.0 / 7.0
    }

    /** The real Fajr by the method's angle on another day, for the 5-minute easing. */
    private fun realFajr(date: LocalDate, zone: ZoneId, lat: Double, lon: Double, angle: Double) =
        morning(transitNear(noonOf(date, zone), lat, lon), lat, lon, -angle)

    private fun realIsha(date: LocalDate, zone: ZoneId, lat: Double, lon: Double, angle: Double) =
        evening(transitNear(noonOf(date, zone), lat, lon), lat, lon, -angle)

    private fun fajrFor(transit: Long, sunrise: Long, lat: Double, lon: Double, date: LocalDate, zone: ZoneId, m: PrayerMethod, rule: NightRule): Pair<Long?, TimeSource> {
        val real = morning(transit, lat, lon, -m.fajrAngle)
        // Fajr ends the night before it: from yesterday's sunset to this sunrise.
        val night = sunsetBefore(transit, lat, lon)?.let { sunrise - it }
        if (m.seasonal) {
            var t = real
            var source = TimeSource.SIGN
            if (lat >= 55.0 && night != null) { t = sunrise - night / 7; source = TimeSource.SHARE }
            val safe = sunrise - (seasonalMorningMinutes(lat, date) * 60_000).roundToLong()
            return if (t == null || safe > t) safe to TimeSource.SEASONAL else t to source
        }
        if (rule == NightRule.RELATIVE && abs(lat) >= RELATIVE_FROM) {
            val year = TwilightYear.of(lat, lon, zone, date)
            val plan = year.plan(year.sign(m.fajrAngle, evening = false), date)
            if (plan.steady && (real != null || plan.tableTime != null)) return (real ?: plan.tableTime) to TimeSource.SIGN
            val share = plan.share
            if (share != null && night != null) {
                val estimate = sunrise - (share * night).roundToLong()
                val (t, eased) = TwilightYear.ease(
                    evening = false, estimate,
                    plan.daysSince, plan.lastReal?.let { realFajr(it, zone, lat, lon, m.fajrAngle) },
                    plan.daysUntil, plan.nextReal?.let { realFajr(it, zone, lat, lon, m.fajrAngle) },
                )
                return t to if (eased) TimeSource.EASING else TimeSource.ESTIMATE
            }
            if (real != null) return real to TimeSource.SIGN
        }
        if (rule == NightRule.RELATIVE && real != null) return real to TimeSource.SIGN
        val safe = night?.let { sunrise - (portion(rule, m.fajrAngle) * it).roundToLong() }
        return if (safe != null && (real == null || safe > real)) safe to TimeSource.SHARE else real to TimeSource.SIGN
    }

    private fun ishaFor(transit: Long, sunset: Long, lat: Double, lon: Double, date: LocalDate, zone: ZoneId, m: PrayerMethod, rule: NightRule): Pair<Long?, TimeSource> {
        if (m.ishaMinutes > 0) return sunset + m.ishaMinutes * 60_000L to TimeSource.SIGN
        val real = evening(transit, lat, lon, -m.ishaAngle)
        // Isha opens the night after it: from this sunset to tomorrow's sunrise.
        val night = sunriseAfter(transit, lat, lon)?.let { it - sunset }
        if (m.seasonal) {
            var t = real
            var source = TimeSource.SIGN
            if (lat >= 55.0 && night != null) { t = sunset + night / 7; source = TimeSource.SHARE }
            val safe = sunset + (seasonalEveningMinutes(lat, date, m.shafaq) * 60_000).roundToLong()
            return if (t == null || safe < t) safe to TimeSource.SEASONAL else t to source
        }
        if (rule == NightRule.RELATIVE && abs(lat) >= RELATIVE_FROM) {
            val year = TwilightYear.of(lat, lon, zone, date)
            val plan = year.plan(year.sign(m.ishaAngle, evening = true), date)
            if (plan.steady && (real != null || plan.tableTime != null)) return (real ?: plan.tableTime) to TimeSource.SIGN
            val share = plan.share
            if (share != null && night != null) {
                val estimate = sunset + (share * night).roundToLong()
                val (t, eased) = TwilightYear.ease(
                    evening = true, estimate,
                    plan.daysSince, plan.lastReal?.let { realIsha(it, zone, lat, lon, m.ishaAngle) },
                    plan.daysUntil, plan.nextReal?.let { realIsha(it, zone, lat, lon, m.ishaAngle) },
                )
                return t to if (eased) TimeSource.EASING else TimeSource.ESTIMATE
            }
            if (real != null) return real to TimeSource.SIGN
        }
        if (rule == NightRule.RELATIVE && real != null) return real to TimeSource.SIGN
        val safe = night?.let { sunset + (portion(rule, m.ishaAngle) * it).roundToLong() }
        return if (safe != null && (real == null || safe < real)) safe to TimeSource.SHARE else real to TimeSource.SIGN
    }

    /**
     * Moonsighting Committee: minutes before sunrise for Fajr through the year (Khalid Shaukat).
     * A straight line between four values a, b, c, d, each 75 minutes plus a share of the latitude, at the
     * winter solstice, the equinoxes and the summer solstice.
     */
    fun seasonalMorningMinutes(lat: Double, date: LocalDate): Double {
        val l = abs(lat)
        return season(date, lat, 75 + 28.65 / 55.0 * l, 75 + 19.44 / 55.0 * l, 75 + 32.74 / 55.0 * l, 75 + 48.1 / 55.0 * l)
            .let { Math.round(it * 60.0) / 60.0 }
    }

    /** Moonsighting Committee: minutes after sunset for Isha, by the glow that ends Maghrib. */
    fun seasonalEveningMinutes(lat: Double, date: LocalDate, shafaq: Shafaq = Shafaq.GENERAL): Double {
        val l = abs(lat)
        val m = when (shafaq) {
            Shafaq.RED -> season(date, lat, 62 + 17.4 / 55.0 * l, 62 - 7.16 / 55.0 * l, 62 + 5.12 / 55.0 * l, 62 + 19.44 / 55.0 * l)
            Shafaq.WHITE -> season(date, lat, 75 + 25.6 / 55.0 * l, 75 + 7.16 / 55.0 * l, 75 + 36.84 / 55.0 * l, 75 + 81.84 / 55.0 * l)
            Shafaq.GENERAL -> season(date, lat, 75 + 25.6 / 55.0 * l, 75 + 2.05 / 55.0 * l, 75 - 9.21 / 55.0 * l, 75 + 6.14 / 55.0 * l)
        }
        return Math.round(m * 60.0) / 60.0
    }

    /** Days since the winter solstice (10 days before 1 January in the north, 21 or 22 June in the south), then a, b, c, d in turn. */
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
