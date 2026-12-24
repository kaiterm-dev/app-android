package dev.kaiterm.kaiterm.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val StatusGreen = Color(0xFF3FB950)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF58A6FF),
    onPrimary = Color.White,
    secondary = Color(0xFF5FFFE0),
    tertiary = Color(0xFFFF9F6E),
    background = Color(0xFF101214),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF161A1D),
    onSurface = Color(0xFFE6EDF3),
    surfaceContainer = Color(0xFF1B2025),
    surfaceContainerHigh = Color(0xFF21262D),
    onSurfaceVariant = Color(0xFF9DAFC3),
    outline = Color(0xFF3B4650),
    outlineVariant = Color(0xFF30363D),
    error = Color(0xFFF85149)
)

@Composable
fun KaiTermTheme(
    accentColor: Color = Color(0xFF58A6FF),
    content: @Composable () -> Unit
) {
    val colors = DarkColorScheme.copy(
        primary = accentColor,
        primaryContainer = accentColor.copy(alpha = 0.18f),
        onPrimaryContainer = DarkColorScheme.onSurface
    )
    MaterialTheme(
        colorScheme = colors,
        typography = Typography,
        content = content
    )
}
