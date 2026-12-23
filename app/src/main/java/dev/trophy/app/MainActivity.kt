package dev.trophy.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.trophy.app.data.AppSettings
import dev.trophy.app.data.ThemeMode
import dev.trophy.app.ui.TrophyRoot
import dev.trophy.app.ui.common.LocalWeightUnit
import dev.trophy.app.ui.theme.TrophyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = (application as TrophyApplication).container.appPreferences
        setContent {
            // Starts from the defaults (dark) so there is no light flash while preferences load.
            val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val dark = settings.theme == ThemeMode.DARK
            DisposableEffect(dark) {
                val bars = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                onDispose {}
            }
            TrophyTheme(darkTheme = dark) {
                CompositionLocalProvider(LocalWeightUnit provides settings.unit) {
                    TrophyRoot()
                }
            }
        }
    }
}
