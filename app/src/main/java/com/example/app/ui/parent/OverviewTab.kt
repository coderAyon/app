package com.example.app.ui.parent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.DailyLogPoint
import com.example.app.domain.model.WellbeingScorer
import com.example.app.ui.components.CircularGauge
import com.example.app.ui.components.DevicePreviewCard
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.SevenDayTrendCard
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@Composable
fun OverviewTab(
    child: ChildDeviceDashboardState,
    allDevices: List<ChildDeviceDashboardState>,
    sevenDayLogs: List<DailyLogPoint>,
    pendingBonusRequests: List<BonusRequest>,
    processingBonusRequestIds: Set<String> = emptySet(),
    onSelectChild: (String) -> Unit,
    onEditDevice: (String) -> Unit,
    onOpenAllDevices: () -> Unit,
    onRespondToBonusRequest: (BonusRequest, Boolean) -> Unit,
    onToggleDeviceLock: (Boolean) -> Unit,
    onToggleStudyMode: (Boolean) -> Unit,
    onToggleCutAllSocialInternet: (Boolean) -> Unit,
    onToggleSafeBrowsing: (Boolean) -> Unit,
    onToggleDoomscrollGuard: (Boolean) -> Unit,
    onToggleProtection: (Boolean) -> Unit,
    onToggleRequirePinAfterBoot: (Boolean) -> Unit,
    onToggleBlockPowerMenu: (Boolean) -> Unit,
    onOpenSchedules: () -> Unit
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

    val screenTimeProgress = (child.totalScreenTimeMs.toFloat() / (4f * 3_600_000f)).coerceIn(0f, 1f)
    val targetScoreColor = when {
        child.wellbeingScore >= 80 -> EmeraldSafe
        child.wellbeingScore >= 55 -> AmberWarn
        else -> CrimsonAlert
    }
    val scoreColor by animateColorAsState(
        targetValue = targetScoreColor,
        animationSpec = tween(400),
        label = "scoreBadgeColor"
    )
    val animatedScore by animateIntAsState(
        targetValue = child.wellbeingScore,
        animationSpec = tween(550),
        label = "wellbeingScoreAnim"
    )
    val animatedReels by animateIntAsState(
        targetValue = child.dailyReelsCount,
        animationSpec = tween(550),
        label = "reelsCountAnim"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        PairedDevicesPreviewSection(
            devices = allDevices.ifEmpty { listOf(child) },
            selectedChildId = policy.childDeviceId,
            onSelectChild = onSelectChild,
            onEditDevice = onEditDevice,
            onToggleProtection = onToggleProtection,
            onOpenAllDevices = onOpenAllDevices
        )

        AnimatedVisibility(
            visible = !policy.protectionEnabled,
            enter = fadeIn(tween(220)) + expandVertically(tween(220)),
            exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
        ) {
            GuardianCard(
                borderColor = AmberWarn.copy(alpha = 0.65f),
                containerColor = Color(0xFF2B2110).copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Protection Paused (Still Linked)",
                            style = MaterialTheme.typography.titleMedium,
                            color = AmberWarn
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Locks, Reels limits, VPN & tamper guards are paused on ${policy.deviceName}. Toggle ON anytime without re-pairing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = { onToggleProtection(true) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe)
                    ) {
                        Text("Turn ON", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = pendingBonusRequests.isNotEmpty(),
            enter = fadeIn(tween(240)) + expandVertically(tween(240)),
            exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
        ) {
            val latestReq = pendingBonusRequests.firstOrNull()
            if (latestReq != null) {
                GuardianCard(
                    borderColor = EmeraldSafe.copy(alpha = 0.6f),
                    containerColor = EmeraldBg.copy(alpha = 0.35f)
                ) {
                    Text(
                        text = "${policy.deviceName} asks for +${latestReq.requestedReels} Bonus Reels",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = latestReq.reason.ifBlank { "Extra Reels requested" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val isProcessingReq = latestReq.id in processingBonusRequestIds
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onRespondToBonusRequest(latestReq, false) },
                            enabled = !isProcessingReq,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Decline", color = CrimsonAlert)
                        }
                        Button(
                            onClick = { onRespondToBonusRequest(latestReq, true) },
                            enabled = !isProcessingReq,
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

        GuardianCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Today's Wellbeing",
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

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(scoreColor.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "Score $animatedScore • ${WellbeingScorer.statusLabel(child.wellbeingScore)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = scoreColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            val contentWidth = (windowWidthDp().coerceAtMost(720.dp) - 72.dp)
            val gaugeSize = ((contentWidth / 2f) - 16.dp).coerceIn(106.dp, 146.dp)
            val strokeWidth = if (gaugeSize < 122.dp) 10.dp else 12.dp

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                CircularGauge(
                    progress = reelsProgress,
                    primaryValue = "$animatedReels",
                    secondaryValue = "/ $reelsLimit Reels",
                    title = "Daily Reels",
                    accentStart = reelsAccentStart,
                    accentEnd = reelsAccentEnd,
                    size = gaugeSize,
                    strokeWidth = strokeWidth,
                    modifier = Modifier.weight(1f)
                )

                CircularGauge(
                    progress = screenTimeProgress,
                    primaryValue = Formatters.formatDurationMs(child.totalScreenTimeMs),
                    secondaryValue = "Today Total",
                    title = "Screen Time",
                    accentStart = ElectricIndigo,
                    accentEnd = EmeraldSafe,
                    size = gaugeSize,
                    strokeWidth = strokeWidth,
                    modifier = Modifier.weight(1f)
                )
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

        SevenDayTrendCard(
            logs = sevenDayLogs,
            reelsLimit = reelsLimit,
            todayReelsFallback = child.dailyReelsCount,
            todayScreenTimeFallback = child.totalScreenTimeMs,
            todayDateKey = AppPreferences.todayDateKey()
        )

        Text(
            text = "Controls & Smart Guards",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp)
        )

        QuickActionToggleCard(
            title = "Instant Phone Lock",
            description = if (policy.isDeviceLocked) {
                "Screen locked via Device Admin + PIN overlay active"
            } else {
                "Immediately lock child phone and require Parent PIN"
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
                "Facebook, Instagram, YouTube & TikTok are blocked"
            } else {
                "Pause all social media apps for focus time"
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
                "VPN firewall dropping traffic for all social apps"
            } else {
                "Disable Wi-Fi & mobile data strictly for social apps"
            },
            icon = Icons.Rounded.PublicOff,
            checked = policy.cutAllSocialInternet,
            activeColor = AmberWarn,
            activeContainer = AmberWarn.copy(alpha = 0.14f),
            onCheckedChange = onToggleCutAllSocialInternet
        )

        val safeBrowsingOn = policy.dnsFilterEnabled && policy.blockAdultDomains
        QuickActionToggleCard(
            title = "Safe Browsing & Incognito Guard",
            description = if (safeBrowsingOn) {
                "Blocking adult searches, sites & incognito bypasses across browsers"
            } else {
                "Block adult content searches & sites in Chrome and incognito mode"
            },
            icon = Icons.Rounded.Search,
            checked = safeBrowsingOn,
            activeColor = EmeraldSafe,
            activeContainer = EmeraldSafe.copy(alpha = 0.14f),
            onCheckedChange = onToggleSafeBrowsing
        )

        QuickActionToggleCard(
            title = "Smart Doomscroll Cool-Down",
            description = "5-min mindful break if 20+ Reels scrolled in 10 min",
            icon = Icons.Rounded.Speed,
            checked = policy.doomscrollGuardEnabled,
            activeColor = EmeraldSafe,
            activeContainer = EmeraldSafe.copy(alpha = 0.13f),
            onCheckedChange = onToggleDoomscrollGuard
        )

        QuickActionToggleCard(
            title = "Shield PIN After Restart",
            description = if (policy.requirePinAfterBoot) {
                "Demands 4-digit Parent PIN immediately after reboot or force-off"
            } else {
                "Require 4-digit Parent PIN after restarting the child phone"
            },
            icon = Icons.Rounded.RestartAlt,
            checked = policy.requirePinAfterBoot,
            activeColor = IndigoSoft,
            activeContainer = ElectricIndigo.copy(alpha = 0.16f),
            onCheckedChange = onToggleRequirePinAfterBoot
        )

        QuickActionToggleCard(
            title = "Power Menu PIN Guard",
            description = if (policy.blockPowerMenu) {
                "Blocks on-screen Restart & Power Off menu without Parent PIN"
            } else {
                "Require Parent PIN when opening on-screen Restart/Power menu"
            },
            icon = Icons.Rounded.PowerSettingsNew,
            checked = policy.blockPowerMenu,
            activeColor = AmberWarn,
            activeContainer = AmberWarn.copy(alpha = 0.14f),
            onCheckedChange = onToggleBlockPowerMenu
        )

        // Compact Bedtime & Study Schedules launcher card
        val enabledSchedules = policy.schedules.count { it.enabled }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenSchedules),
            shape = RoundedCornerShape(16.dp),
            color = SlateCard,
            border = BorderStroke(
                1.dp,
                if (enabledSchedules > 0) ElectricIndigo.copy(alpha = 0.55f) else SlateBorder
            )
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
                        .background(ElectricIndigo.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = IndigoSoft
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Bedtime & Study Schedules",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (enabledSchedules > 0) {
                            "$enabledSchedules offline routine(s) active"
                        } else {
                            "Set automatic sleep lock & focus hours"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = TextMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun windowWidthDp(): Dp {
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { containerWidthPx.toDp() }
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
    val animatedContainer by animateColorAsState(
        targetValue = if (checked) activeContainer else SlateCard,
        animationSpec = tween(260),
        label = "quickActionBg"
    )
    val animatedBorder by animateColorAsState(
        targetValue = if (checked) activeColor.copy(alpha = 0.65f) else SlateBorder,
        animationSpec = tween(260),
        label = "quickActionBorder"
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onCheckedChange(!checked) },
        shape = RoundedCornerShape(16.dp),
        color = animatedContainer,
        border = BorderStroke(1.dp, animatedBorder)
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

@Composable
private fun PairedDevicesPreviewSection(
    devices: List<ChildDeviceDashboardState>,
    selectedChildId: String,
    onSelectChild: (String) -> Unit,
    onEditDevice: (String) -> Unit,
    onToggleProtection: (Boolean) -> Unit,
    onOpenAllDevices: () -> Unit
) {
    if (devices.isEmpty()) return

    if (devices.size == 1) {
        val single = devices.first()
        DevicePreviewCard(
            profile = single.policy.resolvePhoneProfile(),
            devicePhotoBase64 = single.policy.devicePhotoBase64,
            isOnline = single.presence.online,
            batteryLevel = single.presence.batteryLevel,
            isSelected = true,
            showSelectionHighlight = false,
            protectionEnabled = single.policy.protectionEnabled,
            onToggleProtection = onToggleProtection,
            onEditClick = { onEditDevice(single.policy.childDeviceId) },
            modifier = Modifier.fillMaxWidth()
        )
        return
    }

    val listState = rememberLazyListState()
    val selectedIndex = devices.indexOfFirst { it.policy.childDeviceId == selectedChildId }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    val cardWidth = ((windowWidthDp().coerceAtMost(720.dp) - 32.dp) * 0.85f)
        .coerceIn(272.dp, 336.dp)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Paired Devices (${devices.size})",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = ElectricIndigo.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, IndigoSoft.copy(alpha = 0.45f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpenAllDevices)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = IndigoSoft,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "View All (${devices.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = IndigoSoft
                    )
                }
            }
        }

        // Lightweight search launcher bar avoids first-frame IME/TextField overhead while opening the full finder sheet
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SlateCard,
            border = BorderStroke(1.dp, SlateBorder),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenAllDevices)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Search child by name, model, or ID...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(
                items = devices,
                key = { it.policy.childDeviceId }
            ) { device ->
                val isSelected = device.policy.childDeviceId == selectedChildId
                DevicePreviewCard(
                    profile = device.policy.resolvePhoneProfile(),
                    devicePhotoBase64 = device.policy.devicePhotoBase64,
                    isOnline = device.presence.online,
                    batteryLevel = device.presence.batteryLevel,
                    isSelected = isSelected,
                    showSelectionHighlight = true,
                    protectionEnabled = device.policy.protectionEnabled,
                    onToggleProtection = if (isSelected) onToggleProtection else null,
                    onSelect = { onSelectChild(device.policy.childDeviceId) },
                    onEditClick = { onEditDevice(device.policy.childDeviceId) },
                    modifier = Modifier.width(cardWidth)
                )
            }
        }
    }
}
