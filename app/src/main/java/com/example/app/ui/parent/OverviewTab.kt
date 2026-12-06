package com.example.app.ui.parent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.ui.components.CircularGauge
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@Composable
fun OverviewTab(
    child: ChildDeviceDashboardState,
    onToggleDeviceLock: (Boolean) -> Unit,
    onToggleStudyMode: (Boolean) -> Unit,
    onToggleCutAllSocialInternet: (Boolean) -> Unit
) {
    val policy = child.policy
    val reelsLimit = policy.reelsLimit.coerceAtLeast(1)
    val reelsProgress = (child.dailyReelsCount.toFloat() / reelsLimit.toFloat()).coerceIn(0f, 1f)
    val reelsAccentStart = when {
        reelsProgress >= 1f -> CrimsonAlert
        reelsProgress >= 0.75f -> AmberWarn
        else -> EmeraldSafe
    }
    val reelsAccentEnd = when {
        reelsProgress >= 1f -> Color(0xFFF87171)
        reelsProgress >= 0.75f -> Color(0xFFFBBF24)
        else -> IndigoBright
    }

    // 4-hour soft reference ring for daily screen time gauge
    val screenTimeProgress = (child.totalScreenTimeMs.toFloat() / (4f * 3_600_000f)).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GuardianCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Today's Digital Wellbeing",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = if (child.lastTelemetryAt > 0L) {
                        "Synced ${Formatters.formatLastSeen(child.lastTelemetryAt)}"
                    } else {
                        "Awaiting telemetry"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < 330.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        CircularGauge(
                            progress = reelsProgress,
                            primaryValue = "${child.dailyReelsCount}",
                            secondaryValue = "/ $reelsLimit Reels",
                            title = "Daily Reels",
                            accentStart = reelsAccentStart,
                            accentEnd = reelsAccentEnd,
                            size = 122.dp
                        )

                        CircularGauge(
                            progress = screenTimeProgress,
                            primaryValue = Formatters.formatDurationMs(child.totalScreenTimeMs),
                            secondaryValue = "Today Total",
                            title = "Screen Time",
                            accentStart = ElectricIndigo,
                            accentEnd = EmeraldSafe,
                            size = 122.dp
                        )
                    }
                } else {
                    val gaugeSize = if (maxWidth >= 460.dp) 146.dp else 130.dp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        CircularGauge(
                            progress = reelsProgress,
                            primaryValue = "${child.dailyReelsCount}",
                            secondaryValue = "/ $reelsLimit Reels",
                            title = "Daily Reels",
                            accentStart = reelsAccentStart,
                            accentEnd = reelsAccentEnd,
                            size = gaugeSize
                        )

                        CircularGauge(
                            progress = screenTimeProgress,
                            primaryValue = Formatters.formatDurationMs(child.totalScreenTimeMs),
                            secondaryValue = "Today Total",
                            title = "Screen Time",
                            accentStart = ElectricIndigo,
                            accentEnd = EmeraldSafe,
                            size = gaugeSize
                        )
                    }
                }
            }
        }

        // Live active app card
        GuardianCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ElectricIndigo.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Smartphone,
                        contentDescription = null,
                        tint = IndigoSoft
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CURRENTLY ACTIVE APP",
                        style = MaterialTheme.typography.labelSmall,
                        color = IndigoSoft
                    )
                    Text(
                        text = child.presence.activeAppName.ifBlank { "Idle" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (child.presence.batteryLevel >= 0) {
                    Text(
                        text = "${child.presence.batteryLevel}%",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (child.presence.batteryLevel <= 15) CrimsonAlert else EmeraldSafe
                    )
                }
            }
        }

        Text(
            text = "Instant Remote Controls",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp)
        )

        QuickActionToggleCard(
            title = "Instant Phone Lock",
            description = if (policy.isDeviceLocked) {
                "Screen locked via Device Admin + un-closable PIN overlay active"
            } else {
                "Immediately lock child screen and require Parent PIN"
            },
            icon = if (policy.isDeviceLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
            checked = policy.isDeviceLocked,
            activeColor = CrimsonAlert,
            activeContainer = CrimsonBg.copy(alpha = 0.4f),
            onCheckedChange = onToggleDeviceLock
        )

        QuickActionToggleCard(
            title = "Study Mode (Block All Social)",
            description = if (policy.studyModeEnabled) {
                "Facebook, Instagram, YouTube & TikTok are blocked right now"
            } else {
                "Pause all social media & short-video apps for focus time"
            },
            icon = Icons.AutoMirrored.Rounded.MenuBook,
            checked = policy.studyModeEnabled,
            activeColor = ElectricIndigo,
            activeContainer = ElectricIndigo.copy(alpha = 0.16f),
            onCheckedChange = onToggleStudyMode
        )

        QuickActionToggleCard(
            title = "Cut All Social Internet",
            description = if (policy.cutAllSocialInternet) {
                "Local VPN firewall is dropping traffic for all social apps"
            } else {
                "Disable Wi-Fi & mobile data strictly for social media apps"
            },
            icon = Icons.Rounded.PublicOff,
            checked = policy.cutAllSocialInternet,
            activeColor = AmberWarn,
            activeContainer = AmberWarn.copy(alpha = 0.14f),
            onCheckedChange = onToggleCutAllSocialInternet
        )

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun QuickActionToggleCard(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    activeColor: Color,
    activeContainer: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onCheckedChange(!checked) },
        shape = RoundedCornerShape(16.dp),
        color = if (checked) activeContainer else SlateCard,
        border = BorderStroke(1.dp, if (checked) activeColor.copy(alpha = 0.65f) else SlateBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background((if (checked) activeColor else TextSecondary).copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) activeColor else TextPrimary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = activeColor,
                    uncheckedBorderColor = SlateBorder
                )
            )
        }
    }
}
