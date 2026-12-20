package com.zaidsuhail.samt.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import kotlin.math.atan2
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A town or city from the offline atlas. */
data class Place(
    val index: Int,
    val name: String,
    val region: String?,
    val country: String,
    val countryCode: String,
    val lat: Double,
    val lon: Double,
    val population: Long,
    /** IANA time zone of the place, e.g. Europe/London. */
    val timeZone: String? = null,
) {
    /** "Slough, England, United Kingdom" without repeating names. */
    val fullName: String
        get() = listOfNotNull(name, region?.takeIf { it != name && it != country }, country).joinToString(", ")

    val shortName: String
        get() = listOfNotNull(name, region?.takeIf { it != name && it != country } ?: country).joinToString(", ")
}

/**
 * Reader for places.bin (built by tools/build_atlas.py from GeoNames). Everything is offline; the file is
 * read straight from the APK without loading it all into memory.
 */
class AtlasFile(buffer: ByteBuffer) {
    private val b: ByteBuffer = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    val count: Int
    private val countryCount: Int
    private val admin1Count: Int
    private val offRecords: Int
    private val offCells: Int
    private val offNames: Int
    private val offSearch: Int
    private val offKeys: Int
    private val offCountries: Int
    private val offAdmin1: Int
    private val searchCount: Int
    private val offTimeZones: Int
    private val timeZoneCount: Int
    val dataDate: Int

    private val countryCodes: Array<String>
    private val countryNames: Array<String>
    private val admin1Names: Array<String>
    private val timeZones: Array<String>

    init {
        val magic = ByteArray(8)
        b.position(0)
        b.get(magic)
        require(String(magic, Charsets.US_ASCII) == "SAMTPL03") { "Not a Samt atlas file" }
        count = b.getInt(8)
        countryCount = b.getInt(12)
        admin1Count = b.getInt(16)
        offRecords = b.getInt(20)
        offCells = b.getInt(24)
        offNames = b.getInt(28)
        offSearch = b.getInt(32)
        offKeys = b.getInt(36)
        offCountries = b.getInt(40)
        offAdmin1 = b.getInt(44)
        dataDate = b.getInt(56)
        searchCount = b.getInt(60)
        offTimeZones = b.getInt(64)
        timeZoneCount = b.getInt(68)

        var p = offCountries
        countryCodes = Array(countryCount) { "" }
        countryNames = Array(countryCount) { "" }
        for (i in 0 until countryCount) {
            countryCodes[i] = String(bytes(p, 2), Charsets.US_ASCII)
            val len = u16(p + 2)
            countryNames[i] = String(bytes(p + 4, len), Charsets.UTF_8)
            p += 4 + len
        }
        p = offAdmin1
        admin1Names = Array(admin1Count) { "" }
        for (i in 0 until admin1Count) {
            val len = u16(p)
            admin1Names[i] = String(bytes(p + 2, len), Charsets.UTF_8)
            p += 2 + len
        }
        p = offTimeZones
        timeZones = Array(timeZoneCount) { "" }
        for (i in 0 until timeZoneCount) {
            val len = u16(p)
            timeZones[i] = String(bytes(p + 2, len), Charsets.US_ASCII)
            p += 2 + len
        }
    }

    private fun u16(pos: Int) = b.getShort(pos).toInt() and 0xFFFF
    private fun u32(pos: Int) = b.getInt(pos).toLong() and 0xFFFFFFFFL
    private fun bytes(pos: Int, len: Int): ByteArray {
        val out = ByteArray(len)
        for (i in 0 until len) out[i] = b.get(pos + i)
        return out
    }

    private fun recLat(i: Int) = b.getInt(offRecords + i * REC) / 1e6
    private fun recLon(i: Int) = b.getInt(offRecords + i * REC + 4) / 1e6
    private fun recPop(i: Int) = u32(offRecords + i * REC + 8)

    /** Search entry [i]: a record and one of its names. The top bit marks an alternate name. */
    private fun entryRaw(i: Int) = b.getInt(offSearch + i * 8)

    private fun entryKey(i: Int): ByteArray {
        val off = offKeys + b.getInt(offSearch + i * 8 + 4)
        val len = b.get(off).toInt() and 0xFF
        return bytes(off + 1, len)
    }

    fun place(i: Int): Place {
        val base = offRecords + i * REC
        val nameOff = offNames + b.getInt(base + 12)
        val name = String(bytes(nameOff + 2, u16(nameOff)), Charsets.UTF_8)
        val ci = u16(base + 20)
        val ai = u16(base + 22)
        val ti = u16(base + 24)
        return Place(
            index = i,
            name = name,
            region = if (ai == 0xFFFF || ai >= admin1Count) null else admin1Names[ai],
            country = countryNames.getOrElse(ci) { "" },
            countryCode = countryCodes.getOrElse(ci) { "" },
            lat = recLat(i),
            lon = recLon(i),
            population = recPop(i),
            timeZone = if (ti == 0xFFFF || ti >= timeZoneCount) null else timeZones[ti],
        )
    }

    /** Every place with at least [minPopulation] people, biggest first: for labels on the globe. */
    fun biggest(minPopulation: Long): List<Place> {
        val out = ArrayList<Int>()
        for (i in 0 until count) if (recPop(i) >= minPopulation) out.add(i)
        return out.sortedByDescending { recPop(it) }.map { place(it) }
    }

