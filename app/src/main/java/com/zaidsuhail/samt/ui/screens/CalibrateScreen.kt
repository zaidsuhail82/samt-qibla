package com.zaidsuhail.samt.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.SphereFit
import com.zaidsuhail.samt.sensors.CalibrationTracker
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.FrameIconButton
import com.zaidsuhail.samt.ui.components.GoldButton
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.InfoRow
import com.zaidsuhail.samt.ui.components.Jadwal
import com.zaidsuhail.samt.ui.components.SmallCaps
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun CalibrateScreen(vm: SamtViewModel, onBack: () -> Unit) {
    val place by vm.place.collectAsState()
    DisposableEffect(Unit) {
        vm.heading.setCalibrating(true)
        onDispose { vm.heading.setCalibrating(false) }
    }

    var coverage by remember { mutableDoubleStateOf(0.0) }
    var cells by remember { mutableStateOf(BooleanArray(CalibrationTracker.BANDS * CalibrationTracker.SECTORS)) }
    var hs by remember { mutableStateOf(vm.heading.state.value) }
    var sphere by remember { mutableStateOf<SphereFit.Result?>(null) }
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            val c = vm.heading.calibration
            coverage = c.coverage
            cells = c.covered()
            hs = vm.heading.state.value
            if (tick++ % 8 == 0 && coverage >= 0.6) sphere = c.fit()
            delay(150)
        }
    }

    val expectedUt = place.field?.f?.div(1000.0)
    val expectedDip = place.field?.inclination
    val fieldOk = expectedUt != null && !hs.fieldUt.isNaN() && abs(hs.fieldUt - expectedUt) / expectedUt < 0.08
    val dipOk = expectedDip != null && !hs.dipDeg.isNaN() && abs(hs.dipDeg - expectedDip) < 4.0
    val statusOk = hs.magAccuracy >= 2
    val done = coverage >= 0.85 && statusOk

    Column(Modifier.fillMaxSize()) {
        Header(
            ArtData.titleCalibrate, "المعايرة", "CALIBRATE · FIGURE OF EIGHT",
            left = { FrameIconButton("back", "Back", onBack) },
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Hold the phone and draw a large figure of eight in the air, turning it over as you go, so every side faces the ground once. Keep going until the ring is full.",
                style = Type.bodySmall,
                textAlign = TextAlign.Center,
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 340.dp)
                    .aspectRatio(1f)
                    .semantics { contentDescription = "${(coverage * 100).roundToInt()} percent of directions covered" },
                contentAlignment = Alignment.Center,
            ) {
                CoverageRose(cells, done)
                FigureEight()
            }
            Text(
                when {
                    done -> "Calibrated"
                    coverage >= 0.85 -> "Nearly there. A few more slow turns."
                    else -> "${(coverage * 100).roundToInt()}% of directions seen"
                },
                style = Type.title.copy(color = if (done) Palette.Green else Palette.Gold, fontSize = 22.sp),
            )

            Jadwal(Modifier.fillMaxWidth()) {
                SmallCaps("Checks")
                Spacer(Modifier.height(4.dp))
                InfoRow(
                    "Phone's compass status",
                    when (hs.magAccuracy) {
                        3 -> "High"
                        2 -> "Medium"
                        1 -> "Low"
                        0 -> "Unreliable"
                        else -> "Unknown"
                    },
                    dot = if (hs.magAccuracy < 0) null else if (statusOk) Palette.Green else Palette.Gold,
                )
                InfoRow(
                    "Field strength",
                    if (hs.fieldUt.isNaN()) "—" else "${Angles.fmt(hs.fieldUt, 1)} µT" + (expectedUt?.let { " · expected ${Angles.fmt(it, 1)}" } ?: ""),
                    dot = if (hs.fieldUt.isNaN() || expectedUt == null) null else if (fieldOk) Palette.Green else Palette.Red,
                )
                InfoRow(
                    "Dip angle",
                    if (hs.dipDeg.isNaN()) "—" else "${Angles.fmt(hs.dipDeg, 1)}°" + (expectedDip?.let { " · expected ${Angles.fmt(it, 1)}°" } ?: ""),
                    dot = if (hs.dipDeg.isNaN() || expectedDip == null) null else if (dipOk) Palette.Green else Palette.Red,
                    last = sphere == null,
                )
                sphere?.let { s ->
                    val ok = expectedUt != null && abs(s.radius - expectedUt) / expectedUt < 0.08
                    InfoRow(
                        "Field seen from all sides",
                        "${Angles.fmt(s.radius, 1)} µT · ±${Angles.fmt(s.rmsError, 1)}",
                        dot = if (expectedUt == null) null else if (ok) Palette.Green else Palette.Gold,
                        last = true,
                    )
                }
            }
            if (!fieldOk && expectedUt != null && !hs.fieldUt.isNaN()) {
                Text(
                    "The field doesn't match the Earth's yet. Keep turning the phone through every side. If it stays off, steel or electronics close by may be bending it.",
                    style = Type.bodySmall.copy(color = Palette.Red),
                    textAlign = TextAlign.Center,
                )
            }
            Jadwal(Modifier.fillMaxWidth()) {
                SmallCaps("Keep away from")
                Spacer(Modifier.height(4.dp))
                Text(
                    "Magnetic phone cases and wallet clasps, car mounts, laptops, speakers and headphones, steel desks, railings and cars. " +
                        "Indoors, steel in the walls and floor can pull the compass by many degrees: the Sun and Room tabs work without it.",
                    style = Type.bodySmall,
                )
            }
            GoldButton(if (done) "Done" else "Finish", onBack, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** 4 rings × 8 sectors: each cell lights up once the field has been seen from that side of the phone. */
@Composable
private fun CoverageRose(cells: BooleanArray, done: Boolean) {
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2, size.height / 2)
        val outer = size.minDimension / 2 - 4.dp.toPx()
        val inner = outer * 0.56f
        val ring = (outer - inner) / CalibrationTracker.BANDS
        val lit = if (done) Palette.Green else Palette.Gold
        for (band in 0 until CalibrationTracker.BANDS) {
            val r0 = inner + band * ring + 1.5.dp.toPx()
            val r1 = inner + (band + 1) * ring - 1.5.dp.toPx()
            val mid = (r0 + r1) / 2
            for (s in 0 until CalibrationTracker.SECTORS) {
                val on = cells[band * CalibrationTracker.SECTORS + s]
                val start = -90f + s * 45f + 2f
                drawArc(
                    color = if (on) lit.copy(alpha = 0.85f) else Palette.Gold.copy(alpha = 0.10f),
                    startAngle = start,
                    sweepAngle = 41f,
                    useCenter = false,
                    topLeft = Offset(c.x - mid, c.y - mid),
                    size = Size(2 * mid, 2 * mid),
                    style = Stroke(width = r1 - r0, cap = StrokeCap.Butt),
                )
            }
        }
        drawCircle(Palette.Gold, outer + 2.dp.toPx(), c, style = Stroke(1.2.dp.toPx()))
        drawCircle(Palette.Gold.copy(alpha = 0.5f), inner - 1.dp.toPx(), c, style = Stroke(1.dp.toPx()))
        for (k in 0 until 72) {
            val a = Math.toRadians(k * 5.0)
            val r1 = outer + 2.dp.toPx()
            val r2 = r1 + (if (k % 9 == 0) 4.dp.toPx() else 2.dp.toPx())
            drawLine(
                Palette.Gold.copy(alpha = 0.6f),
                Offset(c.x + (r1 * sin(a)).toFloat(), c.y - (r1 * cos(a)).toFloat()),
                Offset(c.x + (r2 * sin(a)).toFloat(), c.y - (r2 * cos(a)).toFloat()),
                1f,
            )
        }
    }
}

