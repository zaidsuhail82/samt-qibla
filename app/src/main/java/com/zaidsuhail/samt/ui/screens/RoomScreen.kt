package com.zaidsuhail.samt.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.data.Room
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.GoldButton
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.Jadwal
import com.zaidsuhail.samt.ui.components.LineButton
import com.zaidsuhail.samt.ui.components.LineIcon
import com.zaidsuhail.samt.ui.components.NoticeLine
import com.zaidsuhail.samt.ui.components.SmallCaps
import com.zaidsuhail.samt.ui.components.drawKaaba
import com.zaidsuhail.samt.ui.components.rememberFieldOff
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Measure a wall by pressing the back of the phone flat against it. The phone's camera then points straight
 * into the wall, so the app knows which way you face when you face that wall, and gives the Qibla as a turn
 * from there. Walls don't move, so a saved room keeps working even where the compass is unsettled.
 */
@Composable
fun RoomScreen(vm: SamtViewModel, onSun: () -> Unit) {
    val place by vm.place.collectAsState()
    val hs by vm.heading.state.collectAsState()
    val rooms by vm.rooms.collectAsState()
    val q = place.qibla?.bearing
    var facing by remember { mutableStateOf<Double?>(null) }
    var shown by remember { mutableStateOf<Room?>(null) }
    var measuring by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val fieldOff = rememberFieldOff(place, hs)

    // Back of the phone flat on a wall: the screen is upright, the camera looks level into the wall.
    val againstWall = !hs.cameraElevation.isNaN() && abs(hs.cameraElevation) <= 12.0

    // Average the direction over a second and a half, so one wobble does not decide the wall.
    LaunchedEffect(measuring) {
        if (!measuring) return@LaunchedEffect
        var sx = 0.0
        var sy = 0.0
        var n = 0
        repeat(30) {
            val a = vm.heading.state.value.cameraAzimuth
            if (!a.isNaN()) {
                sx += cos(Math.toRadians(a))
                sy += sin(Math.toRadians(a))
                n++
            }
            delay(50)
        }
        if (n > 0) facing = Angles.norm360(Math.toDegrees(atan2(sy, sx)))
        measuring = false
    }

    val relative: Double? = shown?.relative ?: facing?.let { f -> q?.let { Angles.norm180(it - f) } }

    Column(Modifier.fillMaxSize()) {
        Header(ArtData.titleRoom, "الغرفة", "ROOM · LINE UP WITH A WALL")
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            WallPlan(relative)

            if (relative != null) {
                val turn = abs(relative).roundToInt()
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when {
                            turn == 0 -> "Straight ahead"
                            turn == 180 -> "Turn right round"
                            else -> "Turn $turn° ${if (relative > 0) "right" else "left"}"
                        },
                        style = Type.bigNumber.copy(fontSize = 40.sp, lineHeight = 44.sp),
                    )
                    Text(
                        "Stand facing ${shown?.name?.let { "the wall saved as $it" } ?: "this wall"}, then turn ${Angles.fmt(abs(relative), 1)}° " +
                            "${if (relative >= 0) "to the right" else "to the left"}. You are then facing the Qibla.",
                        style = Type.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Jadwal(Modifier.fillMaxWidth()) {
                Text(if (facing == null && shown == null) "Measure a wall" else "Measure again", style = Type.title)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Stand facing a wall. Press the back of your phone flat against it, screen facing you, and tap Measure.",
                    style = Type.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SmallCaps("Phone", Modifier.weight(1f))
                    Text(
                        when {
                            hs.cameraElevation.isNaN() -> "Waiting for the sensors"
                            againstWall -> "Flat against the wall"
                            else -> "Hold it upright, back on the wall"
                        },
                        style = Type.bodySmall.copy(color = if (againstWall) Palette.Green else Palette.Text2),
                    )
                }
                Spacer(Modifier.height(10.dp))
                GoldButton(
                    if (measuring) "Hold still…" else "Measure",
                    { shown = null; measuring = true },
                    Modifier.fillMaxWidth(),
                    enabled = !measuring && againstWall && q != null && !hs.cameraAzimuth.isNaN(),
                )
            }

            when {
                hs.hold != null -> NoticeLine(Palette.Green, "Using the gyro hold: walls measure exactly")
                fieldOff -> NoticeLine(Palette.Red, "Compass unsettled here: set it with the sun", "Sun", onSun)
            }

            if (facing != null && shown == null && q != null) {
                Jadwal(Modifier.fillMaxWidth()) {
                    SmallCaps("Save this wall")
                    Spacer(Modifier.height(6.dp))
                    BasicTextField(
                        value = name,
                        onValueChange = { name = it.take(40) },
                        singleLine = true,
                        textStyle = Type.body,
                        cursorBrush = SolidColor(Palette.Gold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .border(1.dp, Palette.Gold.copy(alpha = 0.6f))
                            .background(Palette.Panel)
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .semantics { contentDescription = "Room name" },
                        decorationBox = { inner ->
                            Box {
                                if (name.isEmpty()) Text("e.g. Bedroom, window wall", style = Type.body.copy(color = Palette.Text3))
                                inner()
                            }
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    GoldButton(
                        "Save",
                        {
                            val method = vm.heading.state.value.hold?.source?.label ?: "compass"
                            val r = Room(System.currentTimeMillis(), name.ifBlank { "Room" }.trim(), facing!!, q, method, System.currentTimeMillis())
                            vm.saveRoom(r)
                            shown = r
                            facing = null
                            name = ""
                        },
                        Modifier.fillMaxWidth(),
                    )
                }
            }

            if (rooms.isNotEmpty()) {
                SmallCaps("Saved walls")
                Jadwal(Modifier.fillMaxWidth()) {
                    rooms.forEachIndexed { i, r ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable(role = Role.Button) { shown = r; facing = null },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(r.name, style = Type.body)
                                Text(
                                    "Face the wall, turn ${Angles.fmt(abs(r.relative), 1)}° ${if (r.relative >= 0) "right" else "left"} · set by ${r.method}",
                                    style = Type.caption,
                                )
                            }
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .clickable(role = Role.Button) { vm.deleteRoom(r.id); if (shown?.id == r.id) shown = null }
                                    .semantics { contentDescription = "Delete ${r.name}" },
                                contentAlignment = Alignment.Center,
                            ) { LineIcon("trash", Palette.Text3, 20.dp) }
                        }
                        if (i < rooms.size - 1) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Gold.copy(alpha = 0.2f)))
                    }
                }
            }
            if (shown != null || facing != null) {
                LineButton("Clear", { shown = null; facing = null }, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** The wall at the top, you facing it, and the turn to the Qibla. */
@Composable
private fun WallPlan(relative: Double?) {
    val measurer = rememberTextMeasurer()
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(230.dp),
    ) {
        val w = size.width
        val gold = Palette.Gold
        val wallY = 26.dp.toPx()
        val wallH = 12.dp.toPx()
        // The wall, with brick-like hatching
        val left = w * 0.08f
        val right = w * 0.92f
        drawRect(gold.copy(alpha = 0.18f), Offset(left, wallY - wallH), Size(right - left, wallH))
        var x = left
        while (x < right) {
            drawLine(gold.copy(alpha = 0.35f), Offset(x, wallY), Offset(x + wallH, wallY - wallH), 1f)
            x += 9.dp.toPx()
        }
        drawLine(gold, Offset(left, wallY), Offset(right, wallY), 2.dp.toPx())
        val label = TextStyle(fontFamily = Fonts.Body, fontSize = 11.sp, color = Palette.Text2)
        drawText(measurer, "WALL", Offset(left, wallY - wallH - 16.dp.toPx()), label.copy(letterSpacing = 2.sp))

        // You, facing the wall. When the Qibla is behind you, stand in the middle so the line has room.
        val behind = relative != null && abs(relative) > 90.0
        val you = Offset(w / 2, if (behind) (wallY + size.height) / 2 + 8.dp.toPx() else size.height - 34.dp.toPx())
        drawLine(Palette.Text.copy(alpha = 0.5f), you, Offset(w / 2, wallY + 6.dp.toPx()), 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        drawCircle(Palette.Panel, 13.dp.toPx(), you)
        drawCircle(gold, 13.dp.toPx(), you, style = Stroke(1.5.dp.toPx()))
        val arrow = Path().apply {
            moveTo(you.x, you.y - 8.dp.toPx())
            lineTo(you.x + 6.dp.toPx(), you.y + 4.dp.toPx())
            lineTo(you.x, you.y + 1.dp.toPx())
            lineTo(you.x - 6.dp.toPx(), you.y + 4.dp.toPx())
            close()
        }
        drawPath(arrow, gold)
        drawText(measurer, "you", Offset(you.x + 18.dp.toPx(), you.y - 8.dp.toPx()), label)

        if (relative != null) {
            val a = Math.toRadians(relative)
            val dx = sin(a).toFloat()
            val dy = -cos(a).toFloat()
            // As long as the line can be while the Kaaba at its end stays inside the drawing
            val m = 22.dp.toPx()
            var len = size.height - 70.dp.toPx()
            if (dx > 1e-3f) len = min(len, (w - m - you.x) / dx)
            if (dx < -1e-3f) len = min(len, (m - you.x) / dx)
            if (dy > 1e-3f) len = min(len, (size.height - m - you.y) / dy)
            if (dy < -1e-3f) len = min(len, (wallY + m - you.y) / dy)
            val end = Offset(you.x + len * dx, you.y + len * dy)
            drawLine(gold, you, end, 2.2.dp.toPx(), cap = StrokeCap.Round)
            val r = 40.dp.toPx()
            drawArc(
                gold,
                startAngle = -90f,
                sweepAngle = relative.toFloat(),
                useCenter = false,
                topLeft = Offset(you.x - r, you.y - r),
                size = Size(2 * r, 2 * r),
                style = Stroke(1.5.dp.toPx()),
            )
            val mid = Math.toRadians(relative / 2)
            val lr = 58.dp.toPx()
            val txt = measurer.measure(
                "${Angles.fmt(abs(relative), 1)}°",
                TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = gold),
            )
            drawText(txt, topLeft = Offset(you.x + (lr * sin(mid)).toFloat() - txt.size.width / 2f, you.y - (lr * cos(mid)).toFloat() - txt.size.height / 2f))
            drawKaaba(end, 30.dp.toPx())
        }
    }
}
