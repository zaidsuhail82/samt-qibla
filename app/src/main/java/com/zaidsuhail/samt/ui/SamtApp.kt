package com.zaidsuhail.samt.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.data.CrashLog
import com.zaidsuhail.samt.ui.components.BottomNav
import com.zaidsuhail.samt.ui.components.CrashDialog
import com.zaidsuhail.samt.ui.components.Tab
import com.zaidsuhail.samt.ui.screens.AtlasScreen
import com.zaidsuhail.samt.ui.screens.CalibrateScreen
import com.zaidsuhail.samt.ui.screens.DetailsScreen
import com.zaidsuhail.samt.ui.screens.QiblaScreen
import com.zaidsuhail.samt.ui.screens.RoomScreen
import com.zaidsuhail.samt.ui.screens.SkyFixScreen
import com.zaidsuhail.samt.ui.screens.SplashScreen
import com.zaidsuhail.samt.ui.screens.SunScreen
import com.zaidsuhail.samt.ui.theme.ManuscriptBackground
import com.zaidsuhail.samt.ui.theme.SamtTheme

enum class Screen { QIBLA, SUN, ROOM, ATLAS, DETAILS, CALIBRATE, SKY }

private fun Screen.tab(): Tab? = when (this) {
    Screen.QIBLA, Screen.DETAILS, Screen.CALIBRATE -> Tab.QIBLA
    Screen.SUN, Screen.SKY -> Tab.SUN
    Screen.ROOM -> Tab.ROOM
    Screen.ATLAS -> Tab.ATLAS
}

@Composable
fun SamtApp(vm: SamtViewModel) {
    SamtTheme {
        val context = LocalContext.current
        var crash by remember { mutableStateOf(CrashLog.take(context)) }
        var screen by rememberSaveable { mutableStateOf(Screen.QIBLA) }
        var previous by rememberSaveable { mutableStateOf(Screen.QIBLA) }
        fun go(s: Screen) {
            previous = screen
            screen = s
        }

        val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            vm.permissionChanged()
        }
        // Ask for location once the opening screen with the developer credit has finished.
        var asked by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(vm.splashDone) {
            if (vm.splashDone && !asked && !vm.location.hasPermission()) {
                asked = true
                permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }

        BackHandler(enabled = screen != Screen.QIBLA) {
            screen = when (screen) {
                Screen.DETAILS, Screen.CALIBRATE -> Screen.QIBLA
                Screen.SKY -> if (previous == Screen.SKY) Screen.SUN else previous
                else -> Screen.QIBLA
            }
        }

        ManuscriptBackground {
            if (!vm.splashDone) {
                SplashScreen(onDone = { vm.splashDone = true })
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .weight(1f)
                            .statusBarsPadding(),
                    ) {
                        AnimatedContent(
                            targetState = screen,
                            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                            label = "screen",
                        ) { s ->
                            when (s) {
                                Screen.QIBLA -> QiblaScreen(
                                    vm,
                                    onDetails = { go(Screen.DETAILS) },
                                    onCalibrate = { go(Screen.CALIBRATE) },
                                    onAtlas = { go(Screen.ATLAS) },
                                    onSun = { go(Screen.SUN) },
                                    askLocation = {
                                        permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                                    },
                                )
                                Screen.SUN -> SunScreen(vm, onSkyFix = { go(Screen.SKY) })
                                Screen.ROOM -> RoomScreen(vm, onSun = { go(Screen.SUN) })
                                Screen.ATLAS -> AtlasScreen(vm, onUsed = { go(Screen.QIBLA) })
                                Screen.DETAILS -> DetailsScreen(vm, onBack = { screen = Screen.QIBLA })
                                Screen.CALIBRATE -> CalibrateScreen(vm, onBack = { screen = Screen.QIBLA })
                                Screen.SKY -> SkyFixScreen(vm, onDone = { screen = Screen.QIBLA }, onBack = { screen = Screen.SUN })
                            }
                        }
                    }
                    crash?.let { CrashDialog(it) { crash = null } }
                    if (screen != Screen.SKY) {
                        BottomNav(screen.tab()) { t ->
                            go(
                                when (t) {
                                    Tab.QIBLA -> Screen.QIBLA
                                    Tab.SUN -> Screen.SUN
                                    Tab.ROOM -> Screen.ROOM
                                    Tab.ATLAS -> Screen.ATLAS
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
