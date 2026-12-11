package com.example.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.PhoneCameraStyle
import com.example.app.domain.model.PhoneFrontStyle
import com.example.app.domain.model.ResolvedPhoneProfile
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.TextMuted
import kotlinx.coroutines.flow.collectLatest
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TURN_DEGREES = 360f
private const val TURN_MILLIS = 4_800
private const val MAX_SETTLE_MILLIS = 3_600
private val settleEasing = CubicBezierEasing(0.22f, 0.33f, 0.55f, 1f)
private val phoneBezel = Color(0xFF181E2A)

@Composable
fun HeroPhoneIllustration(
    childDeviceId: String,
    profile: ResolvedPhoneProfile,
    photoBase64: String,
    isOnline: Boolean,
    protectionOn: Boolean,
    isVisible: Boolean,
    modifier: Modifier = Modifier
) {
    val customBitmap = rememberDecodedBase64Bitmap(photoBase64)
    val palette = profile.finishPalette
    val angle = remember(childDeviceId) { Animatable(0f) }

    LaunchedEffect(angle, protectionOn, isVisible) {
        val motionScale = coroutineContext[MotionDurationScale]
        snapshotFlow { motionScale?.scaleFactor != 0f }.collectLatest { motionEnabled ->
            when {
                !isVisible || !motionEnabled -> angle.snapTo(0f)

                protectionOn -> {
                    if (angle.value > 0f) {
                        val remainingMillis = ((TURN_DEGREES - angle.value) / TURN_DEGREES * TURN_MILLIS)
                            .roundToInt().coerceAtLeast(1)
                        angle.animateTo(TURN_DEGREES, tween(remainingMillis, easing = LinearEasing))
                        angle.snapTo(0f)
                    }
                    angle.animateTo(
                        TURN_DEGREES,
                        infiniteRepeatable(tween(TURN_MILLIS, easing = LinearEasing))
                    )
                }

                angle.value > 0f -> {
                    val remainingMillis = ((TURN_DEGREES - angle.value) / TURN_DEGREES * TURN_MILLIS * 1.5f)
                        .roundToInt().coerceIn(160, MAX_SETTLE_MILLIS)
                    angle.animateTo(TURN_DEGREES, tween(remainingMillis, easing = settleEasing))
                    angle.snapTo(0f)
                }
            }
        }
    }

    val wideFrame = profile.cameraStyle == PhoneCameraStyle.SAMSUNG_ULTRA
    val flatFrame = wideFrame || profile.frontStyle == PhoneFrontStyle.ISLAND ||
        profile.frontStyle == PhoneFrontStyle.NOTCH
    val frameWidth = if (wideFrame) 58.dp else 54.dp
    val frameHeight = 96.dp
    val frameRadius = if (wideFrame) 8.dp else if (flatFrame) 12.dp else 14.dp
    val rimColor = if (flatFrame) Color(0xFF596577) else Color(0xFF46566C)
    val shape = RoundedCornerShape(frameRadius)
    val depth = 5.dp

    Box(
        modifier = modifier.fillMaxWidth().height(112.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val baseY = size.height * 0.8f
            val widthRatios = listOf(0.64f, 0.46f, 0.30f)
            val colors = listOf(Color(0xFFD6E0FF), Color(0xFFBAC8FF), Color(0xFF94A8FF))
            widthRatios.forEachIndexed { index, ratio ->
                val width = size.width * ratio
                val height = (36 - index * 10).dp.toPx()
                drawOval(
                    color = colors[index].copy(alpha = 0.42f),
                    topLeft = Offset(centerX - width / 2f, baseY - height / 2f),
                    size = Size(width, height),
                    style = Stroke(width = 1.4.dp.toPx())
                )
            }
        }

        Box(Modifier.size(frameWidth, frameHeight)) {
            // The rim supplies the visible thickness when both broad faces are edge-on.
            Canvas(Modifier.matchParentSize()) {
                val radians = angle.value * PI / 180
                val sideWidth = abs(sin(radians)).toFloat() * depth.toPx()
                if (sideWidth > 0.1f) {
                    val silhouette = (abs(cos(radians)).toFloat() * size.width + sideWidth)
                        .coerceAtLeast(sideWidth)
                    val radius = frameRadius.toPx().coerceAtMost(silhouette / 2f)
                    drawRoundRect(
                        color = rimColor,
                        topLeft = Offset((size.width - silhouette) / 2f, 0f),
                        size = Size(silhouette, size.height),
                        cornerRadius = CornerRadius(radius)
                    )
                }
            }

            Surface(
                modifier = Modifier.matchParentSize().graphicsLayer {
                    val turn = angle.value
                    val radians = turn * PI / 180
                    alpha = if (turn < 90f || turn >= 270f) 1f else 0f
                    rotationY = -turn
                    translationX = sin(radians).toFloat() * depth.toPx() / 2f
                    cameraDistance = size.width * 12f
                },
                shape = shape,
                color = phoneBezel,
                border = BorderStroke(1.5.dp, rimColor),
                shadowElevation = 4.dp
            ) {
                val classic = profile.frontStyle == PhoneFrontStyle.BEZEL
                Box(
                    Modifier.fillMaxSize()
                        .padding(horizontal = 3.dp, vertical = if (classic) 8.dp else 3.dp)
                        .clip(RoundedCornerShape((frameRadius - 3.dp).coerceAtLeast(2.dp)))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(palette.screenTopHex), Color(palette.screenMidHex), Color(palette.screenBottomHex))
                            )
                        )
                ) {
                    if (customBitmap != null) {
                        Image(customBitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Canvas(Modifier.matchParentSize()) {
                        drawPhoneCutout(profile.frontStyle, 0f, 0f, size.width, size.height)
                    }
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(5.dp).size(7.dp).clip(CircleShape)
                            .background(if (isOnline) EmeraldSafe else TextMuted)
                            .border(1.dp, Color.White, CircleShape)
                    )
                }
            }

            Surface(
                modifier = Modifier.matchParentSize().graphicsLayer {
                    val turn = angle.value
                    val radians = turn * PI / 180
                    alpha = if (turn >= 90f && turn < 270f) 1f else 0f
                    rotationY = 180f - turn
                    translationX = -sin(radians).toFloat() * depth.toPx() / 2f
                    cameraDistance = size.width * 12f
                },
                shape = shape,
                color = Color(palette.backBottomHex),
                border = BorderStroke(1.5.dp, rimColor),
                shadowElevation = 4.dp
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(Brush.linearGradient(listOf(Color(palette.backTopHex), Color(palette.backBottomHex))))
                    drawCameraModule(profile.cameraStyle, 0f, 0f, size.width, size.height)
                }
            }
        }
    }
}