    /**
     * Where each country's people live on average (population-weighted centre of its places), for putting the
     * country's name on the globe. Map of country name to (lat, lon, people).
     */
    fun countryCentres(): List<Triple<String, Pair<Double, Double>, Long>> {
        val x = DoubleArray(countryCount)
        val y = DoubleArray(countryCount)
        val z = DoubleArray(countryCount)
        val people = LongArray(countryCount)
        for (i in 0 until count) {
            val ci = u16(offRecords + i * REC + 20)
            if (ci >= countryCount) continue
            val w = recPop(i).toDouble()
            val la = Math.toRadians(recLat(i))
            val lo = Math.toRadians(recLon(i))
            x[ci] += w * cos(la) * cos(lo)
            y[ci] += w * cos(la) * sin(lo)
            z[ci] += w * sin(la)
            people[ci] += recPop(i)
        }
        return (0 until countryCount).filter { people[it] > 0 }.map { c ->
            val lat = Math.toDegrees(atan2(z[c], sqrt(x[c] * x[c] + y[c] * y[c])))
            val lon = Math.toDegrees(atan2(y[c], x[c]))
            Triple(countryNames[c], lat to lon, people[c])
        }
    }

    private fun cellStart(cell: Int) = b.getInt(offCells + cell * 4)

    /** Places within [maxKm], nearest first. */
    fun nearby(lat: Double, lon: Double, maxKm: Double, limit: Int, minPopulation: Long = 0): List<Pair<Place, Double>> {
        val found = ArrayList<Pair<Int, Double>>()
        val latSpan = ceil(maxKm / 111.0).toInt() + 1
        val cosLat = max(0.01, cos(lat * PI / 180.0))
        val lonSpan = ceil(maxKm / (111.0 * cosLat)).toInt() + 1
        val li0 = floor(lat + 90.0).toInt().coerceIn(0, 179)
        val lo0 = floor(lon + 180.0).toInt()
        // Near the poles the search can wrap all the way round: visit each column once.
        val columns = if (2 * lonSpan + 1 >= 360) (0 until 360).toList() else (-lonSpan..lonSpan).map { Math.floorMod(lo0 + it, 360) }
        for (dl in -latSpan..latSpan) {
            val li = li0 + dl
            if (li < 0 || li > 179) continue
            for (lo in columns) {
                val cell = li * 360 + lo
                val s = cellStart(cell)
                val e = cellStart(cell + 1)
                for (i in s until e) {
                    if (recPop(i) < minPopulation) continue
                    val d = haversineKm(lat, lon, recLat(i), recLon(i))
                    if (d <= maxKm) found.add(i to d)
                }
            }
        }
        found.sortBy { it.second }
        return found.take(limit).map { place(it.first) to it.second }
    }

    fun nearest(lat: Double, lon: Double): Pair<Place, Double>? {
        for (r in doubleArrayOf(15.0, 60.0, 250.0)) {
            val hit = nearby(lat, lon, r, 1).firstOrNull()
            if (hit != null) return hit
        }
        return null
    }

    /**
     * Places with a name that starts with [query], biggest first. Accents, case and apostrophes are ignored, and
     * well-known other names work too ("Mecca" finds Makkah, "Zurich" finds Zürich).
     */
    fun search(query: String, limit: Int = 30): List<Place> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val qb = q.toByteArray(Charsets.US_ASCII)
        var lo = 0
        var hi = searchCount
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (compare(entryKey(mid), qb) < 0) lo = mid + 1 else hi = mid
        }
        // Bigger places first. A match on an old or foreign name counts as a place 30 times smaller, so
        // "Islamabad" lists the capital before Chattogram, which once had that name.
        val score = HashMap<Int, Double>()
        var i = lo
        while (i < searchCount && score.size < 4000) {
            if (!startsWith(entryKey(i), qb)) break
            val raw = entryRaw(i)
            val rec = raw and 0x7FFFFFFF
            val s = recPop(rec).toDouble() / (if (raw < 0) ALTERNATE_PENALTY else 1.0)
            if (s > (score[rec] ?: -1.0)) score[rec] = s
            i++
        }
        return score.entries.sortedByDescending { it.value }.take(limit).map { place(it.key) }
    }

    private fun compare(a: ByteArray, q: ByteArray): Int {
        val n = min(a.size, q.size)
        for (i in 0 until n) {
            val d = (a[i].toInt() and 0xFF) - (q[i].toInt() and 0xFF)
            if (d != 0) return d
        }
        return a.size - q.size
    }

    private fun startsWith(a: ByteArray, q: ByteArray): Boolean {
        if (a.size < q.size) return false
        for (i in q.indices) if (a[i] != q[i]) return false
        return true
    }

    companion object {
        private const val REC = 28

        // Letters that do not split into a base letter and an accent. Must match tools/build_atlas.py.
        private val SPECIAL = mapOf(
            'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'ø' to "o", 'ł' to "l", 'đ' to "d", 'ð' to "d",
            'þ' to "th", 'ı' to "i", 'ħ' to "h", 'ŧ' to "t", 'ŀ' to "l", 'ĸ' to "k", 'ŋ' to "n",
        )
        private const val APOSTROPHES = "'’ʼ`´‘ʻ"
        private const val ALTERNATE_PENALTY = 30.0
        private val MARKS = Regex("\\p{M}+")
        private val NOT_ALNUM = Regex("[^a-z0-9]+")

        /** The search form of a name: no accents, lower case, letters and digits only. */
        fun normalize(s: String): String {
            val n = MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFKD), "").lowercase()
            val sb = StringBuilder(n.length)
            for (c in n) {
                if (APOSTROPHES.indexOf(c) >= 0) continue
                val m = SPECIAL[c]
                if (m != null) sb.append(m) else sb.append(c)
            }
            return NOT_ALNUM.replace(sb, " ").trim()
        }

        fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371.0088
            val p1 = lat1 * PI / 180
            val p2 = lat2 * PI / 180
            val dp = p2 - p1
            val dl = (lon2 - lon1) * PI / 180
            val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
            return 2 * r * asin(min(1.0, sqrt(a)))
        }
    }
}
