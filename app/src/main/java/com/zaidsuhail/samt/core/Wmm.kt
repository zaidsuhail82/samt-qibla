package com.zaidsuhail.samt.core

import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Magnetic field at a place: components in nT (x north, y east, z down) and angles in degrees. */
data class MagneticField(
    val x: Double,
    val y: Double,
    val z: Double,
    val h: Double,
    val f: Double,
    val inclination: Double,
    val declination: Double,
)

/**
 * World Magnetic Model 2025, evaluated in double precision.
 * Checked in unit tests against all 12 official NOAA test values.
 */
object Wmm {
    private const val N = 12
    private const val A = 6378.137
    private const val FLAT = 1.0 / 298.257223563
    private const val E2 = FLAT * (2 - FLAT)
    private const val RE = 6371.2

    val epoch: Double = Wmm2025Data.EPOCH
    val name: String = Wmm2025Data.NAME
    val validUntil: Double = Wmm2025Data.VALID_UNTIL

    private val g = Array(N + 1) { DoubleArray(N + 1) }
    private val h = Array(N + 1) { DoubleArray(N + 1) }
    private val gd = Array(N + 1) { DoubleArray(N + 1) }
    private val hd = Array(N + 1) { DoubleArray(N + 1) }
    private val schmidt = Array(N + 1) { DoubleArray(N + 1) }

    init {
        val r = Wmm2025Data.rows
        var i = 0
        while (i < r.size) {
            val n = r[i].toInt()
            val m = r[i + 1].toInt()
            g[n][m] = r[i + 2]
            h[n][m] = r[i + 3]
            gd[n][m] = r[i + 4]
            hd[n][m] = r[i + 5]
            i += 6
        }
        schmidt[0][0] = 1.0
        for (n in 1..N) {
            schmidt[n][0] = schmidt[n - 1][0] * (2 * n - 1) / n
            for (m in 1..n) {
                val k = if (m == 1) 2.0 else 1.0
                schmidt[n][m] = schmidt[n][m - 1] * sqrt((n - m + 1) * k / (n + m))
            }
        }
    }

    fun isValid(decimalYear: Double) = decimalYear >= epoch && decimalYear < validUntil

    fun field(latDeg: Double, lonDeg: Double, heightKm: Double, decimalYear: Double): MagneticField {
        val lat = Angles.rad(latDeg.coerceIn(-89.99999, 89.99999))
        val lon = Angles.rad(lonDeg)
        val sl = sin(lat)
        val cl = cos(lat)
        val rc = A / sqrt(1 - E2 * sl * sl)
        val p = (rc + heightKm) * cl
        val zz = (rc * (1 - E2) + heightKm) * sl
        val r = hypot(p, zz)
        val latC = asin(zz / r)

        val ct = sin(latC)
        val st = cos(latC)
        val pp = Array(N + 1) { DoubleArray(N + 1) }
        val dp = Array(N + 1) { DoubleArray(N + 1) }
        pp[0][0] = 1.0
        for (n in 1..N) {
            for (m in 0..n) {
                if (n == m) {
                    pp[n][m] = st * pp[n - 1][m - 1]
                    dp[n][m] = ct * pp[n - 1][m - 1] + st * dp[n - 1][m - 1]
                } else if (n == 1 || m == n - 1) {
                    pp[n][m] = ct * pp[n - 1][m]
                    dp[n][m] = -st * pp[n - 1][m] + ct * dp[n - 1][m]
                } else {
                    val k = ((n - 1).toDouble().pow(2) - m * m) / ((2 * n - 1) * (2 * n - 3))
                    pp[n][m] = ct * pp[n - 1][m] - k * pp[n - 2][m]
                    dp[n][m] = -st * pp[n - 1][m] + ct * dp[n - 1][m] - k * dp[n - 2][m]
                }
            }
        }

        val dt = decimalYear - epoch
        var x = 0.0
        var y = 0.0
        var z = 0.0
        val invCos = 1.0 / cos(latC)
        for (n in 1..N) {
            val rr = (RE / r).pow(n + 2)
            for (m in 0..n) {
                val gg = (g[n][m] + dt * gd[n][m]) * schmidt[n][m]
                val hh = (h[n][m] + dt * hd[n][m]) * schmidt[n][m]
                val cm = cos(m * lon)
                val sm = sin(m * lon)
                x += rr * (gg * cm + hh * sm) * dp[n][m]
                y += rr * m * (gg * sm - hh * cm) * pp[n][m] * invCos
                z -= (n + 1) * rr * (gg * cm + hh * sm) * pp[n][m]
            }
        }
        val d = lat - latC
        val xg = x * cos(d) + z * sin(d)
        val zg = -x * sin(d) + z * cos(d)
        val hh = hypot(xg, y)
        val f = hypot(hh, zg)
        return MagneticField(
            x = xg, y = y, z = zg, h = hh, f = f,
            inclination = Angles.deg(atan2(zg, hh)),
            declination = Angles.deg(atan2(y, xg)),
        )
    }

    /** Yearly change of declination in degrees per year (secular variation). */
    fun declinationChangePerYear(latDeg: Double, lonDeg: Double, heightKm: Double, decimalYear: Double): Double {
        val a = field(latDeg, lonDeg, heightKm, decimalYear - 0.5).declination
        val b = field(latDeg, lonDeg, heightKm, decimalYear + 0.5).declination
        return Angles.norm180(b - a)
    }

    fun decimalYear(utcMillis: Long): Double {
        val z = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC)
        val start = ZonedDateTime.of(z.year, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val end = ZonedDateTime.of(z.year + 1, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        return z.year + (utcMillis - start).toDouble() / (end - start)
    }
}
