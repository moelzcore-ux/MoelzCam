package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val MoelzLightColorScheme = lightColorScheme(
    primary = InkBlack,
    onPrimary = PaperSurface,
    primaryContainer = PaperSurface,
    onPrimaryContainer = InkBlack,
    secondary = ShutterRed,
    onSecondary = PaperSurface,
    tertiary = AccentAmber,
    onTertiary = InkBlack,
    background = PaperBackground,
    onBackground = InkBlack,
    surface = PaperSurface,
    onSurface = InkBlack,
    surfaceVariant = PaperBackground,
    onSurfaceVariant = InkMuted,
    outline = PaperCardBorder
)

private val MoelzDarkColorScheme = darkColorScheme(
    primary = DarkroomTextPrimary,
    onPrimary = DarkroomBlack,
    primaryContainer = DarkroomSurfaceElevated,
    onPrimaryContainer = DarkroomTextPrimary,
    secondary = ShutterRed,
    onSecondary = DarkroomTextPrimary,
    tertiary = BrassGold,
    onTertiary = DarkroomBlack,
    background = DarkroomBlack,
    onBackground = DarkroomTextPrimary,
    surface = DarkroomSurface,
    onSurface = DarkroomTextPrimary,
    surfaceVariant = DarkroomSurfaceElevated,
    onSurfaceVariant = DarkroomTextMuted,
    outline = ColorTokens.DarkOutline
)

private object ColorTokens {
    val DarkOutline = androidx.compose.ui.graphics.Color(0xFF3A3A36)
}

@Composable
fun MoelzCamTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MoelzDarkColorScheme else MoelzLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MoelzTypography,
        content = content
    )
}
