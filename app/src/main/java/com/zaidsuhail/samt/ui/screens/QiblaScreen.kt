package com.zaidsuhail.samt.ui.screens

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.Source
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.NeedleSpring
import com.zaidsuhail.samt.sensors.HoldSource
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.Cartouche
import com.zaidsuhail.samt.ui.components.Dot
import com.zaidsuhail.samt.ui.components.FrameIconButton
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.Jadwal
import com.zaidsuhail.samt.ui.components.LineIcon
import com.zaidsuhail.samt.ui.components.NoticeLine
import com.zaidsuhail.samt.ui.components.rememberFieldOff
import com.zaidsuhail.samt.ui.components.SmallCaps
import com.zaidsuhail.samt.ui.dial.AstrolabeInstrument
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun QiblaScreen(
    vm: SamtViewModel,
    onDetails: () -> Unit,
    onCalibrate: () -> Unit,
    onAtlas: () -> Unit,
    onSun: () -> Unit,
    askLocation: () -> Unit,
) {
    val place by vm.place.collectAsState()
    val hs by vm.heading.state.collectAsState()
    val loc by vm.location.state.collectAsState()
    val qibla = place.qibla?.bearing
    val view = LocalView.current

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Needle physics: the drawn heading follows the measured one like a liquid-filled compass.
    // Everything that changes every frame stays out of composition, so only the dial redraws.
    val spring = remember { NeedleSpring() }
    var display by remember { mutableFloatStateOf(Float.NaN) }
    var turnDeg by remember { mutableIntStateOf(-1) }
    var turnRight by remember { mutableStateOf(true) }
    var aligned by remember { mutableStateOf(false) }
    val qiblaNow = rememberUpdatedState(qibla)
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                val dt = if (last == 0L) 1.0 / 60 else (t - last) / 1e9
                last = t
                val target = vm.heading.state.value.heading
                if (!target.isNaN()) display = spring.step(target, dt).toFloat()
                val q = qiblaNow.value
                if (q != null && !display.isNaN()) {
                    val rel = Angles.norm180(q - display)
                    val a = abs(rel)
                    val td = a.roundToInt()
                    if (td != turnDeg) turnDeg = td
                    if ((rel > 0) != turnRight) turnRight = rel > 0
                    if (!aligned && a < 1.0) {
                        aligned = true
                        if (vm.prefs.hapticsOn) {
                            view.performHapticFeedback(
                                if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
                            )
                        }
                    } else if (aligned && a > 2.0) {
                        aligned = false
                    }
                } else if (turnDeg != -1) {
                    turnDeg = -1
                }
            }
        }
    }

    // Checks on the compass. A warning shows only for a large, lasting difference from the Earth's field,
    // or when the phone itself says its compass is unreliable.
    val holding = hs.hold != null
    val fieldOff = rememberFieldOff(place, hs)
    val uncalibrated = !holding && hs.magAccuracy == 0
    val disturbed = !holding && fieldOff

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(holding) {
        while (holding) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Header(
            ArtData.titleQibla, "سمت القبلة", "SAMT AL-QIBLA",
            left = { FrameIconButton("eight", "Calibrate the compass", onCalibrate) },
            right = { FrameIconButton("seal", "Accuracy and details", onDetails) },
        )
        // One short notice at most, in a slot that is always there, so the compass keeps its size.
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = 18.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            val h = hs.hold
            when {
                !hs.available -> NoticeLine(Palette.Red, "No compass in this phone. Use the Sun tab.", "Sun", onSun)
                !place.ready && !loc.permission -> NoticeLine(Palette.Gold, "Allow location to find your Qibla", "Allow", askLocation)
                !place.ready -> NoticeLine(Palette.Gold, "Waiting for GPS", "Atlas", onAtlas)
                h != null -> {
                    val mins = ((now - h.sinceMs) / 60_000).toInt()
                    val from = when (h.source) {
                        HoldSource.COMPASS -> "compass"
                        HoldSource.SUN -> "sun"
                        HoldSource.MOON -> "moon"
                        HoldSource.SHADOW -> "shadow"
                    }
                    val age = if (mins < 1) "now" else "$mins min"
                    NoticeLine(
                        if (mins >= 10) Palette.Gold else Palette.Green,
                        if (mins >= 10) "Gyro hold from the $from, $age: set it again" else "Gyro hold from the $from, $age",
                        "Compass",
                        { vm.heading.releaseHold() },
                    )
                }
                uncalibrated -> NoticeLine(Palette.Gold, "Compass needs calibrating", "Calibrate", onCalibrate)
                disturbed -> NoticeLine(Palette.Red, "Compass may be off here", "Calibrate", onCalibrate)
            }
        }

        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            // The compass is the main thing: as wide as the screen allows, leaving room for the lines below it.
            val dialW = min(maxWidth - 16.dp, (maxHeight - 150.dp) / 1.115f).coerceAtLeast(180.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AstrolabeInstrument(
                    qibla = qibla,
                    rotationDeg = { if (display.isNaN()) 0f else -display },
                    aligned = aligned,
                    disturbed = disturbed,
                    description = when {
                        qibla == null -> "Compass"
                        turnDeg < 0 -> "Qibla at ${Angles.fmt(qibla, 1)} degrees"
                        aligned -> "Facing the Qibla"
                        else -> "Turn $turnDeg degrees ${if (turnRight) "right" else "left"}"
                    },
                    modifier = Modifier.width(dialW),
                )
                Spacer(Modifier.height(8.dp))
                Cartouche(Modifier.width(300.dp)) {
                    when {
                        qibla == null -> Text("Finding your location", style = Type.value)
                        turnDeg < 0 -> Text("Hold the phone flat", style = Type.value)
                        aligned -> {
                            Dot(Palette.Green, 9.dp)
                            Text("Facing the Qibla", style = Type.value)
                            Text("مستقبل القبلة", style = Type.arabic.copy(fontSize = 14.sp))
                        }
                        else -> {
                            if (!turnRight) LineIcon("left", Palette.Gold, 18.dp, 2f)
                            Text(
                                buildTurnText(turnDeg, turnRight),
                                style = Type.value.copy(fontSize = 22.sp),
                            )
                            if (turnRight) LineIcon("right", Palette.Gold, 18.dp, 2f)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SmallCaps("Qibla · from true north")
                Text(
                    if (qibla == null) "—" else "${Angles.fmt(qibla, 2)}°",
                    style = Type.bigNumber.copy(fontSize = 42.sp, lineHeight = 44.sp),
                    modifier = Modifier.clickable(role = Role.Button, onClick = onDetails),
                )
                if (qibla != null) Text(Angles.fromEastWest(qibla), style = Type.bodySmall, textAlign = TextAlign.Center)
            }
        }

        if (place.ready) {
            Jadwal(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 8.dp),
                padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineIcon("pin", Palette.Gold, 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(place.displayName ?: "${Angles.latDec(place.lat, 4)}, ${Angles.lonDec(place.lon, 4)}", style = Type.body.copy(fontSize = 16.sp))
                        val note = when (place.source) {
                            Source.CHOSEN -> "Chosen place"
                            Source.SAVED -> "Last saved location"
                            Source.NETWORK -> "Approximate location"
                            else -> null
                        }
                        if (note != null) Text(note, style = Type.caption)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "${Angles.group((place.qibla?.distanceM ?: 0.0) / 1000.0, 0)} km",
                            style = Type.value.copy(fontFamily = Fonts.Display, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = Palette.Gold),
                        )
                        Text("to the Kaaba", style = Type.caption)
                    }
                }
            }
        } else {
            Box(Modifier.height(8.dp))
        }
    }
}

private fun buildTurnText(deg: Int, right: Boolean): String = "Turn $deg° ${if (right) "right" else "left"}"
