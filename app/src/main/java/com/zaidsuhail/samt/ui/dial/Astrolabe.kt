package com.zaidsuhail.samt.ui.dial

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zaidsuhail.samt.ui.art.Art
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.drawKaaba
import com.zaidsuhail.samt.ui.components.pathOf
import com.zaidsuhail.samt.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The astrolabe compass. Drawn in "dial units" (-180..180) and scaled to fit.
 * The engraved plate turns with the phone so its north mark points to true north; the alidade (pointer)
 * marks the Qibla bearing on it. Face the Qibla by turning until the alidade meets the kursi at the top.
 */
@Composable
fun AstrolabeInstrument(
    qibla: Double?,
    rotationDeg: () -> Float,
    aligned: Boolean,
    disturbed: Boolean,
    description: String,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val w = maxWidth
        val kursiW = w * 0.364f
        val kursiH = w * 0.2f
        val lift = w * 0.115f
        Box(Modifier.size(w, w + lift).semantics { contentDescription = description }) {
            Box(
                Modifier
                    .size(w, w)
                    .offset(y = lift),
            ) {
                DialFace(qibla, rotationDeg, disturbed)
            }
            Kursi(
                aligned,
                Modifier
                    .size(kursiW, kursiH)
                    .align(Alignment.TopCenter),
            )
        }
    }
}

private class DialPaths(
    val rim: Map<Int, Path>,
    val cardinal: Map<Int, Path>,
    val latin: Map<Int, Path>,
    val degrees: Map<Int, Path>,
    val blade: Path,
    val tail: Path,
    val tip: Path,
    val star: Path,
    val north: Path,
)

private fun buildPaths(): DialPaths {
    val blade = Path().apply {
        moveTo(0f, -84f); lineTo(5.6f, -71f); lineTo(3.3f, -26f); lineTo(0f, -19f); lineTo(-3.3f, -26f); lineTo(-5.6f, -71f); close()
    }
    val tail = Path().apply {
        moveTo(0f, 19f); lineTo(3f, 25f); lineTo(2.2f, 56f); lineTo(0f, 63f); lineTo(-2.2f, 56f); lineTo(-3f, 25f); close()
    }
    val tip = Path().apply { moveTo(0f, -139f); lineTo(3.6f, -144.5f); lineTo(-3.6f, -144.5f); close() }
    val sq = 78f / sqrt(2f)
    val star = Path().apply {
        moveTo(0f, -78f); lineTo(78f, 0f); lineTo(0f, 78f); lineTo(-78f, 0f); close()
        moveTo(-sq, -sq); lineTo(sq, -sq); lineTo(sq, sq); lineTo(-sq, sq); close()
    }
    val north = Path().apply { moveTo(0f, -168f); lineTo(3.2f, -159f); lineTo(0f, -150.5f); lineTo(-3.2f, -159f); close() }
    return DialPaths(
        rim = ArtData.rimNumerals.mapValues { pathOf(it.value.d) },
        cardinal = ArtData.cardinalArabic.mapValues { pathOf(it.value.d) },
        latin = ArtData.cardinalLatin.mapValues { pathOf(it.value.d) },
        degrees = ArtData.degreeNumbers.mapValues { pathOf(it.value.d) },
        blade = blade, tail = tail, tip = tip, star = star, north = north,
    )
}

