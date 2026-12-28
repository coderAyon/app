package com.example.app.ui.personal

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.app.ui.components.ShieldGuardLogo
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shown between the permission screen and the dashboard: the four permissions fly into the shield one
 * after another while a ring fills around it. The dashboard is built underneath in the meantime.
 */
@Composable
internal fun PersonalReadyOverlay(ready: Boolean, reveal: Animatable<Float, AnimationVector1D>, onFinished: () -> Unit) {
    val latestReady by rememberUpdatedState(ready)
    val latestOnFinished by rememberUpdatedState(onFinished)
    val haptic = LocalHapticFeedback.current
    val icons = remember {
        listOf(
            Icons.Rounded.AccessibilityNew, Icons.Rounded.QueryStats,
            Icons.Outlined.AdminPanelSettings, Icons.Rounded.Layers
        )
    }
    val cover = remember { Animatable(0f) }
    val appear = remember { Animatable(0f) }
    val absorbed = remember { List(4) { Animatable(0f) } }
    val pulse = remember { Animatable(0f) }
    val done = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    var finished by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        cover.animateTo(1f, tween(180))
        reveal.snapTo(0f)
        val pulsing = launch { pulse.animateTo(1f, infiniteRepeatable(tween(1_600, easing = LinearEasing))) }
        appear.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f))
        absorbed.map { icon ->
            val flying = launch { icon.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) }
            delay(230L)
            flying
        }.forEach { it.join() }
        withTimeoutOrNull(4_000L) { snapshotFlow { latestReady }.first { it } }
        finished = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        launch { burst.animateTo(1f, tween(750, easing = CubicBezierEasing(0.1f, 0.7f, 0.2f, 1f))) }
        done.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f))
        pulsing.cancel()
        delay(950L)
        launch { reveal.animateTo(1f, tween(380, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))) }
        cover.animateTo(0f, tween(280))
        latestOnFinished()
    }
    BackHandler(onBack = {})

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = cover.value }
            .background(MidnightSlate)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
            Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val filled = absorbed.sumOf { it.value.toDouble() }.toFloat() / absorbed.size
                    val finish = done.value.coerceIn(0f, 1f)
                    val color = lerp(ElectricIndigo, EmeraldSafe, finish)
                    val ring = 72.dp.toPx()
                    val shown = appear.value.coerceIn(0f, 1f)
                    drawCircle(
                        Brush.radialGradient(listOf(color.copy(alpha = 0.18f * shown), Color.Transparent), center, ring * 1.8f),
                        ring * 1.8f, center
                    )
                    for (wave in 0..1) {
                        val spread = (pulse.value + wave * 0.5f) % 1f
                        drawCircle(
                            color = color.copy(alpha = 0.14f * (1f - spread) * (1f - finish) * shown),
                            radius = ring + 52.dp.toPx() * spread,
                            style = Stroke(1.5.dp.toPx())
                        )
                    }
                    drawCircle(SlateBorder.copy(alpha = SlateBorder.alpha * shown), ring, style = Stroke(5.dp.toPx()))
                    drawArc(
                        color = color,
                        startAngle = -90f,
                        sweepAngle = 360f * filled,
                        useCenter = false,
                        topLeft = Offset(center.x - ring, center.y - ring),
                        size = Size(ring * 2, ring * 2),
                        style = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                    )
                    if (burst.value > 0f && burst.value < 1f) for (i in 0 until 14) {
                        val angle = i * 2 * PI / 14
                        val distance = ring + (14 + 34 * burst.value * (if (i % 2 == 0) 1f else 0.65f)).dp.toPx()
                        drawCircle(
                            color = (if (i % 2 == 0) EmeraldSafe else ElectricIndigo).copy(alpha = 1f - burst.value),
                            radius = (if (i % 2 == 0) 3.2f else 2.2f).dp.toPx(),
                            center = Offset(center.x + (distance * cos(angle)).toFloat(), center.y + (distance * sin(angle)).toFloat())
                        )
                    }
                }

                icons.forEachIndexed { index, icon ->
                    val angle = (-135.0 + 90.0 * index) * PI / 180
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                val t = absorbed[index].value
                                val shown = appear.value
                                val distance = 118.dp.toPx() * (1f - t) * (0.7f + 0.3f * shown)
                                // A slight turn on the way in, so the icons curve towards the shield.
                                val a = angle + t * 0.9
                                translationX = (distance * cos(a)).toFloat()
                                translationY = (distance * sin(a)).toFloat()
                                scaleX = shown * (1f - 0.55f * t)
                                scaleY = scaleX
                                alpha = shown.coerceIn(0f, 1f) * (1f - ((t - 0.7f) / 0.3f).coerceIn(0f, 1f))
                            }
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(SlateCard),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = ElectricIndigo, modifier = Modifier.size(23.dp))
                    }
                }

                ShieldGuardLogo(
                    size = 84.dp,
                    modifier = Modifier.graphicsLayer {
                        // A small bump each time a permission lands.
                        val bump = absorbed.sumOf { sin(((it.value - 0.7f) / 0.3f).coerceIn(0f, 1f) * PI) }.toFloat()
                        val scale = (0.6f + 0.4f * appear.value) * (1f + 0.05f * bump + 0.06f * sin(done.value.coerceIn(0f, 1f) * PI).toFloat())
                        scaleX = scale
                        scaleY = scale
                        alpha = appear.value.coerceIn(0f, 1f)
                    }
                )
                Box(
                    modifier = Modifier
                        .offset(x = 50.dp, y = 50.dp)
                        .graphicsLayer {
                            alpha = done.value.coerceIn(0f, 1f)
                            scaleX = done.value
                            scaleY = done.value
                        }
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(EmeraldSafe),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }

            AnimatedContent(
                targetState = finished,
                transitionSpec = {
                    (slideInVertically(tween(240)) { it / 3 } + fadeIn(tween(240))) togetherWith
                        (slideOutVertically(tween(160)) { -it / 3 } + fadeOut(tween(120))) using SizeTransform(clip = false)
                },
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                label = "personalReadyText"
            ) { isDone ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (isDone) "You're all set" else "Setting up ShieldGuard",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isDone) EmeraldText else TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (isDone) "Turn on Protection whenever you're ready" else "Adding your permissions",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
