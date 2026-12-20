package com.zaidsuhail.samt.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max

/**
 * Reader for mosques.bin (built by tools/build_atlas.py): every named mosque in OpenStreetMap plus the
 * well-known ones from Wikidata, without Ahmadiyya mosques. Read straight from the APK, never all at once.
 * Each mosque points at its town in places.bin, which gives the town's name and time zone.
 */
class MosqueFile(buffer: ByteBuffer) {
    private val b: ByteBuffer = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    val count: Int
    private val offCells: Int
    private val offRecords: Int
    private val offStrings: Int
    private val offKeys: Int
    private val keysLength: Int
    val dataDate: Int
    private val famousCount: Int
    private val offFamous: Int

    init {
        val magic = ByteArray(8)
        b.position(0)
        b.get(magic)
        require(String(magic, Charsets.US_ASCII) == "SAMTMQ01") { "Not a Samt mosque file" }
        count = b.getInt(8)
        offCells = b.getInt(12)
        offRecords = b.getInt(16)
        offStrings = b.getInt(20)
        offKeys = b.getInt(24)
        keysLength = b.getInt(28)
        dataDate = b.getInt(32)
        famousCount = b.getInt(36)
        offFamous = b.getInt(40)
    }

    fun lat(i: Int) = b.getInt(offRecords + i * REC) / 1e6
    fun lon(i: Int) = b.getInt(offRecords + i * REC + 4) / 1e6
    /** The town's record in places.bin, or -1. */
    fun town(i: Int): Int = b.getInt(offRecords + i * REC + 12).let { if (it == -1) -1 else it }
    fun wellKnown(i: Int) = (b.get(offRecords + i * REC + 16).toInt() and 1) != 0
    fun rank(i: Int) = b.get(offRecords + i * REC + 17).toInt() and 0xFF
    fun capacity(i: Int): Int? = (b.getShort(offRecords + i * REC + 18).toInt() and 0xFFFF).takeIf { it > 0 }?.times(100)

    /** Name, Arabic name and English name (the last two may be empty). */
    fun names(i: Int): Triple<String, String, String> {
        var p = offStrings + b.getInt(offRecords + i * REC + 8)
        val out = Array(3) { "" }
        for (k in 0 until 3) {
            val len = b.get(p).toInt() and 0xFF
            val bytes = ByteArray(len)
            for (j in 0 until len) bytes[j] = b.get(p + 1 + j)
            out[k] = String(bytes, Charsets.UTF_8)
            p += 1 + len
        }
        return Triple(out[0], out[1], out[2])
    }

    /** The well-known mosques, best known first. */
    fun famous(): IntArray = IntArray(famousCount) { b.getInt(offFamous + it * 4) }

    private fun cellStart(cell: Int) = b.getInt(offCells + cell * 4)

    /** Mosques within [maxKm], nearest first. */
    fun nearby(lat: Double, lon: Double, maxKm: Double, limit: Int): List<Pair<Int, Double>> {
        val found = ArrayList<Pair<Int, Double>>()
        val latSpan = ceil(maxKm / 111.0).toInt() + 1
        val cosLat = max(0.01, cos(lat * PI / 180.0))
        val lonSpan = ceil(maxKm / (111.0 * cosLat)).toInt() + 1
        val li0 = floor(lat + 90.0).toInt().coerceIn(0, 179)
        val lo0 = floor(lon + 180.0).toInt()
        val columns = if (2 * lonSpan + 1 >= 360) (0 until 360).toList() else (-lonSpan..lonSpan).map { Math.floorMod(lo0 + it, 360) }
        for (dl in -latSpan..latSpan) {
            val li = li0 + dl
            if (li < 0 || li > 179) continue
            for (lo in columns) {
                val cell = li * 360 + lo
                for (i in cellStart(cell) until cellStart(cell + 1)) {
                    val d = AtlasFile.haversineKm(lat, lon, lat(i), lon(i))
                    if (d <= maxKm) found.add(i to d)
                }
            }
        }
        found.sortBy { it.second }
        return if (found.size > limit) found.subList(0, limit) else found
    }

    /**
     * Mosques whose name has every word of [query] at the start of one of its words ("jannah" finds Masjid Al
     * Jannah). Accents and case don't matter. Well-known mosques come first, then in file order.
     */
    fun search(query: String, limit: Int = 300): List<Int> {
        val words = AtlasFile.normalize(query).split(' ').filter { it.isNotEmpty() }.map { it.toByteArray(Charsets.US_ASCII) }
        if (words.isEmpty()) return emptyList()
        val first = words.maxByOrNull { it.size }!!
        val hits = ArrayList<Int>()
        var line = 0
        var lineStart = 0
        var p = 0
        val end = keysLength
        while (p < end && hits.size < limit * 4) {
            val c = b.get(offKeys + p)
            if (c == NL) {
                line++
                lineStart = p + 1
                p++
                continue
            }
            if ((p == lineStart || b.get(offKeys + p - 1) == SPACE) && matchAt(p, first)) {
                // The rest of the line must hold the other words too.
                var lineEnd = p
                while (lineEnd < end && b.get(offKeys + lineEnd) != NL) lineEnd++
                if (words.all { w -> w === first || hasWordPrefix(lineStart, lineEnd, w) }) hits.add(line)
                p = lineEnd
                continue
            }
            p++
        }
        return hits.sortedByDescending { rank(it) }.take(limit)
    }

    private fun matchAt(p: Int, w: ByteArray): Boolean {
        if (p + w.size > keysLength) return false
        for (k in w.indices) if (b.get(offKeys + p + k) != w[k]) return false
        return true
    }

    private fun hasWordPrefix(start: Int, end: Int, w: ByteArray): Boolean {
        var p = start
        while (p + w.size <= end) {
            if ((p == start || b.get(offKeys + p - 1) == SPACE) && matchAt(p, w)) return true
            p++
        }
        return false
    }

    companion object {
        private const val REC = 20
        private const val NL: Byte = 10
        private const val SPACE: Byte = 32
    }
}
