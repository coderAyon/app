package com.example.app.ui.parent

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.ui.components.PhoneMiniatureThumbnail
import com.example.app.ui.components.ShieldGuardLogo
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class DeviceLinkKind(val steps: List<String>, val done: String, val linkMillis: Long) {
    PAIRED(listOf("Linking the two phones", "Loading apps and rules"), "Connected", 1_050L),
    READY(listOf("Permissions received", "Turning on protection"), "Protection is ready", 850L),
    SWITCH(listOf("Opening device"), "Connected", 620L),
    UNLINK_SWITCH(listOf("Device unlinked", "Switching device"), "Connected", 560L)
}

internal class DeviceLinkRequest(
    val kind: DeviceLinkKind,
    val device: ChildDeviceDashboardState,
    val previous: ChildDeviceDashboardState? = null
)

@Stable
internal class DeviceLinkState {
    var request by mutableStateOf<DeviceLinkRequest?>(null)
        private set

    /** The dashboard grows from 0.96 to full size while the overlay fades away. */
    val reveal = Animatable(1f)

    fun show(kind: DeviceLinkKind, device: ChildDeviceDashboardState, previous: ChildDeviceDashboardState? = null) {
        request = DeviceLinkRequest(kind, device, previous)
    }

    fun finish(finished: DeviceLinkRequest) {
        if (request === finished) request = null
    }
}

/**
 * Full-screen "connecting" moment between the parent and a child phone. The dashboard for the new device is
 * built underneath, so it is complete when the overlay fades away.
 */
