package com.example.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.example.app.ui.theme.ElectricIndigo

private val ButtonFill = Brush.verticalGradient(listOf(Color(0xFF6672FF), Color(0xFF4149E0)))
private val ButtonFillOff = Brush.verticalGradient(listOf(Color(0xFFDDE1F0), Color(0xFFDDE1F0)))

/** The app's main action: a blue button that always has a white label. */
@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(14.dp),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .shadow(if (enabled) 5.dp else 0.dp, shape, ambientColor = ElectricIndigo, spotColor = ElectricIndigo)
            .background(if (enabled) ButtonFill else ButtonFillOff, shape),
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Color(0xFF6B7280)
        ),
        contentPadding = contentPadding,
        content = content
    )
}
