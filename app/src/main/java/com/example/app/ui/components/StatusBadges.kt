package com.example.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.SlateCardElevated
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun GuardianCard(
    modifier: Modifier = Modifier,
    borderColor: Color = SlateBorder,
    containerColor: Color = SlateCard,
    shadowElevation: Dp = 2.dp,
    animateSize: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val animatedBorder by animateColorAsState(
        targetValue = borderColor,
        animationSpec = tween(durationMillis = 220),
        label = "cardBorder"
    )
    val animatedContainer by animateColorAsState(
        targetValue = containerColor,
        animationSpec = tween(durationMillis = 220),
        label = "cardContainer"
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (animateSize) Modifier.animateContentSize(animationSpec = tween(durationMillis = 220)) else Modifier),
        shape = MaterialTheme.shapes.large,
        color = animatedContainer,
        shadowElevation = shadowElevation,
        border = BorderStroke(1.dp, animatedBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun OnlineStatusBadge(
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "onlinePulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val dotColor = if (isOnline) EmeraldSafe else CrimsonAlert
    val bgColor = if (isOnline) EmeraldBg.copy(alpha = 0.7f) else CrimsonBg.copy(alpha = 0.7f)
    val label = if (isOnline) "ONLINE" else "OFFLINE"

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .border(1.dp, dotColor.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .graphicsLayer { alpha = if (isOnline) pulseAlpha else 1f }
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = dotColor
        )
    }
}

@Composable
fun PermissionStatusBadge(
    isGranted: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = if (isGranted) EmeraldBg.copy(alpha = 0.75f) else AmberBg.copy(alpha = 0.75f)
    val textColor = if (isGranted) EmeraldSafe else AmberWarn
    val text = if (isGranted) "GRANTED" else "ENABLE NOW"

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, textColor.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor
        )
    }
}

@Composable
fun PinEntryDialog(
    title: String,
    subtitle: String,
    errorMessage: String?,
    enabled: Boolean = true,
    onDismiss: (() -> Unit)? = null,
    secondaryActionText: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    onPinInputChanged: () -> Unit = {},
    onPinComplete: (String) -> Unit
) {
    Dialog(
        onDismissRequest = { onDismiss?.invoke() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState())
        ) {
            PinEntryPanel(
                title = title,
                subtitle = subtitle,
                errorMessage = errorMessage,
                enabled = enabled,
                onDismiss = onDismiss,
                secondaryActionText = secondaryActionText,
                onSecondaryAction = onSecondaryAction,
                onPinInputChanged = onPinInputChanged,
                onPinComplete = onPinComplete
            )
        }
    }
}

