package com.snapcull.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF2E7D32),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7F0B1),
    onPrimaryContainer = Color(0xFF00210A),
    secondary = Color(0xFF00897B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB2DFDB),
    onSecondaryContainer = Color(0xFF00201C),
    tertiary = Color(0xFFC62828),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDAD6),
    onTertiaryContainer = Color(0xFF410001),
    background = Color(0xFFF7FBF7),
    onBackground = Color(0xFF1A1C1A),
    surface = Color.White,
    onSurface = Color(0xFF1A1C1A),
    surfaceVariant = Color(0xFFDEE5DE),
    onSurfaceVariant = Color(0xFF424940),
    outline = Color(0xFF737970),
    error = Color(0xFFC62828),
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF81C784),
    onPrimary = Color(0xFF0E2A12),
    primaryContainer = Color(0xFF1B5E20),
    onPrimaryContainer = Color(0xFFB7F0B1),
    secondary = Color(0xFF80CBC4),
    onSecondary = Color(0xFF00332E),
    secondaryContainer = Color(0xFF005048),
    onSecondaryContainer = Color(0xFFB2DFDB),
    tertiary = Color(0xFFEF9A9A),
    onTertiary = Color(0xFF4A0A0A),
    tertiaryContainer = Color(0xFF73342F),
    onTertiaryContainer = Color(0xFFFFDAD6),
    background = Color(0xFF121312),
    onBackground = Color(0xFFE2E3E2),
    surface = Color(0xFF1A1B1A),
    onSurface = Color(0xFFE2E3E2),
    surfaceVariant = Color(0xFF424940),
    onSurfaceVariant = Color(0xFFC2C9C2),
    outline = Color(0xFF8C938C),
    error = Color(0xFFEF9A9A),
    onError = Color(0xFF410001),
)

@Composable
fun SnapCullTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = SnapCullShapes,
        content = content,
    )
}
