package com.zaidsuhail.samt.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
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

/** How the app looks: follow the phone, or always day or night. */
enum class ThemeMode(val title: String) { SYSTEM("Like the phone"), DAY("Day"), NIGHT("Night") }

/** Text size on top of the phone's own font size setting. */
enum class TextSize(val title: String, val scale: Float) {
    NORMAL("Normal", 1f),
    LARGE("Large", 1.15f),
    LARGER("Larger", 1.3f),
    LARGEST("Largest", 1.5f);

    fun next(): TextSize = entries[(ordinal + 1) % entries.size]
}

/**
 * The app's colours. Night is gold on indigo, like the Blue Quran; day is ink and gold on parchment.
 * [dark] is snapshot state, so everything that reads a colour redraws when the theme changes.
 */
object Palette {
    var dark by mutableStateOf(true)

    private fun pick(night: Long, day: Long) = Color(if (dark) night else day)

    val Ink get() = pick(0xFF0F1A3A, 0xFFF3EBD7)
    val InkDeep get() = pick(0xFF0A1230, 0xFFE9DEC4)
    val InkLight get() = pick(0xFF1B2B5A, 0xFFFBF7EC)
    val Panel get() = pick(0x8C080E28, 0xCCFBF6EA)
    val Gold get() = pick(0xFFD9B45F, 0xFF8A6418)
    val GoldDeep get() = pick(0xFFC9A04E, 0xFF7A5814)
    val GoldPale get() = pick(0xFFF1D896, 0xFF6B4C10)
    val GoldBright get() = pick(0xFFF6E3A6, 0xFF5A3F0C)
    val GoldDark get() = pick(0xFF8C6A2B, 0xFFB8914A)
    val Engrave get() = pick(0xFF3B290C, 0xFFE6D6AE)
    val Text get() = pick(0xFFEFE4CB, 0xFF2B2114)
    val Text2 get() = pick(0xFFBBAF95, 0xFF4F4330)
    val Text3 get() = pick(0xFFA2977D, 0xFF6A5D45)
    val Green get() = pick(0xFF6DB38A, 0xFF2E7049)
    val Red get() = pick(0xFFE0705A, 0xFFA8402B)
    val Silver get() = pick(0xFFB9BFC9, 0xFF5E6470)
    val Line get() = pick(0x8CC9A04E, 0x8C7A5814)
    val LineFaint get() = pick(0x33C9A04E, 0x337A5814)
    /** Behind the tab bar. */
    val NavTop get() = pick(0xFF0C1536, 0xFFF6EFDD)
    val NavBottom get() = pick(0xFF080F28, 0xFFEADFC5)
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

val GildBrush: Brush
    get() = if (Palette.dark) {
        Brush.verticalGradient(listOf(Color(0xFFF8E7B0), Color(0xFFE2C175), Color(0xFFB88D3B), Color(0xFF8C6A2B)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFB8913F), Color(0xFF94701F), Color(0xFF735311), Color(0xFF5A3F0C)))
    }

object Type {
    val body get() = TextStyle(fontFamily = Fonts.Body, fontSize = 15.sp, color = Palette.Text, lineHeight = 21.sp)
    val bodySmall get() = TextStyle(fontFamily = Fonts.Body, fontSize = 13.sp, color = Palette.Text2, lineHeight = 18.sp)
    val caption get() = TextStyle(fontFamily = Fonts.Body, fontSize = 12.sp, color = Palette.Text3, lineHeight = 16.sp)
    val label get() = TextStyle(fontFamily = Fonts.Body, fontSize = 11.sp, color = Palette.Text3, letterSpacing = 2.2.sp)
    val title get() = TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = Palette.Gold)
    val value get() = TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Palette.Text)
    val bigNumber get() = TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.SemiBold, fontSize = 62.sp, brush = GildBrush, lineHeight = 64.sp)
    val arabic get() = TextStyle(fontFamily = Fonts.Naskh, fontSize = 15.sp, color = Palette.Gold)
}

/** The text size chosen in the app. Dialogs open their own window, so they read it from here. */
val LocalTextScale = staticCompositionLocalOf { 1f }

/**
 * Scales every sp below it by the app's text size, on top of the phone's own font size. Used once at the top and
 * again inside each dialog, whose window starts from the phone's size. At normal size the phone's own scaling stays.
 */
@Composable
fun WithTextScale(scale: Float = LocalTextScale.current, content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val d = if (scale == 1f) base else Density(base.density, base.fontScale * scale)
    CompositionLocalProvider(LocalDensity provides d, LocalTextScale provides scale, content = content)
}

