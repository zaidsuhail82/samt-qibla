package com.zaidsuhail.samt.sensors

import com.zaidsuhail.samt.core.SphereFit
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Watches a figure-8 calibration. The magnetometer is well calibrated once the Earth's field has been seen from
 * every side of the phone, so we track which directions (in the phone's own frame) have been covered.
 */
class CalibrationTracker {
    private val bins = BooleanArray(BANDS * SECTORS)
    private val xs = DoubleArray(MAX)
    private val ys = DoubleArray(MAX)
    private val zs = DoubleArray(MAX)
    @Volatile private var n = 0
    private var next = 0

    @Synchronized
    fun reset() {
        bins.fill(false)
        n = 0
        next = 0
    }

    @Synchronized
    fun addDirection(x: Double, y: Double, z: Double) {
        val f = sqrt(x * x + y * y + z * z)
        if (f < 1e-3) return
        val el = Math.toDegrees(asin((z / f).coerceIn(-1.0, 1.0)))
        val az = (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        val band = floor((el + 90.0) / (180.0 / BANDS)).toInt().coerceIn(0, BANDS - 1)
        val sector = floor(az / (360.0 / SECTORS)).toInt().coerceIn(0, SECTORS - 1)
        bins[band * SECTORS + sector] = true
    }

    @Synchronized
    fun addRaw(x: Double, y: Double, z: Double) {
        xs[next] = x
        ys[next] = y
        zs[next] = z
        next = (next + 1) % MAX
        if (n < MAX) n++
    }

    /** Share of directions seen, 0..1. */
    val coverage: Double
        @Synchronized get() = bins.count { it }.toDouble() / bins.size

    /** Which cells are covered, for drawing. */
    @Synchronized
    fun covered(): BooleanArray = bins.copyOf()

    @Synchronized
    fun fit(): SphereFit.Result? = SphereFit.fit(xs.copyOf(), ys.copyOf(), zs.copyOf(), n)

    companion object {
        const val BANDS = 4
        const val SECTORS = 8
        private const val MAX = 900
    }
}
