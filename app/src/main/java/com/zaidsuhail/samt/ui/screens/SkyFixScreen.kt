package com.zaidsuhail.samt.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.MoonCalc
import com.zaidsuhail.samt.core.SunCalc
import com.zaidsuhail.samt.sensors.HoldSource
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.Cartouche
import com.zaidsuhail.samt.ui.components.FrameIconButton
import com.zaidsuhail.samt.ui.components.GoldButton
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.Jadwal
import com.zaidsuhail.samt.ui.components.LineButton
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private enum class Target { SUN, MOON }

private data class Sky(val az: Double, val el: Double, val up: Boolean)

@Composable
fun SkyFixScreen(vm: SamtViewModel, onDone: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val place by vm.place.collectAsState()
    val hs by vm.heading.state.collectAsState()
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val sun = remember(now, place.lat, place.lon) {
        val p = SunCalc.position(now, place.lat, place.lon)
        val el = p.altitude + SunCalc.refraction(p.altitude)
        Sky(p.azimuth, el, el > 2.0)
    }
    val moonPos = remember(now, place.lat, place.lon) { MoonCalc.position(now, place.lat, place.lon) }
    val moon = remember(moonPos) {
        val el = moonPos.altitude + SunCalc.refraction(moonPos.altitude)
        Sky(moonPos.azimuth, el, el > 2.0 && moonPos.illumination > 0.08)
    }
    var target by remember { mutableStateOf(if (sun.up) Target.SUN else Target.MOON) }
    val sky = if (target == Target.SUN) sun else moon
    var result by remember { mutableStateOf<String?>(null) }
    var degPerPx by remember { mutableFloatStateOf(0f) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted && place.ready) {
            CameraPreview(onScale = { degPerPx = it })
            Reticle(degPerPx)
        }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.background(Brush.verticalGradient(listOf(Palette.InkDeep, Palette.InkDeep.copy(alpha = 0f))))) {
                Header(
                    ArtData.titleSky, "الشمس والقمر", "SKY FIX · CHECK THE COMPASS",
                    left = { FrameIconButton("back", "Back", onBack) },
                )
            }
            Spacer(Modifier.weight(1f))
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Palette.InkDeep.copy(alpha = 0f), Palette.InkDeep.copy(alpha = 0.92f), Palette.InkDeep)))
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when {
                    !place.ready -> Text("Waiting for your location.", style = Type.body)
                    !granted -> {
                        Text("Samt needs the camera to see the sun or the moon. Nothing is saved or sent.", style = Type.body, textAlign = TextAlign.Center)
                        GoldButton("Allow camera", { ask.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth(), icon = "camera")
                    }
                    result != null -> {
                        Jadwal(Modifier.fillMaxWidth()) { Text(result!!, style = Type.body) }
                        GoldButton("See the Qibla", onDone, Modifier.fillMaxWidth(), icon = "qibla")
                    }
                    !sun.up && !moon.up -> {
                        Text(
                            "The sun and the moon are both below the horizon or too faint right now. Use the Room tab's gyro lock, or come back when one is up.",
                            style = Type.body,
                            textAlign = TextAlign.Center,
                        )
                    }
                    else -> {
                        if (sun.up && moon.up) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (t in Target.entries) {
                                    val label = if (t == Target.SUN) "Sun" else "Moon"
                                    if (t == target) {
                                        GoldButton(label, {}, Modifier.width(120.dp))
                                    } else {
                                        LineButton(label, { target = t }, Modifier.width(120.dp))
                                    }
                                }
                            }
                        }
                        val name = if (target == Target.SUN) "sun" else "moon"
                        val camEl = hs.cameraElevation
                        val dEl = sky.el - camEl
                        val dAz = Angles.norm180(sky.az - hs.cameraAzimuth)
                        val tooHigh = sky.el > 70.0
                        val levelOk = !camEl.isNaN() && abs(dEl) <= 3.0
                        Cartouche(Modifier.fillMaxWidth()) {
                            Text(
                                when {
                                    tooHigh -> "The $name is too high for this. Use the shadow check."
                                    camEl.isNaN() -> "Point the camera at the $name"
                                    abs(dEl) > 3.0 -> if (dEl > 0) "Aim higher, ${Angles.fmt(dEl, 0)}°" else "Aim lower, ${Angles.fmt(-dEl, 0)}°"
                                    abs(dAz) > 15.0 && hs.hold == null -> "The $name should be about ${Angles.fmt(abs(dAz), 0)}° to your ${if (dAz > 0) "right" else "left"}"
                                    else -> "Put the $name in the centre circle"
                                },
                                style = Type.value.copy(fontSize = 17.sp),
                                textAlign = TextAlign.Center,
                            )
                        }
                        Text(
                            "The $name is at ${Angles.fmt(sky.az, 1)}° (${Angles.compassName(sky.az).lowercase()}), ${Angles.fmt(sky.el, 1)}° up.",
                            style = Type.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                        GoldButton(
                            "Lock on the $name",
                            {
                                val src = if (target == Target.SUN) HoldSource.SUN else HoldSource.MOON
                                val c = vm.heading.holdFromSky(sky.az, src, System.currentTimeMillis())
                                result = when {
                                    c == null -> "The gyroscope is not ready yet. Try again in a moment."
                                    else -> "Locked on the $name. Your compass was ${Angles.fmt(abs(c), 1)}° off" +
                                        (if (abs(c) >= 0.05) ", now corrected" else "") +
                                        ". The gyroscope holds the true direction, so metal nearby no longer matters. Set it again after about ten minutes."
                                }
                            },
                            Modifier.fillMaxWidth(),
                            icon = "lock",
                            enabled = !tooHigh && levelOk && vm.heading.canHold,
                        )
                        if (!vm.heading.canHold) Text("This phone has no gyroscope, so a sky fix cannot be held.", style = Type.caption)
                        if (target == Target.SUN) {
                            Text("Never look straight at the sun. Look at the screen.", style = Type.caption.copy(color = Palette.Gold))
                        }
                    }
                }
            }
        }
    }
}

