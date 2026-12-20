package com.zaidsuhail.samt

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.zaidsuhail.samt.data.CrashLog
import com.zaidsuhail.samt.ui.SamtApp
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.ThemeMode
import com.zaidsuhail.samt.widget.PrayerWidget

class MainActivity : ComponentActivity() {
    private val vm: SamtViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashLog.install(this)
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // Set the colours before the first frame, so a day theme doesn't flash dark at start.
        val nightPhone = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        Palette.dark = when (vm.theme.value) {
            ThemeMode.SYSTEM -> nightPhone
            ThemeMode.DAY -> false
            ThemeMode.NIGHT -> true
        }
        bars(lightBackground = !Palette.dark)
        if (intent?.getStringExtra(PrayerWidget.EXTRA_OPEN) == "prayer") vm.openPrayer = true
        setContent { SamtApp(vm) }
    }

    /** Dark status bar icons over a light page, light ones over a dark page. */
    fun bars(lightBackground: Boolean) {
        val clear = android.graphics.Color.TRANSPARENT
        val style = if (lightBackground) SystemBarStyle.light(clear, clear) else SystemBarStyle.dark(clear)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getStringExtra(PrayerWidget.EXTRA_OPEN) == "prayer") vm.openPrayer = true
    }

    override fun onStart() {
        super.onStart()
        vm.onStart()
    }

    override fun onStop() {
        vm.onStop()
        super.onStop()
    }
}
