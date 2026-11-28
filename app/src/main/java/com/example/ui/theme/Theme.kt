package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = MamunBluePrimary,
    onPrimary = Color.White,
    primaryContainer = MamunBlueDeep,
    onPrimaryContainer = Color(0xFFDBE4FF),
    secondary = MamunCyanAccent,
    onSecondary = MamunBlueMidnight,
    secondaryContainer = Color(0xFF0A3352),
    onSecondaryContainer = Color(0xFFC4F1FF),
    tertiary = MamunEmerald,
    onTertiary = Color.White,
    error = MamunCrimson,
    onError = Color.White,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = Color(0xFF1E2D63)
)

private val LightColorScheme = lightColorScheme(
    primary = MamunBluePrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDFE7FF),
    onPrimaryContainer = MamunBlueDeep,
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8F3FF),
    onSecondaryContainer = Color(0xFF04324D),
    tertiary = MamunEmerald,
    onTertiary = Color.White,
    error = MamunCrimson,
    onError = Color.White,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = Color(0xFFE3EAFA)
)

val MamunTalkShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

enum class AppThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun MamunTalkTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (useDark) DarkColorScheme else LightColorScheme,
        typography = Typography,
        shapes = MamunTalkShapes,
        content = content
    )
}
