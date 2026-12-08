package com.example.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CircularGauge(
    progress: Float,
    primaryValue: String,
    secondaryValue: String,
    title: String,
    accentStart: Color,
    accentEnd: Color,
    modifier: Modifier = Modifier,
    size: Dp = 132.dp,
    strokeWidth: Dp = 12.dp,
    replayTrigger: Any = Unit
) {
    val clamped = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f

    // Car speedometer entrance needle sweep (rev from 0 to target whenever entering/returning)
    val entranceSweep = remember(replayTrigger) { Animatable(0f) }
    LaunchedEffect(replayTrigger) {
        entranceSweep.snapTo(0f)
        entranceSweep.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1050, easing = FastOutSlowInEasing)
        )
    }

    val liveProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "gaugeProgress"
    )
    val effectiveProgress = (liveProgress * entranceSweep.value).coerceIn(0f, 1f)

    val animatedStart by animateColorAsState(
        targetValue = accentStart,
        animationSpec = tween(durationMillis = 400),
        label = "gaugeStart"
    )
    val animatedEnd by animateColorAsState(
        targetValue = accentEnd,
        animationSpec = tween(durationMillis = 400),
        label = "gaugeEnd"
    )
    val isCompact = size < 122.dp

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier.size(size),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = strokeWidth.toPx().coerceAtLeast(1f)
                val arcSize = Size(
                    (this.size.width - strokePx).coerceAtLeast(1f),
                    (this.size.height - strokePx).coerceAtLeast(1f)
                )
                val topLeft = Offset(strokePx / 2f, strokePx / 2f)
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val ringRadius = arcSize.width / 2f

                // Speedometer base track
                drawArc(
                    color = SlateBorder.copy(alpha = 0.45f),
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )

                // Speedometer inner dial tick marks (21 ticks spanning 135° .. 405°)
                val tickCount = 21
                for (i in 0 until tickCount) {
                    val frac = i.toFloat() / (tickCount - 1).toFloat()
                    val deg = 135f + (270f * frac)
                    val rad = (deg * PI / 180.0)
                    val isMajor = i % 5 == 0
                    val innerR = (ringRadius - strokePx * if (isMajor) 1.35f else 1.05f).coerceAtLeast(4f)
                    val outerR = (ringRadius - strokePx * 0.68f).coerceAtLeast(4f)
                    val tickActive = frac <= effectiveProgress && effectiveProgress > 0.005f
                    drawLine(
                        color = if (tickActive) {
                            animatedEnd.copy(alpha = if (isMajor) 0.95f else 0.72f)
                        } else {
                            SlateBorder.copy(alpha = if (isMajor) 0.65f else 0.35f)
                        },
                        start = Offset(
                            center.x + (innerR * cos(rad)).toFloat(),
                            center.y + (innerR * sin(rad)).toFloat()
                        ),
                        end = Offset(
                            center.x + (outerR * cos(rad)).toFloat(),
                            center.y + (outerR * sin(rad)).toFloat()
                        ),
                        strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Active speedometer arc sweep
                val sweep = 270f * effectiveProgress
                if (sweep > 0.5f) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(animatedStart, animatedEnd, animatedStart)
                        ),
                        startAngle = 135f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }

                // Speedometer needle tip indicator on the outer rim
                val pointerAngleDeg = 135f + sweep
                val pointerRad = (pointerAngleDeg * PI / 180.0)
                val needleOuter = Offset(
                    center.x + (ringRadius * cos(pointerRad)).toFloat(),
                    center.y + (ringRadius * sin(pointerRad)).toFloat()
                )
                val needleInner = Offset(
                    center.x + ((ringRadius - strokePx * 1.45f).coerceAtLeast(4f) * cos(pointerRad)).toFloat(),
                    center.y + ((ringRadius - strokePx * 1.45f).coerceAtLeast(4f) * sin(pointerRad)).toFloat()
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.9f),
                    start = needleInner,
                    end = needleOuter,
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = if (effectiveProgress > 0.01f) animatedEnd else animatedStart.copy(alpha = 0.7f),
                    radius = (strokePx * 0.38f).coerceAtLeast(3f),
                    center = needleOuter
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = strokeWidth + 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = primaryValue,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = if (isCompact) 18.sp else 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = TextPrimary
                )
                Text(
                    text = secondaryValue,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = if (isCompact) 10.sp else 12.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = TextSecondary
                )
            }
        }

        Text(
            text = title,
            style = if (isCompact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = TextPrimary
        )
    }
}