@Composable
private fun DialFace(qibla: Double?, rotationDeg: () -> Float, disturbed: Boolean) {
    val paths = remember { buildPaths() }
    Box(Modifier.fillMaxSize()) {
        // Fixed: brass limb and lapis plate. The light on the metal does not turn with the dial.
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension / 360f
            val c = Offset(size.width / 2, size.height / 2)
            withTransform({
                translate(c.x, c.y)
                scale(s, s, pivot = Offset.Zero)
            }) { drawLimbAndPlate() }
        }
        // Turning: engraving, numerals and the alidade.
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = rotationDeg()
                    alpha = if (disturbed) 0.6f else 1f
                },
        ) {
            val s = size.minDimension / 360f
            val c = Offset(size.width / 2, size.height / 2)
            withTransform({
                translate(c.x, c.y)
                scale(s, s, pivot = Offset.Zero)
            }) { drawEngraving(paths, qibla?.toFloat()) }
        }
        // The Kaaba stays upright at the tip of the alidade.
        if (qibla != null) {
            Canvas(Modifier.fillMaxSize()) {
                val s = size.minDimension / 360f
                val c = Offset(size.width / 2, size.height / 2)
                val a = Math.toRadians(qibla + rotationDeg())
                val p = Offset(c.x + (KAABA_RADIUS * s * sin(a)).toFloat(), c.y - (KAABA_RADIUS * s * cos(a)).toFloat())
                drawKaaba(p, KAABA_SIZE * s)
            }
        }
        // Fixed glass, hairline and centre pin.
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension / 360f
            val c = Offset(size.width / 2, size.height / 2)
            withTransform({
                translate(c.x, c.y)
                scale(s, s, pivot = Offset.Zero)
            }) { drawGlass(disturbed) }
        }
    }
}

private fun DrawScope.drawLimbAndPlate() {
    drawCircle(Color.Black.copy(alpha = 0.45f), 178f, Offset(0f, 8f))
    withTransform({ rotate(110f, pivot = Offset.Zero) }) {
        drawCircle(
            brush = Brush.sweepGradient(
                0f to Color(0xFF7B5B22), 0.07f to Color(0xFFD8B567), 0.13f to Color(0xFFF6E3A6), 0.21f to Color(0xFFB48A3A),
                0.29f to Color(0xFF8C6A2B), 0.39f to Color(0xFFE2C276), 0.45f to Color(0xFFFFF0C2), 0.52f to Color(0xFFC49A45),
                0.61f to Color(0xFF7E5E24), 0.71f to Color(0xFFCFAA5C), 0.79f to Color(0xFFF1D896), 0.88f to Color(0xFFA07A33),
                1f to Color(0xFF7B5B22),
                center = Offset.Zero,
            ),
            radius = 155.75f,
            center = Offset.Zero,
            style = Stroke(41.5f),
        )
    }
    drawCircle(Color(0xFF281A04), 176.6f, Offset.Zero, style = Stroke(1.2f))
    drawCircle(Color(0x59FFF0C8), 175.2f, Offset.Zero, style = Stroke(0.8f))
    drawCircle(
        // Indigo plate by night, ivory plate by day, so the engraving in the theme's ink always shows.
        if (Palette.dark) {
            Brush.radialGradient(
                0f to Color(0xFF213166), 0.52f to Color(0xFF15224C), 1f to Color(0xFF0B1432),
                center = Offset(0f, -27f), radius = 160f,
            )
        } else {
            Brush.radialGradient(
                0f to Color(0xFFFBF6EA), 0.52f to Color(0xFFF1E7CF), 1f to Color(0xFFE0D1AE),
                center = Offset(0f, -27f), radius = 160f,
            )
        },
        135f, Offset.Zero,
    )
    drawCircle(
        Brush.radialGradient(0.82f to Color.Transparent, 1f to Color.Black.copy(alpha = if (Palette.dark) 0.7f else 0.25f), center = Offset.Zero, radius = 135f),
        135f, Offset.Zero,
    )
    drawCircle(Color(0xFF1E1402), 135f, Offset.Zero, style = Stroke(1.2f))
}

// Where the Kaaba sits on the alidade, and how big it is, in dial units (the dial is 360 across).
private const val KAABA_RADIUS = 104f
private const val KAABA_SIZE = 38f

// Lettering is drawn larger than it was shaped, so it reads easily on a phone.
private const val RIM_SCALE = 1.4f
private const val DEGREE_SCALE = 1.4f
private const val KUFIC_SCALE = 1.3f
private const val LATIN_SCALE = 1.35f

/** Draws a shaped word or numeral centred at [radius] on the line at [angle], turned to follow the circle. */
private fun DrawScope.drawArtAt(path: Path, art: Art, angle: Float, radius: Float, color: Color, scale: Float = 1f) {
    val cx = (art.x0 + art.x1) / 2f
    val cy = (art.y0 + art.y1) / 2f
    withTransform({
        rotate(angle, pivot = Offset.Zero)
        translate(0f, -radius)
        scale(scale, scale, pivot = Offset.Zero)
        translate(-cx, -cy)
    }) { drawPath(path, color) }
}

