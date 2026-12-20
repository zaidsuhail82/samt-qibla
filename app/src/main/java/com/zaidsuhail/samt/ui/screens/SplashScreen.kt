package com.zaidsuhail.samt.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.Calligraphy
import com.zaidsuhail.samt.ui.components.KaabaGlyph
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.delay

/** Opening screen: the name in Kufic, and the developer credit. Tap to skip. */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        fade.animateTo(1f, tween(650))
        delay(1300)
        fade.animateTo(0f, tween(350))
        onDone()
    }
    Box(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDone() }
            .graphicsLayer { alpha = fade.value },
    ) {
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            KaabaGlyph(64.dp)
            Spacer(Modifier.height(22.dp))
            Calligraphy(ArtData.logo, 64.dp, "سمت")
            Spacer(Modifier.height(10.dp))
            Text(
                "S A M T",
                style = Type.value.copy(fontFamily = Fonts.Display, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = Palette.Gold, letterSpacing = 6.sp),
            )
            Text("Qibla compass", style = Type.bodySmall)
        }
        Text(
            "Developed by Muhammad Zaid Suhail",
            style = Type.caption,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp),
        )
    }
}
