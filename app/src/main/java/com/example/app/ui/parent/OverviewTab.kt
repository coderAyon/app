package com.example.app.ui.parent

import com.example.app.ui.components.CardSurface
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.outlined.VerifiedUser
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.DailyLogPoint
import com.example.app.domain.model.UsageDayDetail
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
import com.example.app.ui.theme.SlateCardElevated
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
    /** Null where there is no device to remove, as on the own phone in personal use. */
    onRequestUnlinkDevice: (() -> Unit)? = null,
    isOverviewVisible: () -> Boolean = { true },
    bottomContentPadding: Dp = 0.dp,
    loadDayUsage: (suspend (dayStartMs: Long) -> UsageDayDetail?)? = null,
    loadHistory: (suspend (days: Int) -> List<DailyLogPoint>?)? = null
) {
    val policy = child.policy
    val devices = allDevices.ifEmpty { listOf(child) }
    val activeDevice = devices.firstOrNull { it.policy.childDeviceId == policy.childDeviceId } ?: child
    val profile = activeDevice.policy.resolvePhoneProfile()
    val effectiveProtectionOn = policy.isEffectiveProtectionOn()
    val reelsLimit = if (policy.hasGlobalReelsLimit()) policy.reelsLimit else 0
    val todayDateKey = AppPreferences.todayDateKey()
    val syncedToday = child.lastTelemetryAt > 0L && AppPreferences.todayDateKey(child.lastTelemetryAt) == todayDateKey

    var openWellbeingDetail by rememberSaveable(policy.childDeviceId) { mutableStateOf<WellbeingDetail?>(null) }
    var showDeviceDetailsSheet by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .padding(bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val modelLine = listOf(profile.modelName, profile.androidVersionLabel)
            .filter { it.isNotBlank() && !it.equals(profile.displayTitle, ignoreCase = true) }
            .distinct()
            .joinToString(" · ")
        val batteryLevel = child.presence.batteryLevel.takeIf { it in 0..100 }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            HeroPhoneIllustration(
                childDeviceId = policy.childDeviceId,
                profile = profile,
                photoBase64 = policy.devicePhotoBase64,
                isOnline = child.presence.online,
                protectionOn = effectiveProtectionOn,
                isVisible = isOverviewVisible
            )
            DeviceIdentityLine(
                name = profile.displayTitle,
                modelLine = modelLine,
                batteryLevel = batteryLevel,
                isCharging = child.presence.isCharging,
                onClick = { showDeviceDetailsSheet = true }
            )
        }

        // Open side-by-side speedometer dials matching reference Overview
        WellbeingSummary(
            child = child,
            dailyLogs = sevenDayLogs,
            todayDateKey = todayDateKey,
            openDetail = openWellbeingDetail,
            loadDayUsage = loadDayUsage,
            loadHistory = loadHistory,
            onOpenDetailChange = { openWellbeingDetail = it }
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
                                        modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onOpenAllDevices)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhoneAndroid,
                            contentDescription = null,
                            tint = ElectricIndigo,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "View All (${devices.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ElectricIndigo
                        )
                    }
                }
            }
        }

        // Master Protection Toggle Card
        CardSurface(
            shape = RoundedCornerShape(22.dp),
            color = SlateCard,
            border = BorderStroke(
                1.dp,
                if (effectiveProtectionOn) Color.Transparent else AmberWarn.copy(alpha = 0.55f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .clickable(enabled = policy.childSetupComplete) {
                    onToggleProtection(!policy.protectionEnabled)
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (effectiveProtectionOn) EmeraldBg else AmberBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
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
                    thumbContent = {},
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
        CardSurface(
            shape = RoundedCornerShape(18.dp),
            color = SlateCard,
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
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (effectiveProtectionOn) IndigoTintBg else AmberBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Smartphone,
                        contentDescription = null,
                        tint = if (effectiveProtectionOn) ElectricIndigo else AmberWarn,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = when {
                        !policy.childSetupComplete -> "Setup pending on child"
                        !policy.protectionEnabled -> "Monitoring paused"
                        else -> "Now: ${child.presence.activeAppName.ifBlank { "Idle" }}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (effectiveProtectionOn) TextPrimary else AmberWarn,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        val score = child.wellbeingScore.takeIf { syncedToday }
            ?: sevenDayLogs.firstOrNull { it.date == todayDateKey }?.wellbeingScore
        val scoreBg = when {
            score == null -> SlateCardElevated
            score >= 80 -> EmeraldBg
            score >= 55 -> AmberBg
            else -> CrimsonBg
        }
        val scoreFg = when {
            score == null -> TextSecondary
            score >= 80 -> EmeraldText
            score >= 55 -> AmberWarn
            else -> CrimsonAlert
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button, onClickLabel = "Open today's wellbeing report") {
                    openWellbeingDetail = WellbeingDetail.SCREEN_TIME
                }
                .heightIn(min = 48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Today’s Wellbeing",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = scoreBg
            ) {
                Text(
                    text = score?.let { "Score $it" } ?: "Score —",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scoreFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Text("Details", style = MaterialTheme.typography.labelMedium, color = ElectricIndigo)
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = ElectricIndigo, modifier = Modifier.size(16.dp))
        }

        SevenDayTrendCard(
            logs = sevenDayLogs,
            reelsLimit = reelsLimit,
            todayReelsFallback = child.dailyReelsCount,
            todayScreenTimeFallback = child.totalScreenTimeMs,
            todayDateKey = todayDateKey,
            includeTodayFallback = syncedToday || child.dailyReelsCount > 0 || child.totalScreenTimeMs > 0L,
            childDeviceId = child.policy.childDeviceId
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
            onRemoveDevice = onRequestUnlinkDevice?.let { request ->
                {
                    showDeviceDetailsSheet = false
                    request()
                }
            },
            onDismiss = { showDeviceDetailsSheet = false }
        )
    }
}

@Composable
private fun DeviceIdentityLine(
    name: String,
    modelLine: String,
    batteryLevel: Int?,
    isCharging: Boolean,
    onClick: () -> Unit
) {
    val charging = batteryLevel != null && isCharging
    val lowBattery = batteryLevel != null && batteryLevel <= 15
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Open device details", onClick = onClick)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.Bold)) { append(name) }
                    if (modelLine.isNotEmpty()) append(" · $modelLine")
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Surface(
                shape = CircleShape,
                color = when {
                    lowBattery -> CrimsonBg
                    batteryLevel != null -> EmeraldBg
                    else -> SlateCardElevated
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = if (charging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                        contentDescription = when {
                            batteryLevel == null -> "Battery level unavailable"
                            charging -> "Charging"
                            else -> "Battery level"
                        },
                        tint = when {
                            lowBattery -> CrimsonAlert
                            batteryLevel != null -> EmeraldText
                            else -> TextSecondary
                        },
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = batteryLevel?.let { "$it%" } ?: "—",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
        }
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
    onRemoveDevice: (() -> Unit)?,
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
            if (onRemoveDevice != null) {
                DeviceDetailsActionRow(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "Remove Device",
                    tint = CrimsonAlert,
                    onClick = onRemoveDevice
                )
            }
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
            .clip(RoundedCornerShape(16.dp))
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
