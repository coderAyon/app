package com.example.app.ui.child

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.ui.components.CircularParentAvatar
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.PinEntryDialog
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChildProtectedScreen(
    uiState: ChildUiState,
    onRequestBonusReels: (Int, String) -> Unit,
    onVerifyAndUnlink: (String) -> Boolean,
    onClearPinError: () -> Unit
) {
    var showUnlinkPinDialog by rememberSaveable { mutableStateOf(false) }

    val policy = uiState.policy
    val isPolicyLoaded = policy != null
    val protectionActive = policy?.protectionEnabled == true
    val limitReached = isPolicyLoaded && protectionActive && (
        policy.isAnyReelsLimitExceeded(uiState.dailyReelsCount, uiState.perAppReelsCount)
        )
    val parentName = uiState.parentNickname.ifBlank { "Parent" }

    val bgAccent = when {
        !isPolicyLoaded -> ElectricIndigo
        !protectionActive -> AmberWarn
        limitReached -> CrimsonAlert
        else -> EmeraldSafe
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(bgAccent.copy(alpha = 0.16f), MidnightSlate, MidnightDeep)
                )
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .animateContentSize(animationSpec = tween(260))
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AnimatedFirewallWebShield(
                    protectionActive = protectionActive,
                    limitReached = limitReached
                )

                Surface(
                    shape = RoundedCornerShape(50),
                    color = when {
                        !isPolicyLoaded -> AmberBg
                        !protectionActive -> AmberBg
                        limitReached -> CrimsonBg
                        else -> EmeraldBg
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            !isPolicyLoaded -> ElectricIndigo.copy(alpha = 0.45f)
                            !protectionActive -> AmberWarn.copy(alpha = 0.45f)
                            limitReached -> CrimsonAlert.copy(alpha = 0.45f)
                            else -> EmeraldSafe.copy(alpha = 0.45f)
                        }
                    )
                ) {
                    Text(
                        text = when {
                            !isPolicyLoaded -> "SYNCING POLICY"
                            !protectionActive -> "PROTECTION PAUSED"
                            limitReached -> "DAILY LIMIT REACHED"
                            else -> "PROTECTION ACTIVE"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            !isPolicyLoaded -> ElectricIndigo
                            !protectionActive -> AmberWarn
                            limitReached -> CrimsonAlert
                            else -> EmeraldText
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }

                AnimatedContent(
                    targetState = ProtectedHeaderDisplay(
                        active = isPolicyLoaded && protectionActive,
                        limited = limitReached,
                        parentName = parentName,
                        parentAvatarBase64 = uiState.parentAvatarBase64
                    ),
                    transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
                    label = "protectedHeadline"
                ) { header ->
                    val active = header.active
                    val limited = header.limited
                    val pName = header.parentName
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = when {
                                !isPolicyLoaded -> "Connecting to $pName..."
                                !active -> "Paused by $pName"
                                limited -> "Limit Reached"
                                else -> "Protected by $pName"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = SlateCard,
                            shadowElevation = 1.dp,
                            border = BorderStroke(1.dp, bgAccent.copy(alpha = 0.36f))
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularParentAvatar(
                                    nickname = pName,
                                    avatarBase64 = header.parentAvatarBase64,
                                    size = 30.dp
                                )
                                Text(
                                    text = if (!active) {
                                        "$pName • Paused"
                                    } else if (limited) {
                                        "Supervised by $pName"
                                    } else {
                                        "Firewall active • $pName"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = if (active) EmeraldText else AmberWarn,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = limitReached,
                    enter = fadeIn(tween(240)) + expandVertically(tween(240)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
                ) {
                    var showRequestPopup by remember { mutableStateOf(false) }
                    var customReelsText by rememberSaveable { mutableStateOf("15") }
                    var customNoteText by rememberSaveable { mutableStateOf("") }
                    val parsedReels = customReelsText.toIntOrNull()?.coerceIn(1, 200) ?: 0
                    val isPendingWaiting = uiState.latestBonusStatus == BonusRequestStatus.PENDING &&
                        uiState.bonusRequestMessage == "Request sent to Parent!"
                    val isRejected = uiState.latestBonusStatus == BonusRequestStatus.DECLINED

                    GuardianCard(
                        borderColor = CrimsonAlert.copy(alpha = 0.55f),
                        containerColor = CrimsonBg.copy(alpha = 0.36f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Daily Reels Limit Reached",
                                style = MaterialTheme.typography.titleSmall,
                                color = CrimsonAlert,
                                fontWeight = FontWeight.Bold
                            )
                            val exceededPkg = policy?.firstExceededCustomPackage(uiState.perAppReelsCount)
                            val counterBadge = when {
                                policy?.isGlobalReelsLimitExceeded(uiState.dailyReelsCount) == true ->
                                    "${uiState.dailyReelsCount} / ${policy.reelsLimit}"
                                exceededPkg != null ->
                                    "${uiState.perAppReelsCount[exceededPkg] ?: 0} / ${policy.effectiveReelsLimitForPackage(exceededPkg)}"
                                else -> "${uiState.dailyReelsCount} Reels"
                            }
                            Text(
                                text = counterBadge,
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = TextSecondary
                            )
                        }

                        if (!uiState.bonusRequestMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = uiState.bonusRequestMessage,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    isRejected -> CrimsonAlert
                                    uiState.latestBonusStatus == BonusRequestStatus.APPROVED -> EmeraldSafe
                                    else -> AmberWarn
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { showRequestPopup = true },
                            enabled = !isPendingWaiting && !uiState.isRequestingBonus,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                        ) {
                            Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    uiState.isRequestingBonus -> "Sending..."
                                    isPendingWaiting -> "Waiting for Parent Approval..."
                                    else -> "Send Request for Limit"
                                },
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (showRequestPopup) {
                        AlertDialog(
                            onDismissRequest = { showRequestPopup = false },
                            containerColor = SlateCard,
                            title = {
                                Text(
                                    text = "Request Extra Reels",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            text = {
                                Column(
                                    modifier = Modifier.verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Choose or enter custom extra Reels to ask $parentName.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(10, 15, 30, 50).forEach { preset ->
                                            val selected = customReelsText == preset.toString()
                                            FilterChip(
                                                selected = selected,
                                                onClick = { customReelsText = preset.toString() },
                                                leadingIcon = if (selected) {
                                                    {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                } else {
                                                    null
                                                },
                                                label = { Text("+$preset", fontWeight = FontWeight.SemiBold) },
                                                border = FilterChipDefaults.filterChipBorder(
                                                    enabled = true,
                                                    selected = selected,
                                                    borderColor = SlateBorder,
                                                    selectedBorderColor = EmeraldSafe,
                                                    selectedBorderWidth = 1.5.dp
                                                ),
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = EmeraldSafe,
                                                    selectedLabelColor = Color.White,
                                                    selectedLeadingIconColor = Color.White,
                                                    containerColor = MidnightSlate,
                                                    labelColor = TextSecondary
                                                )
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = customReelsText,
                                        onValueChange = { raw ->
                                            customReelsText = raw.filter { it.isDigit() }.take(3)
                                        },
                                        label = { Text("Custom Extra Reels (1–200)") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = EmeraldSafe,
                                            unfocusedBorderColor = SlateBorder,
                                            focusedTextColor = TextPrimary,
                                            unfocusedTextColor = TextPrimary
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = customNoteText,
                                        onValueChange = { if (it.length <= 80) customNoteText = it },
                                        label = { Text("Note for Parent (optional)") },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = EmeraldSafe,
                                            unfocusedBorderColor = SlateBorder,
                                            focusedTextColor = TextPrimary,
                                            unfocusedTextColor = TextPrimary
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showRequestPopup = false
                                        onRequestBonusReels(parsedReels, customNoteText)
                                    },
                                    enabled = parsedReels > 0 && !isPendingWaiting && !uiState.isRequestingBonus,
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White)
                                ) {
                                    Text(
                                        text = if (parsedReels > 0) "Send (+$parsedReels)" else "Send",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showRequestPopup = false }) {
                                    Text("Cancel", color = TextSecondary)
                                }
                            }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (policy?.prayerReminders?.enabledMask?.let { it != 0 } == true) {
                    PrayerReminderSetup()
                }
                OutlinedButton(
                    onClick = {
                        onClearPinError()
                        showUnlinkPinDialog = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonAlert),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.LinkOff, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Unlink Device (Parent PIN)")
                }
            }
        }
    }

    if (showUnlinkPinDialog) {
        PinEntryDialog(
            title = "Parent PIN Required",
            subtitle = "Enter Parent PIN to unlink this child device and stop protection.",
            errorMessage = uiState.pinDialogError,
            onPinInputChanged = onClearPinError,
            onDismiss = {
                onClearPinError()
                showUnlinkPinDialog = false
            },
            onPinComplete = { pin ->
                if (onVerifyAndUnlink(pin)) {
                    showUnlinkPinDialog = false
                }
            }
        )
    }
}

@Composable
private fun AnimatedFirewallWebShield(
    protectionActive: Boolean,
    limitReached: Boolean
) {
    val transition = rememberInfiniteTransition(label = "firewallWebAnim")
    val rotationDeg by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "webRotation"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "webPulse"
    )

    val coreColor by animateColorAsState(
        targetValue = when {
            !protectionActive -> AmberWarn
            limitReached -> CrimsonAlert
            else -> EmeraldSafe
        },
        animationSpec = tween(280),
        label = "firewallCoreColor"
    )

    val ringPath = remember { Path() }
    val glowBrushCache = remember(coreColor) { mutableMapOf<Float, Brush>() }

    Box(
        modifier = Modifier.size(220.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = (size.minDimension / 2f) * 0.92f
            val webSpokes = 10
            val rings = 4
            val glowRadius = maxR * 1.05f
            val glowBrush = glowBrushCache.getOrPut(glowRadius) {
                Brush.radialGradient(
                    colors = listOf(
                        coreColor.copy(alpha = 0.24f),
                        coreColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = glowRadius
                )
            }

            drawCircle(
                brush = glowBrush,
                radius = glowRadius,
                center = center
            )

            // Polygonal spider-web firewall mesh rings (reuse single Path to avoid per-frame GC)
            for (ringIdx in 1..rings) {
                val r = (maxR * ringIdx / rings.toFloat()) * (if (ringIdx == rings) 1f else 0.96f)
                ringPath.rewind()
                for (i in 0 until webSpokes) {
                    val angleRad = ((i * (360f / webSpokes) + rotationDeg * 0.15f) * PI / 180.0)
                    val px = center.x + (r * cos(angleRad)).toFloat()
                    val py = center.y + (r * sin(angleRad)).toFloat()
                    if (i == 0) ringPath.moveTo(px, py) else ringPath.lineTo(px, py)
                }
                ringPath.close()
                drawPath(
                    path = ringPath,
                    color = coreColor.copy(alpha = 0.20f + ringIdx * 0.07f),
                    style = Stroke(width = 1.8f)
                )
            }

            // Radial firewall web strands
            for (i in 0 until webSpokes) {
                val angleRad = ((i * (360f / webSpokes) + rotationDeg * 0.15f) * PI / 180.0)
                val end = Offset(
                    x = center.x + (maxR * cos(angleRad)).toFloat(),
                    y = center.y + (maxR * sin(angleRad)).toFloat()
                )
                drawLine(
                    color = coreColor.copy(alpha = 0.30f),
                    start = center,
                    end = end,
                    strokeWidth = 1.6f
                )
            }

            // Outer rotating firewall scanner arcs
            val outerDiameter = maxR * 2f
            val arcTopLeft = Offset(center.x - maxR, center.y - maxR)
            val arcSize = Size(outerDiameter, outerDiameter)
            drawArc(
                color = coreColor.copy(alpha = 0.88f),
                startAngle = rotationDeg,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 5f, cap = StrokeCap.Round)
            )
            drawArc(
                color = coreColor.copy(alpha = 0.55f),
                startAngle = rotationDeg + 180f,
                sweepAngle = 54f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 4f, cap = StrokeCap.Round)
            )
        }

        Surface(
            modifier = Modifier
                .size(86.dp)
                .scale(pulse),
            shape = CircleShape,
            color = SlateCard,
            shadowElevation = 4.dp,
            border = BorderStroke(1.5.dp, coreColor.copy(alpha = 0.45f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(coreColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        !protectionActive -> Icons.Rounded.PauseCircle
                        limitReached -> Icons.Rounded.Shield
                        else -> Icons.Rounded.VerifiedUser
                    },
                    contentDescription = null,
                    tint = coreColor,
                    modifier = Modifier.size(42.dp)
                )
            }
        }
    }
}

private data class ProtectedHeaderDisplay(
    val active: Boolean,
    val limited: Boolean,
    val parentName: String,
    val parentAvatarBase64: String
)
