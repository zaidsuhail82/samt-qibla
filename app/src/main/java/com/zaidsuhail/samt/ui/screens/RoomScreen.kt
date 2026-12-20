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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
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
import com.zaidsuhail.samt.ui.components.SmallCaps
import com.zaidsuhail.samt.ui.components.drawKaaba
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private enum class Step { IDLE, MEASURING, DONE }

@Composable
fun RoomScreen(vm: SamtViewModel) {
    val place by vm.place.collectAsState()
    val hs by vm.heading.state.collectAsState()
    val rooms by vm.rooms.collectAsState()
    val q = place.qibla?.bearing
    var step by remember { mutableStateOf(Step.IDLE) }
    var wall by remember { mutableStateOf<Double?>(null) }
    var shown by remember { mutableStateOf<Room?>(null) }
    var name by remember { mutableStateOf("") }
    var averaging by remember { mutableStateOf(false) }
    var lockMsg by remember { mutableStateOf<String?>(null) }

    // Average the heading over a second and a half, so one wobble does not decide the wall.
    LaunchedEffect(averaging) {
        if (!averaging) return@LaunchedEffect
        var sx = 0.0
        var sy = 0.0
        repeat(30) {
            val h = vm.heading.state.value.heading
            if (!h.isNaN()) {
                sx += cos(Math.toRadians(h))
                sy += sin(Math.toRadians(h))
            }
            delay(50)
        }
        wall = Angles.norm360(Math.toDegrees(atan2(sy, sx)))
        averaging = false
        step = Step.DONE
    }

    val relative: Double? = when {
        shown != null -> shown!!.relative
        wall != null && q != null -> Angles.norm180(q - wall!!)
        else -> null
    }

    Column(Modifier.fillMaxSize()) {
        Header(ArtData.titleRoom, "الغرفة", "ROOM · LINE UP WITH THE WALLS")
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RoomPlan(relative)
            if (relative != null) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${Angles.fmt(abs(relative), 1)}°", style = Type.bigNumber.copy(fontSize = 46.sp, lineHeight = 48.sp))
                        Spacer(Modifier.size(10.dp))
                        Text(if (relative >= 0) "right of the wall line" else "left of the wall line", style = Type.body.copy(fontSize = 16.sp), modifier = Modifier.padding(bottom = 8.dp))
                    }
                    val w = shown?.wallBearing ?: wall
                    if (w != null) Text("Wall runs at ${Angles.fmt(w, 1)}° (${Angles.compassName(w)})", style = Type.caption)
                }
            } else {
                Text(
                    "Lay the phone flat on the floor, a shelf or a table, with its long side touching a wall and its top edge pointing along the wall. Tap Measure. Samt then gives the Qibla as an angle from that wall, so you can line your mat up with the room itself.",
                    style = Type.bodySmall,
                )
            }

            when (step) {
                Step.IDLE, Step.DONE -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GoldButton(
                        if (step == Step.DONE) "Measure again" else "Measure a wall",
                        { shown = null; step = Step.MEASURING },
                        Modifier.weight(1f),
                        enabled = q != null && hs.available,
                    )
                    LineButton(
                        "Gyro lock",
                        {
                            lockMsg = if (vm.heading.holdFromCompass(System.currentTimeMillis())) {
                                "Locked. Walk in; the gyroscope holds the Qibla for a few minutes, metal or not."
                            } else {
                                "This phone has no gyroscope for a lock."
                            }
                        },
                        Modifier.weight(1f),
                        icon = "lock",
                        enabled = vm.heading.canHold,
                    )
                }
                Step.MEASURING -> Jadwal(Modifier.fillMaxWidth()) {
                    Text("Phone flat on the wall", style = Type.title)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when {
                            hs.heading.isNaN() -> "Waiting for the compass…"
                            hs.tilt > 15.0 -> "Lay the phone flat, long side against the wall."
                            else -> "Wall direction now: ${Angles.fmt(hs.heading, 1)}°"
                        },
                        style = Type.bodySmall,
                    )
                    Spacer(Modifier.height(10.dp))
                    GoldButton(
                        if (averaging) "Hold still…" else "Measure",
                        { averaging = true },
                        Modifier.fillMaxWidth(),
                        enabled = !averaging && !hs.heading.isNaN() && hs.tilt <= 15.0,
                    )
                }
            }
            lockMsg?.let { Text(it, style = Type.bodySmall.copy(color = Palette.Green)) }

            if (step == Step.DONE && wall != null && q != null) {
                Jadwal(Modifier.fillMaxWidth()) {
                    SmallCaps("Save this room")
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
                                if (name.isEmpty()) Text("e.g. Office basement", style = Type.body.copy(color = Palette.Text3))
                                inner()
                            }
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    GoldButton(
                        "Save",
                        {
                            val method = vm.heading.state.value.hold?.source?.label ?: "compass"
                            val r = Room(System.currentTimeMillis(), name.ifBlank { "Room" }.trim(), wall!!, q, method, System.currentTimeMillis())
                            vm.saveRoom(r)
                            shown = r
                            step = Step.IDLE
                            wall = null
                            name = ""
                        },
                        Modifier.fillMaxWidth(),
                    )
                }
            }

            if (rooms.isNotEmpty()) {
                SmallCaps("Saved rooms")
                Jadwal(Modifier.fillMaxWidth()) {
                    rooms.forEachIndexed { i, r ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable(role = Role.Button) { shown = r; wall = null; step = Step.IDLE },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(r.name, style = Type.body)
                                Text(
                                    "${Angles.fmt(abs(r.relative), 1)}° ${if (r.relative >= 0) "right" else "left"} of the wall · ${r.method}",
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
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** A floor plan in the style of the user's own sketch: the wall line, the Qibla line, and the angle between them. */
@Composable
private fun RoomPlan(relative: Double?) {
    val measurer = rememberTextMeasurer()
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(250.dp),
    ) {
        val w = size.width
        val h = size.height
        val room = Rect(w * 0.24f, h * 0.10f, w * 0.76f, h * 0.96f)
        val t = 7.dp.toPx()
        val gold = Palette.Gold
        val outer = Path().apply { addRect(room) }
        val inner = Path().apply { addRect(Rect(room.left + t, room.top + t, room.right - t, room.bottom - t)) }
        drawPath(outer, gold.copy(alpha = 0.16f))
        drawPath(inner, Palette.InkDeep)
        drawPath(outer, gold, style = Stroke(1.2.dp.toPx()))
        drawPath(inner, gold, style = Stroke(0.9.dp.toPx()))
        // Phone against the left wall, and the wall line
        val px = room.left + t + 2.dp.toPx()
        val py = room.top + room.height * 0.36f
        drawRect(gold, Offset(px, py), androidx.compose.ui.geometry.Size(11.dp.toPx(), 24.dp.toPx()), style = Stroke(1.3.dp.toPx()))
        drawLine(Palette.Text.copy(alpha = 0.5f), Offset(px + 5.5.dp.toPx(), py - 4.dp.toPx()), Offset(px + 5.5.dp.toPx(), room.top + t + 8.dp.toPx()), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        val label = androidx.compose.ui.text.TextStyle(fontFamily = Fonts.Body, fontSize = 10.sp, color = Palette.Text2)
        drawText(measurer, "phone flat", Offset(px + 16.dp.toPx(), py + 2.dp.toPx()), label)
        drawText(measurer, "on the wall", Offset(px + 16.dp.toPx(), py + 14.dp.toPx()), label)

        if (relative != null) {
            val mat = Offset(room.left + room.width * 0.42f, room.top + room.height * 0.74f)
            val ang = Math.toRadians(relative)
            val len = room.height * 0.82f
            val end = Offset(mat.x + (len * sin(ang)).toFloat(), mat.y - (len * cos(ang)).toFloat())
            drawLine(Palette.Text.copy(alpha = 0.45f), mat, Offset(mat.x, mat.y - room.height * 0.4f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            rotate(relative.toFloat(), pivot = mat) {
                val mw = 13.dp.toPx()
                val mh = 23.dp.toPx()
                drawRect(gold.copy(alpha = 0.16f), Offset(mat.x - mw, mat.y - mh), androidx.compose.ui.geometry.Size(2 * mw, 2 * mh))
                drawRect(gold, Offset(mat.x - mw, mat.y - mh), androidx.compose.ui.geometry.Size(2 * mw, 2 * mh), style = Stroke(1.dp.toPx()))
            }
            drawLine(gold, mat, end, 2.dp.toPx())
            val r = 46.dp.toPx()
            drawArc(
                gold,
                startAngle = -90f,
                sweepAngle = relative.toFloat(),
                useCenter = false,
                topLeft = Offset(mat.x - r, mat.y - r),
                size = androidx.compose.ui.geometry.Size(2 * r, 2 * r),
                style = Stroke(1.4.dp.toPx()),
            )
            val mid = Math.toRadians(relative / 2)
            val lr = 62.dp.toPx()
            val txt = measurer.measure("${Angles.fmt(abs(relative), 1)}°", androidx.compose.ui.text.TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = gold))
            drawText(txt, topLeft = Offset(mat.x + (lr * sin(mid)).toFloat() - txt.size.width / 2f, mat.y - (lr * cos(mid)).toFloat() - txt.size.height / 2f))
            drawKaaba(end, 20.dp.toPx())
        }
    }
}
