package com.zaidsuhail.samt.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/** Open Location Code (Plus Code) encoder, the same codes Google Maps shows. Works offline. */
object PlusCode {
    private const val ALPHABET = "23456789CFGHJMPQRVWX"
    private const val SEPARATOR = '+'
    private const val SEPARATOR_POSITION = 8
    private const val PAIR_CODE_LENGTH = 10
    private const val GRID_CODE_LENGTH = 5
    private const val GRID_COLUMNS = 4
    private const val GRID_ROWS = 5
    private const val BASE = 20
    private const val LAT_MULT = 8000L * 3125L
    private const val LNG_MULT = 8000L * 1024L

    fun encode(latitude: Double, longitude: Double, codeLength: Int = 10): String {
        require(codeLength in 10..15) { "codeLength must be 10 to 15" }
        var lat = min(90.0, max(-90.0, latitude))
        var lng = longitude
        while (lng < -180) lng += 360.0
        while (lng >= 180) lng -= 360.0
        if (lat == 90.0) lat -= 0.9 * latitudePrecision(codeLength)
        var latVal = (((lat + 90.0) * LAT_MULT * 1e6).roundToLong() / 1e6).toLong()
        var lngVal = (((lng + 180.0) * LNG_MULT * 1e6).roundToLong() / 1e6).toLong()
        val rev = StringBuilder()
        if (codeLength > PAIR_CODE_LENGTH) {
            repeat(GRID_CODE_LENGTH) {
                val latDigit = latVal % GRID_ROWS
                val lngDigit = lngVal % GRID_COLUMNS
                rev.append(ALPHABET[(latDigit * GRID_COLUMNS + lngDigit).toInt()])
                latVal /= GRID_ROWS
                lngVal /= GRID_COLUMNS
            }
        } else {
            latVal = (latVal / GRID_ROWS.toDouble().pow(GRID_CODE_LENGTH)).toLong()
            lngVal = (lngVal / GRID_COLUMNS.toDouble().pow(GRID_CODE_LENGTH)).toLong()
        }
        for (i in 0 until PAIR_CODE_LENGTH / 2) {
            rev.append(ALPHABET[(lngVal % BASE).toInt()])
            rev.append(ALPHABET[(latVal % BASE).toInt()])
            latVal /= BASE
            lngVal /= BASE
            if (i == 0) rev.append(SEPARATOR)
        }
        val code = rev.reverse()
        return code.substring(0, max(SEPARATOR_POSITION + 1, codeLength + 1))
    }

    private fun latitudePrecision(codeLength: Int): Double =
        if (codeLength <= PAIR_CODE_LENGTH) BASE.toDouble().pow(codeLength / -2 + 2)
        else BASE.toDouble().pow(-3) / GRID_ROWS.toDouble().pow(codeLength - PAIR_CODE_LENGTH)
}
