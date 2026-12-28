package com.example.app.ui.parent

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.outlined.PublicOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.BonusRequestType
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.ui.components.Formatters
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsAndRequestsSheet(
    childName: String,
    pairedDevices: List<ChildDeviceDashboardState> = emptyList(),
    alerts: List<SecurityAlert>,
    bonusRequests: List<BonusRequest>,
    processingBonusRequestIds: Set<String> = emptySet(),
    onRespondToRequest: (BonusRequest, Boolean) -> Unit,
    onInspectRequest: (BonusRequest) -> Unit = {},
    onDismissAlert: (SecurityAlert) -> Unit = {},
    onClearAllAlerts: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val pendingRequests = bonusRequests.filter { it.status == BonusRequestStatus.PENDING }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SlateCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .animateContentSize(animationSpec = tween(220))
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Notification Panel",
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = if (childName.isNotBlank()) {
                    "Live requests & swipeable alerts across your linked phones ($childName selected)"
                } else {
                    "Device link/unlink updates, limit requests & notifications"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            if (pendingRequests.isNotEmpty()) {
                Text(
                    text = "Limit Extend Requests",
                    style = MaterialTheme.typography.titleMedium,
                    color = EmeraldText
                )
                pendingRequests.forEach { req ->
                    key(req.id) {
                        val isProcessing = req.id in processingBonusRequestIds
                        val resolvedDeviceName = req.deviceName.ifBlank {
                            pairedDevices.firstOrNull { it.policy.childDeviceId == req.childDeviceId }
                                ?.policy?.deviceName
                                ?: childName.ifBlank { "Child Device" }
                        }
                        val amountText = if (req.requestType == BonusRequestType.APP_ACCESS_MINUTES) {
                            "+${req.requestedMinutes} Min Access"
                        } else {
                            "+${req.requestedReels} Extra Reels"
                        }
                        val appLabel = req.targetAppName.ifBlank { "Daily Reels" }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = EmeraldBg.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, EmeraldSafe.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onInspectRequest(req) }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$resolvedDeviceName • $amountText",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = "View details",
                                        tint = EmeraldSafe,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "$appLabel • ${Formatters.formatExactTime(req.createdAt)} (${Formatters.formatLastSeen(req.createdAt)})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = IndigoSoft
                                )
                                if (req.reason.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = req.reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = { onRespondToRequest(req, false) },
                                        enabled = !isProcessing,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Reject", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                                    }
                                    Button(
                                        onClick = { onRespondToRequest(req, true) },
                                        enabled = !isProcessing,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe, contentColor = androidx.compose.ui.graphics.Color.White),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Accept", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Notifications",
                    style = MaterialTheme.typography.titleMedium
                )
                if (alerts.isNotEmpty()) {
                    TextButton(onClick = onClearAllAlerts) {
                        Text("Clear All", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (alerts.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MidnightSlate,
                    border = BorderStroke(1.dp, SlateBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsNone,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No notifications yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Swipe notifications left or right anytime to dismiss them cleanly.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                alerts.forEach { alert ->
                    val uniqueKey = alert.id.ifBlank { "${alert.type.name}_${alert.timestamp}_${alert.title}" }
                    key(uniqueKey) {
                        val dismissState = rememberSwipeToDismissBoxState(
                            positionalThreshold = { totalDistance -> totalDistance * 0.45f }
                        )
                        LaunchedEffect(dismissState.currentValue) {
                            if (dismissState.currentValue == SwipeToDismissBoxValue.StartToEnd ||
                                dismissState.currentValue == SwipeToDismissBoxValue.EndToStart
                            ) {
                                onDismissAlert(alert)
                            }
                        }

                        val (icon, tint) = when (alert.type) {
                            SecurityAlertType.TAMPER_ATTEMPT -> Icons.Outlined.Security to CrimsonAlert
                            SecurityAlertType.WEBSITE_BLOCKED -> Icons.Outlined.PublicOff to AmberWarn
                            SecurityAlertType.DOOMSCROLL_BURST -> Icons.Outlined.Speed to IndigoSoft
                            SecurityAlertType.REELS_LIMIT_REACHED -> Icons.Rounded.WarningAmber to CrimsonAlert
                            SecurityAlertType.SCHEDULE_TRIGGERED -> Icons.Outlined.Schedule to ElectricIndigo
                            SecurityAlertType.OFFLINE_DISCONNECT -> Icons.Rounded.WarningAmber to AmberWarn
                            SecurityAlertType.DEVICE_LINKED -> Icons.Rounded.AddLink to EmeraldSafe
                            SecurityAlertType.DEVICE_UNLINKED -> Icons.Rounded.LinkOff to CrimsonAlert
                        }

                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = true,
                            enableDismissFromEndToStart = true,
                            backgroundContent = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(CrimsonBg.copy(alpha = 0.85f))
                                        .padding(horizontal = 18.dp),
                                    contentAlignment = if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                                        Alignment.CenterStart
                                    } else {
                                        Alignment.CenterEnd
                                    }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Dismiss notification",
                                            tint = CrimsonAlert
                                        )
                                        Text(
                                            text = "Dismiss",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = CrimsonAlert,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MidnightSlate,
                                border = BorderStroke(1.dp, SlateBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(tint.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = tint,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Text(
                                                text = alert.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = Formatters.formatLastSeen(alert.timestamp),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = TextSecondary
                                            )
                                        }
                                        if (alert.detail.isNotBlank()) {
                                            Text(
                                                text = alert.detail,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