internal fun DrawScope.drawPhoneCutout(
    style: PhoneFrontStyle,
    screenLeft: Float,
    screenTop: Float,
    screenWidth: Float,
    screenHeight: Float
) {
    val cx = screenLeft + screenWidth / 2f
    val size = screenWidth
    when (style) {
        PhoneFrontStyle.PUNCH_HOLE -> drawCircle(
            phoneBezel, size * 0.038f, Offset(cx, screenTop + screenHeight * 0.055f)
        )

        PhoneFrontStyle.WATERDROP -> {
            val half = size * 0.12f
            val tip = screenTop + size * 0.16f
            val cutout = Path().apply {
                moveTo(cx - half, screenTop)
                cubicTo(cx - half * 0.65f, screenTop, cx - half * 0.70f, tip, cx, tip)
                cubicTo(cx + half * 0.70f, tip, cx + half * 0.65f, screenTop, cx + half, screenTop)
                close()
            }
            drawPath(cutout, phoneBezel)
        }

        PhoneFrontStyle.BEZEL,
        PhoneFrontStyle.NOTCH,
        PhoneFrontStyle.ISLAND -> {
            val width = size * when (style) {
                PhoneFrontStyle.NOTCH -> 0.52f
                PhoneFrontStyle.ISLAND -> 0.29f
                else -> 0.22f
            }
            val height = size * when (style) {
                PhoneFrontStyle.NOTCH -> 0.15f
                PhoneFrontStyle.ISLAND -> 0.095f
                else -> 0.05f
            }
            val top = if (style == PhoneFrontStyle.NOTCH) screenTop - height * 0.32f else screenTop + size * 0.07f
            drawRoundRect(phoneBezel, Offset(cx - width / 2f, top), Size(width, height), CornerRadius(height / 2f))
        }
    }
}

