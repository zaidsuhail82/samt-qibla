package com.zaidsuhail.samt.ui.screens

import android.graphics.Bitmap
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.AtlasFile
import com.zaidsuhail.samt.core.Globe
import com.zaidsuhail.samt.core.Kaaba
import com.zaidsuhail.samt.core.NeedleSpring
import com.zaidsuhail.samt.core.SunCalc
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.Cartouche
import com.zaidsuhail.samt.ui.components.Dot
import com.zaidsuhail.samt.ui.components.FrameIconButton
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.Jadwal
import com.zaidsuhail.samt.ui.components.LineIcon
import com.zaidsuhail.samt.ui.components.NoticeLine
import com.zaidsuhail.samt.ui.components.drawKaaba
import com.zaidsuhail.samt.ui.components.rememberFieldOff
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_KM = 6371.0088

/** Names to write on the globe: countries where their people live, the biggest cities, and the seas. */
private class GlobeNames(val countries: List<Triple<String, Pair<Double, Double>, Long>>, val cities: List<Triple<String, Pair<Double, Double>, Long>>)

private val SEAS = listOf(
    "Atlantic Ocean" to (28.0 to -42.0), "Atlantic Ocean" to (-22.0 to -16.0),
    "Pacific Ocean" to (18.0 to -150.0), "Pacific Ocean" to (-24.0 to -120.0), "Pacific Ocean" to (24.0 to 162.0),
    "Indian Ocean" to (-22.0 to 78.0), "Arctic Ocean" to (84.0 to 30.0),
    "Southern Ocean" to (-62.0 to 60.0), "Southern Ocean" to (-62.0 to -120.0),
    "Mediterranean Sea" to (34.6 to 18.5), "Arabian Sea" to (14.0 to 64.0), "Red Sea" to (20.5 to 38.3),
    "Black Sea" to (43.3 to 34.5), "Caspian Sea" to (42.0 to 50.6), "Bay of Bengal" to (14.0 to 88.5),
    "North Sea" to (56.0 to 3.5), "Baltic Sea" to (58.0 to 19.6), "Caribbean Sea" to (15.0 to -75.0),
    "Coral Sea" to (-17.0 to 155.0), "Tasman Sea" to (-40.0 to 162.0), "Bering Sea" to (58.0 to -178.0),
    "Gulf of Guinea" to (1.5 to 3.0),
)

private class Placed(val layout: TextLayoutResult, val topLeft: Offset, val dot: Offset?)