/** True when a label at [angle] would sit under the Kaaba or the alidade, [clear] degrees either side. */
private fun underKaaba(angle: Int, qibla: Float?, clear: Float): Boolean =
    qibla != null && abs(((angle - qibla) % 360f + 540f) % 360f - 180f) < clear

private fun DrawScope.drawEngraving(p: DialPaths, qibla: Float?) {
    val eng = Palette.Engrave
    for ((r, w) in listOf(175.4f to 1.1f, 171.2f to 0.6f, 168.6f to 0.8f, 149.6f to 0.9f, 137.4f to 0.7f)) {
        drawCircle(eng, r, Offset.Zero, style = Stroke(w))
    }
    for (d in 0 until 360) {
        val (r0, w) = when {
            d % 10 == 0 -> 139f to 1.25f
            d % 5 == 0 -> 141.8f to 0.9f
            else -> 145f to 0.55f
        }
        val a = Math.toRadians(d.toDouble())
        val sx = sin(a).toFloat()
        val cy = -cos(a).toFloat()
        drawLine(
            eng.copy(alpha = if (d % 5 == 0) 1f else 0.85f),
            Offset(sx * r0, cy * r0),
            Offset(sx * 149.4f, cy * 149.4f),
            strokeWidth = w,
        )
    }
    // Arabic numerals on the rim, every 10 degrees
    for ((d, art) in ArtData.rimNumerals) drawArtAt(p.rim.getValue(d), art, d.toFloat(), 158.6f, eng, RIM_SCALE)
    drawPath(p.north, eng)

    // Engraved lines on the lapis plate
    val gold = Palette.Gold
    drawCircle(gold.copy(alpha = 0.55f), 131.5f, Offset.Zero, style = Stroke(0.8f))
    drawCircle(gold.copy(alpha = 0.35f), 88f, Offset.Zero, style = Stroke(0.6f))
    drawCircle(gold.copy(alpha = 0.45f), 40f, Offset.Zero, style = Stroke(0.6f))
    drawPath(p.star, gold.copy(alpha = 0.5f), style = Stroke(0.8f))
    for (k in 0 until 24) {
        val a = Math.toRadians(k * 15.0)
        val sx = sin(a).toFloat()
        val cy = -cos(a).toFloat()
        drawLine(gold.copy(alpha = 0.2f), Offset(sx * 88f, cy * 88f), Offset(sx * 131.5f, cy * 131.5f), 0.5f)
    }
    for ((d, art) in ArtData.degreeNumbers) {
        if (!underKaaba(d, qibla, 15f)) drawArtAt(p.degrees.getValue(d), art, d.toFloat(), 121f, Palette.Text.copy(alpha = 0.85f), DEGREE_SCALE)
    }
    for ((d, art) in ArtData.cardinalArabic) {
        if (!underKaaba(d, qibla, 20f)) drawArtAt(p.cardinal.getValue(d), art, d.toFloat(), 118f, gold, KUFIC_SCALE)
    }
    for ((d, art) in ArtData.cardinalLatin) {
        if (!underKaaba(d, qibla, 16f)) drawArtAt(p.latin.getValue(d), art, d.toFloat(), 101f, Palette.Text, LATIN_SCALE)
    }

    // The alidade, pointing at the Qibla bearing
    if (qibla != null) {
        withTransform({ rotate(qibla, pivot = Offset.Zero) }) {
            val metal = Brush.horizontalGradient(
                listOf(Color(0xFF7B5B22), Color(0xFFF6E3A6), Color(0xFFC9A04E), Color(0xFF6E5220)),
                startX = -5.6f,
                endX = 5.6f,
            )
            drawPath(p.blade, metal)
            drawPath(p.blade, Color(0xFF4A3410), style = Stroke(0.7f))
            drawLine(Color(0xB34A3410), Offset(0f, -78f), Offset(0f, -27f), 0.6f)
            drawRect(metal, Offset(-9.5f, -60f), Size(19f, 3.4f))
            drawRect(Color(0xFF4A3410), Offset(-9.5f, -60f), Size(19f, 3.4f), style = Stroke(0.5f))
            drawPath(p.tail, Palette.Silver.copy(alpha = 0.7f))
            drawCircle(Palette.Ink, 2.6f, Offset(0f, 59f))
            drawCircle(Palette.Silver.copy(alpha = 0.8f), 2.6f, Offset(0f, 59f), style = Stroke(0.8f))
            drawLine(Palette.GoldBright, Offset(0f, -125f), Offset(0f, -138.5f), 1.6f, cap = StrokeCap.Round)
            drawPath(p.tip, Palette.GoldBright)
        }
    }
}

