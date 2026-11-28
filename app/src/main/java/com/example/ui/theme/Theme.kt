package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TacticalDarkColorScheme = darkColorScheme(
    primary = RadarCyan,
    onPrimary = OnRadarCyan,
    primaryContainer = RadarCyanDim,
    onPrimaryContainer = TextPrimary,
    secondary = WarnAmber,
    onSecondary = ObsidianBg,
    secondaryContainer = WarnAmberContainer,
    onSecondaryContainer = WarnAmber,
    tertiary = SafeEmerald,
    onTertiary = ObsidianBg,
    tertiaryContainer = SafeEmeraldContainer,
    onTertiaryContainer = SafeEmerald,
    error = AlertCrimson,
    onError = OnAlertCrimson,
    errorContainer = AlertCrimsonContainer,
    onErrorContainer = AlertCrimson,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = DeepSlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLow = DeepSlateSurface,
    surfaceContainer = ElevatedSlate,
    surfaceContainerHigh = HighSlate,
    outline = OutlineSlate,
    outlineVariant = OutlineSlate.copy(alpha = 0.55f)
)

private val TacticalLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimary.copy(alpha = 0.14f),
    onPrimaryContainer = LightPrimary,
    secondary = WarnAmber,
    onSecondary = LightTextPrimary,
    tertiary = SafeEmerald,
    error = LightError,
    onError = LightOnPrimary,
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightTextSecondary.copy(alpha = 0.35f)
)

val CamGuardShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CamGuardTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) TacticalDarkColorScheme else TacticalLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = CamGuardTypography,
        shapes = CamGuardShapes,
        content = content
    )
}
