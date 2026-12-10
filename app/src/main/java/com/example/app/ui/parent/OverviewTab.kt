package com.example.app.ui.parent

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.DailyLogPoint
import com.example.app.ui.components.HeroPhoneIllustration
import com.example.app.ui.components.PhoneMiniatureThumbnail
import com.example.app.ui.components.SevenDayTrendCard
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberTrack
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun OverviewTab(
    child: ChildDeviceDashboardState,
    allDevices: List<ChildDeviceDashboardState>,
    sevenDayLogs: List<DailyLogPoint>,
    @Suppress("UNUSED_PARAMETER") onSelectChild: (String) -> Unit,
    onEditDevice: (String) -> Unit,
    onOpenAllDevices: () -> Unit,
    onToggleProtection: (Boolean) -> Unit,
    onRequestUnlinkDevice: () -> Unit = {}
) {
    val policy = child.policy
    val devices = allDevices.ifEmpty { listOf(child) }
    val activeDevice = devices.firstOrNull { it.policy.childDeviceId == policy.childDeviceId } ?: child
    val profile = activeDevice.policy.resolvePhoneProfile()
    val effectiveProtectionOn = policy.isEffectiveProtectionOn()
    val reelsLimit = if (policy.hasGlobalReelsLimit()) policy.reelsLimit else 0

    var openWellbeingDetail by rememberSaveable(policy.childDeviceId) { mutableStateOf<WellbeingDetail?>(null) }
    var showDeviceDetailsSheet by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Centered phone visual hero with soft concentric wave rings
        HeroPhoneIllustration(
            profile = profile,
            photoBase64 = policy.devicePhotoBase64,
            isOnline = child.presence.online
        )

        if (devices.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Active Device (${devices.indexOf(activeDevice) + 1} of ${devices.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = IndigoTintBg,
                    border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onOpenAllDevices)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = ElectricIndigo,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "View All (${devices.size})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ElectricIndigo
                        )
                    }
                }
            }
        }

        // Open side-by-side speedometer dials matching reference Overview
        WellbeingSummary(
            child = child,
            openDetail = openWellbeingDetail,
            onOpenDetailChange = { openWellbeingDetail = it }
        )

        // Active Device Summary Card (tapping opens Device Details sheet)
        val statusDotColor = when {
            !effectiveProtectionOn -> AmberWarn
            child.presence.online -> EmeraldSafe
            else -> TextMuted
        }
        val statusSummary = when {
            !policy.childSetupComplete -> "Setup pending on child"
            !policy.protectionEnabled -> "Protection paused"
            child.presence.online && child.presence.batteryLevel >= 0 -> "Online • ${child.presence.batteryLevel}%"
            child.presence.online -> "Online"
            child.presence.batteryLevel >= 0 -> "Offline • ${child.presence.batteryLevel}%"
            else -> "Offline"
        }
        val modelLine = listOfNotNull(
            profile.modelName.takeIf { it.isNotBlank() },
            profile.androidVersionLabel.takeIf { it.isNotBlank() }
        ).distinct().joinToString(" • ")

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SlateCard,
            shadowElevation = 2.dp,
            border = BorderStroke(1.dp, SlateBorder),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .clickable { showDeviceDetailsSheet = true }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PhoneMiniatureThumbnail(
                    profile = profile,
                    photoBase64 = policy.devicePhotoBase64,
                    isOnline = child.presence.online,
                    showOnlineDot = false,
                    width = 48.dp,
                    height = 60.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = profile.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = statusSummary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (modelLine.isNotBlank()) {
                        Text(
                            text = modelLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Open device details",
                    tint = TextMuted,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Master Protection Toggle Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SlateCard,
            shadowElevation = 2.dp,
            border = BorderStroke(
                1.dp,
                if (effectiveProtectionOn) SlateBorder else AmberWarn.copy(alpha = 0.55f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .clickable(enabled = policy.childSetupComplete) {
                    onToggleProtection(!policy.protectionEnabled)
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (effectiveProtectionOn) EmeraldBg else AmberBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = if (effectiveProtectionOn) EmeraldText else AmberWarn,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            !policy.childSetupComplete -> "Allow permission from child"
                            policy.protectionEnabled -> "Protection ON"
                            else -> "Protection Paused"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!policy.childSetupComplete || !policy.protectionEnabled) {
                        Text(
                            text = if (!policy.childSetupComplete) {
                                "Grant permissions & slide to activate"
                            } else {
                                "All monitoring guards paused"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Switch(
                    checked = effectiveProtectionOn,
                    enabled = policy.childSetupComplete,
                    onCheckedChange = onToggleProtection,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = EmeraldSafe,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = AmberTrack.copy(alpha = 0.4f),
                        uncheckedBorderColor = Color.Transparent,
                        disabledCheckedThumbColor = Color.White,
                        disabledUncheckedThumbColor = Color.White,
                        disabledUncheckedTrackColor = AmberTrack.copy(alpha = 0.25f)
                    )
                )
            }
        }

        // Compact live active app bar
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SlateCard,
            shadowElevation = 1.dp,
            border = BorderStroke(1.dp, SlateBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (effectiveProtectionOn) IndigoTintBg else AmberBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Smartphone,
                        contentDescription = null,
                        tint = if (effectiveProtectionOn) ElectricIndigo else AmberWarn,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = when {
                        !policy.childSetupComplete -> "Setup pending on child"
                        !policy.protectionEnabled -> "Monitoring paused"
                        else -> "Now: ${child.presence.activeAppName.ifBlank { "Idle" }}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = if (effectiveProtectionOn) TextPrimary else AmberWarn,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Today's Wellbeing Header + Score pill (matching Screen 1 of reference)
        val scoreBg = when {
            child.wellbeingScore >= 80 -> EmeraldBg
            child.wellbeingScore >= 55 -> AmberBg
            else -> CrimsonBg
        }
        val scoreFg = when {
            child.wellbeingScore >= 80 -> EmeraldText
            child.wellbeingScore >= 55 -> AmberWarn
            else -> CrimsonAlert
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Today’s Wellbeing",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = scoreBg
            ) {
                Text(
                    text = if (policy.isEffectiveProtectionOn() && child.lastTelemetryAt > 0L) {
                        "Score ${child.wellbeingScore}"
                    } else {
                        "Score 100"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scoreFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        SevenDayTrendCard(
            logs = sevenDayLogs,
            reelsLimit = reelsLimit,
            todayReelsFallback = child.dailyReelsCount,
            todayScreenTimeFallback = child.totalScreenTimeMs,
            todayDateKey = AppPreferences.todayDateKey()
        )

        Spacer(modifier = Modifier.height(10.dp))
    }

    if (showDeviceDetailsSheet) {
        DeviceDetailsSheet(
            child = activeDevice,
            allDeviceCount = devices.size,
            onEditDeviceInfo = {
                showDeviceDetailsSheet = false
                onEditDevice(policy.childDeviceId)
            },
            onOpenAppUsage = {
                showDeviceDetailsSheet = false
                openWellbeingDetail = WellbeingDetail.SCREEN_TIME
            },
            onSwitchDevices = {
                showDeviceDetailsSheet = false
                onOpenAllDevices()
            },
            onRemoveDevice = {
                showDeviceDetailsSheet = false
                onRequestUnlinkDevice()
            },
            onDismiss = { showDeviceDetailsSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceDetailsSheet(
    child: ChildDeviceDashboardState,
    allDeviceCount: Int,
    onEditDeviceInfo: () -> Unit,
    onOpenAppUsage: () -> Unit,
    onSwitchDevices: () -> Unit,
    onRemoveDevice: () -> Unit,
    onDismiss: () -> Unit
) {
    val policy = child.policy
    val profile = policy.resolvePhoneProfile()
    val effectiveProtectionOn = policy.isEffectiveProtectionOn()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SlateCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Device Details",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    scope.launch {
                        sheetState.hide()
                        onDismiss()
                    }
                }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            HorizontalDivider(color = SlateBorder)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PhoneMiniatureThumbnail(
                    profile = profile,
                    photoBase64 = policy.devicePhotoBase64,
                    isOnline = child.presence.online,
                    showOnlineDot = false,
                    width = 62.dp,
                    height = 76.dp
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = profile.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        !effectiveProtectionOn -> AmberWarn
                                        child.presence.online -> EmeraldSafe
                                        else -> TextMuted
                                    }
                                )
                        )
                        Text(
                            text = when {
                                !policy.childSetupComplete -> "Setup incomplete"
                                !policy.protectionEnabled -> "Monitoring paused"
                                child.presence.online && child.presence.batteryLevel >= 0 ->
                                    "Online • ${child.presence.batteryLevel}%"
                                child.presence.online -> "Online"
                                else -> "Offline"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary
                        )
                    }
                    if (profile.modelName.isNotBlank()) {
                        Text(
                            text = profile.modelName,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    if (profile.androidVersionLabel.isNotBlank()) {
                        Text(
                            text = profile.androidVersionLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    if (profile.shortShieldId.isNotBlank()) {
                        Text(
                            text = profile.shortShieldId,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }

            HorizontalDivider(color = SlateBorder)

            DeviceDetailsActionRow(
                icon = Icons.Outlined.Info,
                label = "Device Info",
                tint = TextPrimary,
                onClick = onEditDeviceInfo
            )
            DeviceDetailsActionRow(
                icon = Icons.Rounded.BarChart,
                label = "App Usage",
                tint = TextPrimary,
                onClick = onOpenAppUsage
            )
            if (allDeviceCount > 1) {
                DeviceDetailsActionRow(
                    icon = Icons.Rounded.SwapHoriz,
                    label = "Switch / All Devices ($allDeviceCount)",
                    tint = ElectricIndigo,
                    onClick = onSwitchDevices
                )
            }
            DeviceDetailsActionRow(
                icon = Icons.Rounded.DeleteOutline,
                label = "Remove Device",
                tint = CrimsonAlert,
                onClick = onRemoveDevice
            )
        }
    }
}

@Composable
private fun DeviceDetailsActionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (tint == CrimsonAlert || tint == ElectricIndigo) tint else TextSecondary,
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}