private fun DrawScope.drawGlass(disturbed: Boolean) {
    drawLine(
        Palette.Text.copy(alpha = 0.3f),
        Offset(0f, -134f),
        Offset(0f, -16f),
        0.8f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 3f)),
    )
    drawCircle(
        Brush.radialGradient(0f to Color.White.copy(alpha = 0.11f), 0.55f to Color.Transparent, center = Offset(-48f, -75f), radius = 190f),
        132f, Offset.Zero,
    )
    if (disturbed) {
        drawCircle(
            Palette.Red.copy(alpha = 0.9f), 178.5f, Offset.Zero,
            style = Stroke(2.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))),
        )
    }
    drawRoundRectPin()
}

private fun DrawScope.drawRoundRectPin() {
    drawRect(Color(0xFF8C6A2B), Offset(-15f, -2.6f), Size(30f, 5.2f))
    drawRect(Color(0xFF3B290C), Offset(-15f, -2.6f), Size(30f, 5.2f), style = Stroke(0.6f))
    drawCircle(Color(0xFF2A1D07), 11.5f, Offset.Zero)
    drawCircle(
        Brush.radialGradient(0f to Color(0xFFFFF2C6), 0.45f to Color(0xFFC9A04E), 1f to Color(0xFF5E4519), center = Offset(-2.5f, -3.5f), radius = 13f),
        9.6f, Offset.Zero,
    )
    drawCircle(Color(0xFF4A3410), 3.2f, Offset.Zero)
}

/** The kursi (throne) at the top of the astrolabe. It marks where you are facing and glows when aligned. */
@Composable
fun Kursi(aligned: Boolean, modifier: Modifier = Modifier) {
    val crown = remember {
        pathOf("M22 58 C29 47 31 39 40 35 C44 27 50 26 52.5 30.5 C55 24.5 57.2 21.5 60 20.5 C62.8 21.5 65 24.5 67.5 30.5 C70 26 76 27 80 35 C89 39 91 47 98 58 Z")
    }
    val lozenge = remember { pathOf("M60 66 L55 57 L60 52.5 L65 57 Z") }
    Canvas(modifier) {
        val s = size.width / 120f
        withTransform({ scale(s, s, pivot = Offset.Zero) }) {
            val metal = Brush.verticalGradient(listOf(Color(0xFFFBEBB8), Color(0xFFC9A04E), Color(0xFF7B5B22)), startY = 2f, endY = 60f)
            if (aligned) {
                drawCircle(Palette.GoldBright.copy(alpha = 0.35f), 34f, Offset(60f, 40f))
                drawCircle(Palette.GoldBright.copy(alpha = 0.18f), 46f, Offset(60f, 40f))
            }
            drawCircle(metal, 6.4f, Offset(60f, 9f), style = Stroke(2.6f))
            drawRect(metal, Offset(57.2f, 14.5f), Size(5.6f, 7f))
            drawPath(crown, metal)
            drawPath(crown, Color(0xFF4A3410), style = Stroke(0.8f))
            for (o in listOf(Offset(60f, 36.5f), Offset(64.4f, 41f), Offset(60f, 45.5f), Offset(55.6f, 41f))) {
                drawCircle(Palette.Ink, 3.1f, o)
            }
            if (aligned) drawCircle(Palette.Green, 2.6f, Offset(60f, 41f))
            drawPath(lozenge, Palette.GoldBright)
            drawPath(lozenge, Color(0xFF4A3410), style = Stroke(0.7f))
        }
    }
}
