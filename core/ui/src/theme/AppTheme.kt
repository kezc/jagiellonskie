package com.wojtek.jagiellonskie.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF2D6A4F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB7E4C7),
    onPrimaryContainer = Color(0xFF082D1E),
    secondary = Color(0xFFB85C38),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDBCC),
    onSecondaryContainer = Color(0xFF3A1506),
    tertiary = Color(0xFF3E6373),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC2E8FA),
    onTertiaryContainer = Color(0xFF061F2A),
    background = Color(0xFFF8F7F4),
    onBackground = Color(0xFF1A1C1A),
    surface = Color(0xFFF8F7F4),
    onSurface = Color(0xFF1A1C1A),
    surfaceVariant = Color(0xFFE6E9E2),
    onSurfaceVariant = Color(0xFF424943),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F2EE),
    surfaceContainer = Color(0xFFECEBE6),
    surfaceContainerHigh = Color(0xFFE6E5DF),
    outline = Color(0xFF727972),
    outlineVariant = Color(0xFFC2C8C0),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8CD6AE),
    onPrimary = Color(0xFF003823),
    primaryContainer = Color(0xFF115137),
    onPrimaryContainer = Color(0xFFB7E4C7),
    secondary = Color(0xFFFFB599),
    onSecondary = Color(0xFF561F09),
    secondaryContainer = Color(0xFF74351C),
    onSecondaryContainer = Color(0xFFFFDBCC),
    tertiary = Color(0xFFA6CCE0),
    onTertiary = Color(0xFF0A3544),
    tertiaryContainer = Color(0xFF254B5B),
    onTertiaryContainer = Color(0xFFC2E8FA),
    background = Color(0xFF121412),
    onBackground = Color(0xFFE2E3DF),
    surface = Color(0xFF121412),
    onSurface = Color(0xFFE2E3DF),
    surfaceVariant = Color(0xFF414942),
    onSurfaceVariant = Color(0xFFC1C9C0),
    surfaceContainerLowest = Color(0xFF0D0F0D),
    surfaceContainerLow = Color(0xFF1A1C1A),
    surfaceContainer = Color(0xFF1E211E),
    surfaceContainerHigh = Color(0xFF282B28),
    outline = Color(0xFF8B938B),
    outlineVariant = Color(0xFF414942),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

@Composable
fun JagiellonskieTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
