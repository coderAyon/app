package com.example.app.ui.components

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TURN_DEGREES = 360f
private const val GLOW_MILLIS = 1600
private const val TURN_MILLIS = 4_800
private const val SCREEN_STARTUP_MILLIS = 2_000L
private const val BETWEEN_TURNS_MILLIS = 3_000L
private const val MAX_SETTLE_MILLIS = 3_600
private val settleEasing = CubicBezierEasing(0.22f, 0.33f, 0.55f, 1f)
private val phoneBezel = Color(0xFF181E2A)
private val screenOffBlack = Color(0xFF06080D)
private val haloWidthRatios = floatArrayOf(0.64f, 0.46f, 0.30f)

@Composable
fun HeroPhoneIllustration(
    childDeviceId: String,
    profile: ResolvedPhoneProfile,
    photoBase64: String,
    isOnline: Boolean,
    protectionOn: Boolean,
    isVisible: () -> Boolean,
    modifier: Modifier = Modifier
) {
    val currentIsVisible by rememberUpdatedState(isVisible)
    val customBitmap = rememberDecodedBase64Bitmap(photoBase64)
    val palette = profile.finishPalette
    val angle = remember(childDeviceId) { Animatable(0f) }

    val screenFadeAlpha by animateFloatAsState(
        targetValue = if (protectionOn) 1f else 0f,
        animationSpec = if (protectionOn) snap() else tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "heroScreenLight"
    )
    val screenLightAlpha = if (protectionOn) 1f else screenFadeAlpha
    val haloRingColor by animateColorAsState(
        targetValue = if (protectionOn) Color(0xFF7D8EFF) else Color(0xFF94A3B8),
        animationSpec = tween(durationMillis = 420),
        label = "heroHaloColor"
    )

    // Visibility is watched inside effects, so changing tabs never rebuilds this illustration.
    val glowPulse = remember { Animatable(0.7f) }
    LaunchedEffect(glowPulse, protectionOn) {
        val motionScale = coroutineContext[MotionDurationScale]
        snapshotFlow { protectionOn && currentIsVisible() && motionScale?.scaleFactor != 0f }.collectLatest { pulsing ->
            while (pulsing) {
                glowPulse.animateTo(1f, tween(GLOW_MILLIS, easing = FastOutSlowInEasing))
                glowPulse.animateTo(0.58f, tween(GLOW_MILLIS, easing = FastOutSlowInEasing))
            }
        }
    }
    val screenGlowBrush = remember {
        Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.42f), EmeraldSafe.copy(alpha = 0.22f), Color.Transparent),
            radius = 140f
        )
    }
    val screenFaceBrush = remember(palette.screenTopHex, palette.screenMidHex, palette.screenBottomHex) {
        Brush.linearGradient(
            listOf(
                Color(palette.screenTopHex),
                Color(palette.screenMidHex),
                Color(palette.screenBottomHex)
            )
        )
    }
    val backFaceBrush = remember(palette.backTopHex, palette.backBottomHex) {
        Brush.linearGradient(listOf(Color(palette.backTopHex), Color(palette.backBottomHex)))
    }

    LaunchedEffect(angle, protectionOn) {
        val motionScale = coroutineContext[MotionDurationScale]
        snapshotFlow { (motionScale?.scaleFactor != 0f) to currentIsVisible() }.collectLatest { (motionEnabled, visible) ->
            when {
                !motionEnabled -> angle.snapTo(0f)

                // Another tab is open or being swiped in: hold still and finish the turn on return.
                !visible -> angle.stop()

                protectionOn -> {
                    if (angle.value > 0f) {
                        val remainingMillis = ((TURN_DEGREES - angle.value) / TURN_DEGREES * TURN_MILLIS)
                            .roundToInt().coerceAtLeast(1)
                        angle.animateTo(TURN_DEGREES, tween(remainingMillis, easing = LinearEasing))
                        angle.snapTo(0f)
                    }
                    withFrameNanos { }
                    delay(SCREEN_STARTUP_MILLIS)
                    while (isActive) {
                        angle.animateTo(TURN_DEGREES, tween(TURN_MILLIS, easing = LinearEasing))
                        angle.snapTo(0f)
                        delay(BETWEEN_TURNS_MILLIS)
                    }
                }

                angle.value > 0f -> {
                    // Protection switched OFF: rotate cleanly to the front side and come to a stop.
                    val remainingMillis = ((TURN_DEGREES - angle.value) / TURN_DEGREES * TURN_MILLIS * 1.4f)
                        .roundToInt().coerceIn(220, MAX_SETTLE_MILLIS)
                    angle.animateTo(TURN_DEGREES, tween(remainingMillis, easing = settleEasing))
                    angle.snapTo(0f)
                }
            }
        }
    }

    val wideFrame = profile.cameraStyle == PhoneCameraStyle.SAMSUNG_ULTRA
    val flatFrame = wideFrame || profile.frontStyle == PhoneFrontStyle.ISLAND ||
        profile.frontStyle == PhoneFrontStyle.NOTCH
    val frameWidth = if (wideFrame) 71.dp else 66.dp
    val frameHeight = 118.dp
    val frameRadius = if (wideFrame) 10.dp else if (flatFrame) 15.dp else 17.dp
    val rimColor = if (flatFrame) Color(0xFF596577) else Color(0xFF46566C)
    val shape = RoundedCornerShape(frameRadius)
    val depth = 6.dp

    Box(
        modifier = modifier.fillMaxWidth().height(138.dp),
        contentAlignment = Alignment.Center
    ) {
        // Static halo rings never redraw on glow pulses; the radial glow fades smoothly on its own GPU layer.
        Canvas(Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val baseY = size.height * 0.8f
            val strokePx = 1.4.dp.toPx()
            for (index in haloWidthRatios.indices) {
                val width = size.width * haloWidthRatios[index]
                val height = (42 - index * 12).dp.toPx()
                val ringAlpha = if (protectionOn) (0.38f + index * 0.12f) else 0.22f
                drawOval(
                    color = haloRingColor.copy(alpha = ringAlpha),
                    topLeft = Offset(centerX - width / 2f, baseY - height / 2f),
                    size = Size(width, height),
                    style = Stroke(width = strokePx)
                )
            }
        }
        if (screenLightAlpha > 0.02f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = screenLightAlpha * glowPulse.value }
                    .drawWithCache {
                        val glow = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF6B7CFF).copy(alpha = 0.34f),
                                Color.Transparent
                            ),
                            center = Offset(size.width / 2f, size.height * 0.52f),
                            radius = size.width * 0.24f
                        )
                        onDrawBehind {
                            drawOval(
                                brush = glow,
                                topLeft = Offset(size.width / 2f - size.width * 0.24f, size.height * 0.16f),
                                size = Size(size.width * 0.48f, size.height * 0.72f)
                            )
                        }
                    }
            )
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
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (protectionOn) Color(0xFF8C9AFF) else rimColor
                ),
                shadowElevation = 0.dp
            ) {
                val classic = profile.frontStyle == PhoneFrontStyle.BEZEL
                Box(
                    Modifier.fillMaxSize()
                        .padding(horizontal = 3.dp, vertical = if (classic) 8.dp else 3.dp)
                        .clip(RoundedCornerShape((frameRadius - 3.dp).coerceAtLeast(2.dp)))
                        .background(screenOffBlack)
                ) {
                    // Powered screen wallpaper + luminous screen glow (fades out cleanly to pitch black when OFF)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = screenLightAlpha }
                    ) {
                        if (customBitmap != null) {
                            Image(customBitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(screenFaceBrush)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = glowPulse.value }
                                .background(screenGlowBrush)
                        )
                        // Subtle glowing mini shield icon inside active lit screen
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(30.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .graphicsLayer { alpha = 0.22f * glowPulse.value }
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Canvas(Modifier.matchParentSize()) {
                        drawPhoneCutout(profile.frontStyle, 0f, 0f, size.width, size.height)
                    }
                    if (protectionOn) {
                        Box(
                            Modifier.align(Alignment.BottomEnd).padding(5.dp).size(7.dp).clip(CircleShape)
                                .background(if (isOnline) EmeraldSafe else TextMuted)
                                .border(1.dp, Color.White, CircleShape)
                        )
                    }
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
                shadowElevation = 0.dp
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(backFaceBrush)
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
