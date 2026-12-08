package com.example.app.ui.parent

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.ui.components.Formatters
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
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
    alerts: List<SecurityAlert>,
    bonusRequests: List<BonusRequest>,
    processingBonusRequestIds: Set<String> = emptySet(),
    onRespondToRequest: (BonusRequest, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val pendingRequests = bonusRequests.filter { it.status == BonusRequestStatus.PENDING }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SlateCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .verticalScroll(rememberScrollState())
                .animateContentSize(animationSpec = tween(220))
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Activity & Security Feed",
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = if (childName.isNotBlank()) {
                    "Device link events, tamper alerts & requests from $childName"
                } else {
                    "Device link/unlink updates & account notifications"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            if (pendingRequests.isNotEmpty()) {
                Text(
                    text = "Pending Requests",
                    style = MaterialTheme.typography.titleMedium,
                    color = EmeraldSafe
                )
                pendingRequests.forEach { req ->
                    key(req.id) {
                        val isProcessing = req.id in processingBonusRequestIds
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = EmeraldBg.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, EmeraldSafe.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "Requesting +${req.requestedReels} Bonus Reels",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "${req.reason.ifBlank { "Extra time requested" }} • ${Formatters.formatLastSeen(req.createdAt)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = { onRespondToRequest(req, false) },
                                        enabled = !isProcessing,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Decline", color = CrimsonAlert)
                                    }
                                    Button(
                                        onClick = { onRespondToRequest(req, true) },
                                        enabled = !isProcessing,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Approve", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = "Recent Security Events",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )

            if (alerts.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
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
                            text = "No security alerts yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Tamper attempts, blocked sites & doomscrolling alerts appear here live.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                alerts.forEach { alert ->
                    key(alert.id.ifBlank { "${alert.timestamp}_${alert.title}" }) {
                    val (icon, tint) = when (alert.type) {
                        SecurityAlertType.TAMPER_ATTEMPT -> Icons.Rounded.Security to CrimsonAlert
                        SecurityAlertType.WEBSITE_BLOCKED -> Icons.Rounded.PublicOff to AmberWarn
                        SecurityAlertType.DOOMSCROLL_BURST -> Icons.Rounded.Speed to IndigoSoft
                        SecurityAlertType.REELS_LIMIT_REACHED -> Icons.Rounded.WarningAmber to CrimsonAlert
                        SecurityAlertType.SCHEDULE_TRIGGERED -> Icons.Rounded.Schedule to ElectricIndigo
                        SecurityAlertType.OFFLINE_DISCONNECT -> Icons.Rounded.WarningAmber to AmberWarn
                        SecurityAlertType.DEVICE_LINKED -> Icons.Rounded.AddLink to EmeraldSafe
                        SecurityAlertType.DEVICE_UNLINKED -> Icons.Rounded.LinkOff to CrimsonAlert
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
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
