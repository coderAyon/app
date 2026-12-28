package com.example.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.SwitchOffTrack
import com.example.app.ui.theme.TextPrimary

private val ShadowLayer = Color(0xFF5B6B9E).copy(alpha = 0.045f)

/**
 * A few flat, see-through layers instead of a real elevation shadow. A tab holds about ten cards and
 * two tabs are drawn during a swipe: blurred shadows doubled the time the GPU needed for each frame.
 */
fun Modifier.softShadow(shape: Shape): Modifier = drawWithCache {
    val radius = (shape.createOutline(size, layoutDirection, this) as? Outline.Rounded)
        ?.roundRect?.topLeftCornerRadius?.x ?: 0f
    val step = 1.dp.toPx()
    onDrawBehind {
        for (i in 1..4) {
            val spread = step * i
            drawRoundRect(
                color = ShadowLayer,
                topLeft = Offset(-spread, step * 2f - spread),
                size = Size(size.width + spread * 2f, size.height + spread * 2f),
                cornerRadius = CornerRadius(radius + spread)
            )
        }
    }
}

/** White card with a soft blue-grey shadow. A border is only for a state that needs attention. */
@Composable
fun CardSurface(
    modifier: Modifier = Modifier,
    shape: Shape,
    color: Color = SlateCard,
    border: BorderStroke? = null,
    content: @Composable () -> Unit
) {
    // The shadow goes first: callers often clip their own modifier for the ripple.
    Surface(modifier = Modifier.softShadow(shape).then(modifier), shape = shape, color = color, border = border, content = content)
}

@Composable
internal fun pillChipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
    containerColor = MidnightDeep,
    labelColor = TextPrimary,
    selectedContainerColor = ElectricIndigo,
    selectedLabelColor = Color.White
)

@Composable
internal fun appSwitchColors(): SwitchColors = SwitchDefaults.colors(
    uncheckedThumbColor = Color.White,
    uncheckedTrackColor = SwitchOffTrack,
    uncheckedBorderColor = Color.Transparent
)
