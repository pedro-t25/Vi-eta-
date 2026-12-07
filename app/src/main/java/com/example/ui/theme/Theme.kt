package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val VinetaDarkColorScheme = darkColorScheme(
    primary = AmberGold,
    onPrimary = Color(0xFF1A1205),
    primaryContainer = Color(0xFF3A2B12),
    onPrimaryContainer = AmberGold,
    secondary = SlateMuted,
    onSecondary = ObsidianBackground,
    secondaryContainer = ObsidianSurfaceElevated,
    onSecondaryContainer = WarmIvory,
    tertiary = AmberGoldMuted,
    background = ObsidianBackground,
    onBackground = WarmIvory,
    surface = ObsidianSurface,
    onSurface = WarmIvory,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = Color(0xFF07080B),
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHighlight,
    outline = SlateBorder,
    outlineVariant = Color(0xFF1F2534),
    error = CoralError,
    onError = Color(0xFF280808)
)

@Composable
fun VinetaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VinetaDarkColorScheme,
        typography = VinetaTypography,
        content = content
    )
}
