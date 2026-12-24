package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val FridayDarkColorScheme = darkColorScheme(
    primary = ArcCyan,
    onPrimary = OnArcCyan,
    primaryContainer = ArcCyanContainer,
    onPrimaryContainer = TextPrimary,
    secondary = StarkAmber,
    onSecondary = OnStarkAmber,
    secondaryContainer = StarkAmberContainer,
    onSecondaryContainer = TextPrimary,
    tertiary = StarkEmerald,
    onTertiary = ObsidianDeep,
    error = StarkCrimson,
    onError = ObsidianDeep,
    errorContainer = StarkCrimsonContainer,
    onErrorContainer = StarkCrimson,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCardElevated,
    onSurfaceVariant = TextSecondary,
    outline = HairlineBorder,
    outlineVariant = HairlineBright
)

val FridayShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FridayTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FridayDarkColorScheme,
        typography = FridayTypography,
        shapes = FridayShapes,
        content = content
    )
}
