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

private val NightVisionColorScheme = darkColorScheme(
    primary = Color(0xFFE53935),      // Deep astro red to preserve night vision
    onPrimary = Color(0xFF000000),
    secondary = Color(0xFFFF8A80),
    background = Color(0xFF000000),
    surface = Color(0xFF140505),
    onBackground = Color(0xFFFFCDD2),
    onSurface = Color(0xFFFFCDD2)
)

@Composable
fun MoonCameraTheme(
    nightVision: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (nightVision) NightVisionColorScheme else MoonColorScheme,
        content = content
    )
}