@Composable
fun PinEntryPanel(
    title: String,
    subtitle: String,
    errorMessage: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDismiss: (() -> Unit)? = null,
    secondaryActionText: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    requireManualSubmit: Boolean = false,
    isUnlocked: Boolean = false,
    expandVertically: Boolean = false,
    submitButtonText: String = "Slide to Unlock",
    onFingerprint: (() -> Unit)? = null,
    onPinInputChanged: () -> Unit = {},
    onPinComplete: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }

    LaunchedEffect(errorMessage) {
        if (requireManualSubmit && !errorMessage.isNullOrBlank() && !isUnlocked) {
            pin = ""
        }
    }

    val lockBadgeContainerColor by animateColorAsState(
        targetValue = when {
            !requireManualSubmit -> ElectricIndigo.copy(alpha = 0.2f)
            isUnlocked -> EmeraldSafe.copy(alpha = 0.22f)
            else -> CrimsonAlert.copy(alpha = 0.2f)
        },
        animationSpec = tween(260),
        label = "lockBadgeContainerColor"
    )
    val lockBadgeBorderColor by animateColorAsState(
        targetValue = when {
            !requireManualSubmit -> Color.Transparent
            isUnlocked -> EmeraldSafe
            else -> CrimsonAlert.copy(alpha = 0.65f)
        },
        animationSpec = tween(260),
        label = "lockBadgeBorderColor"
    )
    val lockIconTint by animateColorAsState(
        targetValue = when {
            !requireManualSubmit -> IndigoSoft
            isUnlocked -> EmeraldSafe
            else -> CrimsonAlert
        },
        animationSpec = tween(260),
        label = "lockIconTint"
    )
    val lockPopScale by animateFloatAsState(
        targetValue = if (isUnlocked) 1.12f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "lockPopScale"
    )
    val hasError = !errorMessage.isNullOrBlank() && pin.isEmpty() && !isUnlocked

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = SlateCard,
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, if (isUnlocked) EmeraldSafe.copy(alpha = 0.7f) else SlateBorder)
    ) {
        Column(
            modifier = Modifier
                .then(
                    if (expandVertically) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = tween(200))
                    }
                )
                .padding(horizontal = 18.dp, vertical = if (expandVertically) 14.dp else 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Fixed slot reserves headroom so unlock scale bounce never crowds title text.
            Box(
                modifier = Modifier.size(if (expandVertically) 64.dp else 56.dp),
                contentAlignment = Alignment.Center
            ) {
                PinLockBadge(
                    size = if (expandVertically) 54.dp else 46.dp,
                    iconSize = if (expandVertically) 24.dp else 21.dp,
                    requireManualSubmit = requireManualSubmit,
                    isUnlocked = isUnlocked,
                    containerColor = lockBadgeContainerColor,
                    borderColor = lockBadgeBorderColor,
                    iconTint = lockIconTint,
                    popScale = lockPopScale
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (isUnlocked && requireManualSubmit) "Unlocked!" else title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isUnlocked && requireManualSubmit) EmeraldSafe else TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = if (expandVertically) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            PinDotsRow(
                pinLength = pin.length,
                isUnlocked = isUnlocked,
                hasError = hasError,
                dotSize = 15.dp,
                spacing = 14.dp
            )

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = CrimsonAlert,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
            } else {
                Spacer(modifier = Modifier.height(if (expandVertically) 12.dp else 14.dp))
            }

            var isSlideUnlockPending by remember { mutableStateOf(false) }
            LaunchedEffect(isUnlocked, errorMessage) {
                if (!isUnlocked || !errorMessage.isNullOrBlank()) {
                    isSlideUnlockPending = false
                }
            }

            val handleKeyPress: (String) -> Unit = { key ->
                if (!isSlideUnlockPending) {
                    onPinInputChanged()
                    when (key) {
                        "CLR" -> pin = ""
                        "DEL" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                        else -> {
                            if (pin.length < 4) {
                                val updated = pin + key
                                pin = updated
                                if (!requireManualSubmit && updated.length == 4) {
                                    onPinComplete(updated)
                                    pin = ""
                                }
                            }
                        }
                    }
                }
            }

            if (expandVertically) {
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val rowGap = if (maxHeight >= 260.dp) 11.dp else 8.dp
                    val keyHeight = ((maxHeight - rowGap * 3 - 8.dp) / 4f).coerceIn(46.dp, 68.dp)
                    PinDialPadGrid(
                        keyHeight = keyHeight,
                        rowGap = rowGap,
                        enabled = enabled && !isSlideUnlockPending,
                        isUnlocked = isUnlocked,
                        onKeyPress = handleKeyPress
                    )
                }
            } else {
                PinDialPadGrid(
                    keyHeight = 52.dp,
                    rowGap = 9.dp,
                    enabled = enabled && !isSlideUnlockPending,
                    isUnlocked = isUnlocked,
                    onKeyPress = handleKeyPress
                )
            }

            if (requireManualSubmit) {
                Spacer(modifier = Modifier.height(12.dp))
                SlideToUnlockBar(
                    pin = pin,
                    errorMessage = errorMessage,
                    enabled = enabled,
                    isUnlocked = isUnlocked,
                    promptText = submitButtonText,
                    onUnlockStarted = { isSlideUnlockPending = true },
                    onUnlocked = { submittedPin ->
                        isSlideUnlockPending = false
                        onPinComplete(submittedPin)
                    }
                )
            }

            if (onFingerprint != null && !isUnlocked) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(onClick = onFingerprint) {
                    Icon(
                        imageVector = Icons.Rounded.Fingerprint,
                        contentDescription = null,
                        tint = ElectricIndigo,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Use fingerprint", color = ElectricIndigo, fontWeight = FontWeight.SemiBold)
                }
            }

            if ((secondaryActionText != null && onSecondaryAction != null) || onDismiss != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onDismiss != null) {
                        TextButton(enabled = enabled, onClick = onDismiss) {
                            Text("Cancel", color = TextSecondary)
                        }
                    }
                    if (secondaryActionText != null && onSecondaryAction != null) {
                        TextButton(enabled = enabled, onClick = onSecondaryAction) {
                            Text(secondaryActionText, color = IndigoSoft)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlideToUnlockBar(
    pin: String,
    errorMessage: String?,
    enabled: Boolean,
    isUnlocked: Boolean,
    promptText: String,
    onUnlockStarted: () -> Unit = {},
    onUnlocked: (String) -> Unit
) {
    val canSlide = pin.length == 4 && enabled && !isUnlocked
    val currentPin by androidx.compose.runtime.rememberUpdatedState(pin)
    SlideActionBar(
        canSlide = canSlide,
        isCompleted = isUnlocked,
        readyText = promptText,
        lockedText = "Enter 4-Digit PIN",
        completedText = "Unlocked!",
        resetKey = errorMessage?.takeIf { it.isNotBlank() },
        onActionStarted = onUnlockStarted,
        onCompleted = { onUnlocked(currentPin) }
    )
}

@Composable
fun SlideActionBar(
    canSlide: Boolean,
    isCompleted: Boolean,
    readyText: String,
    lockedText: String,
    completedText: String = "Done!",
    resetKey: Any? = null,
    onActionStarted: () -> Unit = {},
    onCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnStarted by androidx.compose.runtime.rememberUpdatedState(onActionStarted)
    val latestOnCompleted by androidx.compose.runtime.rememberUpdatedState(onCompleted)

    val thumbDiameter = 44.dp
    val trackPadding = 4.dp
    val thumbPx = with(density) { thumbDiameter.toPx() }
    val edgePaddingPx = with(density) { trackPadding.toPx() }

    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    val maxDragPx = (trackWidthPx - thumbPx - edgePaddingPx * 2f).coerceAtLeast(1f)
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    var showSlideTip by remember { mutableStateOf(false) }
    var actionTriggered by remember { mutableStateOf(false) }

    fun settle(target: Float, spec: AnimationSpec<Float>, finished: () -> Unit = {}) {
        settleJob?.cancel()
        settleJob = scope.launch {
            animate(dragOffsetPx, target, animationSpec = spec) { value, _ -> dragOffsetPx = value }
            finished()
        }
    }

    LaunchedEffect(canSlide) {
        if (!canSlide) {
            isDragging = false
        }
    }

    LaunchedEffect(isCompleted, canSlide, resetKey, trackWidthPx) {
        if (isCompleted && trackWidthPx > 0f) {
            isDragging = false
            showSlideTip = false
            if (!actionTriggered) {
                settle(maxDragPx, spring(stiffness = Spring.StiffnessMediumLow))
            }
        } else if ((!canSlide && !actionTriggered) || (resetKey != null && !isCompleted)) {
            isDragging = false
            showSlideTip = false
            actionTriggered = false
            settle(0f, tween(200))
        } else if (!isCompleted && !actionTriggered) {
            actionTriggered = false
        }
    }

    val slideProgress = (dragOffsetPx / maxDragPx).coerceIn(0f, 1f)
    val hintTransition = rememberInfiniteTransition(label = "slideHint")
    val shimmerFraction by hintTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerSweep"
    )
    val chevronOffset by hintTransition.animateFloat(
        initialValue = 0f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "chevronBounce"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isCompleted -> EmeraldSafe
            isDragging -> EmeraldSafe.copy(alpha = 0.85f)
            canSlide -> IndigoSoft.copy(alpha = 0.8f)
            else -> SlateBorder
        },
        animationSpec = tween(200),
        label = "slideTrackBorder"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .onSizeChanged { trackWidthPx = it.width.toFloat() },
        shape = RoundedCornerShape(26.dp),
        color = MidnightDeep,
        border = BorderStroke(1.3.dp, borderColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(26.dp))
                .pointerInput(canSlide, maxDragPx) {
                    if (!canSlide) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = {
                            if (actionTriggered) return@detectHorizontalDragGestures
                            settleJob?.cancel()
                            isDragging = true
                            showSlideTip = false
                        },
                        onDragEnd = {
                            isDragging = false
                            val ratio = dragOffsetPx / maxDragPx
                            if (ratio >= 0.68f && !actionTriggered) {
                                actionTriggered = true
                                latestOnStarted()
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                settle(maxDragPx, spring(stiffness = Spring.StiffnessMedium)) {
                                    latestOnCompleted()
                                    if (!isCompleted) {
                                        actionTriggered = false
                                    }
                                }
                            } else if (!actionTriggered) {
                                showSlideTip = ratio > 0.1f
                                settle(0f, spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                ))
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            if (!actionTriggered) {
                                settle(0f, tween(200))
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            if (actionTriggered) return@detectHorizontalDragGestures
                            change.consume()
                            dragOffsetPx = (dragOffsetPx + dragAmount).coerceIn(0f, maxDragPx)
                        }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // Animated shimmer pass along the idle ready track.
            if (canSlide && !isDragging && slideProgress < 0.05f && trackWidthPx > 0f) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset((shimmerFraction * trackWidthPx).roundToInt(), 0) }
                        .width(72.dp)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    ElectricIndigo.copy(alpha = 0.10f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            // Dynamic progress fill trail behind the thumb.
            val fillWidthPx = if (isCompleted) {
                trackWidthPx
            } else {
                (edgePaddingPx + dragOffsetPx + thumbPx * 0.55f).coerceAtLeast(0f)
            }
            if ((slideProgress > 0.01f || isCompleted) && trackWidthPx > 0f) {
                val fillFraction = (fillWidthPx / trackWidthPx).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fillFraction)
                        .fillMaxHeight()
                        .background(
                            if (isCompleted) {
                                Brush.horizontalGradient(listOf(EmeraldSafe, EmeraldSafe))
                            } else {
                                Brush.horizontalGradient(
                                    listOf(ElectricIndigo, IndigoBright, EmeraldSafe)
                                )
                            }
                        )
                )
            }

            // Center label + animated chevron hint.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (isCompleted) 0.dp else 36.dp, end = if (isCompleted) 36.dp else 12.dp)
                    .graphicsLayer {
                        alpha = if (isCompleted) 1f else (1f - slideProgress * 1.4f).coerceIn(0f, 1f)
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        isCompleted -> completedText
                        showSlideTip -> "Slide all the way"
                        canSlide -> readyText
                        else -> lockedText
                    },
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge,
                    color = when {
                        isCompleted -> Color.White
                        canSlide -> TextPrimary
                        else -> TextMuted
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (canSlide && !isCompleted) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Row(
                        modifier = Modifier.offset { IntOffset(chevronOffset.roundToInt(), 0) },
                        horizontalArrangement = Arrangement.spacedBy((-7).dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = IndigoSoft,
                            modifier = Modifier.size(18.dp)
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = EmeraldSafe,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Draggable glowing slider thumb.
            Box(
                modifier = Modifier
                    .padding(horizontal = trackPadding)
                    .offset {
                        val thumbOffsetX = if (isCompleted) maxDragPx.roundToInt() else dragOffsetPx.roundToInt()
                        IntOffset(thumbOffsetX, 0)
                    }
                    .size(thumbDiameter)
                    .graphicsLayer {
                        val thumbScale = if (isDragging) 1.05f else 1f
                        scaleX = thumbScale
                        scaleY = thumbScale
                    }
                    .clip(CircleShape)
                    .background(
                        when {
                            isCompleted -> Brush.linearGradient(listOf(Color.White, Color.White))
                            canSlide -> Brush.linearGradient(
                                listOf(ElectricIndigo, IndigoBright, EmeraldSafe)
                            )
                            else -> Brush.linearGradient(listOf(SlateCardElevated, SlateCardElevated))
                        }
                    )
                    .border(
                        width = 1.dp,
                        color = if (canSlide || isCompleted) Color.White.copy(alpha = 0.45f) else SlateBorder,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isCompleted -> Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = completedText,
                        tint = EmeraldSafe,
                        modifier = Modifier.size(22.dp)
                    )
                    canSlide -> Row(
                        horizontalArrangement = Arrangement.spacedBy((-8).dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    else -> Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PinDialPadGrid(
    keyHeight: Dp,
    rowGap: Dp,
    enabled: Boolean,
    isUnlocked: Boolean,
    onKeyPress: (String) -> Unit
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("CLR", "0", "DEL")
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 300.dp),
        verticalArrangement = Arrangement.spacedBy(rowGap)
    ) {
        for (row in rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(keyHeight),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (key in row) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .alpha(if (enabled && !isUnlocked) 1f else 0.45f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = enabled && !isUnlocked) { onKeyPress(key) },
                        shape = RoundedCornerShape(16.dp),
                        color = SlateCardElevated,
                        border = BorderStroke(1.dp, SlateBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (key == "DEL") {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                    contentDescription = "Backspace",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(21.dp)
                                )
                            } else {
                                Text(
                                    text = key,
                                    fontSize = if (key == "CLR") 12.5.sp else 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (key == "CLR") TextSecondary else TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinLockBadge(
    size: Dp,
    iconSize: Dp,
    requireManualSubmit: Boolean,
    isUnlocked: Boolean,
    containerColor: Color,
    borderColor: Color,
    iconTint: Color,
    popScale: Float
) {
    Surface(
        modifier = Modifier
            .size(size)
            .scale(popScale),
        shape = CircleShape,
        color = containerColor,
        border = if (requireManualSubmit) BorderStroke(1.5.dp, borderColor) else null
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = isUnlocked,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.7f, animationSpec = tween(200))) togetherWith
                        (fadeOut(tween(130)) + scaleOut(targetScale = 0.7f, animationSpec = tween(130)))
                },
                label = "lockOpenIcon"
            ) { unlocked ->
                Icon(
                    imageVector = if (unlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                    contentDescription = if (unlocked) "Unlocked" else "Locked",
                    tint = iconTint,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

@Composable
private fun PinDotsRow(
    pinLength: Int,
    isUnlocked: Boolean,
    hasError: Boolean,
    dotSize: Dp,
    spacing: Dp
) {
    Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
        repeat(4) { index ->
            val filled = index < pinLength || isUnlocked
            val dotColor by animateColorAsState(
                targetValue = when {
                    isUnlocked -> EmeraldSafe
                    hasError -> CrimsonAlert
                    filled -> ElectricIndigo
                    else -> MidnightSlate
                },
                label = "pinDot"
            )
            val stroke = when {
                isUnlocked -> EmeraldSafe
                hasError -> CrimsonAlert
                filled -> IndigoSoft
                else -> TextMuted
            }
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(2.dp, stroke, CircleShape)
            )
        }
    }
}
