package com.example.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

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
    onPinComplete: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = SlateCard,
        border = BorderStroke(1.dp, SlateBorder)
    ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(ElectricIndigo.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = IndigoSoft
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(4) { index ->
                        val filled = index < pin.length
                        val hasError = !errorMessage.isNullOrBlank() && pin.isEmpty()
                        val dotColor by animateColorAsState(
                            targetValue = when {
                                hasError -> CrimsonAlert
                                filled -> ElectricIndigo
                                else -> MidnightSlate
                            },
                            label = "pinDot"
                        )
                        val stroke = when {
                            hasError -> CrimsonAlert
                            filled -> IndigoSoft
                            else -> TextMuted
                        }
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                                .border(2.dp, stroke, CircleShape)
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = CrimsonAlert,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Spacer(modifier = Modifier.height(20.dp))
                }

                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("CLR", "0", "DEL")
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (row in rows) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (key in row) {
                                Surface(
                                    modifier = Modifier
                                        .size(width = 68.dp, height = 50.dp)
                                        .alpha(if (enabled) 1f else 0.45f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = enabled) {
                                            when (key) {
                                                "CLR" -> pin = ""
                                                "DEL" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                                else -> {
                                                    if (pin.length < 4) {
                                                        val updated = pin + key
                                                        pin = updated
                                                        if (updated.length == 4) {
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
                                                fontSize = if (key == "CLR") 12.sp else 18.sp,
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

                if (secondaryActionText != null && onSecondaryAction != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(enabled = enabled, onClick = onSecondaryAction) {
                        Text(secondaryActionText, color = IndigoSoft)
                    }
                }

                if (onDismiss != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(enabled = enabled, onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                }
            }
        }
}
