package com.example.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun GuardianCard(
    modifier: Modifier = Modifier,
    borderColor: Color = SlateBorder,
    containerColor: Color = SlateCard,
    content: @Composable ColumnScope.() -> Unit
) {
    val animatedBorder by animateColorAsState(
        targetValue = borderColor,
        animationSpec = tween(durationMillis = 260),
        label = "cardBorder"
    )
    val animatedContainer by animateColorAsState(
        targetValue = containerColor,
        animationSpec = tween(durationMillis = 260),
        label = "cardContainer"
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(durationMillis = 240)),
        shape = RoundedCornerShape(16.dp),
        color = animatedContainer,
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
                .alpha(if (isOnline) pulseAlpha else 1f)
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
    enabled: Boolean = true,
    onDismiss: (() -> Unit)? = null,
    secondaryActionText: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    requireManualSubmit: Boolean = false,
    isUnlocked: Boolean = false,
    compactHeader: Boolean = false,
    submitButtonText: String = "Unlock",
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
        targetValue = if (isUnlocked) 1.14f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "lockPopScale"
    )
    val hasError = !errorMessage.isNullOrBlank() && pin.isEmpty() && !isUnlocked

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = SlateCard,
        border = BorderStroke(1.dp, if (isUnlocked) EmeraldSafe.copy(alpha = 0.65f) else SlateBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = tween(200))
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (compactHeader) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PinLockBadge(
                        size = 42.dp,
                        iconSize = 20.dp,
                        requireManualSubmit = requireManualSubmit,
                        isUnlocked = isUnlocked,
                        containerColor = lockBadgeContainerColor,
                        borderColor = lockBadgeBorderColor,
                        iconTint = lockIconTint,
                        popScale = lockPopScale
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    PinDotsRow(
                        pinLength = pin.length,
                        isUnlocked = isUnlocked,
                        hasError = hasError,
                        dotSize = 14.dp,
                        spacing = 8.dp
                    )
                }
            } else {
                PinLockBadge(
                    size = 46.dp,
                    iconSize = 22.dp,
                    requireManualSubmit = requireManualSubmit,
                    isUnlocked = isUnlocked,
                    containerColor = lockBadgeContainerColor,
                    borderColor = lockBadgeBorderColor,
                    iconTint = lockIconTint,
                    popScale = lockPopScale
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                if (subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                PinDotsRow(
                    pinLength = pin.length,
                    isUnlocked = isUnlocked,
                    hasError = hasError,
                    dotSize = 15.dp,
                    spacing = 14.dp
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = CrimsonAlert,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
            } else {
                Spacer(modifier = Modifier.height(16.dp))
            }

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("CLR", "0", "DEL")
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 276.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (row in rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (key in row) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .alpha(if (enabled && !isUnlocked) 1f else 0.45f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = enabled && !isUnlocked) {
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
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = MidnightSlate,
                                border = BorderStroke(1.dp, SlateBorder)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (key == "DEL") {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                            contentDescription = "Backspace",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else {
                                        Text(
                                            text = key,
                                            fontSize = if (key == "CLR") 12.sp else 19.sp,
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

            if (requireManualSubmit) {
                Spacer(modifier = Modifier.height(16.dp))
                val canSubmit = pin.length == 4 && enabled && !isUnlocked
                val scope = rememberCoroutineScope()
                val haptic = LocalHapticFeedback.current
                val holdAnim = remember { Animatable(if (isUnlocked) 1f else 0f) }
                var isHolding by remember { mutableStateOf(false) }
                var showHoldTip by remember { mutableStateOf(false) }

                LaunchedEffect(isUnlocked, pin, errorMessage) {
                    if (isUnlocked) {
                        holdAnim.animateTo(1f, tween(200))
                        showHoldTip = false
                    } else if (pin.length < 4 || !errorMessage.isNullOrBlank()) {
                        holdAnim.snapTo(0f)
                        isHolding = false
                        showHoldTip = false
                    }
                }

                val fillRatio = holdAnim.value.coerceIn(0f, 1f)
                val borderTint by animateColorAsState(
                    targetValue = when {
                        isUnlocked -> EmeraldSafe
                        isHolding -> EmeraldSafe.copy(alpha = 0.9f)
                        canSubmit -> IndigoSoft.copy(alpha = 0.85f)
                        else -> SlateBorder
                    },
                    animationSpec = tween(180),
                    label = "holdUnlockBorder"
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .scale(if (isHolding) 0.985f else 1f)
                        .clip(RoundedCornerShape(14.dp))
                        .pointerInput(pin, enabled, isUnlocked) {
                            if (!canSubmit) return@pointerInput
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                isHolding = true
                                showHoldTip = false
                                var completed = false
                                val chargeJob = scope.launch {
                                    holdAnim.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(durationMillis = 560, easing = LinearEasing)
                                    )
                                    if (isHolding && !completed) {
                                        completed = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        isHolding = false
                                        onPinComplete(pin)
                                    }
                                }
                                val up = waitForUpOrCancellation()
                                isHolding = false
                                if (!completed && (up != null || holdAnim.value < 0.99f)) {
                                    chargeJob.cancel()
                                    showHoldTip = true
                                    scope.launch {
                                        holdAnim.animateTo(0f, tween(160))
                                    }
                                }
                            }
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = if (canSubmit || isUnlocked) MidnightDeep else MidnightSlate,
                    border = BorderStroke(1.2.dp, borderTint)
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (canSubmit && !isUnlocked && fillRatio == 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ElectricIndigo.copy(alpha = 0.24f))
                            )
                        }
                        if (fillRatio > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxWidth(fillRatio)
                                    .fillMaxHeight()
                                    .background(
                                        if (isUnlocked) {
                                            Brush.horizontalGradient(listOf(EmeraldSafe, EmeraldSafe))
                                        } else {
                                            Brush.horizontalGradient(
                                                listOf(ElectricIndigo, IndigoBright, EmeraldSafe)
                                            )
                                        }
                                    )
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    isUnlocked -> Icons.Rounded.LockOpen
                                    canSubmit -> Icons.Rounded.TouchApp
                                    else -> Icons.Rounded.Lock
                                },
                                contentDescription = null,
                                tint = if (canSubmit || isUnlocked) Color.White else TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = when {
                                    isUnlocked -> "Unlocked!"
                                    isHolding -> "Hold to Unlock (${(fillRatio * 100).toInt()}%)"
                                    showHoldTip -> "Keep holding to unlock"
                                    canSubmit -> submitButtonText
                                    else -> "Enter 4-Digit PIN"
                                },
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canSubmit || isUnlocked) Color.White else TextMuted
                            )
                        }
                    }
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
