package com.zaidsuhail.samt.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zaidsuhail.samt.ui.art.Art
import com.zaidsuhail.samt.ui.theme.Palette
import kotlin.math.cos
import kotlin.math.sin

fun pathOf(d: String): Path = PathParser().parsePathString(d).toPath()

/** Kufic calligraphy drawn from pre-shaped outlines, gilded. */
@Composable
fun Calligraphy(art: Art, height: Dp, description: String, modifier: Modifier = Modifier, color: Color? = null) {
    val path = remember(art) { pathOf(art.d) }
    val ratio = (art.width + 2f) / (art.height + 2f)
    val brush = remember(art) {
        Brush.verticalGradient(
            listOf(Color(0xFFF8E7B0), Color(0xFFE2C175), Color(0xFFB88D3B), Color(0xFF8C6A2B)),
            startY = art.y0,
            endY = art.y1,
        )
    }
    Canvas(
        modifier
            .height(height)
            .width(height * ratio)
            .semantics { contentDescription = description },
    ) {
        val s = size.height / (art.height + 2f)
        withTransform({
            scale(s, s, pivot = Offset.Zero)
            translate(-art.x0 + 1f, -art.y0 + 1f)
        }) {
            if (color != null) drawPath(path, color) else drawPath(path, brush)
        }
    }
}

/** The Kaaba: black cube, gold band (hizam) and door. Drawn in a 24 unit box centred on [center]. */
fun DrawScope.drawKaaba(center: Offset, sizePx: Float) {
    val k = sizePx / 24f
    fun poly(vararg p: Float): Path = Path().apply {
        moveTo(center.x + (p[0] - 12f) * k, center.y + (p[1] - 12.5f) * k)
        var i = 2
        while (i < p.size) {
            lineTo(center.x + (p[i] - 12f) * k, center.y + (p[i + 1] - 12.5f) * k)
            i += 2
        }
        close()
    }
    val top = poly(12f, 2f, 22f, 7f, 12f, 12f, 2f, 7f)
    drawPath(top, Color(0xFF2E2E35))
    drawPath(top, Palette.Gold.copy(alpha = 0.55f), style = Stroke(width = 0.5f * k))
    drawPath(poly(2f, 7f, 12f, 12f, 12f, 23f, 2f, 18f), Color(0xFF0C0C10))
    drawPath(poly(12f, 12f, 22f, 7f, 22f, 18f, 12f, 23f), Color(0xFF18181E))
    drawPath(poly(2f, 9.8f, 12f, 14.8f, 12f, 16.6f, 2f, 11.6f), Palette.Gold)
    drawPath(poly(12f, 14.8f, 22f, 9.8f, 22f, 11.6f, 12f, 16.6f), Color(0xFFB48A3A))
    drawPath(poly(5.6f, 14.9f, 8.4f, 16.3f, 8.4f, 20f, 5.6f, 18.6f), Palette.GoldDeep)
}

@Composable
fun KaabaGlyph(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawKaaba(Offset(this.size.width / 2, this.size.height / 2), this.size.minDimension) }
}

