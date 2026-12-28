package com.mooncamera.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class FluentColors(
    val panelTop: Color,
    val panelBottom: Color,
    val panelTopStrong: Color,
    val panelBottomStrong: Color,
    val borderSubtle: Color,
    val specularSheen: Color,
    val chipInactive: Color,
    val contentPrimary: Color,
    val contentSecondary: Color
)

private val LunarFluentColors = FluentColors(
    panelTop = Color(0x881A1D24),
    panelBottom = Color(0xAA0C0E12),
    panelTopStrong = Color(0xC81E2128),
    panelBottomStrong = Color(0xDE0E1014),
    borderSubtle = Color.White.copy(alpha = 0.16f),
    specularSheen = Color.White.copy(alpha = 0.08f),
    chipInactive = Color.White.copy(alpha = 0.11f),
    contentPrimary = Color.White,
    contentSecondary = Color.White.copy(alpha = 0.72f)
)

private val NightVisionFluentColors = FluentColors(
    panelTop = Color(0x94240707),
    panelBottom = Color(0xBA100303),
    panelTopStrong = Color(0xD02A0808),
    panelBottomStrong = Color(0xE6140303),
    borderSubtle = Color(0xFFFF8A80).copy(alpha = 0.22f),
    specularSheen = Color(0xFFFF5252).copy(alpha = 0.09f),
    chipInactive = Color(0xFFFF8A80).copy(alpha = 0.12f),
    contentPrimary = Color(0xFFFFCDD2),
    contentSecondary = Color(0xFFFFCDD2).copy(alpha = 0.70f)
)

val LocalFluentColors = staticCompositionLocalOf { LunarFluentColors }

private val MoonColorScheme = darkColorScheme(
    primary = Color(0xFFFFD54F),      // Warm lunar gold
    onPrimary = Color(0xFF1A1A1A),
    secondary = Color(0xFF90CAF9),
    background = Color(0xFF000000),
    surface = Color(0xFF121418),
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
    val fluentColors = if (nightVision) NightVisionFluentColors else LunarFluentColors
    CompositionLocalProvider(LocalFluentColors provides fluentColors) {
        MaterialTheme(
            colorScheme = if (nightVision) NightVisionColorScheme else MoonColorScheme,
            content = content
        )
    }
}
