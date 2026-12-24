package com.mooncamera.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MoonColorScheme = darkColorScheme(
    primary = Color(0xFFFFD54F),      // Warm lunar gold
    onPrimary = Color(0xFF1A1A1A),
    secondary = Color(0xFF90CAF9),
    background = Color(0xFF000000),
    surface = Color(0xFF121212),
    onBackground = Color.White,
    onSurface = Color.White
)

@Composable
fun MoonCameraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MoonColorScheme,
        content = content
    )
}
