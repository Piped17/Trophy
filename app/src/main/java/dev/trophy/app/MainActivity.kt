package dev.trophy.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.trophy.app.ui.TrophyRoot
import dev.trophy.app.ui.theme.TrophyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TrophyTheme {
                TrophyRoot()
            }
        }
    }
}
