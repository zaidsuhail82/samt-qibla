package com.zaidsuhail.samt.core

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Least-squares sphere through raw magnetometer readings. The centre is the hard-iron offset of the phone and
 * the radius should match the Earth's field strength where you are. Used to grade a calibration.
 */
object SphereFit {
    data class Result(val cx: Double, val cy: Double, val cz: Double, val radius: Double, val rmsError: Double)

    fun fit(xs: DoubleArray, ys: DoubleArray, zs: DoubleArray, count: Int): Result? {
        if (count < 20) return null
        // x² + y² + z² = 2ax + 2by + 2cz + d
        val m = Array(4) { DoubleArray(5) }
        for (i in 0 until count) {
            val row = doubleArrayOf(2 * xs[i], 2 * ys[i], 2 * zs[i], 1.0)
            val rhs = xs[i] * xs[i] + ys[i] * ys[i] + zs[i] * zs[i]
            for (r in 0 until 4) {
                for (c in 0 until 4) m[r][c] += row[r] * row[c]
                m[r][4] += row[r] * rhs
            }
        }
        val sol = solve(m) ?: return null
        val (a, b, c, d) = sol
        val r2 = d + a * a + b * b + c * c
        if (r2 <= 0) return null
        val r = sqrt(r2)
        var se = 0.0
        for (i in 0 until count) {
            val dx = xs[i] - a
            val dy = ys[i] - b
            val dz = zs[i] - c
            val e = sqrt(dx * dx + dy * dy + dz * dz) - r
            se += e * e
        }
        return Result(a, b, c, r, sqrt(se / count))
    }

    private fun solve(m: Array<DoubleArray>): DoubleArray? {
        val n = 4
        for (col in 0 until n) {
            var piv = col
            for (r in col + 1 until n) if (abs(m[r][col]) > abs(m[piv][col])) piv = r
            if (abs(m[piv][col]) < 1e-12) return null
            val tmp = m[col]; m[col] = m[piv]; m[piv] = tmp
            for (r in 0 until n) {
                if (r == col) continue
                val f = m[r][col] / m[col][col]
                for (c in col..n) m[r][c] -= f * m[col][c]
            }
        }
        return DoubleArray(n) { m[it][n] / m[it][it] }
    }
}
