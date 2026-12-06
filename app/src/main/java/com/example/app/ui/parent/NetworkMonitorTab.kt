package com.example.app.ui.parent

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.AppNetworkStats
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@Composable
fun NetworkMonitorTab(
    child: ChildDeviceDashboardState,
    onToggleInternetKillSwitch: (String, Boolean) -> Unit
) {
    val policy = child.policy
    val statsList = if (child.appNetworkStats.isNotEmpty()) {
        child.appNetworkStats
    } else {
        SocialAppCatalog.entriesList.map {
            AppNetworkStats(
                packageName = it.primaryPackage,
                appName = it.displayName,
                wifiBytes = 0L,
                mobileBytes = 0L,
                isSocialApp = true
            )
        }
    }

    val totalWifi = statsList.sumOf { it.wifiBytes }
    val totalMobile = statsList.sumOf { it.mobileBytes }
    val maxBytes = statsList.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GuardianCard(borderColor = ElectricIndigo.copy(alpha = 0.5f)) {
            Text(
                text = "Today's Network Consumption",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Live NetworkStatsManager telemetry • Toggle kill-switch to drop app traffic via local VPN",
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SummaryStatChip(
                    label = "Wi-Fi Data",
                    value = Formatters.formatBytes(totalWifi),
                    icon = Icons.Rounded.Wifi,
                    accent = EmeraldSafe,
                    modifier = Modifier.weight(1f)
                )
                SummaryStatChip(
                    label = "Mobile Data",
                    value = Formatters.formatBytes(totalMobile),
                    icon = Icons.Rounded.CellTower,
                    accent = IndigoSoft,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Text(
            text = "App-Wise Data & Internet Kill-Switches",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp)
        )

        statsList.forEach { app ->
            val socialApp = SocialAppCatalog.findByPackage(app.packageName)
            val isExplicitlyBlocked = app.packageName in policy.internetBlockedPackages
            val isEffectiveBlocked = isExplicitlyBlocked ||
                (socialApp != null && policy.cutAllSocialInternet)

            GuardianCard(
                borderColor = if (isEffectiveBlocked) CrimsonAlert.copy(alpha = 0.65f) else SlateBorder
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                (socialApp?.let { Color(it.accentHex) } ?: ElectricIndigo)
                                    .copy(alpha = 0.18f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isEffectiveBlocked) {
                            Icon(
                                imageVector = Icons.Rounded.PublicOff,
                                contentDescription = null,
                                tint = CrimsonAlert,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Text(
                                text = app.appName.take(2).uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = socialApp?.let { Color(it.accentHex) } ?: IndigoSoft
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = app.appName,
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (isEffectiveBlocked) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(CrimsonBg.copy(alpha = 0.8f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "INTERNET CUT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CrimsonAlert
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Wi-Fi ${Formatters.formatBytes(app.wifiBytes)} • Mobile ${Formatters.formatBytes(app.mobileBytes)}",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        val fraction = (app.totalBytes.toFloat() / maxBytes.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            color = if (isEffectiveBlocked) CrimsonAlert else ElectricIndigo,
                            trackColor = SlateBorder.copy(alpha = 0.4f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }

                    if (app.isSocialApp || socialApp != null) {
                        Switch(
                            checked = isExplicitlyBlocked,
                            onCheckedChange = { cut ->
                                onToggleInternetKillSwitch(app.packageName, cut)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = CrimsonAlert,
                                uncheckedBorderColor = SlateBorder
                            )
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SummaryStatChip(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.12f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(22.dp)
        )
        Column {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = TextPrimary
            )
        }
    }
}
