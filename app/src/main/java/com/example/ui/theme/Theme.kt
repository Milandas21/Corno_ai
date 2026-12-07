package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val EditorialLightColorScheme = lightColorScheme(
    primary = DeepEmeraldPrimary,
    onPrimary = OnDeepEmerald,
    primaryContainer = MistSageContainer,
    onPrimaryContainer = OnMistSageContainer,
    secondary = WarmOchreSecondary,
    onSecondary = OnWarmOchre,
    secondaryContainer = SoftAmberContainer,
    onSecondaryContainer = OnSoftAmberContainer,
    tertiary = BotanicalTealTertiary,
    onTertiary = OnBotanicalTeal,
    tertiaryContainer = PaleTealContainer,
    onTertiaryContainer = OnPaleTealContainer,
    background = WarmStoneBackground,
    onBackground = CharcoalInk,
    surface = PaperWhiteSurface,
    onSurface = CharcoalInk,
    surfaceVariant = SoftLimestoneContainer,
    onSurfaceVariant = WarmSlate,
    surfaceContainerLowest = PaperWhiteSurface,
    surfaceContainerLow = WarmStoneBackground,
    surfaceContainer = SoftLimestoneContainer,
    surfaceContainerHigh = SubtleStoneHigh,
    outline = HairlineStoneOutline,
    outlineVariant = HairlineStoneSubtle,
    error = CrimsonError,
    onError = OnDeepEmerald,
    errorContainer = CrimsonErrorContainer,
    onErrorContainer = OnCrimsonErrorContainer
)

private val EditorialDarkColorScheme = darkColorScheme(
    primary = LuminousSagePrimary,
    onPrimary = OnLuminousSage,
    primaryContainer = DeepForestContainer,
    onPrimaryContainer = OnDeepForestContainer,
    secondary = SoftAmberSecondary,
    onSecondary = OnSoftAmberDark,
    secondaryContainer = DeepAmberContainer,
    onSecondaryContainer = OnDeepAmberContainer,
    tertiary = SoftTealTertiary,
    onTertiary = OnSoftTealDark,
    tertiaryContainer = DeepTealContainer,
    onTertiaryContainer = OnDeepTealContainer,
    background = ObsidianMossBackground,
    onBackground = WarmIvoryInk,
    surface = DarkPineSurface,
    onSurface = WarmIvoryInk,
    surfaceVariant = DarkMossContainer,
    onSurfaceVariant = MutedStoneDark,
    surfaceContainerLowest = ObsidianMossBackground,
    surfaceContainerLow = DarkPineSurface,
    surfaceContainer = DarkMossContainer,
    surfaceContainerHigh = DarkMossHigh,
    outline = DarkOutline,
    outlineVariant = DarkOutlineSubtle,
    error = SoftErrorDark,
    onError = OnDeepErrorContainerDark,
    errorContainer = DeepErrorContainerDark,
    onErrorContainer = OnDeepErrorContainerDark
)

val EditorialShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SmartConversationsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) EditorialDarkColorScheme else EditorialLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = EditorialShapes,
        content = content
    )
}
