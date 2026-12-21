package com.zaidsuhail.samt.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.ui.art.Art
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type

/** Screen title: Kufic calligraphy over a small-caps English line, with optional buttons each side. */
@Composable
fun Header(
    art: Art,
    arabic: String,
    subtitle: String,
    left: (@Composable () -> Unit)? = null,
    right: (@Composable () -> Unit)? = null,
    subtitleColor: Color = Palette.Text2,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { left?.invoke() }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Calligraphy(art, 30.dp, arabic)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, style = Type.label.copy(fontSize = 10.5.sp, color = subtitleColor), textAlign = TextAlign.Center)
        }
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { right?.invoke() }
    }
}

@Composable
fun FrameIconButton(icon: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .border(1.dp, Palette.Gold.copy(alpha = 0.35f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { LineIcon(icon, Palette.Gold, 20.dp) }
}

/** A panel with the double ruled frame (jadwal) used around text in old manuscripts. */
@Composable
fun Jadwal(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    fill: Color = Palette.Panel,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .drawBehind {
                val o = 4.dp.toPx()
                drawRect(
                    Palette.Gold.copy(alpha = 0.2f),
                    topLeft = Offset(-o, -o),
                    size = Size(size.width + 2 * o, size.height + 2 * o),
                    style = Stroke(1.dp.toPx()),
                )
            }
            .background(fill)
            .border(1.dp, Palette.Gold.copy(alpha = 0.55f))
            .padding(padding),
        content = content,
    )
}

@Composable
fun SmallCaps(text: String, modifier: Modifier = Modifier, color: Color = Palette.Text3) {
    Text(text.uppercase(), style = Type.label.copy(color = color), modifier = modifier)
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp) {
    Box(
        Modifier
            .size(size)
            .background(color, CircleShape)
            .border(1.5.dp, Color.Black.copy(alpha = 0.25f), CircleShape),
    )
}

@Composable
fun GoldButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: String? = null, enabled: Boolean = true) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .background(
                if (enabled) Brush.verticalGradient(listOf(Color(0xFFF1D896), Color(0xFFD2AC5C), Color(0xFFA9813A)))
                else Brush.verticalGradient(listOf(Color(0xFF5E5340), Color(0xFF4A412F))),
            )
            .border(1.dp, Color(0xFF6E5220))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (enabled) Color(0xFF1A1206) else Color(0xFFA2977D)
        if (icon != null) {
            LineIcon(icon, ink, 18.dp, 1.8f)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = ink))
    }
}

@Composable
fun LineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: String? = null, enabled: Boolean = true) {
    val c = if (enabled) Palette.Gold else Palette.Text3
    Row(
        modifier
            .heightIn(min = 48.dp)
            .background(Palette.Gold.copy(alpha = 0.07f))
            .border(BorderStroke(1.dp, c.copy(alpha = 0.6f)))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            LineIcon(icon, c, 18.dp, 1.7f)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = c))
    }
}

/** Elongated hexagon, like the title cartouches of manuscripts. */
val CartoucheShape = GenericShape { size, _ ->
    val c = 16f * (size.height / 46f)
    moveTo(c, 0f)
    lineTo(size.width - c, 0f)
    lineTo(size.width, size.height / 2)
    lineTo(size.width - c, size.height)
    lineTo(c, size.height)
    lineTo(0f, size.height / 2)
    close()
}

@Composable
fun Cartouche(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .background(Brush.horizontalGradient(listOf(Color(0xFF8C6A2B), Color(0xFFF1D896), Color(0xFF8C6A2B))), CartoucheShape)
            .padding(1.5.dp)
            .background(
                Brush.verticalGradient(if (Palette.dark) listOf(Color(0xFF17244E), Color(0xFF0D1638)) else listOf(Color(0xFFFBF6EA), Color(0xFFEFE4CA))),
                CartoucheShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.padding(horizontal = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** A notice that only appears when something needs attention. */
@Composable
fun Notice(color: Color, text: String, action: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Dot(color)
        Text(text, style = Type.bodySmall.copy(color = Palette.Text), modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(
                action,
                style = TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Palette.Gold),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 12.dp),
            )
        }
    }
}

