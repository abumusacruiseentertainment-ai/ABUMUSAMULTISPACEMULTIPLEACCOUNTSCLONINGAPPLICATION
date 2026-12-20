package com.abumusa.multispace.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.abumusa.multispace.domain.ThemeMode

/** Accent palette offered when personalising a cloned instance. Stored as ARGB longs. */
object Palette {
    val accentChoices: List<Long> = listOf(
        0xFF5B6CFF, 0xFF00B8A9, 0xFFFF7A59, 0xFFB45BFF, 0xFFFFB020, 0xFF2FA8FF, 0xFFFF5C8A
    )
    val iconKeys: List<String> = listOf("default", "chat", "camera", "mail", "globe", "shield", "star")

    val stateActive = Color(0xFF2FBF71)
    val statePending = Color(0xFFFFB020)
    val stateUnavailable = Color(0xFFE0575B)
    val statePrivate = Color(0xFFB45BFF)
}

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9AA8FF),
    onPrimary = Color(0xFF10173D),
    primaryContainer = Color(0xFF2B3568),
    onPrimaryContainer = Color(0xFFDDE1FF),
    secondary = Color(0xFF5FD3C6),
    onSecondary = Color(0xFF00332E),
    secondaryContainer = Color(0xFF13473F),
    onSecondaryContainer = Color(0xFFB9F1E8),
    tertiary = Color(0xFFFFB59C),
    background = Color(0xFF0E1118),
    onBackground = Color(0xFFE7E9F0),
    surface = Color(0xFF141822),
    onSurface = Color(0xFFE7E9F0),
    surfaceVariant = Color(0xFF1E2432),
    onSurfaceVariant = Color(0xFFB9BFCC),
    outline = Color(0xFF3A4254),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF3F0A0A),
    errorContainer = Color(0xFF4A1A1A),
    onErrorContainer = Color(0xFFFFD9D9)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF3D4FD6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDEE1FF),
    onPrimaryContainer = Color(0xFF0B1240),
    secondary = Color(0xFF0E8C80),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFF5EE),
    onSecondaryContainer = Color(0xFF05322D),
    tertiary = Color(0xFFB5542F),
    background = Color(0xFFF7F8FC),
    onBackground = Color(0xFF12151E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF12151E),
    surfaceVariant = Color(0xFFEDEFF5),
    onSurfaceVariant = Color(0xFF4A5160),
    outline = Color(0xFFCCD1DC),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

@Composable
fun MultiSpaceTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