/** Thin engraved line icons, drawn on a 24 unit grid. */
object Icons {
    private val star8: String = run {
        val sb = StringBuilder()
        for (k in 0 until 16) {
            val a = Math.toRadians(k * 22.5)
            val r = if (k % 2 == 0) 9.2 else 6.6
            val x = 12 + r * sin(a)
            val y = 12 - r * cos(a)
            sb.append(if (k == 0) "M" else "L").append("%.2f %.2f ".format(java.util.Locale.US, x, y))
        }
        sb.append("Z M12 9.4a2.6 2.6 0 1 0 0.01 0z").toString()
    }
    private val eight: String = run {
        val sb = StringBuilder()
        var k = 0
        while (k <= 360) {
            val t = Math.toRadians(k.toDouble())
            val d = 1 + sin(t) * sin(t)
            val x = 12 + 8.6 * cos(t) / d
            val y = 12 + 8.6 * sin(t) * cos(t) / d
            sb.append(if (k == 0) "M" else "L").append("%.2f %.2f ".format(java.util.Locale.US, x, y))
            k += 15
        }
        sb.append("Z").toString()
    }
    val paths: Map<String, String> = mapOf(
        "qibla" to "M12 3 L20 7 L20 17 L12 21 L4 17 L4 7 Z M4 7 L12 11 L20 7 M12 11 V21 M4 10.2 L12 14.2 L20 10.2",
        "sun" to "M12 8a4 4 0 1 0 0.01 0z M12 2.5v2.6M12 18.9v2.6M2.5 12h2.6M18.9 12h2.6M5.3 5.3l1.8 1.8M16.9 16.9l1.8 1.8M5.3 18.7l1.8-1.8M16.9 7.1l1.8-1.8",
        "room" to "M4 3.5h16v17H4z M7.5 17.5 L15.5 6.5 M7.5 16.2a1.3 1.3 0 1 0 0.01 0z",
        "atlas" to "M12 3.5a8.5 8.5 0 1 0 0.01 0z M12 3.5c-5 5.7-5 11.3 0 17 M12 3.5c5 5.7 5 11.3 0 17 M3.5 12h17 M5.2 7.6h13.6 M5.2 16.4h13.6",
        "back" to "M14.5 5.5 L8 12 L14.5 18.5",
        "right" to "M9.5 5.5 L16 12 L9.5 18.5",
        "left" to "M14.5 5.5 L8 12 L14.5 18.5",
        "search" to "M10.5 4.5a6 6 0 1 0 0.01 0z M15 15l5 5",
        "pin" to "M12 21s-6.5-6.2-6.5-11a6.5 6.5 0 0 1 13 0c0 4.8-6.5 11-6.5 11z M12 7.7a2.3 2.3 0 1 0 0.01 0z",
        "lock" to "M5 10.5h14v10H5z M8 10.5V7.5a4 4 0 0 1 8 0v3",
        "camera" to "M4 7.5h3l1.6-2.5h6.8L17 7.5h3v11.5H4z M12 9.8a3.5 3.5 0 1 0 0.01 0z",
        "moon" to "M15.5 3.6a8.5 8.5 0 1 0 5 15.1a7 7 0 0 1 -5 -15.1z",
        "close" to "M6 6l12 12M18 6L6 18",
        "check" to "M5 12.5l4.5 4.5L19 7.5",
        "trash" to "M5 7h14M9 7V5h6v2M7 7l1 13h8l1-13",
        "mosque" to "M3 20.5h18 M6 20.5v-7.2a6 6 0 0 1 12 0v7.2 M12 7.3V3.8 M10.4 20.5v-3.3a1.6 1.6 0 0 1 3.2 0v3.3 M20 20.5V9.5 M19 9.5h2",
        "bell" to "M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 2h-15z M10 20.5a2 2 0 0 0 4 0",
        "up" to "M5.5 14.5 L12 8 L18.5 14.5",
        "down" to "M5.5 9.5 L12 16 L18.5 9.5",
        "info" to "M12 3.5a8.5 8.5 0 1 0 0.01 0z M12 10.5v6 M12 7.3v0.4",
        "sigma" to "M17 5H7l5.5 7L7 19h10",
        "theme" to "M12 3.5a8.5 8.5 0 1 0 0.01 0z M12 3.5v17 M12 3.5a8.5 8.5 0 0 1 0 17",
        "textsize" to "M3.5 18.5 L8.5 5.5 L13.5 18.5 M5.4 13.8h6.2 M14.5 18.5 L18 10 L21.5 18.5 M15.6 15.6h4.8",
        "seal" to star8,
        "eight" to eight,
    )
}

@Composable
fun LineIcon(name: String, tint: Color, size: Dp = 22.dp, stroke: Float = 1.6f, modifier: Modifier = Modifier) {
    val path = remember(name) { pathOf(Icons.paths[name] ?: Icons.paths.getValue("qibla")) }
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 24f
        withTransform({ scale(s, s, pivot = Offset.Zero) }) {
            drawPath(path, tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
