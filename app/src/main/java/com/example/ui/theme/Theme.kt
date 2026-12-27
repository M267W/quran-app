package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val TilawaLightColorScheme = lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = Color.White,
    primaryContainer = EmeraldSoft,
    onPrimaryContainer = EmeraldDark,
    secondary = GoldAntique,
    onSecondary = Color.White,
    secondaryContainer = GoldSoft,
    onSecondaryContainer = Color(0xFF3E2D00),
    tertiary = EmeraldMid,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldSoft,
    onTertiaryContainer = EmeraldDark,
    background = IvoryBackground,
    onBackground = InkDeep,
    surface = IvorySurface,
    onSurface = InkDeep,
    surfaceVariant = IvorySurfaceVariant,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = IvorySurfaceContainerLow,
    surfaceContainer = IvorySurfaceVariant,
    surfaceContainerHigh = IvorySurfaceContainerHigh,
    surfaceContainerHighest = Color(0xFFDFD9C9),
    outline = OutlineLight,
    outlineVariant = Color(0xFFDCD6C6),
    error = StatusErrorLight,
    onError = Color.White
)

private val TilawaDarkColorScheme = darkColorScheme(
    primary = EmeraldLuminous,
    onPrimary = Color(0xFF04261B),
    primaryContainer = EmeraldNightContainer,
    onPrimaryContainer = Color(0xFFB5F0D8),
    secondary = GoldLuminous,
    onSecondary = Color(0xFF2E2200),
    secondaryContainer = GoldNightContainer,
    onSecondaryContainer = Color(0xFFF9E49E),
    tertiary = GoldBright,
    onTertiary = Color(0xFF2A1F00),
    tertiaryContainer = NightSurfaceVariant,
    onTertiaryContainer = CreamInk,
    background = NightBackground,
    onBackground = CreamInk,
    surface = NightSurface,
    onSurface = CreamInk,
    surfaceVariant = NightSurfaceVariant,
    onSurfaceVariant = CreamMuted,
    surfaceContainerLowest = Color(0xFF04100C),
    surfaceContainerLow = NightSurfaceContainerLow,
    surfaceContainer = NightSurface,
    surfaceContainerHigh = NightSurfaceContainerHigh,
    surfaceContainerHighest = Color(0xFF234D3E),
    outline = OutlineNight,
    outlineVariant = Color(0xFF1D3A2F),
    error = StatusErrorDark,
    onError = Color(0xFF601410)
)

val TilawaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun TilawaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) TilawaDarkColorScheme else TilawaLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = TilawaTypography,
        shapes = TilawaShapes,
        content = content
    )
}
