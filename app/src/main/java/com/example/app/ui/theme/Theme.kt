package com.example.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val GuardianColorScheme = lightColorScheme(
    primary = ElectricIndigo,
    onPrimary = Color.White,
    primaryContainer = IndigoTintBg,
    onPrimaryContainer = ElectricIndigo,
    secondary = EmeraldSafe,
    onSecondary = Color.White,
    secondaryContainer = EmeraldBg,
    onSecondaryContainer = EmeraldText,
    // The AM/PM choice in time pickers.
    tertiary = ElectricIndigo,
    tertiaryContainer = IndigoTintBg,
    onTertiaryContainer = ElectricIndigo,
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonBg,
    onErrorContainer = CrimsonAlert,
    background = MidnightSlate,
    onBackground = TextPrimary,
    surface = SlateCard,
    onSurface = TextPrimary,
    surfaceVariant = SlateCardElevated,
    onSurfaceVariant = TextSecondary,
    // Menus, dialogs, chips and disabled switches take these; unset they are Material's purple.
    surfaceTint = SlateCard,
    surfaceBright = SlateCard,
    surfaceDim = MidnightDeep,
    surfaceContainerLowest = SlateCard,
    surfaceContainerLow = SlateCard,
    surfaceContainer = SlateCard,
    surfaceContainerHigh = SlateCard,
    surfaceContainerHighest = SlateCardElevated,
    outline = SlateBorder,
    outlineVariant = SlateBorder,
    inverseSurface = TextPrimary,
    inverseOnSurface = Color.White,
    inversePrimary = IndigoTintBg
)

private val GuardianShapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ShieldGuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GuardianColorScheme,
        typography = GuardianTypography,
        shapes = GuardianShapes,
        content = content
    )
}
