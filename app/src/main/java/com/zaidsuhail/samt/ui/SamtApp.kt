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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.zaidsuhail.samt.MainActivity
import com.zaidsuhail.samt.core.SkyColours
import com.zaidsuhail.samt.core.SunCalc
import com.zaidsuhail.samt.ui.screens.MathsScreen
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.SkyClock
import com.zaidsuhail.samt.ui.theme.SkyPaint
import kotlinx.coroutines.delay
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.data.CrashLog
import com.zaidsuhail.samt.ui.components.BottomNav
import com.zaidsuhail.samt.ui.components.CrashDialog
import com.zaidsuhail.samt.ui.components.Tab
import com.zaidsuhail.samt.ui.screens.AtlasScreen
import com.zaidsuhail.samt.ui.screens.CalibrateScreen
import com.zaidsuhail.samt.ui.screens.DetailsScreen
import com.zaidsuhail.samt.ui.screens.EarthScreen
import com.zaidsuhail.samt.ui.screens.MosqueScreen
import com.zaidsuhail.samt.ui.screens.PrayerScreen
import com.zaidsuhail.samt.ui.screens.QiblaScreen
import com.zaidsuhail.samt.ui.screens.RoomScreen
import com.zaidsuhail.samt.ui.screens.SkyFixScreen
import com.zaidsuhail.samt.ui.screens.SplashScreen
import com.zaidsuhail.samt.ui.screens.SunScreen
import com.zaidsuhail.samt.ui.theme.ManuscriptBackground
import com.zaidsuhail.samt.ui.theme.SamtTheme

enum class Screen { QIBLA, EARTH, PRAYER, SUN, ROOM, ATLAS, MOSQUES, DETAILS, CALIBRATE, SKY, MATHS }

private val MAIN = setOf(Screen.QIBLA, Screen.EARTH, Screen.PRAYER, Screen.SUN, Screen.ROOM)

private fun Screen.tab(): Tab? = when (this) {
    Screen.QIBLA, Screen.DETAILS, Screen.CALIBRATE -> Tab.QIBLA
    Screen.EARTH -> Tab.EARTH
    Screen.PRAYER, Screen.MOSQUES, Screen.MATHS -> Tab.PRAYER
    Screen.SUN, Screen.SKY -> Tab.SUN
    Screen.ROOM -> Tab.ROOM
    Screen.ATLAS -> null
}

@Composable
fun SamtApp(vm: SamtViewModel) {
    val theme by vm.theme.collectAsState()
    val textSize by vm.textSize.collectAsState()
    SamtTheme(theme, textSize.scale) {
        val context = LocalContext.current
        var crash by remember { mutableStateOf(CrashLog.take(context)) }
        var screen by rememberSaveable { mutableStateOf(Screen.QIBLA) }
        var previous by rememberSaveable { mutableStateOf(Screen.QIBLA) }
        var mathsFrom by rememberSaveable { mutableStateOf(Screen.PRAYER) }
        fun go(s: Screen) {
            previous = screen
            screen = s
        }
        // Screens opened from a tab (atlas, mosques, calibration, details) go back to that tab.
        fun back() {
            screen = if (previous in MAIN && previous != screen) previous else Screen.QIBLA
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
            when (screen) {
                Screen.DETAILS, Screen.CALIBRATE, Screen.ATLAS -> back()
                Screen.MOSQUES -> screen = Screen.PRAYER
                Screen.MATHS -> screen = mathsFrom
                Screen.SKY -> screen = if (previous == Screen.SKY) Screen.SUN else previous
                else -> screen = Screen.QIBLA
            }
        }

        LaunchedEffect(vm.openPrayer) {
            if (vm.openPrayer) {
                screen = Screen.PRAYER
                vm.openPrayer = false
            }
        }
        // The Prayer tab takes the colour of the real sky over the place its times are for.
        val place by vm.place.collectAsState()
        val prayer by vm.prayer.collectAsState()
        var minute by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(screen) {
            while (screen == Screen.PRAYER) {
                minute = System.currentTimeMillis()
                delay(20_000)
            }
        }
        val skyLat = prayer.mosque?.lat ?: place.lat
        val skyLon = prayer.mosque?.lon ?: place.lon
        val skyReady = prayer.mosque != null || place.ready
        val fixedSky = SkyClock.fixedAltitude
        val sky = if (screen == Screen.PRAYER && skyReady && vm.splashDone) {
            remember(skyLat, skyLon, minute, fixedSky) {
                val alt = fixedSky ?: SunCalc.position(minute, skyLat, skyLon).altitude
                val c = SkyColours.at(alt)
                SkyPaint(Color(0xFF000000.toInt() or c[0]), Color(0xFF000000.toInt() or c[1]), Color(0xFF000000.toInt() or c[2]), alt)
            }
        } else null
        // Status bar icons: dark over a light page or a bright sky, light otherwise.
        val lightTop = if (sky != null) sky.lightness > 0.5f else !Palette.dark
        LaunchedEffect(lightTop) { (context as? MainActivity)?.bars(lightBackground = lightTop) }

        ManuscriptBackground(sky = sky) {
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
                                Screen.EARTH -> EarthScreen(
                                    vm,
                                    onAtlas = { go(Screen.ATLAS) },
                                    onCalibrate = { go(Screen.CALIBRATE) },
                                    onSun = { go(Screen.SUN) },
                                )
                                Screen.PRAYER -> PrayerScreen(vm, sky, onMosques = { go(Screen.MOSQUES) }, onAtlas = { go(Screen.ATLAS) }, onMaths = { mathsFrom = Screen.PRAYER; go(Screen.MATHS) })
                                Screen.MATHS -> MathsScreen(vm, onBack = { screen = mathsFrom })
                                Screen.MOSQUES -> MosqueScreen(vm, onBack = { screen = Screen.PRAYER })
                                Screen.SUN -> SunScreen(vm, onSkyFix = { go(Screen.SKY) })
                                Screen.ROOM -> RoomScreen(vm, onSun = { go(Screen.SUN) })
                                Screen.ATLAS -> AtlasScreen(vm, onUsed = { back() }, onBack = { back() })
                                Screen.DETAILS -> DetailsScreen(vm, onBack = { back() }, onMaths = { mathsFrom = Screen.DETAILS; go(Screen.MATHS) })
                                Screen.CALIBRATE -> CalibrateScreen(vm, onBack = { back() })
                                Screen.SKY -> SkyFixScreen(vm, onDone = { screen = Screen.QIBLA }, onBack = { screen = Screen.SUN })
                            }
                        }
                    }
                    crash?.let { CrashDialog(it) { crash = null } }
                    if (screen != Screen.SKY) {
                        BottomNav(screen.tab() ?: previous.tab()) { t ->
                            go(
                                when (t) {
                                    Tab.QIBLA -> Screen.QIBLA
                                    Tab.EARTH -> Screen.EARTH
                                    Tab.PRAYER -> Screen.PRAYER
                                    Tab.SUN -> Screen.SUN
                                    Tab.ROOM -> Screen.ROOM
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
