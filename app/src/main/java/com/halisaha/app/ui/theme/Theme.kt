package com.halisaha.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Saha yeşili temalı renk paleti
val Grass = Color(0xFF2E7D32)
val GrassDark = Color(0xFF1B5E20)
val Turf = Color(0xFF00897B)
val Amber = Color(0xFFFFB300)
val Orange = Color(0xFFE65100)
val TakenGray = Color(0xFF9E9E9E)
val Danger = Color(0xFFC62828)

private val LightColors = lightColorScheme(
    primary = Grass,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8E6C9),
    onPrimaryContainer = GrassDark,
    secondary = Turf,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB2DFDB),
    tertiary = Amber,
    background = Color(0xFFF4F7F3),
    surface = Color.White,
    error = Danger
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF81C784),
    onPrimary = Color(0xFF0B3D0E),
    primaryContainer = Color(0xFF1B5E20),
    onPrimaryContainer = Color(0xFFC8E6C9),
    secondary = Color(0xFF4DB6AC),
    tertiary = Amber,
    background = Color(0xFF0F140F),
    surface = Color(0xFF182018),
    error = Color(0xFFEF9A9A)
)

@Composable
fun SahaBulTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
