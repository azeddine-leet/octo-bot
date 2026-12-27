package com.octobot.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF6A4DF4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE9E2FF),
    onPrimaryContainer = Color(0xFF24105E),
    secondary = Color(0xFFE84C7B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDCE6),
    onSecondaryContainer = Color(0xFF40001C),
    tertiary = Color(0xFF00A896),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F4FE),
    onBackground = Color(0xFF1B1A22),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1A22),
    surfaceVariant = Color(0xFFF0EDF9),
    onSurfaceVariant = Color(0xFF4A4658),
    outline = Color(0xFF7C7790),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFC9BCFF),
    onPrimary = Color(0xFF34158A),
    primaryContainer = Color(0xFF4B35C0),
    onPrimaryContainer = Color(0xFFE9E2FF),
    secondary = Color(0xFFFFB1C7),
    onSecondary = Color(0xFF65002E),
    secondaryContainer = Color(0xFF8C0F4A),
    onSecondaryContainer = Color(0xFFFFDCE6),
    tertiary = Color(0xFF4DD9C4),
    onTertiary = Color(0xFF003732),
    background = Color(0xFF14121D),
    onBackground = Color(0xFFE6E3EF),
    surface = Color(0xFF1C1A26),
    onSurface = Color(0xFFE6E3EF),
    surfaceVariant = Color(0xFF47435A),
    onSurfaceVariant = Color(0xFFC9C4DA),
    outline = Color(0xFF938EA8),
)

@Composable
fun OctoBotTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(),
        content = content,
    )
}
