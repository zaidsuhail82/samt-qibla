package com.zaidsuhail.samt.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * One year of twilight at one place, for the local relative estimation (التقدير النسبي المحلي) agreed by the
 * Fiqh Council of the Muslim World League with the International Astronomical Center (ICOP), Makkah, 1 August 2009.
 *
 * The rule, as ICOP publishes it:
 *  1. Every day the sign is there and steady, take Isha's share of the night: (Isha − sunset) / (sunrise − sunset).
 *     The same for Fajr: (sunrise − Fajr) / (sunrise − the sunset before).
 *  2. Average those shares over the year. That one number belongs to this place.
 *  3. A sign is unsteady ("disturbed") when its time moves more than 10 minutes from the day before or after.
 *  4. Whenever the sign is there and steady, its own time is used, however late.
 *  5. When it is missing or unsteady: sunset + share × night for Isha, sunrise − share × night for Fajr.
 *  6. To avoid a jump, from the last real day Isha moves 5 minutes earlier a day (Fajr 5 minutes later) until it is
 *     within 5 minutes of the estimate, and the same backwards from the first real day after the gap.
 *
 * The table runs January to December north of the equator and July to June south of it, so the summer gap is
 * always inside one table with real days on both sides.
 */
class TwilightYear internal constructor(val lat: Double, val lon: Double, val zone: ZoneId, val first: LocalDate) {
    val days: Int = ChronoUnit.DAYS.between(first, first.plusYears(1)).toInt()
    private val n = days + 2 * PAD
    private val rise = LongArray(n)
    private val set = LongArray(n)
    private val transit = LongArray(n)
    private val signs = HashMap<Pair<Double, Boolean>, Sign>()

    init {
        for (i in 0 until n) {
            val noon = dateAt(i).atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
            val t = PrayerTimes.transitNear(noon, lat, lon)
            transit[i] = t
            rise[i] = PrayerTimes.crossing(t, lat, lon, PrayerTimes.SUN_EDGE, evening = false) ?: NONE
            set[i] = PrayerTimes.crossing(t, lat, lon, PrayerTimes.SUN_EDGE, evening = true) ?: NONE
        }
    }

    fun dateAt(i: Int): LocalDate = first.plusDays((i - PAD).toLong())
    fun indexOf(date: LocalDate): Int = (ChronoUnit.DAYS.between(first, date) + PAD).toInt()
    operator fun contains(date: LocalDate) = indexOf(date) in 1 until n - 1

    /** The sun at [angle] degrees below the horizon: in the evening for Isha, in the morning for Fajr. */
    class Sign internal constructor(
        val angle: Double,
        val evening: Boolean,
        internal val time: LongArray,
        internal val steady: BooleanArray,
        /** This place's share of the night on the days the sign is there and steady. Null if it never is. */
        val share: Double?,
        /** How many days of the year the share was averaged over. */
        val daysCounted: Int,
    )

    @Synchronized
    fun sign(angle: Double, evening: Boolean): Sign = signs.getOrPut(angle to evening) { build(angle, evening) }

    private fun build(angle: Double, evening: Boolean): Sign {
        val time = LongArray(n) { i -> PrayerTimes.crossing(transit[i], lat, lon, -angle, evening) ?: NONE }
        val steady = BooleanArray(n)
        for (i in 1 until n - 1) {
            val a = time[i - 1]
            val b = time[i]
            val c = time[i + 1]
            steady[i] = a != NONE && b != NONE && c != NONE &&
                abs(b - a - DAY) <= TEN_MIN && abs(c - b - DAY) <= TEN_MIN
        }
        var sum = 0.0
        var count = 0
        for (i in PAD until PAD + days) {
            if (!steady[i]) continue
            val r = if (evening) {
                if (set[i] == NONE || rise[i + 1] == NONE) continue
                (time[i] - set[i]).toDouble() / (rise[i + 1] - set[i])
            } else {
                if (rise[i] == NONE || set[i - 1] == NONE) continue
                (rise[i] - time[i]).toDouble() / (rise[i] - set[i - 1])
            }
            sum += r
            count++
        }
        return Sign(angle, evening, time, steady, if (count > 0) sum / count else null, count)
    }

    /** How [date] stands for this sign: steady (use the real time), or the nearest steady days on each side. */
    data class Plan(val steady: Boolean, val share: Double?, val daysSince: Int?, val lastReal: LocalDate?, val daysUntil: Int?, val nextReal: LocalDate?, val tableTime: Long?)