@Composable
fun SamtTheme(mode: ThemeMode = ThemeMode.NIGHT, textScale: Float = 1f, content: @Composable () -> Unit) {
    WithTextScale(textScale) { SamtThemeInner(mode, content) }
}

@Composable
private fun SamtThemeInner(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DAY -> false
        ThemeMode.NIGHT -> true
    }
    SideEffect { if (Palette.dark != dark) Palette.dark = dark }
    MaterialTheme(
        colorScheme = if (dark) {
            darkColorScheme(
                primary = Palette.Gold,
                onPrimary = Color(0xFF1A1206),
                background = Palette.InkDeep,
                surface = Palette.Ink,
                onSurface = Palette.Text,
                onBackground = Palette.Text,
            )
        } else {
            lightColorScheme(
                primary = Palette.Gold,
                onPrimary = Color(0xFFFBF6EA),
                background = Palette.InkDeep,
                surface = Palette.Ink,
                onSurface = Palette.Text,
                onBackground = Palette.Text,
            )
        },
        content = content,
    )
}

/** Holds the sky at a chosen sun altitude instead of the real one, for pictures of each kind of sky in the tests. */
object SkyClock {
    var fixedAltitude by mutableStateOf<Double?>(null)
}

/** The clear sky's colours for the Prayer tab: zenith, middle and horizon, and how far the sun is below the horizon. */
data class SkyPaint(val zenith: Color, val mid: Color, val horizon: Color, val sunAltitude: Double) {
    /** 0 for a black sky, 1 for white: how light the sky is behind the top of the screen. */
    val lightness: Float get() = (0.2126f * zenith.red + 0.7152f * zenith.green + 0.0722f * zenith.blue + 0.2126f * mid.red + 0.7152f * mid.green + 0.0722f * mid.blue) / 2f
}

/**
 * Indigo-dyed parchment with a faint eight-pointed star lattice, like the Blue Quran pages (by day, plain parchment).
 * With a [sky], the page takes the colour of the real sky instead, with stars once it is dark enough.
 */
@Composable
fun ManuscriptBackground(modifier: Modifier = Modifier, sky: SkyPaint? = null, content: @Composable BoxScope.() -> Unit) {
    val skyOn by animateFloatAsState(if (sky != null) 1f else 0f, tween(600), label = "sky")
    // Keep the last sky while it fades out after leaving the Prayer tab.
    val keep = remember { arrayOfNulls<SkyPaint>(1) }
    if (sky != null) keep[0] = sky
    val shown = keep[0]
    val zen by animateColorAsState(shown?.zenith ?: Palette.InkDeep, tween(1200), label = "zenith")
    val mid by animateColorAsState(shown?.mid ?: Palette.InkDeep, tween(1200), label = "mid")
    val hor by animateColorAsState(shown?.horizon ?: Palette.InkDeep, tween(1200), label = "horizon")
    val stars = ((-(shown?.sunAltitude ?: 0.0) - 7.0) / 9.0).coerceIn(0.0, 1.0).toFloat() * 0.85f
    val light = Palette.InkLight
    val ink = Palette.Ink
    val deep = Palette.InkDeep
    val lattice = Palette.Gold.copy(alpha = if (Palette.dark) 0.06f else 0.08f)
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        0f to light,
                        0.5f to ink,
                        1f to deep,
                        center = Offset(size.width / 2, size.height * 0.4f),
                        radius = maxOf(size.width, size.height) * 0.9f,
                    ),
                )
                if (skyOn > 0f) {
                    drawRect(
                        Brush.verticalGradient(0f to zen, 0.55f to mid, 1f to hor),
                        alpha = skyOn,
                    )
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (skyOn < 1f) {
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
                drawPath(path, lattice, alpha = 1f - skyOn, style = Stroke(width = 0.9.dp.toPx()))
            }
            if (skyOn > 0f && stars > 0f) {
                // The same stars every night: a fixed scatter, brighter ones bigger, fading toward the horizon glow.
                var seed = 12345L
                fun rnd(): Float {
                    seed = (seed * 6364136223846793005L + 1442695040888963407L)
                    return ((seed ushr 33) and 0xFFFFFF).toFloat() / 0xFFFFFF
                }
                repeat(110) {
                    val x = rnd() * size.width
                    val yy = rnd() * size.height * 0.8f
                    val mag = rnd()
                    val r = (0.6f + 1.5f * mag * mag) * density
                    val fade = 1f - yy / (size.height * 0.85f)
                    drawCircle(Color(0xFFF4EEDC), r, Offset(x, yy), alpha = (stars * skyOn * (0.25f + 0.75f * mag) * fade).coerceIn(0f, 1f))
                }
            }
        }
        content()
    }
}
