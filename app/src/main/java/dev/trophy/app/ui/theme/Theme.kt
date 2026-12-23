package dev.trophy.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val Gold = Color(0xFFC08A1E)
private val GoldLight = Color(0xFFE9B949)
private val Ink = Color(0xFF1F1B16)
private val Paper = Color(0xFFFBF7F0)

private val LightColors = lightColorScheme(
    primary = Color(0xFF7A5300),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDEA6),
    onPrimaryContainer = Color(0xFF271900),
    secondary = Color(0xFF6B5D3F),
    tertiary = Color(0xFF4A6547),
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEEE1CF),
    onSurfaceVariant = Color(0xFF4E4639),
    // Card backgrounds: a clear step up from the page so boxed choices stand out.
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6EFE4),
    surfaceContainer = Color(0xFFF1E8DB),
    surfaceContainerHigh = Color(0xFFEBE1D2),
    surfaceContainerHighest = Color(0xFFE5DAC9),
    outlineVariant = Color(0xFFD5C7B3),
)

private val DarkColors = darkColorScheme(
    primary = GoldLight,
    onPrimary = Color(0xFF412D00),
    primaryContainer = Color(0xFF5D4200),
    onPrimaryContainer = Color(0xFFFFDEA6),
    secondary = Color(0xFFD7C4A0),
    tertiary = Color(0xFFB0CFAA),
    background = Ink,
    onBackground = Color(0xFFEAE1D9),
    surface = Ink,
    onSurface = Color(0xFFEAE1D9),
    surfaceVariant = Color(0xFF4E4639),
    onSurfaceVariant = Color(0xFFD1C5B4),
    surfaceContainerLowest = Color(0xFF15120E),
    surfaceContainerLow = Color(0xFF27221C),
    surfaceContainer = Color(0xFF2C2620),
    surfaceContainerHigh = Color(0xFF332D26),
    surfaceContainerHighest = Color(0xFF3B342C),
    outlineVariant = Color(0xFF4E4639),
)

private val TrophyShapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp))

/** Whether the app is showing its dark theme (chosen in Settings, not the system setting). */
val LocalDarkTheme = staticCompositionLocalOf { true }

@Composable
fun TrophyTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
        MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, shapes = TrophyShapes, content = content)
    }
}