@Composable
fun EarthScreen(vm: SamtViewModel, onAtlas: () -> Unit, onCalibrate: () -> Unit, onSun: () -> Unit) {
    val place by vm.place.collectAsState()
    val hs by vm.heading.state.collectAsState()
    val atlas by vm.atlas.collectAsState()
    val view = LocalView.current
    val names by produceState<GlobeNames?>(null, atlas) {
        val a = atlas ?: return@produceState
        value = withContext(Dispatchers.Default) {
            GlobeNames(
                a.countryCentres().filter { it.third >= 300_000 }.sortedByDescending { it.third },
                a.biggest(1_500_000).map { Triple(it.name, it.lat to it.lon, it.population) },
            )
        }
    }
    var closer by rememberSaveable { mutableStateOf(false) }
    var minute by remember { mutableLongStateOf(System.currentTimeMillis() / 60_000) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            minute = System.currentTimeMillis() / 60_000
        }
    }

    val lat0 = if (place.ready) place.lat else Kaaba.LAT
    val lon0 = if (place.ready) place.lon else Kaaba.LON
    val qibla = place.qibla?.bearing
    val km = (place.qibla?.distanceM ?: 0.0) / 1000.0

    // The phone's direction, smoothed like the compass needle; only the top layer redraws as it moves.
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
                if (!target.isNaN()) {
                    val next = spring.step(target, dt).toFloat()
                    // Once the line has settled, stop asking for redraws.
                    if (display.isNaN() || abs(Angles.norm180((next - display).toDouble())) > 0.005) display = next
                }
                val q = qiblaNow.value
                if (q != null && !display.isNaN()) {
                    val rel = Angles.norm180(q - display)
                    val a = abs(rel)
                    if (a.roundToInt() != turnDeg) turnDeg = a.roundToInt()
                    if ((rel > 0) != turnRight) turnRight = rel > 0
                    if (!aligned && a < 1.0) {
                        aligned = true
                        if (vm.prefs.hapticsOn) {
                            view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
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
    val holding = hs.hold != null
    val fieldOff = rememberFieldOff(place, hs)

    Column(Modifier.fillMaxSize()) {
        Header(
            ArtData.titleEarth, "الأرض", "EARTH · THE WAY TO THE KAABA",
            left = { FrameIconButton("pin", "Choose a place", onAtlas) },
            right = { FrameIconButton("search", if (closer) "Whole Earth" else "Closer view") { closer = !closer } },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = 18.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                !place.ready -> NoticeLine(Palette.Gold, "Waiting for your location", "Atlas", onAtlas)
                !hs.available -> NoticeLine(Palette.Red, "No compass in this phone: the gold line still shows the way", "Sun", onSun)
                !holding && hs.magAccuracy == 0 -> NoticeLine(Palette.Gold, "Compass needs calibrating", "Calibrate", onCalibrate)
                !holding && fieldOff -> NoticeLine(Palette.Red, "Compass may be off here", "Calibrate", onCalibrate)
            }
        }
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val side = min(maxWidth.value - 16f, maxHeight.value - 196f).coerceAtLeast(200f).dp
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlobeView(
                    lat0 = lat0,
                    lon0 = lon0,
                    zoom = if (closer) 2.2 else 1.0,
                    qibla = qibla,
                    km = km,
                    placeName = if (place.ready) place.displayName ?: "You" else null,
                    names = names,
                    minute = minute,
                    heading = { display },
                    aligned = aligned,
                    modifier = Modifier
                        .size(side)
                        .semantics {
                            contentDescription = if (qibla == null) "Globe" else "Globe with the great circle to the Kaaba at ${Angles.fmt(qibla, 1)} degrees"
                        },
                )
                Spacer(Modifier.height(10.dp))
                Cartouche(Modifier.width(300.dp)) {
                    when {
                        qibla == null -> Text("Finding your location", style = Type.value)
                        turnDeg < 0 -> Text("Hold the phone flat", style = Type.value)
                        aligned -> {
                            Dot(Palette.Green, 9.dp)
                            Text("Facing the Kaaba", style = Type.value)
                        }
                        else -> {
                            if (!turnRight) LineIcon("left", Palette.Gold, 18.dp, 2f)
                            Text("Turn $turnDeg° ${if (turnRight) "right" else "left"}", style = Type.value.copy(fontSize = 22.sp))
                            if (turnRight) LineIcon("right", Palette.Gold, 18.dp, 2f)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                val q = place.qibla
                if (q != null) {
                    val kaabaSun = SunCalc.position(minute * 60_000, Kaaba.LAT, Kaaba.LON).altitude
                    val sky = when {
                        kaabaSun > -0.833 -> "day"
                        kaabaSun > -18.0 -> "twilight"
                        else -> "night"
                    }
                    Jadwal(
                        Modifier
                            .width(side)
                            .padding(horizontal = 6.dp),
                        padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Row {
                            Fact("Qibla from true north", "${Angles.fmt(q.bearing, 2)}°", Modifier.weight(1f))
                            Fact("Along the Earth", "${Angles.group(km, 0)} km", Modifier.weight(1f), end = true)
                        }
                        Row {
                            Fact("In Makkah now", "${makkahTime(minute * 60_000)}, $sky", Modifier.weight(1f))
                            Fact("You, seen from the Kaaba", "${Angles.fmt(q.bearingFromKaaba, 1)}°", Modifier.weight(1f), end = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier = Modifier, end: Boolean = false) {
    Column(modifier.padding(vertical = 4.dp), horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
        Text(label, style = Type.caption.copy(fontSize = 11.sp))
        Text(value, style = Type.value.copy(fontSize = 18.sp, color = Palette.Gold))
    }
}

@Composable
private fun GlobeView(
    lat0: Double,
    lon0: Double,
    zoom: Double,
    qibla: Double?,
    km: Double,
    placeName: String?,
    names: GlobeNames?,
    minute: Long,
    heading: () -> Float,
    aligned: Boolean,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val density = LocalDensity.current
    val night = remember(lat0, lon0, zoom, minute) { nightShade(lat0, lon0, zoom, minute * 60_000) }
    Box(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val sizePx = with(density) { Size(maxWidth.toPx(), maxHeight.toPx()) }
            val labels = remember(lat0, lon0, zoom, names, placeName, qibla, sizePx) {
                placeLabels(measurer, density.density, density.fontScale, sizePx, lat0, lon0, zoom, qibla, km, placeName, names)
            }
            val grid = remember(lat0, lon0, zoom, sizePx) { graticule(sizePx, lat0, lon0, zoom, density.density) }
            // The globe is drawn once into its own layer; only the phone's line above it redraws as you turn.
            Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                val c = center
                val r = size.minDimension / 2f - 12.dp.toPx()
                val window = Path().apply { addOval(Rect(c, r)) }
                // Faint air around the Earth.
                drawCircle(
                    Brush.radialGradient(listOf(Palette.Gold.copy(alpha = 0.16f), Color.Transparent), c, r + 12.dp.toPx()),
                    r + 12.dp.toPx(),
                    c,
                )
                drawCircle(
                    Brush.radialGradient(
                        if (Palette.dark) listOf(Color(0xFF223468), Color(0xFF111C44), Color(0xFF0B1435))
                        else listOf(Color(0xFFF6F1E4), Color(0xFFE6DCC4), Color(0xFFD3C5A4)),
                        c, r,
                    ),
                    r, c,
                )
                clipPath(window) {
                    drawImage(
                        night,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(night.width, night.height),
                        dstOffset = IntOffset((c.x - r).roundToInt(), (c.y - r).roundToInt()),
                        dstSize = IntSize((2 * r).roundToInt(), (2 * r).roundToInt()),
                        // A lighter shadow on the day globe, so the names on the night side still read.
                        alpha = if (Palette.dark) 1f else 0.42f,
                        filterQuality = FilterQuality.Low,
                    )
                    drawPath(grid.first, Palette.Gold.copy(alpha = 0.10f), style = Stroke(0.8.dp.toPx()))
                    drawPath(grid.second, Palette.Gold.copy(alpha = 0.22f), style = Stroke(0.9.dp.toPx()))
                    labels.forEach { p ->
                        p.dot?.let { d -> drawCircle(Palette.GoldPale.copy(alpha = 0.75f), 1.6.dp.toPx(), d) }
                        drawText(p.layout, topLeft = p.topLeft)
                    }
                    if (qibla != null) drawKaabaPath(c, r, zoom, qibla, km, aligned)
                }
                drawCircle(Palette.Gold.copy(alpha = 0.85f), r, c, style = Stroke(1.5.dp.toPx()))
                drawCircle(Palette.Gold.copy(alpha = 0.28f), r + 5.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                // North is up.
                val nTop = Offset(c.x, c.y - r - 9.dp.toPx())
                drawPath(
                    Path().apply {
                        moveTo(nTop.x, nTop.y - 4.dp.toPx())
                        lineTo(nTop.x + 4.dp.toPx(), nTop.y + 3.dp.toPx())
                        lineTo(nTop.x - 4.dp.toPx(), nTop.y + 3.dp.toPx())
                        close()
                    },
                    Palette.Gold,
                )
                // You, at the centre.
                val d = 5.dp.toPx()
                drawPath(
                    Path().apply {
                        moveTo(c.x, c.y - d)
                        lineTo(c.x + d, c.y)
                        lineTo(c.x, c.y + d)
                        lineTo(c.x - d, c.y)
                        close()
                    },
                    Palette.GoldPale,
                )
            }
            // The phone's direction, on its own layer.
            Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                val h = heading()
                if (h.isNaN()) return@Canvas
                val c = center
                val r = size.minDimension / 2f - 12.dp.toPx()
                val a = Math.toRadians(h.toDouble())
                val dir = Offset(sin(a).toFloat(), -cos(a).toFloat())
                val color = if (aligned) Palette.Green else Palette.Silver
                val end = c + dir * (r - 2.dp.toPx())
                drawLine(color.copy(alpha = 0.9f), c + dir * 8.dp.toPx(), end - dir * 8.dp.toPx(), 2.4.dp.toPx(), StrokeCap.Round)
                val side = Offset(-dir.y, dir.x)
                drawPath(
                    Path().apply {
                        moveTo(end.x, end.y)
                        val b = end - dir * 12.dp.toPx()
                        lineTo(b.x + side.x * 6.dp.toPx(), b.y + side.y * 6.dp.toPx())
                        lineTo(b.x - side.x * 6.dp.toPx(), b.y - side.y * 6.dp.toPx())
                        close()
                    },
                    color,
                )
            }
        }
    }
}

/** The great circle from you to the Kaaba: on this picture it is a straight line at the Qibla bearing. */
private fun DrawScope.drawKaabaPath(c: Offset, r: Float, zoom: Double, qibla: Double, km: Double, aligned: Boolean) {
    val angle = km / EARTH_KM
    val visible = angle < Math.PI / 2
    val reach = (r * zoom * sin(angle.coerceAtMost(Math.PI / 2))).toFloat()
    val len = min(reach, r)
    val a = Math.toRadians(qibla)
    val dir = Offset(sin(a).toFloat(), -cos(a).toFloat())
    val side = Offset(-dir.y, dir.x)
    val end = c + dir * len
    val gold = if (aligned) Palette.Green else Palette.Gold
    drawLine(gold.copy(alpha = 0.25f), c, end, 9.dp.toPx(), StrokeCap.Round)
    drawLine(
        Brush.linearGradient(listOf(gold.copy(alpha = 0.55f), gold), c, end),
        c,
        end,
        3.dp.toPx(),
        StrokeCap.Round,
    )
    // A tick every 1,000 km along the way.
    var k = 1
    while (k * 1000.0 < km) {
        val ang = k * 1000.0 / EARTH_KM
        if (ang >= Math.PI / 2) break
        val rr = (r * zoom * sin(ang)).toFloat()
        if (rr > len - 4.dp.toPx()) break
        val p = c + dir * rr
        drawLine(gold.copy(alpha = 0.8f), p - side * 4.dp.toPx(), p + side * 4.dp.toPx(), 1.2.dp.toPx())
        k++
    }
    if (visible && reach <= r) {
        drawKaaba(end, 24.dp.toPx())
    } else {
        drawCircle(gold, 3.5.dp.toPx(), end)
    }
}

private fun nightShade(lat0: Double, lon0: Double, zoom: Double, utcMs: Long, n: Int = 160): ImageBitmap {
    val (slat, slon) = Globe.subsolar(utcMs)
    val sun = DoubleArray(3)
    Globe.Ortho(lat0, lon0).project(slat, slon, sun)
    val px = IntArray(n * n)
    for (j in 0 until n) {
        for (i in 0 until n) {
            val x = ((i + 0.5) / n * 2 - 1) / zoom
            val y = (1 - (j + 0.5) / n * 2) / zoom
            val rr = x * x + y * y
            if (rr >= 1.0) continue
            val z = sqrt(1 - rr)
            val alt = Math.toDegrees(asin((x * sun[0] + y * sun[1] + z * sun[2]).coerceIn(-1.0, 1.0)))
            // Day, then civil, nautical and astronomical twilight down to full night at 18 degrees below.
            val t = ((-alt + 0.8) / 18.8).coerceIn(0.0, 1.0)
            val s = t * t * (3 - 2 * t)
            val alpha = (s * 0.62 * 255).roundToInt()
            px[j * n + i] = (alpha shl 24) or (3 shl 16) or (6 shl 8) or 20
        }
    }
    return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Lines of latitude and longitude every 15 degrees, and the equator on its own. */
private fun graticule(size: Size, lat0: Double, lon0: Double, zoom: Double, dp: Float): Pair<Path, Path> {
    val o = Globe.Ortho(lat0, lon0)
    val v = DoubleArray(3)
    val c = Offset(size.width / 2, size.height / 2)
    val r = min(size.width, size.height) / 2f - 12 * dp
    val k = (r * zoom).toFloat()
    val lines = Path()
    val equator = Path()
    fun trace(path: Path, pts: List<Pair<Double, Double>>) {
        var pen = false
        for ((la, lo) in pts) {
            o.project(la, lo, v)
            val x = c.x + k * v[0].toFloat()
            val y = c.y - k * v[1].toFloat()
            if (v[2] > 0 && hypot(x - c.x, y - c.y) <= r + 2) {
                if (pen) path.lineTo(x, y) else path.moveTo(x, y)
                pen = true
            } else {
                pen = false
            }
        }
    }
    for (lon in -180 until 180 step 15) trace(lines, (-90..90 step 2).map { it.toDouble() to lon.toDouble() })
    for (lat in -75..75 step 15) if (lat != 0) trace(lines, (-180..180 step 2).map { lat.toDouble() to it.toDouble() })
    trace(equator, (-180..180 step 2).map { 0.0 to it.toDouble() })
    return lines to equator
}

/**
 * Picks the names to write so that none overlap: you and Makkah first, then the seas, then countries by
 * population, then the largest cities. Worked out once for each place and zoom, not every frame.
 */
private fun placeLabels(
    measurer: TextMeasurer,
    dp: Float,
    fontScale: Float,
    size: Size,
    lat0: Double,
    lon0: Double,
    zoom: Double,
    qibla: Double?,
    km: Double,
    placeName: String?,
    names: GlobeNames?,
): List<Placed> {
    if (size.width <= 0f) return emptyList()
    val o = Globe.Ortho(lat0, lon0)
    val v = DoubleArray(3)
    val c = Offset(size.width / 2, size.height / 2)
    val r = min(size.width, size.height) / 2f - 12 * dp
    val k = (r * zoom).toFloat()
    val pad = 2.5f * dp
    val taken = ArrayList<Rect>()
    val out = ArrayList<Placed>()

    fun inside(rect: Rect): Boolean {
        val m = r - 4 * dp
        return listOf(rect.topLeft, rect.topRight, rect.bottomLeft, rect.bottomRight).all { hypot(it.x - c.x, it.y - c.y) <= m }
    }
    fun free(rect: Rect) = taken.none { it.overlaps(rect) }

    // Room for the marks themselves.
    taken.add(Rect(c, 8 * dp))
    val kaabaAt: Offset? = qibla?.let {
        val ang = km / EARTH_KM
        if (ang >= Math.PI / 2) return@let null
        val rr = (k * sin(ang)).toFloat()
        if (rr > r) return@let null
        val a = Math.toRadians(it)
        c + Offset(sin(a).toFloat(), -cos(a).toFloat()) * rr
    }
    kaabaAt?.let { taken.add(Rect(it, 15 * dp)) }
    if (qibla != null) {
        val a = Math.toRadians(qibla)
        val dir = Offset(sin(a).toFloat(), -cos(a).toFloat())
        val ang = km / EARTH_KM
        val len = min(if (ang >= Math.PI / 2) r else (k * sin(ang)).toFloat(), r)
        var t = 10 * dp
        while (t < len) {
            taken.add(Rect(c + dir * t, 4 * dp))
            t += 7 * dp
        }
    }

    fun style(sizeSp: Float, color: Color, spacing: Float, bold: Boolean = false, display: Boolean = false) = TextStyle(
        fontFamily = if (display) Fonts.Display else Fonts.Body,
        fontWeight = if (bold) FontWeight.Bold else if (display) FontWeight.SemiBold else FontWeight.Normal,
        fontSize = sizeSp.sp,
        letterSpacing = spacing.sp,
        color = color,
    )

    fun tryPlace(text: String, at: Offset, st: TextStyle, dot: Boolean): Boolean {
        val px = st.fontSize.value * fontScale * dp
        val estW = text.length * (px * 0.56f + st.letterSpacing.value * fontScale * dp) + 2
        val estH = px * 1.25f
        val estRect = if (dot) Rect(at.x + 4 * dp, at.y - estH / 2, at.x + 4 * dp + estW, at.y + estH / 2)
        else Rect(at.x - estW / 2, at.y - estH / 2, at.x + estW / 2, at.y + estH / 2)
        if (!inside(estRect) || !free(estRect.inflate(pad))) return false
        val layout = measurer.measure(text, st)
        val w = layout.size.width.toFloat()
        val h = layout.size.height.toFloat()
        val rect = if (dot) Rect(at.x + 4 * dp, at.y - h / 2, at.x + 4 * dp + w, at.y + h / 2)
        else Rect(at.x - w / 2, at.y - h / 2, at.x + w / 2, at.y + h / 2)
        if (!inside(rect) || !free(rect.inflate(pad))) return false
        taken.add(rect.inflate(pad))
        out.add(Placed(layout, rect.topLeft, if (dot) at else null))
        return true
    }

    fun screen(lat: Double, lon: Double, minZ: Double): Offset? {
        o.project(lat, lon, v)
        if (v[2] < minZ) return null
        val p = Offset(c.x + k * v[0].toFloat(), c.y - k * v[1].toFloat())
        return if (hypot(p.x - c.x, p.y - c.y) <= r) p else null
    }

    // You, under the centre mark; Makkah beside the Kaaba.
    if (placeName != null) {
        val st = style(12.5f, Palette.GoldPale, 0.4f, bold = true, display = true)
        val layout = measurer.measure(placeName, st)
        val w = layout.size.width.toFloat()
        val h = layout.size.height.toFloat()
        // Below the mark unless the gold line runs downwards; then above it.
        val down = qibla != null && abs(Angles.norm180(qibla - 180.0)) < 75.0
        val tl = if (down) Offset(c.x - w / 2f, c.y - 9 * dp - h) else Offset(c.x - w / 2f, c.y + 8 * dp)
        taken.add(Rect(tl, Size(w, h)).inflate(pad))
        out.add(Placed(layout, tl, null))
    }
    if (qibla != null && kaabaAt == null) {
        // The Kaaba is past the edge of this view: say so where the gold line leaves it.
        val a = Math.toRadians(qibla)
        val dir = Offset(sin(a).toFloat(), -cos(a).toFloat())
        val st = style(10.5f, Palette.Gold, 0.3f, bold = true, display = true)
        val text = if (km / EARTH_KM >= Math.PI / 2) "Kaaba, beyond the horizon" else "Kaaba, further along"
        val layout = measurer.measure(text, st)
        val w = layout.size.width.toFloat()
        val h = layout.size.height.toFloat()
        var at = c + dir * (r - 14 * dp)
        at = Offset(at.x - dir.x * w / 2, at.y - dir.y * h)
        val tl = Offset((at.x - w / 2).coerceIn(c.x - r, c.x + r - w), (at.y - h / 2).coerceIn(c.y - r, c.y + r - h))
        taken.add(Rect(tl, Size(w, h)).inflate(pad))
        out.add(Placed(layout, tl, null))
    }
    kaabaAt?.let { at ->
        val st = style(12.5f, Palette.Gold, 0.4f, bold = true, display = true)
        val layout = measurer.measure("Makkah", st)
        val w = layout.size.width.toFloat()
        val h = layout.size.height.toFloat()
        val options = listOf(
            Offset(at.x + 15 * dp, at.y - h / 2), Offset(at.x - 15 * dp - w, at.y - h / 2),
            Offset(at.x - w / 2, at.y + 14 * dp), Offset(at.x - w / 2, at.y - 14 * dp - h),
        )
        val tl = options.firstOrNull { val rr = Rect(it, Size(w, h)); inside(rr) && free(rr) } ?: options.first()
        taken.add(Rect(tl, Size(w, h)).inflate(pad))
        out.add(Placed(layout, tl, null))
    }

    val seaStyle = style(9f, Palette.Gold.copy(alpha = 0.5f), 2.6f)
    SEAS.forEach { (name, ll) -> screen(ll.first, ll.second, 0.25)?.let { tryPlace(name.uppercase(), it, seaStyle, dot = false) } }
    if (names != null) {
        var n = 0
        for ((name, ll, people) in names.countries) {
            if (n >= 48) break
            val at = screen(ll.first, ll.second, 0.2) ?: continue
            val st = when {
                people >= 100_000_000 -> style(11.5f, Palette.Text.copy(alpha = 0.88f), 1.3f, display = true)
                people >= 20_000_000 -> style(10.5f, Palette.Text2.copy(alpha = 0.92f), 1.2f, display = true)
                else -> style(9.5f, Palette.Text2.copy(alpha = 0.85f), 1.0f, display = true)
            }
            if (tryPlace(name.uppercase(), at, st, dot = false)) n++
        }
        var m = 0
        val cityStyle = style(9.5f, Palette.Text3, 0.2f)
        for ((name, ll, _) in names.cities) {
            if (m >= 30) break
            val at = screen(ll.first, ll.second, 0.2) ?: continue
            if (AtlasFile.haversineKm(lat0, lon0, ll.first, ll.second) < 30.0) continue
            if (tryPlace(name, at, cityStyle, dot = true)) m++
        }
    }
    return out
}