@Composable
internal fun DeviceLinkOverlay(state: DeviceLinkState, selectedChildId: String, onCovered: suspend (DeviceLinkRequest) -> Unit) {
    val request = state.request ?: return
    val latestSelectedId by rememberUpdatedState(selectedChildId)
    val latestOnCovered by rememberUpdatedState(onCovered)
    val haptic = LocalHapticFeedback.current

    // Pairing and post-unlink transitions replace the previous screen immediately so the next device never flashes first.
    val cover = remember(request) {
        Animatable(if (request.kind == DeviceLinkKind.PAIRED || request.kind == DeviceLinkKind.UNLINK_SWITCH) 1f else 0f)
    }
    val arrive = remember(request) { Animatable(0f) }
    val flow = remember(request) { Animatable(0f) }
    val linked = remember(request) { Animatable(0f) }
    var step by remember(request) { mutableStateOf(0) }
    val steps = request.kind.steps
    val isDeviceSwitch = request.kind == DeviceLinkKind.SWITCH || request.kind == DeviceLinkKind.UNLINK_SWITCH
    val doneText = if (isDeviceSwitch && !request.device.presence.online) "Showing last update" else request.kind.done

    LaunchedEffect(request) {
        cover.animateTo(1f, tween(170))
        state.reveal.snapTo(0f)
        latestOnCovered(request)
        launch { arrive.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)) }
        val flowing = launch { flow.animateTo(1f, infiniteRepeatable(tween(1_100, easing = LinearEasing))) }
        for (index in steps.indices) {
            step = index
            delay(request.kind.linkMillis)
        }
        withTimeoutOrNull(2_500L) {
            snapshotFlow { latestSelectedId }.first { it == request.device.policy.childDeviceId }
        }
        step = steps.size
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        linked.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 420f))
        flowing.cancel()
        delay(if (isDeviceSwitch) 200L else 480L)
        launch { state.reveal.animateTo(1f, tween(340, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))) }
        cover.animateTo(0f, tween(260))
        state.finish(request)
    }

    val profile = remember(request) { request.device.policy.resolvePhoneProfile() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = cover.value }
            .background(MidnightSlate)
            // Nothing underneath may be tapped until the new device is on screen.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
            Box(Modifier.size(width = 300.dp, height = 190.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val left = Offset(size.width * 0.17f, size.height / 2f)
                    val right = Offset(size.width * 0.83f, size.height / 2f)
                    val done = linked.value.coerceIn(0f, 1f)
                    val color = lerp(ElectricIndigo, EmeraldSafe, done)

                    // Soft rings spread from both phones while they look for each other.
                    for (center in listOf(left, right)) for (ring in 0..1) {
                        val spread = (flow.value + ring * 0.5f) % 1f
                        drawCircle(
                            color = color.copy(alpha = 0.16f * (1f - spread) * (1f - done)),
                            radius = 44.dp.toPx() + 40.dp.toPx() * spread,
                            center = center,
                            style = Stroke(1.5.dp.toPx())
                        )
                    }
                    for (center in listOf(left, right)) {
                        val radius = 78.dp.toPx()
                        drawCircle(
                            Brush.radialGradient(listOf(color.copy(alpha = 0.16f), Color.Transparent), center, radius),
                            radius, center
                        )
                    }

                    val from = left.x + 44.dp.toPx()
                    val to = right.x - 49.dp.toPx()
                    val lift = 10.dp.toPx()
                    fun pointAt(t: Float) = Offset(from + (to - from) * t, left.y - lift * sin(t * PI).toFloat())
                    val count = 11
                    for (i in 0 until count) {
                        val t = i / (count - 1f)
                        // A bright wave runs from the parent to the child along a row of small dots.
                        val behind = (flow.value * 1.35f - t).let { if (it in 0f..0.35f) 1f - it / 0.35f else 0f }
                        val glow = maxOf(behind, done)
                        drawCircle(
                            color = lerp(Color(0xFFC9D2F2), color, glow),
                            radius = (2.2f + 1.9f * glow * (1f - 0.45f * done)).dp.toPx(),
                            center = pointAt(t)
                        )
                    }
                }

                ShieldGuardLogo(
                    size = 66.dp,
                    modifier = Modifier.align(Alignment.CenterStart).offset(x = 18.dp)
                )
                Box(Modifier.align(Alignment.CenterEnd).offset(x = (-10).dp), contentAlignment = Alignment.Center) {
                    request.previous?.let { old ->
                        PhoneMiniatureThumbnail(
                            profile = remember(request) { old.policy.resolvePhoneProfile() },
                            photoBase64 = old.policy.devicePhotoBase64,
                            width = 82.dp,
                            height = 96.dp,
                            modifier = Modifier.graphicsLayer {
                                val out = (arrive.value * 1.6f).coerceIn(0f, 1f)
                                alpha = 1f - out
                                translationY = -34.dp.toPx() * out
                                scaleX = 1f - 0.15f * out
                                scaleY = scaleX
                            }
                        )
                    }
                    PhoneMiniatureThumbnail(
                        profile = profile,
                        photoBase64 = request.device.policy.devicePhotoBase64,
                        width = 82.dp,
                        height = 96.dp,
                        modifier = Modifier.graphicsLayer {
                            alpha = arrive.value.coerceIn(0f, 1f)
                            translationY = 40.dp.toPx() * (1f - arrive.value)
                            scaleX = 0.85f + 0.15f * arrive.value + 0.05f * sin(linked.value.coerceIn(0f, 1f) * PI).toFloat()
                            scaleY = scaleX
                        }
                    )
                }
                Box(
                    modifier = Modifier
                        .offset(x = 1.dp, y = (-10).dp)
                        .graphicsLayer {
                            alpha = linked.value.coerceIn(0f, 1f)
                            scaleX = linked.value
                            scaleY = linked.value
                        }
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(EmeraldSafe),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }
            ) {
                Text(
                    text = profile.displayTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                AnimatedContent(
                    targetState = step,
                    transitionSpec = {
                        (slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(220))) togetherWith
                            (slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(120))) using SizeTransform(clip = false)
                    },
                    contentAlignment = Alignment.Center,
                    label = "deviceLinkStep"
                ) { index ->
                    val isDone = index >= steps.size
                    Text(
                        text = if (isDone) doneText else steps[index],
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isDone) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isDone) EmeraldText else TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
