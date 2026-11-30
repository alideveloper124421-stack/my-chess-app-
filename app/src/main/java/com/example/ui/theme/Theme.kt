package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val GlitchChessColorScheme = darkColorScheme(
    primary = BrassGold,
    onPrimary = ObsidianBg,
    primaryContainer = BrassGoldDark,
    onPrimaryContainer = BrassGold,
    secondary = CyanHint,
    onSecondary = ObsidianBg,
    secondaryContainer = ObsidianSurfaceHighest,
    onSecondaryContainer = IvoryText,
    tertiary = EmeraldAccent,
    onTertiary = ObsidianBg,
    error = CrimsonCheck,
    onError = IvoryText,
    background = ObsidianBg,
    onBackground = IvoryText,
    surface = ObsidianSurface,
    onSurface = IvoryText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = SlateTextMuted,
    outline = ObsidianBorder
)

val GlitchShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun GlitchChessTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GlitchChessColorScheme,
        typography = AppTypography,
        shapes = GlitchShapes,
        content = content
    )
}