enum class Tab(val label: String, val arabic: String, val icon: String) {
    QIBLA("Qibla", "القبلة", "qibla"),
    EARTH("Earth", "الأرض", "atlas"),
    PRAYER("Prayer", "الصلاة", "mosque"),
    SUN("Sun", "الشمس", "sun"),
    ROOM("Room", "الغرفة", "room"),
}

/** A choice in a row of choices. */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .heightIn(min = 40.dp)
            .background(if (selected) Palette.Gold.copy(alpha = 0.22f) else Color.Transparent)
            .border(1.dp, if (selected) Palette.Gold else Palette.Gold.copy(alpha = 0.35f))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { stateDescription = if (selected) "Selected" else "Not selected" }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.bodySmall.copy(color = if (selected) Palette.GoldPale else Palette.Text2))
    }
}

@Composable
fun GoldSwitch(on: Boolean, description: String, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(15.dp)
    Box(
        Modifier
            .size(width = 54.dp, height = 30.dp)
            .background(if (on) Palette.Gold.copy(alpha = 0.32f) else Palette.Panel, shape)
            .border(1.dp, if (on) Palette.Gold else Palette.Gold.copy(alpha = 0.4f), shape)
            .clickable(role = Role.Switch) { onChange(!on) }
            .semantics {
                contentDescription = description
                stateDescription = if (on) "On" else "Off"
            }
            .padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(24.dp).background(if (on) Palette.GoldPale else Palette.Text3, CircleShape))
    }
}

@Composable
fun CheckRow(text: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clickable(role = Role.Checkbox) { onChange(!checked) }
            .semantics { stateDescription = if (checked) "On" else "Off" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .background(if (checked) Palette.Gold.copy(alpha = 0.25f) else Color.Transparent)
                .border(1.dp, Palette.Gold.copy(alpha = 0.75f)),
            contentAlignment = Alignment.Center,
        ) { if (checked) LineIcon("check", Palette.GoldPale, 18.dp, 2.2f) }
        Spacer(Modifier.width(10.dp))
        Text(text, style = Type.bodySmall.copy(color = Palette.Text))
    }
}

/** One of several options, marked with a gold diamond. */
@Composable
fun RadioRow(text: String, selected: Boolean, sub: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { stateDescription = if (selected) "Selected" else "Not selected" }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(12.dp)
                    .rotate(45f)
                    .background(if (selected) Palette.Gold else Color.Transparent)
                    .border(1.dp, Palette.Gold.copy(alpha = 0.8f)),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = Type.bodySmall.copy(color = if (selected) Palette.GoldPale else Palette.Text))
            if (sub != null) Text(sub, style = Type.caption)
        }
    }
}

@Composable
fun BottomNav(current: Tab?, onSelect: (Tab) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Palette.NavTop, Palette.NavBottom)))
            .drawBehind {
                drawLine(Palette.Gold.copy(alpha = 0.5f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                drawLine(Palette.Gold.copy(alpha = 0.2f), Offset(0f, 3.dp.toPx()), Offset(size.width, 3.dp.toPx()), 1.dp.toPx())
            }
            .navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Tab.entries.forEach { t ->
                val on = t == current
                val c = if (on) Palette.Gold else Palette.Text3
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 62.dp)
                        .clickable(role = Role.Tab) { onSelect(t) }
                        .semantics { contentDescription = t.label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .rotate(45f)
                            .background(if (on) Palette.Gold else Color.Transparent),
                    )
                    Spacer(Modifier.height(3.dp))
                    LineIcon(t.icon, c, 22.dp)
                    Text(t.label, style = Type.caption.copy(color = c, fontSize = 12.sp))
                    Text(t.arabic, style = Type.arabic.copy(color = c, fontSize = 10.sp, lineHeight = 12.sp))
                }
            }
        }
    }
}

/** A label and value row for the details tables. */
@Composable
fun InfoRow(label: String, value: String, dot: Color? = null, last: Boolean = false, valueStyle: TextStyle = Type.body) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .drawBehind {
                if (!last) drawLine(Palette.Gold.copy(alpha = 0.18f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, style = Type.bodySmall, modifier = Modifier.weight(1f))
        Text(value, style = valueStyle, textAlign = TextAlign.End)
        if (dot != null) Dot(dot)
    }
}