/** A phone tracing a lemniscate, turning over as it goes. */
@Composable
private fun FigureEight() {
    val t by rememberInfiniteTransition(label = "eight").animateFloat(
        0f,
        (2 * PI).toFloat(),
        infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
        label = "t",
    )
    Canvas(
        Modifier
            .fillMaxSize(0.5f),
    ) {
        val c = Offset(size.width / 2, size.height / 2)
        val a = size.width * 0.46f
        fun at(u: Double): Offset {
            val d = 1 + sin(u) * sin(u)
            return Offset(c.x + (a * cos(u) / d).toFloat(), c.y + (a * sin(u) * cos(u) / d).toFloat())
        }
        val path = Path()
        var k = 0
        while (k <= 120) {
            val p = at(k / 120.0 * 2 * PI)
            if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            k++
        }
        drawPath(path, Palette.Gold.copy(alpha = 0.45f), style = Stroke(1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 7f))))
        val u = t.toDouble()
        val p = at(u)
        val q = at(u + 0.02)
        val heading = Math.toDegrees(atan2((q.y - p.y).toDouble(), (q.x - p.x).toDouble())).toFloat() + 90f
        val flip = cos(2 * u).toFloat()
        val w = 15.dp.toPx() * (0.25f + 0.75f * abs(flip))
        val h = 27.dp.toPx()
        withTransform({ rotate(heading, pivot = p) }) {
            drawRoundRect(
                if (flip >= 0) Palette.Gold else Palette.GoldDark,
                topLeft = Offset(p.x - w / 2, p.y - h / 2),
                size = Size(w, h),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
            drawRoundRect(
                Palette.InkDeep,
                topLeft = Offset(p.x - w / 2 + 1.5.dp.toPx() * abs(flip), p.y - h / 2 + 3.dp.toPx()),
                size = Size((w - 3.dp.toPx() * abs(flip)).coerceAtLeast(0f), h - 6.dp.toPx()),
                cornerRadius = CornerRadius(1.5.dp.toPx()),
            )
        }
    }
}
