package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp

val CornoBrandGradient: Brush
    get() = Brush.linearGradient(
        colors = listOf(CornoElectricViolet, CornoRoyalBlue, CornoLuminousCyan)
    )

private val CornoLightColorScheme = lightColorScheme(
    primary = CornoLightPrimary,
    onPrimary = CornoLightOnPrimary,
    primaryContainer = CornoLightPrimaryContainer,
    onPrimaryContainer = CornoLightOnPrimaryContainer,
    secondary = CornoLightSecondary,
    onSecondary = CornoLightOnSecondary,
    secondaryContainer = CornoLightSecondaryContainer,
    onSecondaryContainer = CornoLightOnSecondaryContainer,
    tertiary = CornoLightTertiary,
    onTertiary = CornoLightOnTertiary,
    tertiaryContainer = CornoLightTertiaryContainer,
    onTertiaryContainer = CornoLightOnTertiaryContainer,
    background = CornoLightBackground,
    onBackground = CornoLightInk,
    surface = CornoLightSurface,
    onSurface = CornoLightInk,
    surfaceVariant = CornoLightSurfaceVariant,
    onSurfaceVariant = CornoLightMutedInk,
    surfaceContainerLowest = CornoLightSurface,
    surfaceContainerLow = CornoLightBackground,
    surfaceContainer = CornoLightSurfaceVariant,
    surfaceContainerHigh = CornoLightSurfaceHigh,
    outline = CornoLightOutline,
    outlineVariant = CornoLightOutlineSubtle,
    error = CornoLightError,
    onError = CornoLightOnPrimary,
    errorContainer = CornoLightErrorContainer,
    onErrorContainer = CornoLightOnErrorContainer
)

private val CornoDarkColorScheme = darkColorScheme(
    primary = CornoDarkPrimary,
    onPrimary = CornoDarkOnPrimary,
    primaryContainer = CornoDarkPrimaryContainer,
    onPrimaryContainer = CornoDarkOnPrimaryContainer,
    secondary = CornoDarkSecondary,
    onSecondary = CornoDarkOnSecondary,
    secondaryContainer = CornoDarkSecondaryContainer,
    onSecondaryContainer = CornoDarkOnSecondaryContainer,
    tertiary = CornoDarkTertiary,
    onTertiary = CornoDarkOnTertiary,
    tertiaryContainer = CornoDarkTertiaryContainer,
    onTertiaryContainer = CornoDarkOnTertiaryContainer,
    background = CornoDarkBackground,
    onBackground = CornoDarkInk,
    surface = CornoDarkSurface,
    onSurface = CornoDarkInk,
    surfaceVariant = CornoDarkSurfaceVariant,
    onSurfaceVariant = CornoDarkMutedInk,
    surfaceContainerLowest = CornoDarkBackground,
    surfaceContainerLow = CornoDarkSurface,
    surfaceContainer = CornoDarkSurfaceVariant,
    surfaceContainerHigh = CornoDarkSurfaceHigh,
    outline = CornoDarkOutline,
    outlineVariant = CornoDarkOutlineSubtle,
    error = CornoDarkError,
    onError = CornoDarkOnErrorContainer,
    errorContainer = CornoDarkErrorContainer,
    onErrorContainer = CornoDarkOnErrorContainer
)

val CornoShapes = Shapes(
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
    val colorScheme = if (darkTheme) CornoDarkColorScheme else CornoLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = CornoShapes,
        content = content
    )
}
