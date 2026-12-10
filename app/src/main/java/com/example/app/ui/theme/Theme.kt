package com.example.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val GuardianColorScheme = darkColorScheme(
    primary = ElectricIndigo,
    onPrimary = Color.White,
    primaryContainer = IndigoBright.copy(alpha = 0.2f),
    onPrimaryContainer = IndigoSoft,
    secondary = EmeraldSafe,
    onSecondary = MidnightDeep,
    secondaryContainer = EmeraldBg,
    onSecondaryContainer = EmeraldSafe,
    error = CrimsonAlert,
    onError = MidnightDeep,
    errorContainer = CrimsonBg,
    onErrorContainer = CrimsonAlert,
    background = MidnightSlate,
    onBackground = TextPrimary,
    surface = SlateCard,
    onSurface = TextPrimary,
    surfaceVariant = SlateCardElevated,
    onSurfaceVariant = TextSecondary,
    outline = SlateBorder
)

private val GuardianShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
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
