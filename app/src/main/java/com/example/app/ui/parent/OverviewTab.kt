package com.example.app.ui.parent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.HorizontalDivider
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.BonusRequestType
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.DailyLogPoint
import com.example.app.domain.model.SocialAppCatalog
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
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverviewTab(
    child: ChildDeviceDashboardState,
    allDevices: List<ChildDeviceDashboardState>,
    sevenDayLogs: List<DailyLogPoint>,
    pendingBonusRequests: List<BonusRequest>,
    processingBonusRequestIds: Set<String> = emptySet(),
    replayKey: Int = 0,
    onSelectChild: (String) -> Unit,
    onEditDevice: (String) -> Unit,
    onOpenAllDevices: () -> Unit,
    onRespondToBonusRequest: (BonusRequest, Boolean) -> Unit,
    onInspectBonusRequest: (BonusRequest) -> Unit = {},
    onToggleDeviceLock: (Boolean) -> Unit,
    onToggleStudyMode: (Boolean, Set<String>?) -> Unit,
    onToggleCutAllSocialInternet: (Boolean) -> Unit,
    onToggleSafeBrowsing: (Boolean) -> Unit,
    onToggleDoomscrollGuard: (Boolean) -> Unit,
    onToggleProtection: (Boolean) -> Unit,
    onToggleRequirePinAfterBoot: (Boolean) -> Unit,
    onToggleBlockPowerMenu: (Boolean) -> Unit,
    onClearAppReelsLimit: (String) -> Unit = {},
    isParentTamperGuardReady: Boolean = false,
    onOpenParentTamperGuard: () -> Unit = {},
    onOpenSchedules: () -> Unit
) {
    val policy = child.policy
    var showStudyModePicker by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    val hasGlobalReelsLimit = policy.hasGlobalReelsLimit()
    val reelsLimit = if (hasGlobalReelsLimit) policy.reelsLimit else 0
    val reelsProgress = if (hasGlobalReelsLimit) {
        (child.dailyReelsCount.toFloat() / reelsLimit.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val reelsAccentStart = when {
        hasGlobalReelsLimit && reelsProgress >= 1f -> CrimsonAlert
        hasGlobalReelsLimit && reelsProgress >= 0.75f -> AmberWarn
        hasGlobalReelsLimit -> EmeraldSafe
        else -> IndigoSoft
    }
    val reelsAccentEnd = when {
        hasGlobalReelsLimit && reelsProgress >= 1f -> Color(0xFFF87171)
        hasGlobalReelsLimit && reelsProgress >= 0.75f -> Color(0xFFFBBF24)
        else -> IndigoBright
    }

    val screenTimeScaleMs = when {
        child.totalScreenTimeMs <= 3_600_000L -> 1f * 3_600_000f
        child.totalScreenTimeMs <= 7_200_000L -> 2f * 3_600_000f
        else -> 4f * 3_600_000f
    }
    val screenTimeProgress = (child.totalScreenTimeMs.toFloat() / screenTimeScaleMs).coerceIn(0f, 1f)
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

    // Gradual count-up entrance animation whenever returning to Overview from another tab, option, or switching child
    val replayToken = "${policy.childDeviceId}:$replayKey"
    val entranceFactor = remember(replayToken) { Animatable(0f) }
    LaunchedEffect(replayToken) {
        entranceFactor.snapTo(0f)
        entranceFactor.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
        )
    }

    val liveScore by animateIntAsState(
        targetValue = child.wellbeingScore,
        animationSpec = tween(320),
        label = "wellbeingScoreAnim"
    )
    val liveReels by animateIntAsState(
        targetValue = child.dailyReelsCount,
        animationSpec = tween(320),
        label = "reelsCountAnim"
    )
    val liveScreenTimeMinutes by animateIntAsState(
        targetValue = (child.totalScreenTimeMs / 60_000L).toInt().coerceAtLeast(0),
        animationSpec = tween(320),
        label = "screenTimeMinutesAnim"
    )

    val animatedScore = (liveScore * entranceFactor.value).roundToInt().coerceIn(0, 100)
    val animatedReels = (liveReels * entranceFactor.value).roundToInt().coerceAtLeast(0)
    val animatedScreenTimeMs = if (child.totalScreenTimeMs in 1L..59_999L && entranceFactor.value > 0.05f) {
        (child.totalScreenTimeMs * entranceFactor.value).toLong()
    } else {
        (liveScreenTimeMinutes * entranceFactor.value).roundToInt().toLong() * 60_000L
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .animateContentSize(animationSpec = tween(250))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
            visible = pendingBonusRequests.isNotEmpty(),
            enter = fadeIn(tween(240)) + expandVertically(tween(240)),
            exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
        ) {
            val latestReq = pendingBonusRequests.firstOrNull()
            if (latestReq != null) {
                val reqDeviceName = latestReq.deviceName.ifBlank {
                    allDevices.firstOrNull { it.policy.childDeviceId == latestReq.childDeviceId }
                        ?.policy?.deviceName ?: policy.deviceName
                }
                val reqAmountLabel = if (latestReq.requestType == BonusRequestType.APP_ACCESS_MINUTES) {
                    "+${latestReq.requestedMinutes} Min Access"
                } else {
                    "+${latestReq.requestedReels} Bonus Reels"
                }
                GuardianCard(
                    modifier = Modifier.clickable { onInspectBonusRequest(latestReq) },
                    borderColor = EmeraldSafe.copy(alpha = 0.6f),
                    containerColor = EmeraldBg.copy(alpha = 0.35f)
                ) {
                    Text(
                        text = "$reqDeviceName asks for $reqAmountLabel",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${latestReq.reason.ifBlank { "Extend limit requested" }} • Tap for details",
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
                            Text("Reject", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { onRespondToBonusRequest(latestReq, true) },
                            enabled = !isProcessingReq,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Accept", fontWeight = FontWeight.Bold)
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
                        text = when {
                            !policy.childSetupComplete -> "Awaiting child permissions"
                            !policy.protectionEnabled -> "Telemetry paused • Protection OFF"
                            child.lastTelemetryAt > 0L -> "Synced ${Formatters.formatLastSeen(child.lastTelemetryAt)}"
                            else -> "Awaiting telemetry"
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
                        text = "Score $animatedScore • ${WellbeingScorer.statusLabel(animatedScore)}",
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
                    secondaryValue = when {
                        hasGlobalReelsLimit -> "/ $reelsLimit Reels"
                        policy.perAppReelsLimits.isNotEmpty() -> "Per-App Limits"
                        else -> "No Limit Set"
                    },
                    title = "Daily Reels",
                    accentStart = reelsAccentStart,
                    accentEnd = reelsAccentEnd,
                    size = gaugeSize,
                    strokeWidth = strokeWidth,
                    replayTrigger = replayToken,
                    modifier = Modifier.weight(1f)
                )

                CircularGauge(
                    progress = screenTimeProgress,
                    primaryValue = Formatters.formatDurationMs(animatedScreenTimeMs),
                    secondaryValue = "Today Total",
                    title = "Screen Time",
                    accentStart = ElectricIndigo,
                    accentEnd = EmeraldSafe,
                    size = gaugeSize,
                    strokeWidth = strokeWidth,
                    replayTrigger = replayToken,
                    modifier = Modifier.weight(1f)
                )
            }

            if (policy.perAppReelsLimits.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = SlateBorder.copy(alpha = 0.45f))
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Custom App Limits",
                    style = MaterialTheme.typography.labelLarge,
                    color = IndigoSoft
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    policy.perAppReelsLimits.entries
                        .sortedBy { (pkg, _) ->
                            SocialAppCatalog.findByPackage(pkg)?.displayName ?: pkg
                        }
                        .forEach { (pkg, cap) ->
                            val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
                            val label = SocialAppCatalog.findByPackage(canonical)?.displayName
                                ?: child.installedApps[canonical]
                                ?: canonical.substringAfterLast('.').replaceFirstChar { it.uppercase() }
                            val used = child.perAppReelsCount[canonical] ?: 0
                            val ratio = used.toFloat() / cap.coerceAtLeast(1).toFloat()
                            val chipAccent = when {
                                ratio >= 1f -> CrimsonAlert
                                ratio >= 0.75f -> AmberWarn
                                else -> EmeraldSafe
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = chipAccent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, chipAccent.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onClearAppReelsLimit(canonical) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 5.dp, bottom = 5.dp)
                                ) {
                                    Text(
                                        text = "$label: $used / $cap",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        fontWeight = FontWeight.SemiBold,
                                        color = chipAccent,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear custom limit",
                                        tint = chipAccent.copy(alpha = 0.8f),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                }
            }
        }

        // Live active app slim strip
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SlateCard,
            border = BorderStroke(1.dp, SlateBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val protectionActive = policy.isEffectiveProtectionOn()
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background((if (protectionActive) ElectricIndigo else AmberWarn).copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Smartphone,
                        contentDescription = null,
                        tint = if (protectionActive) IndigoSoft else AmberWarn,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (protectionActive) "ACTIVE APP" else "CONNECTION & TELEMETRY",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (protectionActive) IndigoSoft else AmberWarn
                    )
                    Text(
                        text = when {
                            !policy.childSetupComplete -> "Allow Permissions on Child"
                            !policy.protectionEnabled -> "Protection Paused • Not monitoring"
                            else -> child.presence.activeAppName.ifBlank { "Idle" }
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (protectionActive && child.presence.batteryLevel >= 0) {
                    Text(
                        text = "${child.presence.batteryLevel}%",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.Bold,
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

        val safeBrowsingOn = policy.dnsFilterEnabled && policy.blockAdultDomains
        Text(
            text = "Quick Guards",
            style = MaterialTheme.typography.labelLarge,
            color = TextSecondary,
            modifier = Modifier.padding(top = 2.dp, start = 2.dp)
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SlateCard,
            border = BorderStroke(1.dp, SlateBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                CompactControlRow(
                    title = "Instant Phone Lock",
                    subtitle = if (policy.isDeviceLocked) "PIN lock screen active" else "Lock device remotely",
                    icon = if (policy.isDeviceLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    checked = policy.isDeviceLocked,
                    activeColor = CrimsonAlert,
                    onCheckedChange = onToggleDeviceLock
                )
                HorizontalDivider(color = SlateBorder.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
                CompactControlRow(
                    title = "Study Mode",
                    subtitle = when {
                        policy.studyModeEnabled && policy.studyModeBlockedPackages.isNotEmpty() ->
                            "${policy.studyModeBlockedPackages.size} selected app(s) paused • Tap to edit"
                        policy.studyModeEnabled ->
                            "All social apps paused • Tap to customize"
                        policy.studyModeBlockedPackages.isNotEmpty() ->
                            "${policy.studyModeBlockedPackages.size} app(s) ready • Tap to select"
                        else ->
                            "Tap to select apps for Study Mode"
                    },
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    checked = policy.studyModeEnabled,
                    activeColor = ElectricIndigo,
                    onRowClick = { showStudyModePicker = true },
                    onCheckedChange = { enable ->
                        if (enable) {
                            showStudyModePicker = true
                        } else {
                            onToggleStudyMode(false, null)
                        }
                    }
                )
                HorizontalDivider(color = SlateBorder.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
                CompactControlRow(
                    title = "Cut Social Internet",
                    subtitle = if (policy.cutAllSocialInternet) "VPN dropping social data" else "Drop Wi-Fi/data for social",
                    icon = Icons.Rounded.PublicOff,
                    checked = policy.cutAllSocialInternet,
                    activeColor = AmberWarn,
                    onCheckedChange = onToggleCutAllSocialInternet
                )
                HorizontalDivider(color = SlateBorder.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
                CompactControlRow(
                    title = "Safe Browsing",
                    subtitle = when {
                        policy.blockSocialWeb -> "Safe filter + social web active"
                        safeBrowsingOn -> "Web & browser guard active"
                        else -> "Protect browsers & search"
                    },
                    icon = Icons.Rounded.Search,
                    checked = safeBrowsingOn,
                    activeColor = EmeraldSafe,
                    onCheckedChange = onToggleSafeBrowsing
                )
            }
        }

        Text(
            text = "Smart Defense & Routines",
            style = MaterialTheme.typography.labelLarge,
            color = TextSecondary,
            modifier = Modifier.padding(top = 2.dp, start = 2.dp)
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SlateCard,
            border = BorderStroke(1.dp, SlateBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                CompactControlRow(
                    title = "Doomscroll Cool-Down",
                    subtitle = "5m break after 20 rapid Reels",
                    icon = Icons.Rounded.Speed,
                    checked = policy.doomscrollGuardEnabled,
                    activeColor = EmeraldSafe,
                    onCheckedChange = onToggleDoomscrollGuard
                )
                HorizontalDivider(color = SlateBorder.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
                CompactControlRow(
                    title = "Shield PIN After Restart",
                    subtitle = if (policy.requirePinAfterBoot) "PIN locked on boot" else "Require PIN after reboot",
                    icon = Icons.Rounded.RestartAlt,
                    checked = policy.requirePinAfterBoot,
                    activeColor = IndigoSoft,
                    onCheckedChange = onToggleRequirePinAfterBoot
                )
                HorizontalDivider(color = SlateBorder.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))
                CompactControlRow(
                    title = "Power Menu PIN Guard",
                    subtitle = if (policy.blockPowerMenu) "Power/Restart PIN protected" else "Block unapproved power off",
                    icon = Icons.Rounded.PowerSettingsNew,
                    checked = policy.blockPowerMenu,
                    activeColor = AmberWarn,
                    onCheckedChange = onToggleBlockPowerMenu
                )
                HorizontalDivider(color = SlateBorder.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))

                val enabledSchedules = policy.schedules.count { it.enabled }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenSchedules)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ElectricIndigo.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = IndigoSoft,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bedtime & Study Schedules",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (enabledSchedules > 0) "$enabledSchedules routine(s) active" else "Sleep lock & focus hours",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }

                HorizontalDivider(color = SlateBorder.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 12.dp))

                val guardAccent = if (isParentTamperGuardReady) EmeraldSafe else AmberWarn
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenParentTamperGuard)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(guardAccent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = guardAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Uninstall & Clear Data Guard",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isParentTamperGuardReady) {
                                "Parent phone protected in App Manager & Launcher"
                            } else {
                                "Tap to lock Uninstall & Clear Data with PIN"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = guardAccent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, guardAccent.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = if (isParentTamperGuardReady) "Active" else "Enable",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = guardAccent,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }

    if (showStudyModePicker) {
        StudyModeAppPickerDialog(
            child = child,
            isCurrentlyEnabled = policy.studyModeEnabled,
            initialSelection = policy.studyModeBlockedPackages,
            onDismiss = { showStudyModePicker = false },
            onTurnOff = {
                showStudyModePicker = false
                onToggleStudyMode(false, null)
            },
            onConfirmSelection = { selected ->
                showStudyModePicker = false
                onToggleStudyMode(true, selected)
            }
        )
    }
}

@Composable
private fun StudyModeAppPickerDialog(
    child: ChildDeviceDashboardState,
    isCurrentlyEnabled: Boolean,
    initialSelection: Set<String>,
    onDismiss: () -> Unit,
    onTurnOff: () -> Unit,
    onConfirmSelection: (Set<String>) -> Unit
) {
    val candidates = remember(
        child.installedApps,
        child.appNetworkStats,
        child.socialAppUsageMs,
        child.policy.studyModeBlockedPackages,
        child.policy.blockedPackages
    ) {
        buildSmartMonitoredApps(child)
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedPackages by remember(child.policy.childDeviceId, initialSelection, candidates) {
        val seed = if (initialSelection.isNotEmpty()) {
            initialSelection.map { SocialAppCatalog.canonicalPackageFor(it) }.toSet()
        } else {
            candidates.filter { app ->
                app.isCatalogSocial ||
                    app.categoryLabel == "Games" ||
                    app.categoryLabel == "Dating & Adult" ||
                    app.categoryLabel == "Reels & Video"
            }.map { it.packageName }.toSet()
        }
        mutableStateOf(seed)
    }

    val filtered = remember(candidates, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) {
            candidates
        } else {
            candidates.filter {
                it.displayName.lowercase().contains(q) ||
                    it.categoryLabel.lowercase().contains(q) ||
                    it.packageName.lowercase().contains(q)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        title = { Text("Study Mode App Lock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Select apps to block during Study Mode (smartly filtered from ${child.policy.deviceName}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search detected apps...") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MidnightSlate,
                        unfocusedContainerColor = MidnightSlate,
                        focusedBorderColor = ElectricIndigo,
                        unfocusedBorderColor = SlateBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            selectedPackages = candidates.filter {
                                it.isCatalogSocial ||
                                    it.categoryLabel == "Games" ||
                                    it.categoryLabel == "Reels & Video"
                            }.map { it.packageName }.toSet()
                        },
                        label = { Text("Distracting", maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricIndigo,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = candidates.isNotEmpty() && selectedPackages.size == candidates.size,
                        onClick = {
                            selectedPackages = candidates.map { it.packageName }.toSet()
                        },
                        label = { Text("Select All", maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricIndigo,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = false,
                        onClick = { selectedPackages = emptySet() },
                        label = { Text("Clear", maxLines = 1) }
                    )
                }

                if (filtered.isEmpty()) {
                    Text(
                        text = if (candidates.isEmpty()) {
                            "No distracting apps synced from child device yet."
                        } else {
                            "No apps match \"$searchQuery\""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 270.dp)
                    ) {
                        items(items = filtered, key = { it.packageName }) { app ->
                            val isChecked = app.packageName in selectedPackages
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isChecked) ElectricIndigo.copy(alpha = 0.14f) else MidnightSlate,
                                border = BorderStroke(
                                    1.dp,
                                    if (isChecked) IndigoSoft.copy(alpha = 0.5f) else SlateBorder.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedPackages = if (isChecked) {
                                            selectedPackages - app.packageName
                                        } else {
                                            selectedPackages + app.packageName
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selectedPackages = if (checked) {
                                                selectedPackages + app.packageName
                                            } else {
                                                selectedPackages - app.packageName
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = ElectricIndigo,
                                            uncheckedColor = TextSecondary
                                        )
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val usageLabel = if (app.usageMs > 0L) {
                                            " • ${Formatters.formatDurationMs(app.usageMs)}"
                                        } else {
                                            ""
                                        }
                                        Text(
                                            text = "${app.categoryLabel}$usageLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedPackages.isNotEmpty(),
                onClick = { onConfirmSelection(selectedPackages) },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo)
            ) {
                Text(
                    text = if (isCurrentlyEnabled) {
                        "Save (${selectedPackages.size})"
                    } else {
                        "Enable (${selectedPackages.size})"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isCurrentlyEnabled) {
                    TextButton(onClick = onTurnOff) {
                        Text("Turn Off", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        }
    )
}

@Composable
private fun windowWidthDp(): Dp {
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { containerWidthPx.toDp() }
}

@Composable
private fun CompactControlRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    activeColor: Color,
    onRowClick: (() -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    val tint by animateColorAsState(
        targetValue = if (checked) activeColor else TextSecondary,
        animationSpec = tween(220),
        label = "compactRowTint"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onRowClick?.invoke() ?: onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background((if (checked) activeColor else TextSecondary).copy(alpha = 0.15f)),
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.scale(0.86f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = activeColor,
                uncheckedBorderColor = SlateBorder
            )
        )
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
    @Suppress("UNUSED_PARAMETER") onSelectChild: (String) -> Unit,
    onEditDevice: (String) -> Unit,
    onToggleProtection: (Boolean) -> Unit,
    onOpenAllDevices: () -> Unit
) {
    if (devices.isEmpty()) return

    val activeDevice = devices.firstOrNull { it.policy.childDeviceId == selectedChildId }
        ?: devices.first()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (devices.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Active Device (${devices.indexOf(activeDevice) + 1} of ${devices.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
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
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = IndigoSoft,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "View All (${devices.size})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = IndigoSoft
                        )
                    }
                }
            }
        }

        DevicePreviewCard(
            profile = activeDevice.policy.resolvePhoneProfile(),
            devicePhotoBase64 = activeDevice.policy.devicePhotoBase64,
            isOnline = activeDevice.presence.online,
            batteryLevel = activeDevice.presence.batteryLevel,
            isSelected = true,
            showSelectionHighlight = false,
            protectionEnabled = activeDevice.policy.protectionEnabled,
            childSetupComplete = activeDevice.policy.childSetupComplete,
            onToggleProtection = onToggleProtection,
            onEditClick = { onEditDevice(activeDevice.policy.childDeviceId) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
