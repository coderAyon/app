package com.example.app.ui.child

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.PinEntryDialog
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

private enum class ChildPinAction {
    OPEN_SETUP_SETTINGS,
    UNLINK_DEVICE
}

@Composable
fun ChildProtectedScreen(
    uiState: ChildUiState,
    onRequestBonusReels: () -> Unit,
    onVerifyAndOpenSettings: (String) -> Boolean,
    onVerifyAndUnlink: (String) -> Boolean,
    onClearPinError: () -> Unit
) {
    var pendingPinAction by rememberSaveable { mutableStateOf<ChildPinAction?>(null) }

    val policy = uiState.policy
    val reelsLimit = policy?.reelsLimit ?: 100
    val protectionActive = policy?.protectionEnabled != false

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(
                        (if (protectionActive) EmeraldSafe else AmberWarn).copy(alpha = 0.14f),
                        MidnightSlate,
                        MidnightDeep
                    )
                )
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val shieldPulse = rememberInfiniteTransition(label = "childShieldPulse")
            val shieldScale by shieldPulse.animateFloat(
                initialValue = 0.96f,
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1600),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "shieldScale"
            )
            val animatedReelsCount by animateIntAsState(
                targetValue = uiState.dailyReelsCount,
                animationSpec = tween(500),
                label = "childReelsAnim"
            )
            val animatedWellbeing by animateIntAsState(
                targetValue = uiState.wellbeingScore,
                animationSpec = tween(500),
                label = "childWellbeingAnim"
            )

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .size(88.dp)
                    .scale(shieldScale)
                    .clip(CircleShape)
                    .background((if (protectionActive) EmeraldBg else AmberBg).copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (protectionActive) Icons.Rounded.VerifiedUser else Icons.Rounded.PauseCircle,
                    contentDescription = null,
                    tint = if (protectionActive) EmeraldSafe else AmberWarn,
                    modifier = Modifier.size(44.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = (if (protectionActive) EmeraldBg else AmberBg).copy(alpha = 0.6f),
                border = BorderStroke(
                    1.dp,
                    (if (protectionActive) EmeraldSafe else AmberWarn).copy(alpha = 0.5f)
                )
            ) {
                Text(
                    text = if (protectionActive) "ACTIVE PROTECTION" else "LINKED • PROTECTION PAUSED",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (protectionActive) EmeraldSafe else AmberWarn,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            Text(
                text = if (protectionActive) "Device Protected by Parent" else "Protection Paused by Parent",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (protectionActive) {
                    "This device is linked and monitored under ShieldGuard parental rules."
                } else {
                    "Device stays linked without unpairing. Locks, Reels limits & filters are off until Parent switches Protection ON."
                },
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )

            GuardianCard(borderColor = EmeraldSafe.copy(alpha = 0.35f)) {
                Text(
                    text = "Today's Wellbeing Summary",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProtectedStatColumn(
                            label = "Reels Watched",
                            value = "$animatedReelsCount / $reelsLimit",
                            accent = IndigoSoft,
                            modifier = Modifier.weight(1f)
                        )
                        ProtectedStatColumn(
                            label = "Screen Time",
                            value = Formatters.formatDurationMs(uiState.totalScreenTimeMs),
                            accent = EmeraldSafe,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProtectedStatColumn(
                            label = "Wellbeing",
                            value = "$animatedWellbeing/100",
                            accent = if (uiState.wellbeingScore >= 75) EmeraldSafe else Color(0xFFF59E0B),
                            modifier = Modifier.weight(1f)
                        )
                        ProtectedStatColumn(
                            label = "Net Shield",
                            value = if (uiState.isVpnActive) "ACTIVE" else "STANDBY",
                            accent = if (uiState.isVpnActive) Color(0xFFF59E0B) else EmeraldSafe,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            val bonusAlreadySent = uiState.bonusRequestMessage == "Request sent to Parent!"
            Button(
                onClick = onRequestBonusReels,
                enabled = !bonusAlreadySent && !uiState.isRequestingBonus,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) {
                Icon(Icons.Rounded.AddCircleOutline, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = uiState.bonusRequestMessage ?: "Ask Parent for +15 Bonus Reels",
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            GuardianCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = IndigoSoft
                    )
                    Column {
                        Text(
                            text = "Offline-First Local Enforcement",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Policies are cached locally in Room Database and remain enforced even when mobile data or Wi-Fi is off.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = {
                    onClearPinError()
                    pendingPinAction = ChildPinAction.OPEN_SETUP_SETTINGS
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, SlateBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = null, tint = TextPrimary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Permission Settings (Parent PIN)", color = TextPrimary)
            }

            OutlinedButton(
                onClick = {
                    onClearPinError()
                    pendingPinAction = ChildPinAction.UNLINK_DEVICE
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonAlert),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(Icons.Rounded.LinkOff, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Unlink Device (Parent PIN)")
            }
        }
    }

    val activeAction = pendingPinAction
    if (activeAction != null) {
        PinEntryDialog(
            title = "Parent PIN Required",
            subtitle = if (activeAction == ChildPinAction.UNLINK_DEVICE) {
                "Enter Parent PIN to unlink this child device and stop protection."
            } else {
                "Enter Parent PIN to inspect permissions and settings."
            },
            errorMessage = uiState.pinDialogError,
            onDismiss = {
                onClearPinError()
                pendingPinAction = null
            },
            onPinComplete = { pin ->
                val ok = when (activeAction) {
                    ChildPinAction.OPEN_SETUP_SETTINGS -> onVerifyAndOpenSettings(pin)
                    ChildPinAction.UNLINK_DEVICE -> onVerifyAndUnlink(pin)
                }
                if (ok) {
                    pendingPinAction = null
                }
            }
        )
    }
}

@Composable
private fun ProtectedStatColumn(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
