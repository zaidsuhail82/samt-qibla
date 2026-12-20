package com.zaidsuhail.samt.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.PlaceUi
import com.zaidsuhail.samt.sensors.HeadingState
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * True while the magnetic field is far from the Earth's field for this place (World Magnetic Model), so the
 * compass can't be trusted. Indoors the field is often a little off, so only a large difference counts, and
 * only once it has lasted a few seconds.
 */
@Composable
fun rememberFieldOff(place: PlaceUi, hs: HeadingState): Boolean {
    val expectedF = place.field?.f?.div(1000.0)
    val expectedDip = place.field?.inclination
    val fieldDev = if (expectedF != null && !hs.fieldUt.isNaN()) abs(hs.fieldUt - expectedF) / expectedF else 0.0
    val dipDev = if (expectedDip != null && !hs.dipDeg.isNaN()) abs(hs.dipDeg - expectedDip) else 0.0
    val bad = fieldDev > 0.25 || dipDev > 10.0
    val good = fieldDev < 0.18 && dipDev < 7.0
    var off by remember { mutableStateOf(false) }
    LaunchedEffect(bad, good) {
        if (bad && !off) {
            delay(4000)
            off = true
        } else if (good && off) {
            delay(1500)
            off = false
        }
    }
    return off
}

/** A one-line notice in a slot of fixed height, so showing it never pushes the compass around. */
@Composable
fun NoticeLine(color: Color, text: String, action: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.55f))
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Dot(color)
        Text(
            text,
            style = Type.bodySmall.copy(color = Palette.Text, fontSize = 14.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (action != null && onAction != null) {
            Text(
                action,
                style = TextStyle(fontFamily = Fonts.Display, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Palette.Gold),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            )
        }
    }
}
