package com.triptales.shared.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.triptales.shared.core.common.ThemePreference

private val LightColors = lightColorScheme(
    primary = Color(0xFF1E6F5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5F0E7),
    onPrimaryContainer = Color(0xFF062E25),
    secondary = Color(0xFFD95D39),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDBD1),
    onSecondaryContainer = Color(0xFF3E1104),
    tertiary = Color(0xFF3D5A80),
    background = Color(0xFFF8F9FA),
    onBackground = Color(0xFF161A1D),
    surface = Color.White,
    onSurface = Color(0xFF161A1D),
    surfaceVariant = Color(0xFFEEF1F4),
    onSurfaceVariant = Color(0xFF4A5568),
    outline = Color(0xFFD0D7DE)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF56C5A9),
    onPrimary = Color(0xFF042920),
    primaryContainer = Color(0xFF144D40),
    onPrimaryContainer = Color(0xFFCFF5EA),
    secondary = Color(0xFFFF8C6B),
    onSecondary = Color(0xFF3E1104),
    secondaryContainer = Color(0xFF6B2A17),
    onSecondaryContainer = Color(0xFFFFDBD1),
    tertiary = Color(0xFF98C1D9),
    background = Color(0xFF0F1418),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF171D23),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF222B34),
    onSurfaceVariant = Color(0xFFA0AEC0),
    outline = Color(0xFF303B47)
)

@Composable
fun TripTalesTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        typography = Typography(),
        content = content
    )
}
