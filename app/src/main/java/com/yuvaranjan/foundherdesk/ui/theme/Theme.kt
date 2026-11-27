package com.yuvaranjan.foundherdesk.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = DeepTeal,
    onPrimary = Color.White,
    primaryContainer = SoftTealTint,
    onPrimaryContainer = DeepTeal,
    secondary = VerifiedGreen,
    onSecondary = Color.White,
    secondaryContainer = VerifiedGreenTint,
    onSecondaryContainer = VerifiedGreen,
    tertiary = CheckpointAmber,
    onTertiary = Color.White,
    tertiaryContainer = CheckpointAmberTint,
    onTertiaryContainer = CheckpointAmber,
    background = WarmBackground,
    onBackground = SlateDark,
    surface = CardWhite,
    onSurface = SlateDark,
    surfaceVariant = Color(0xFFF3F4F6),
    onSurfaceVariant = SlateMuted,
    outline = SubtleBorder,
    error = ErrorRed,
    errorContainer = ErrorRedTint,
)

@Composable
fun FoundHerDeskTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = Typography,
        content = content
    )
}
