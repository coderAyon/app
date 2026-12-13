package com.example.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.app.R
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoTintBg

@Composable
fun ShieldGuardEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 104.dp,
    cornerRadius: Dp = (size.value * 0.288f).dp,
    shadowElevation: Dp = 0.dp,
    foregroundScale: Float = 1f
) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(cornerRadius),
        shadowElevation = shadowElevation,
        color = Color.Transparent
    ) {
        Box(Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_background),
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "ShieldGuard",
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (foregroundScale != 1f) {
                            scaleX = foregroundScale
                            scaleY = foregroundScale
                        }
                    }
            )
        }
    }
}

@Composable
fun ShieldGuardHeroBadge(
    modifier: Modifier = Modifier,
    haloSize: Dp = 156.dp,
    innerHaloSize: Dp = 133.dp,
    iconSize: Dp = 104.dp,
    iconCornerRadius: Dp = 30.dp,
    foregroundScale: Float = 1f
) {
    Box(
        modifier = modifier
            .size(haloSize)
            .background(Brush.radialGradient(listOf(IndigoTintBg, Color.Transparent)), CircleShape)
            .border(BorderStroke(1.dp, IndigoTintBg), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(innerHaloSize).border(BorderStroke(1.dp, IndigoTintBg), CircleShape))
        ShieldGuardEmblem(
            size = iconSize,
            cornerRadius = iconCornerRadius,
            shadowElevation = 6.dp,
            foregroundScale = foregroundScale
        )
    }
}

@Composable
fun ShieldGuardLogo(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp
) {
    val cornerRadius = (size.value * 0.28f).dp
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(IndigoBright, ElectricIndigo, Color(0xFF2563EB))
                )
            )
            .border(
                width = 1.2.dp,
                color = Color.White.copy(alpha = 0.25f),
                shape = RoundedCornerShape(cornerRadius)
            )
            .padding((size.value * 0.16f).dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        ) {
            val w = this.size.width
            val h = this.size.height

            val shieldPath = Path().apply {
                moveTo(w * 0.50f, h * 0.08f)
                cubicTo(w * 0.67f, h * 0.08f, w * 0.82f, h * 0.14f, w * 0.90f, h * 0.21f)
                cubicTo(w * 0.92f, h * 0.23f, w * 0.93f, h * 0.26f, w * 0.93f, h * 0.29f)
                lineTo(w * 0.93f, h * 0.52f)
                cubicTo(w * 0.93f, h * 0.74f, w * 0.75f, h * 0.90f, w * 0.53f, h * 0.96f)
                cubicTo(w * 0.51f, h * 0.97f, w * 0.49f, h * 0.97f, w * 0.47f, h * 0.96f)
                cubicTo(w * 0.25f, h * 0.90f, w * 0.07f, h * 0.74f, w * 0.07f, h * 0.52f)
                lineTo(w * 0.07f, h * 0.29f)
                cubicTo(w * 0.07f, h * 0.26f, w * 0.08f, h * 0.23f, w * 0.10f, h * 0.21f)
                cubicTo(w * 0.18f, h * 0.14f, w * 0.33f, h * 0.08f, w * 0.50f, h * 0.08f)
                close()
            }

            drawPath(
                path = shieldPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.94f),
                        Color(0xFFE0E7FF).copy(alpha = 0.84f)
                    )
                )
            )

            val checkPath = Path().apply {
                moveTo(w * 0.30f, h * 0.52f)
                lineTo(w * 0.44f, h * 0.66f)
                lineTo(w * 0.72f, h * 0.38f)
            }
            drawPath(
                path = checkPath,
                color = Color.Transparent,
                blendMode = BlendMode.Clear,
                style = Stroke(
                    width = w * 0.12f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}
