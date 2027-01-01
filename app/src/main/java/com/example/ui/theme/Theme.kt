package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorMixSurface = androidx.compose.ui.graphics.Color(0xFF2B3449)

private val LumaDarkColorScheme = darkColorScheme(
    primary = HdrGold,
    onPrimary = OnHdrGold,
    primaryContainer = HdrGoldContainer,
    onPrimaryContainer = HdrGoldBright,
    secondary = GamutCyan,
    onSecondary = OnGamutCyan,
    secondaryContainer = GamutCyanContainer,
    onSecondaryContainer = GamutCyan,
    tertiary = InfoIndigo,
    onTertiary = ObsidianBg,
    tertiaryContainer = InfoIndigoContainer,
    onTertiaryContainer = InfoIndigo,
    background = ObsidianBg,
    onBackground = InkPrimary,
    surface = ObsidianSurface,
    onSurface = InkPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = ColorMixSurface,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = LimitCoral,
    onError = ObsidianBg,
    errorContainer = LimitCoralContainer,
    onErrorContainer = LimitCoral,
)

val LumaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun LumaHdrTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = LumaDarkColorScheme,
        typography = Typography,
        shapes = LumaShapes,
        content = content,
    )
}
