package com.zaidsuhail.samt.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.zaidsuhail.samt.core.AngleOneEuro
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.Smoother
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

enum class HoldSource(val label: String) { COMPASS("compass"), SUN("sun"), MOON("moon"), SHADOW("shadow") }

/** The Qibla is being held by the gyroscope from a known direction, so metal around you no longer matters. */
data class Hold(val source: HoldSource, val sinceMs: Long, val correctionDeg: Double?)

data class HeadingState(
    val available: Boolean = true,
    /** True heading of the phone's top edge (or of the camera when the phone is upright), smoothed. */
    val heading: Double = Double.NaN,
    /** Same, from the magnetic compass only. */
    val compassTrue: Double = Double.NaN,
    val magnetic: Double = Double.NaN,
    val upright: Boolean = false,
    val cameraAzimuth: Double = Double.NaN,
    val cameraElevation: Double = Double.NaN,
    /** Degrees away from lying flat, screen up. */
    val tilt: Double = 0.0,
    /** The phone's own estimate of its heading error, degrees. */
    val accuracyDeg: Double = Double.NaN,
    /** SensorManager.SENSOR_STATUS_*: 0 unreliable, 1 low, 2 medium, 3 high, -1 unknown. */
    val magAccuracy: Int = -1,
    val fieldUt: Double = Double.NaN,
    val dipDeg: Double = Double.NaN,
    val hold: Hold? = null,
    val sensorName: String = "",
    val hasGyro: Boolean = false,
)

/**
 * Turns the phone's sensors into a steady true heading.
 * - Uses the fused rotation sensor (gyroscope, magnetometer and accelerometer together).
 * - Converts magnetic north to true north with WMM2025.
 * - Smooths with a One Euro filter: still when you are still, quick when you turn.
 * - Can hold the direction with the gyroscope alone after a compass, sun, moon or shadow fix.
 */