    fun plan(sign: Sign, date: LocalDate): Plan {
        val i = indexOf(date)
        val own = sign.time.getOrNull(i)?.takeIf { it != NONE }
        if (sign.steady.getOrElse(i) { false }) return Plan(true, sign.share, null, null, null, null, own)
        var p = i - 1
        while (p >= 1 && !sign.steady[p]) p--
        var q = i + 1
        while (q < n - 1 && !sign.steady[q]) q++
        val hasP = p >= 1 && sign.steady[p]
        val hasQ = q < n - 1 && sign.steady[q]
        return Plan(
            false, sign.share,
            if (hasP) i - p else null, if (hasP) dateAt(p) else null,
            if (hasQ) q - i else null, if (hasQ) dateAt(q) else null,
            own,
        )
    }

    /** Where the sign is missing, unsteady, eased or estimated this year, for explaining it on screen. */
    data class Summary(
        val share: Double?,
        val daysCounted: Int,
        /** Days the sun never reaches the angle at all. */
        val missing: List<ClosedRange<LocalDate>>,
        /** Days the estimate or the 5-minute easing is used (the missing days and the unsteady ones around them). */
        val replaced: List<ClosedRange<LocalDate>>,
    )

    @Synchronized
    fun summary(angle: Double, evening: Boolean): Summary {
        val s = sign(angle, evening)
        val missing = ArrayList<ClosedRange<LocalDate>>()
        val replaced = ArrayList<ClosedRange<LocalDate>>()
        fun runs(test: (Int) -> Boolean, into: MutableList<ClosedRange<LocalDate>>) {
            var start = -1
            for (i in PAD until PAD + days) {
                if (test(i)) { if (start < 0) start = i } else if (start >= 0) { into += dateAt(start)..dateAt(i - 1); start = -1 }
            }
            if (start >= 0) into += dateAt(start)..dateAt(PAD + days - 1)
        }
        runs({ s.time[it] == NONE }, missing)
        runs({ !s.steady[it] }, replaced)
        return Summary(s.share, s.daysCounted, missing, replaced)
    }

    companion object {
        const val NONE = Long.MIN_VALUE
        const val DAY = 86_400_000L
        const val TEN_MIN = 600_000L
        const val FIVE_MIN = 300_000L
        internal const val PAD = 3

        /** The table that holds [date]: January to December in the north, July to June in the south. */
        fun firstDay(lat: Double, date: LocalDate): LocalDate = when {
            lat >= 0 -> LocalDate.of(date.year, 1, 1)
            date.monthValue >= 7 -> LocalDate.of(date.year, 7, 1)
            else -> LocalDate.of(date.year - 1, 7, 1)
        }

        private data class Key(val lat: Int, val lon: Int, val zone: String, val first: LocalDate)
        private val cache = object : LinkedHashMap<Key, TwilightYear>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, TwilightYear>?) = size > 6
        }

        /**
         * The year table for a place, rounded to about a kilometre so GPS jitter doesn't rebuild it.
         * The share hardly changes over a kilometre; the real times themselves are always worked out for the exact place.
         */
        fun of(lat: Double, lon: Double, zone: ZoneId, date: LocalDate): TwilightYear {
            val first = firstDay(lat, date)
            val key = Key((lat * 100).roundToLong().toInt(), (lon * 100).roundToLong().toInt(), zone.id, first)
            synchronized(cache) { cache[key]?.let { return it } }
            val made = TwilightYear(key.lat / 100.0, key.lon / 100.0, zone, first)
            synchronized(cache) { return cache.getOrPut(key) { made } }
        }

        /**
         * The time for a day the sign is missing or unsteady. [estimate] is sunset + share × night (Isha) or
         * sunrise − share × night (Fajr). [lastReal] is the real time [daysSince] days before, [nextReal] the real
         * time [daysUntil] days after. Returns the time and whether it is the eased one.
         */
        fun ease(evening: Boolean, estimate: Long, daysSince: Int?, lastReal: Long?, daysUntil: Int?, nextReal: Long?): Pair<Long, Boolean> {
            var best = estimate
            var eased = false
            if (evening) {
                // Isha: 5 minutes earlier each day after the last real one, and 5 minutes earlier each day back from the next.
                if (daysSince != null && lastReal != null) {
                    val f = lastReal + daysSince * (DAY - FIVE_MIN)
                    if (f - estimate > FIVE_MIN && f > best) { best = f; eased = true }
                }
                if (daysUntil != null && nextReal != null) {
                    val b = nextReal - daysUntil * (DAY + FIVE_MIN)
                    if (b - estimate > FIVE_MIN && b > best) { best = b; eased = true }
                }
            } else {
                // Fajr: 5 minutes later each day after the last real one, and 5 minutes later each day back from the next.
                if (daysSince != null && lastReal != null) {
                    val f = lastReal + daysSince * (DAY + FIVE_MIN)
                    if (estimate - f > FIVE_MIN && f < best) { best = f; eased = true }
                }
                if (daysUntil != null && nextReal != null) {
                    val b = nextReal - daysUntil * (DAY - FIVE_MIN)
                    if (estimate - b > FIVE_MIN && b < best) { best = b; eased = true }
                }
            }
            return best to eased
        }
    }
}
