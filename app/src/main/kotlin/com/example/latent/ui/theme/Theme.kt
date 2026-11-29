package com.example.latent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val LatentColorScheme = darkColorScheme(
    primary = LatentColors.Accent,
    onPrimary = LatentColors.OnAccent,
    secondary = LatentColors.Paper,
    onSecondary = LatentColors.Bg,
    tertiary = LatentColors.Recording,
    background = LatentColors.Bg,
    onBackground = LatentColors.Paper,
    surface = LatentColors.Surface,
    onSurface = LatentColors.Paper,
    surfaceVariant = LatentColors.Control,
    onSurfaceVariant = LatentColors.Text2,
    outline = LatentColors.Border,
    error = LatentColors.Recording,
    onError = LatentColors.Paper,
)

@Composable
fun LatentTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LatentColorScheme,
        typography = LatentTypography,
        content = content,
    )
}
