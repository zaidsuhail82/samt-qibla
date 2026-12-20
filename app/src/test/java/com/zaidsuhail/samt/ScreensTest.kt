package com.zaidsuhail.samt

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSensorManager
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/**
 * Opens the app on a simulated phone in Slough, flat with its top edge at 100° magnetic, then visits every
 * screen. It fails if any screen crashes, and saves a picture of each one in app/build/screens.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val out = File("build/screens").apply { mkdirs() }

    @Test
    fun everyScreenDraws() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val sensors = app.getSystemService(SensorManager::class.java)
        val rotation = ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR)
        shadowOf(sensors).addSensor(rotation)
        compose.mainClock.autoAdvance = false

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            step(900)
            shot(scenario, "0-splash")

            val gps = app.getSystemService(LocationManager::class.java)
            shadowOf(gps).simulateLocation(
                Location(LocationManager.GPS_PROVIDER).apply {
                    latitude = 51.5105
                    longitude = -0.5950
                    altitude = 75.0
                    accuracy = 4f
                    time = System.currentTimeMillis()
                    elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                },
            )
            // Lying flat, top edge at 100° from magnetic north: a turn about the vertical axis.
            val half = Math.toRadians(-100.0) / 2
            repeat(20) { i ->
                val e = ShadowSensorManager.createSensorEvent(5, Sensor.TYPE_ROTATION_VECTOR)
                e.sensor = rotation
                e.timestamp = SystemClock.elapsedRealtimeNanos() + i * 20_000_000L
                e.values[0] = 0f
                e.values[1] = 0f
                e.values[2] = sin(half).toFloat()
                e.values[3] = cos(half).toFloat()
                e.values[4] = Math.toRadians(3.0).toFloat()
                shadowOf(sensors).sendSensorEventToListeners(e)
            }
            step(3000)
            shot(scenario, "1-qibla")

            open("Accuracy and details")
            shot(scenario, "2-details")
            open("Back")

            open("Calibrate the compass")
            shot(scenario, "3-calibrate")
            open("Back")

            open("Sun")
            shot(scenario, "4-sun")
            compose.onNodeWithText("Start sky fix").performClick()
            shot(scenario, "5-sky-fix")
            open("Back")

            open("Room")
            shot(scenario, "6-room")

            open("Atlas")
            shot(scenario, "7-atlas")
        }
    }

    private fun step(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(16)
    }

    private fun open(description: String) {
        compose.onNodeWithContentDescription(description).performClick()
        step(800)
    }

    private fun shot(scenario: ActivityScenario<MainActivity>, name: String) {
        // Some numbers are worked out on a background thread in real time.
        Thread.sleep(600)
        step(400)
        val bitmap = try {
            compose.onRoot().captureToImage().asAndroidBitmap()
        } catch (e: Throwable) {
            var drawn: Bitmap? = null
            scenario.onActivity { activity ->
                val view = activity.window.decorView
                drawn = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            }
            drawn!!
        }
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
