package com.zaidsuhail.samt.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.R

object Palette {
    val Ink = Color(0xFF0F1A3A)
    val InkDeep = Color(0xFF0A1230)
    val InkLight = Color(0xFF1B2B5A)
    val Panel = Color(0x8C080E28)
    val Gold = Color(0xFFD9B45F)
    val GoldDeep = Color(0xFFC9A04E)
    val GoldPale = Color(0xFFF1D896)
    val GoldBright = Color(0xFFF6E3A6)
    val GoldDark = Color(0xFF8C6A2B)
    val Engrave = Color(0xFF3B290C)
    val Text = Color(0xFFEFE4CB)
    val Text2 = Color(0xFFBBAF95)
    val Text3 = Color(0xFFA2977D)
    val Green = Color(0xFF6DB38A)
    val Red = Color(0xFFE0705A)
    val Silver = Color(0xFFB9BFC9)
    val Line = Color(0x8CC9A04E)
    val LineFaint = Color(0x33C9A04E)
}

object Fonts {
    val Display = FontFamily(
        Font(R.font.cormorant_semibold, FontWeight.SemiBold),
        Font(R.font.cormorant_bold, FontWeight.Bold),
    )
    val Body = FontFamily(
        Font(R.font.ebgaramond_regular, FontWeight.Normal),
        Font(R.font.ebgaramond_medium, FontWeight.Medium),
    )
    val Naskh = FontFamily(Font(R.font.amiri_regular, FontWeight.Normal))
}

val GildBrush = Brush.verticalGradient(
    listOf(Color(0xFFF8E7B0), Color(0xFFE2C175), Color(0xFFB88D3B), Color(0xFF8C6A2B)),
)

object Type {
    val body = TextStyle(fontFamily = Fonts.Body, fontSize = 15.sp, color = Palette.Text, lineHeight = 21.sp)
    val bodySmall = TextStyle(fontFamily = Fonts.Body, fontSize = 13.sp, color = Palette.Text2, lineHeight = 18.sp)
    val caption = TextStyle(fontFamily = Fonts.Body, fontSize = 12.sp, color = Palette.Text3, lineHeight = 16.sp)
    val label = TextStyle(fontFamily = Fonts.Body, fontSize = 11.sp, color = Palette.Text3, letterSpacing = 2.2.sp)
    val title = TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = Palette.Gold)
    val value = TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Palette.Text)
    val bigNumber = TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.SemiBold, fontSize = 62.sp, brush = GildBrush, lineHeight = 64.sp)
    val arabic = TextStyle(fontFamily = Fonts.Naskh, fontSize = 15.sp, color = Palette.Gold)
}

@Composable
fun SamtTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Gold,
            onPrimary = Color(0xFF1A1206),
            background = Palette.InkDeep,
            surface = Palette.Ink,
            onSurface = Palette.Text,
            onBackground = Palette.Text,
        ),
        content = content,
    )
}

/** Indigo-dyed parchment with a faint eight-pointed star lattice, like the Blue Quran pages. */
@Composable
fun ManuscriptBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    0f to Color(0xFF1B2B5A),
                    0.5f to Color(0xFF121E45),
                    1f to Palette.InkDeep,
                    center = Offset(540f, 700f),
                    radius = 1500f,
                ),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val tile = 56.dp.toPx()
            val h = tile / 2
            val q = tile * 0.207f
            val path = Path()
            var y = 0f
            while (y < size.height + tile) {
                var x = 0f
                while (x < size.width + tile) {
                    path.moveTo(x + h, y)
                    path.lineTo(x + tile, y + h)
                    path.lineTo(x + h, y + tile)
                    path.lineTo(x, y + h)
                    path.close()
                    path.moveTo(x + q, y + q)
                    path.lineTo(x + tile - q, y + q)
                    path.lineTo(x + tile - q, y + tile - q)
                    path.lineTo(x + q, y + tile - q)
                    path.close()
                    x += tile
                }
                y += tile
            }
            drawPath(path, Palette.Gold.copy(alpha = 0.06f), style = Stroke(width = 0.9.dp.toPx()))
        }
        content()
    }
}
