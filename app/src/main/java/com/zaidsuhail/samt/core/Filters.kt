package com.zaidsuhail.samt.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * One Euro filter for a compass angle (degrees). It smooths hard when the phone is still (no shaking) and
 * follows quickly when you turn (little lag). Works on the unwrapped angle so 359 to 1 is a 2 degree step.
 */
class AngleOneEuro(
    private val minCutoffHz: Double = 0.40,
    private val beta: Double = 0.022,
    private val derivCutoffHz: Double = 1.0,
) {
    private var lastRaw = Double.NaN
    private var unwrappedRaw = 0.0
    private var filtered = Double.NaN
    private var dFiltered = 0.0
    private var lastNs = 0L

    fun reset() {
        lastRaw = Double.NaN
        filtered = Double.NaN
        dFiltered = 0.0
    }

    /** Returns the filtered angle, 0..360. */
    fun filter(rawDeg: Double, timestampNs: Long): Double {
        if (lastRaw.isNaN() || filtered.isNaN()) {
            lastRaw = rawDeg
            unwrappedRaw = rawDeg
            filtered = rawDeg
            lastNs = timestampNs
            return Angles.norm360(rawDeg)
        }
        val dt = ((timestampNs - lastNs) / 1e9).coerceIn(1e-4, 0.5)
        lastNs = timestampNs
        unwrappedRaw += Angles.norm180(rawDeg - lastRaw)
        lastRaw = rawDeg
        val dx = (unwrappedRaw - filtered) / dt
        dFiltered += alpha(derivCutoffHz, dt) * (dx - dFiltered)
        val cutoff = minCutoffHz + beta * abs(dFiltered)
        filtered += alpha(cutoff, dt) * (unwrappedRaw - filtered)
        return Angles.norm360(filtered)
    }

    private fun alpha(cutoffHz: Double, dt: Double): Double {
        val tau = 1.0 / (2 * PI * cutoffHz)
        return 1.0 / (1.0 + tau / dt)
    }
}

/**
 * Needle physics: a damped spring pulls the drawn needle towards the measured angle, like the card of a
 * liquid-filled compass. Slightly under-damped for a natural settle.
 */
class NeedleSpring(private val omega: Double = 8.5, private val zeta: Double = 0.80) {
    var angle = Double.NaN
        private set
    private var velocity = 0.0

    fun snap(target: Double) {
        angle = target
        velocity = 0.0
    }

    /** Advances by [dtSeconds] towards [targetDeg]; returns the drawn angle, 0..360. */
    fun step(targetDeg: Double, dtSeconds: Double): Double {
        if (angle.isNaN()) snap(targetDeg)
        val target = angle + Angles.norm180(targetDeg - angle)
        var remaining = min(dtSeconds, 0.1)
        while (remaining > 0) {
            val h = min(remaining, 1.0 / 240.0)
            val acc = -2 * zeta * omega * velocity - omega * omega * (angle - target)
            velocity += acc * h
            angle += velocity * h
            remaining -= h
        }
        if (abs(angle) > 1e6) angle = Angles.norm360(angle)
        return Angles.norm360(angle)
    }

    val isSettled: Boolean get() = abs(velocity) < 0.5
}

/** Exponential smoothing for values that are not angles, e.g. field strength. */
class Smoother(private val timeConstantS: Double) {
    private var value = Double.NaN
    private var lastNs = 0L
    fun update(x: Double, timestampNs: Long): Double {
        if (value.isNaN()) {
            value = x
            lastNs = timestampNs
            return x
        }
        val dt = max(1e-4, (timestampNs - lastNs) / 1e9)
        lastNs = timestampNs
        val a = 1 - exp(-dt / timeConstantS)
        value += a * (x - value)
        return value
    }
    fun reset() { value = Double.NaN }
    val current: Double get() = value
}
