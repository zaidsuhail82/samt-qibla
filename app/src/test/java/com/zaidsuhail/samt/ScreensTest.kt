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
import androidx.compose.ui.test.performScrollTo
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
import java.time.Duration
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
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS,
        )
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
            step(3000)
            Thread.sleep(500)
            step(100)
            // Lying flat, top edge at 100° from magnetic north (about 101° true): 17° short of the Qibla.
            point(sensors, rotation, 100.0)
            step(3000)
            shot(scenario, "1-qibla")
            // Facing the Qibla: 118.36° true is about 117.3° magnetic here.
            point(sensors, rotation, 117.27)
            step(3000)
            shot(scenario, "1b-facing")

            open("Accuracy and details")
            shot(scenario, "2-details")
            open("Back")

            open("Calibrate the compass")
            shot(scenario, "3-calibrate")
            open("Back")

            open("Sun")
            shot(scenario, "4-sun")
            compose.onNodeWithText("Start sky fix").performClick()
            step(800)
            shot(scenario, "5-sky-fix")
            open("Back")

            open("Room")
            // Back of the phone on a wall that you face at 100° magnetic
            point(sensors, rotation, 100.0, upright = true)
            step(1500)
            compose.onNodeWithText("Measure").performClick()
            // The wall is averaged over a second and a half
            step(2500)
            shot(scenario, "6-room")
            point(sensors, rotation, 100.0)

            open("Earth")
            step(1500)
            shot(scenario, "7-earth")
            open("Closer view")
            step(800)
            shot(scenario, "7b-earth-closer")
            open("Whole Earth")
            point(sensors, rotation, 117.27)
            step(3000)
            shot(scenario, "7c-earth-facing")
            point(sensors, rotation, 100.0)

            open("Choose a place")
            shot(scenario, "7d-atlas")

            // From here on no screen animates without end, so the test clock can run by itself. Scrolling waits
            // for its animation, which would never finish on a clock that only moves when told to.
            compose.mainClock.autoAdvance = true
            open("Prayer")
            step(1500)
            shot(scenario, "8-prayer-start")
            compose.onNodeWithContentDescription("Moonsighting Committee").performScrollTo().performClick()
            step(1500)
            shot(scenario, "8b-prayer-methods")
            compose.onNodeWithText("Times for".uppercase()).performScrollTo()
            step(800)
            shot(scenario, "8c-prayer")
            compose.onNodeWithText("The night".uppercase()).performScrollTo()
            step(600)
            shot(scenario, "8e-prayer-night")
            compose.onNodeWithContentDescription("Which one should I follow?").performScrollTo().performClick()
            step(800)
            shot(scenario, "8f-prayer-help")
            // The agreed times of all twelve methods, as a method of its own.
            compose.onNodeWithContentDescription("Every method agrees").performScrollTo().performClick()
            step(2500)
            compose.onNodeWithText("All methods together").performScrollTo()
            step(800)
            shot(scenario, "8f2-agreed-row")
            compose.onNodeWithText("Times for".uppercase()).performScrollTo()
            step(800)
            shot(scenario, "8f3-agreed-times")
            compose.onNodeWithText("The night".uppercase()).performScrollTo()
            step(600)
            shot(scenario, "8f4-agreed-night")
            compose.onNodeWithContentDescription("Muslim World League").performScrollTo().performClick()
            step(2500)
            compose.onNodeWithText("Summer nights, when the sign never comes".uppercase()).performScrollTo()
            step(800)
            shot(scenario, "8g-prayer-summer")
            compose.onNodeWithText("The maths, for the curious").performScrollTo().performClick()
            step(1500)
            shot(scenario, "8h-maths")
            open("Back")
            step(800)
            open("Day look")
            step(1500)
            compose.onNodeWithText("Times for".uppercase()).performScrollTo()
            step(800)
            shot(scenario, "8i-prayer-day")
            compose.onNodeWithContentDescription("Moonsighting Committee").performScrollTo().performClick()
            step(1500)
            compose.onNodeWithText("The night".uppercase()).performScrollTo()
            step(600)
            shot(scenario, "8j-prayer-day-night")
            open("Night look")
            step(800)
            // The sky at set moments: midday, sunset, the shafaq, late dusk.
            compose.onNodeWithText("Times for".uppercase()).performScrollTo()
            for ((alt, name) in listOf(35.0 to "8k-sky-day", 1.5 to "8l-sky-sunset", -8.0 to "8m-sky-shafaq", -14.0 to "8n-sky-late-dusk")) {
                com.zaidsuhail.samt.ui.theme.SkyClock.fixedAltitude = alt
                step(1600)
                shot(scenario, name)
            }
            com.zaidsuhail.samt.ui.theme.SkyClock.fixedAltitude = null
            step(800)
            widgets(app)

            // The other tabs in the day look. The compass animates without end, so the clock goes back to manual.
            compose.mainClock.autoAdvance = false
            open("Day look")
            step(1200)
            for ((tab, name) in listOf("Qibla" to "11-qibla-day", "Earth" to "11b-earth-day", "Sun" to "11c-sun-day", "Room" to "11d-room-day")) {
                open(tab)
                point(sensors, rotation, 100.0)
                step(1500)
                shot(scenario, name)
            }
            // Off the compass, the clock can run by itself again, which scrolling needs.
            open("Prayer")
            compose.mainClock.autoAdvance = true
            step(1200)
            compose.onNodeWithContentDescription("Prayer alerts").performScrollTo().performClick()
            step(1500)
            compose.onNodeWithText("Try the alert sound").performScrollTo()
            step(800)
            shot(scenario, "8d-prayer-alerts")

            compose.onNodeWithText("Times for".uppercase()).performScrollTo()
            step(400)
            compose.onNodeWithText("Mosques").performClick()
            step(2500)
            Thread.sleep(800)
            step(400)
            shot(scenario, "9-mosques")
            open("Back")
            shot(scenario, "9b-prayer-back")

            // The largest text size, at night: the Prayer tab, its times, the widget, the compass and the details page.
            open("Night look")
            repeat(3) {
                compose.onNodeWithContentDescription("Text size", substring = true).performClick()
                step(600)
            }
            step(800)
            shot(scenario, "12-text-largest-prayer")
            compose.onNodeWithText("Times for".uppercase()).performScrollTo()
            step(800)
            shot(scenario, "12b-text-largest-times")
            compose.onNodeWithText("The night".uppercase()).performScrollTo()
            step(600)
            shot(scenario, "12c-text-largest-night")
            widget(app, "12d-text-largest-widget")
            widget(app, "12d2-text-largest-widget-list", kind = 1, wDp = 190, hDp = 300)
            widget(app, "12d3-text-largest-widget-next", kind = 2, wDp = 150, hDp = 70)
            // The compass animates without end: a manual clock there, and back to a running one for the details page.
            compose.mainClock.autoAdvance = false
            open("Qibla")
            point(sensors, rotation, 100.0)
            step(1500)
            shot(scenario, "12e-text-largest-qibla")
            open("Accuracy and details")
            compose.mainClock.autoAdvance = true
            compose.onNodeWithText("Text size").performScrollTo()
            step(600)
            shot(scenario, "12f-text-largest-details")
        }
    }

    /**
     * Sends a stream of rotation readings. Flat: the top edge points at [magneticHeading]. Upright: the screen
     * faces you and the camera looks level at [magneticHeading], as when the phone's back is on a wall.
     */
    private fun point(sensors: SensorManager, rotation: Sensor, magneticHeading: Double, upright: Boolean = false) {
        val half = Math.toRadians(-magneticHeading) / 2
        val c = cos(half)
        val s = sin(half)
        val a = Math.sqrt(0.5)
        // Turn about the vertical by -heading, after (when upright) tipping the phone up by 90° about its x axis
        val q = if (upright) doubleArrayOf(c * a, s * a, s * a, c * a) else doubleArrayOf(0.0, 0.0, s, c)
        val start = SystemClock.elapsedRealtimeNanos()
        repeat(40) { i ->
            @Suppress("DEPRECATION")
            val e = ShadowSensorManager.createSensorEvent(5, Sensor.TYPE_ROTATION_VECTOR)
            e.sensor = rotation
            e.timestamp = start + i * 20_000_000L
            for (k in 0..3) e.values[k] = q[k].toFloat()
            e.values[4] = Math.toRadians(3.0).toFloat()
            shadowOf(sensors).sendSensorEventToListeners(e)
        }
    }

    /** The three home screen widgets, drawn the way a launcher would draw them, under four skies. */
    private fun widgets(app: Application) {
        val pw = com.zaidsuhail.samt.widget.PrayerWidget
        for ((alt, sky) in listOf(-30.0 to "night", -8.0 to "dusk", 1.5 to "sunset", 35.0 to "day")) {
            pw.fixedAltitude = alt
            widget(app, "10-widget-$sky")
            widget(app, "10b-widget-list-$sky", kind = 1, wDp = 190, hDp = 300)
            widget(app, "10c-widget-next-$sky", kind = 2, wDp = 150, hDp = 70)
        }
        pw.fixedAltitude = null
    }

    /** One home screen widget, drawn the way a launcher would draw it. */
    private fun widget(app: Application, name: String = "10-widget", kind: Int = 0, wDp: Int = 350, hDp: Int = 130) {
        try {
            val pw = com.zaidsuhail.samt.widget.PrayerWidget
            val views = when (kind) {
                1 -> pw.listViews(app)
                2 -> pw.nextViews(app)
                else -> pw.views(app)
            }
            val parent = android.widget.FrameLayout(app)
            val v = views.apply(app, parent)
            val dm = app.resources.displayMetrics
            val w = (wDp * dm.density).toInt()
            val h = (hDp * dm.density).toInt()
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w, h)
            val bmp = Bitmap.createBitmap(w + 40, h + 40, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(0xFF33415C.toInt())
            c.translate(20f, 20f)
            v.draw(c)
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            println("screen $name drawn")
        } catch (e: Throwable) {
            println("widget could not be drawn here: $e")
        }
    }

    /** Moves both clocks on: the one Compose animates with and the one the app's timers run on. */
    private fun step(ms: Long) {
        var left = ms
        while (left > 0) {
            val d = minOf(left, 100L)
            compose.mainClock.advanceTimeBy(d)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(d))
            left -= d
        }
        compose.mainClock.advanceTimeBy(16)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun open(description: String) {
        compose.onNodeWithContentDescription(description).performClick()
        step(800)
    }

    private val t0 = System.currentTimeMillis()

    private fun shot(scenario: ActivityScenario<MainActivity>, name: String) {
        println("screen $name at ${(System.currentTimeMillis() - t0) / 1000.0} s")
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
        bitmap.recycle()
        System.gc()
    }
}