class HeadingEngine(context: Context) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotation: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: sm.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    private val game: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val magnet: Sensor? = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val magnetRaw: Sensor? = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED)
    private val gravity: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val hasCompass = rotation != null || (magnet != null && gravity != null)
    val canHold = game != null

    @Volatile var declination = 0.0

    val calibration = CalibrationTracker()
    @Volatile private var calibrating = false

    private val _state = MutableStateFlow(
        HeadingState(
            available = hasCompass,
            sensorName = (rotation ?: magnet)?.let { "${it.name} (${it.vendor})" } ?: "none",
            hasGyro = gyro != null,
        ),
    )
    val state: StateFlow<HeadingState> = _state.asStateFlow()

    private val r = FloatArray(9)
    private val rg = FloatArray(9)
    private val compassFilter = AngleOneEuro()
    private val gameFilter = AngleOneEuro(minCutoffHz = 1.2, beta = 0.02)
    private var upright = false
    private var gameUpright = false
    private var gameHeading = Double.NaN
    private var gameCamera = Double.NaN
    private var holdOffset = Double.NaN
    private var hold: Hold? = null
    private val grav = FloatArray(3)
    private var hasGrav = false
    private val mag = FloatArray(3)
    private var hasMag = false
    private val fieldSmooth = Smoother(0.8)
    private val dipSmooth = Smoother(0.8)
    private var running = false

    fun start() {
        if (running) return
        running = true
        rotation?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        game?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        magnet?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        gravity?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        if (calibrating) magnetRaw?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        if (!running) return
        running = false
        sm.unregisterListener(this)
    }

    fun setCalibrating(on: Boolean) {
        calibrating = on
        if (on) {
            calibration.reset()
            if (running) magnetRaw?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        } else if (running) {
            magnetRaw?.let { sm.unregisterListener(this, it) }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) _state.value = _state.value.copy(magAccuracy = accuracy)
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> onRotation(e)
            Sensor.TYPE_GAME_ROTATION_VECTOR -> onGame(e)
            Sensor.TYPE_MAGNETIC_FIELD -> onMagnet(e)
            Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> calibration.addRaw(e.values[0].toDouble(), e.values[1].toDouble(), e.values[2].toDouble())
            Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                val a = if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) 0.15f else 1f
                for (i in 0..2) grav[i] = if (hasGrav) grav[i] + a * (e.values[i] - grav[i]) else e.values[i]
                hasGrav = true
                if (rotation == null && hasMag) fallbackFromMagnet(e.timestamp)
            }
        }
    }

    private fun onRotation(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(r, e.values)
        val acc = if (e.values.size > 4 && e.values[4] >= 0f) Angles.deg(e.values[4].toDouble()) else Double.NaN
        fromMatrix(r, e.timestamp, acc)
    }

    private fun fallbackFromMagnet(timestampNs: Long) {
        val m = FloatArray(9)
        if (SensorManager.getRotationMatrix(m, null, grav, mag)) fromMatrix(m, timestampNs, Double.NaN)
    }

    /** m maps phone axes to east-north-up. Column 1 is the phone's top edge, column 2 points out of the screen. */
    private fun fromMatrix(m: FloatArray, timestampNs: Long, accuracyDeg: Double) {
        val yUp = m[7].toDouble()
        val wasUpright = upright
        upright = if (upright) abs(yUp) > 0.70 else abs(yUp) > 0.80
        if (upright != wasUpright) compassFilter.reset()
        val raw = if (!upright) atan2(m[1].toDouble(), m[4].toDouble()) else atan2(-m[2].toDouble(), -m[5].toDouble())
        val magnetic = Angles.norm360(Angles.deg(raw))
        val filtered = compassFilter.filter(magnetic, timestampNs)
        val compassTrue = Angles.norm360(filtered + declination)
        val camAz = Angles.norm360(Angles.deg(atan2(-m[2].toDouble(), -m[5].toDouble())) + declination)
        val camEl = Angles.deg(asin((-m[8]).toDouble().coerceIn(-1.0, 1.0)))
        val tilt = Angles.deg(acos(m[8].toDouble().coerceIn(-1.0, 1.0)))
        val h = hold
        val heading = if (h != null && !gameHeading.isNaN()) Angles.norm360(gameHeading + holdOffset) else compassTrue
        _state.value = _state.value.copy(
            heading = heading,
            compassTrue = compassTrue,
            magnetic = filtered,
            upright = upright,
            cameraAzimuth = if (h != null && !gameCamera.isNaN()) Angles.norm360(gameCamera + holdOffset) else camAz,
            cameraElevation = camEl,
            tilt = tilt,
            accuracyDeg = if (accuracyDeg.isNaN()) _state.value.accuracyDeg else accuracyDeg,
            hold = h,
        )
    }

    private fun onGame(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rg, e.values)
        val yUp = rg[7].toDouble()
        val was = gameUpright
        gameUpright = upright
        if (was != gameUpright) gameFilter.reset()
        val raw = if (!gameUpright) atan2(rg[1].toDouble(), rg[4].toDouble()) else atan2(-rg[2].toDouble(), -rg[5].toDouble())
        gameHeading = gameFilter.filter(Angles.norm360(Angles.deg(raw)), e.timestamp)
        gameCamera = Angles.norm360(Angles.deg(atan2(-rg[2].toDouble(), -rg[5].toDouble())))
        if (yUp.isNaN()) return
        val h = hold ?: return
        _state.value = _state.value.copy(
            heading = Angles.norm360(gameHeading + holdOffset),
            cameraAzimuth = Angles.norm360(gameCamera + holdOffset),
            hold = h,
        )
    }

    private fun onMagnet(e: SensorEvent) {
        for (i in 0..2) mag[i] = e.values[i]
        hasMag = true
        val x = e.values[0].toDouble()
        val y = e.values[1].toDouble()
        val z = e.values[2].toDouble()
        val f = sqrt(x * x + y * y + z * z)
        val field = fieldSmooth.update(f, e.timestamp)
        var dip = _state.value.dipDeg
        if (hasGrav && f > 1e-3) {
            val gn = sqrt((grav[0] * grav[0] + grav[1] * grav[1] + grav[2] * grav[2]).toDouble())
            if (gn > 1e-3) {
                val up = (x * grav[0] + y * grav[1] + z * grav[2]) / (f * gn)
                dip = dipSmooth.update(-Angles.deg(asin(up.coerceIn(-1.0, 1.0))), e.timestamp)
            }
        }
        if (calibrating) calibration.addDirection(x, y, z)
        _state.value = _state.value.copy(fieldUt = field, dipDeg = dip, magAccuracy = e.accuracy)
    }

    /** Lock the current compass direction and carry it with the gyroscope. */
    fun holdFromCompass(nowMs: Long): Boolean {
        val s = _state.value
        if (gameHeading.isNaN() || s.compassTrue.isNaN()) return false
        holdOffset = s.compassTrue - gameHeading
        hold = Hold(HoldSource.COMPASS, nowMs, null)
        _state.value = s.copy(hold = hold)
        return true
    }

    /**
     * The back camera is centred on the sun or moon, whose true azimuth is [targetAz].
     * Returns the compass error found (degrees), or null if the gyroscope is not ready.
     */
    fun holdFromSky(targetAz: Double, source: HoldSource, nowMs: Long): Double? {
        val s = _state.value
        if (gameCamera.isNaN()) return null
        val measured = if (s.hold == null) s.cameraAzimuth else Double.NaN
        val correction = if (measured.isNaN()) null else Angles.norm180(targetAz - measured)
        holdOffset = targetAz - gameCamera
        hold = Hold(source, nowMs, correction)
        _state.value = s.copy(hold = hold)
        return correction ?: 0.0
    }

    /** Phone lying flat with its top edge along a shadow: the top edge points away from the sun. */
    fun holdFromShadow(sunAz: Double, nowMs: Long): Double? {
        val s = _state.value
        if (gameHeading.isNaN() || s.upright) return null
        val target = Angles.norm360(sunAz + 180.0)
        val correction = if (s.hold == null && !s.compassTrue.isNaN()) Angles.norm180(target - s.compassTrue) else null
        holdOffset = target - gameHeading
        hold = Hold(HoldSource.SHADOW, nowMs, correction)
        _state.value = s.copy(hold = hold)
        return correction ?: 0.0
    }

    fun releaseHold() {
        hold = null
        holdOffset = Double.NaN
        _state.value = _state.value.copy(hold = null, heading = _state.value.compassTrue)
    }
}