/** Crosshair in the middle of the picture, which is where the camera points. Rings show 1° and 3° when the lens is known. */
@Composable
private fun Reticle(degPerPx: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2, size.height / 2)
        val r1 = if (degPerPx > 0f) (1.0f / degPerPx) else 26.dp.toPx()
        val r3 = if (degPerPx > 0f) (3.0f / degPerPx) else 60.dp.toPx()
        val shadow = Color.Black.copy(alpha = 0.55f)
        for ((col, w) in listOf(shadow to 3.2.dp.toPx(), Palette.GoldPale to 1.4.dp.toPx())) {
            drawCircle(col, r1, c, style = Stroke(w))
            drawCircle(col, r3, c, style = Stroke(w * 0.8f))
            for (k in 0 until 4) {
                val a = Math.toRadians(k * 90.0)
                val s = Offset((sin(a)).toFloat(), (-cos(a)).toFloat())
                drawLine(col, c + s * (r3 + 6.dp.toPx()), c + s * (r3 + 30.dp.toPx()), w, cap = StrokeCap.Round)
                drawLine(col, c + s * (r1 + 3.dp.toPx()), c + s * (r3 - 3.dp.toPx()), w * 0.6f, cap = StrokeCap.Round)
            }
        }
        drawCircle(Palette.GoldBright, 1.8.dp.toPx(), c)
    }
}

/** Back camera preview, filling the screen with its centre on the camera's axis. Reports degrees per pixel at the centre. */
@Composable
private fun CameraPreview(onScale: (Float) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener(
            {
                try {
                    val p = future.get()
                    provider = p
                    val preview = Preview.Builder().build()
                    preview.setSurfaceProvider(view.surfaceProvider)
                    p.unbindAll()
                    val camera = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                    view.post { onScale(degreesPerPixel(camera, preview, view.width, view.height)) }
                } catch (e: Exception) {
                    // No back camera, or it is busy: the screen still shows the guide text.
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose { provider?.unbindAll() }
    }
    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
}

/**
 * Angle covered by one screen pixel at the centre of the preview, from the lens focal length and the sensor size.
 * Returns 0 when the phone does not report them; the crosshair then uses a fixed size.
 */
@OptIn(ExperimentalCamera2Interop::class)
private fun degreesPerPixel(camera: Camera, preview: Preview, viewW: Int, viewH: Int): Float {
    if (viewW <= 0 || viewH <= 0) return 0f
    val deg = try {
        val info = Camera2CameraInfo.from(camera.cameraInfo)
        val focal = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return 0f
        val phys = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return 0f
        val pixels = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE) ?: return 0f
        val active = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return 0f
        val res = preview.resolutionInfo ?: return 0f
        val rot = res.rotationDegrees
        val crop = res.cropRect
        val streamW = if (crop.width() > 0) crop.width() else res.resolution.width
        val streamH = if (crop.height() > 0) crop.height() else res.resolution.height
        // The stream covers the largest centred part of the active sensor area with the stream's shape.
        val mmPerSensorPx = phys.width / pixels.width
        val streamAspect = streamW.toFloat() / streamH
        val activeAspect = active.width().toFloat() / active.height()
        val usedSensorW = if (streamAspect >= activeAspect) active.width().toFloat() else active.height() * streamAspect
        val mmPerStreamPx = usedSensorW * mmPerSensorPx / streamW
        // On screen the stream is turned upright, then scaled to fill the view.
        val (uprightW, uprightH) = if (rot % 180 == 0) streamW to streamH else streamH to streamW
        val scale = max(viewW.toFloat() / uprightW, viewH.toFloat() / uprightH)
        val mmPerViewPx = mmPerStreamPx / scale
        Math.toDegrees(atan((mmPerViewPx / focal).toDouble())).toFloat()
    } catch (e: Exception) {
        0f
    }
    return if (deg.isNaN() || deg <= 0f || deg > 1f) 0f else deg
}
