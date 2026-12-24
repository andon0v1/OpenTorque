package com.andon0v.opentorque.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AutomotiveDarkColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = CockpitBackground,
    primaryContainer = AccentCyanDim,
    onPrimaryContainer = AccentCyan,
    secondary = AccentEmerald,
    onSecondary = CockpitBackground,
    secondaryContainer = AccentEmeraldDim,
    onSecondaryContainer = AccentEmerald,
    tertiary = AccentAmber,
    onTertiary = CockpitBackground,
    tertiaryContainer = AccentAmberDim,
    onTertiaryContainer = AccentAmber,
    error = AccentCrimson,
    onError = TextPrimary,
    errorContainer = AccentCrimsonDim,
    onErrorContainer = AccentCrimson,
    background = CockpitBackground,
    onBackground = TextPrimary,
    surface = CockpitSurface,
    onSurface = TextPrimary,
    surfaceVariant = CockpitSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = CockpitOutline,
    outlineVariant = CockpitOutline
)

@Composable
fun OpenTorqueTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AutomotiveDarkColorScheme,
        typography = Typography,
        content = content
    )
}
