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
import com.zaidsuhail.samt.ui.components.Notice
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

    // Checks on the compass, shown only when something is wrong. The measured field is compared with the World
    // Magnetic Model for this place. When it is off, the sensor may need calibrating, or steel or electronics
    // nearby may be bending the field: either way the compass can't be trusted until it matches again.
    val expectedF = place.field?.f?.div(1000.0)
    val expectedDip = place.field?.inclination
    val fieldDev = if (expectedF != null && !hs.fieldUt.isNaN()) abs(hs.fieldUt - expectedF) / expectedF else 0.0
    val dipDev = if (expectedDip != null && !hs.dipDeg.isNaN()) abs(hs.dipDeg - expectedDip) else 0.0
    val holding = hs.hold != null
    val fieldBad = fieldDev > 0.15 || dipDev > 6.0
    val fieldGood = fieldDev < 0.10 && dipDev < 4.0
    // Wait a moment before warning, and before clearing, so a brief wobble doesn't flash a notice.
    var fieldOff by remember { mutableStateOf(false) }
    LaunchedEffect(fieldBad, fieldGood) {
        if (fieldBad && !fieldOff) {
            delay(2500)
            fieldOff = true
        } else if (fieldGood && fieldOff) {
            delay(1500)
            fieldOff = false
        }
    }
    val uncalibrated = !holding && hs.magAccuracy in 0..1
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
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when {
                !hs.available -> Notice(Palette.Red, "This phone has no compass sensor. Use the Sun or Room tab.")
                !place.ready && !loc.permission -> Notice(Palette.Gold, "Allow location so the Qibla is worked out for where you are.", "Allow", askLocation)
                !place.ready -> Notice(Palette.Gold, "Waiting for GPS. Or pick your town from the atlas.", "Atlas", onAtlas)
                uncalibrated -> Notice(Palette.Gold, "The compass needs calibrating. Wave the phone in a figure of eight.", "Calibrate", onCalibrate)
                disturbed -> Notice(
                    Palette.Red,
                    "The magnetic field here doesn't match the Earth's, so the compass may be off. Calibrate it, or use the Sun tab.",
                    "Calibrate",
                    onCalibrate,
                )
            }
            hs.hold?.let { h ->
                val mins = ((now - h.sinceMs) / 60_000).toInt()
                val from = when (h.source) {
                    HoldSource.COMPASS -> "the compass"
                    HoldSource.SUN -> "the sun"
                    HoldSource.MOON -> "the moon"
                    HoldSource.SHADOW -> "a shadow"
                }
                val age = if (mins < 1) "just now" else "$mins min ago"
                Notice(
                    if (mins >= 10) Palette.Gold else Palette.Green,
                    "Held by the gyroscope, set from $from $age." + if (mins >= 10) " Set it again for best accuracy." else "",
                    "Compass",
                    { vm.heading.releaseHold() },
                )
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
