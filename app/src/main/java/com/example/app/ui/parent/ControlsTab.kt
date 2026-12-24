package com.example.app.ui.parent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.DoomscrollLimit
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.ManagedAppIcon
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberTrack
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.SlateCardElevated
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun ControlsTab(
    child: ChildDeviceDashboardState,
    onToggleDeviceLock: (Boolean) -> Unit,
    onToggleStudyMode: (Boolean, Set<String>?) -> Unit,
    onToggleYoutubeStudyMode: (Boolean) -> Unit = {},
    onToggleBrowserStudyMode: (Boolean) -> Unit = {},
    onToggleCutAllSocialInternet: (Boolean, Set<String>?) -> Unit,
    onToggleSafeBrowsing: (Boolean) -> Unit,
    onToggleDoomscrollGuard: (Boolean, Int?) -> Unit,
    onToggleRequirePinAfterBoot: (Boolean) -> Unit,
    onToggleBlockPowerMenu: (Boolean) -> Unit,
    onToggleAntiBypassGuard: (Boolean) -> Unit = {},
    isVpnReady: Boolean = true,
    onRequestVpnPermission: () -> Unit = {},
    isParentTamperGuardReady: Boolean = false,
    onOpenParentTamperGuard: () -> Unit = {},
    onToggleHideChildApp: (Boolean) -> Unit = {},
    onOpenSchedules: () -> Unit,
    bottomContentPadding: Dp = 0.dp
) {
    val policy = child.policy
    var showStudyModeSheet by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    var showStudyModePicker by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    var showCutSocialSheet by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    var showCutSocialPicker by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    var showDoomscrollDialog by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    val safeBrowsingOn = policy.dnsFilterEnabled && policy.blockAdultDomains
    val enabledSchedules = policy.schedules.count { it.enabled }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .padding(bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Controls",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "Manage device & app access",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ControlToggleTile(
                title = "Phone Lock",
                subtitle = if (policy.isDeviceLocked) "Locked" else "Off",
                icon = if (policy.isDeviceLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                checked = policy.isDeviceLocked,
                activeColor = CrimsonAlert,
                iconContainerBg = IndigoTintBg,
                iconTintOverride = if (policy.isDeviceLocked) CrimsonAlert else ElectricIndigo,
                onCheckedChange = onToggleDeviceLock
            )

            val youtubeStudyActive = policy.isYoutubeStudyFilterActive()
            val browserStudyActive = policy.isBrowserStudyFilterActive()
            val examActive = policy.isExamModeActive()
            val examForcesYoutubeStudy = !policy.youtubeStudyModeEnabled && examActive
            val examForcesBrowserStudy = !policy.browserStudyModeEnabled && examActive
            val pausedAppsLabel = if (policy.studyModeEnabled) {
                if (policy.studyModeBlockedPackages.isNotEmpty()) {
                    "${appCountLabel(policy.studyModeBlockedPackages.size)} paused"
                } else {
                    "app lock"
                }
            } else {
                ""
            }
            val activeStudyTargets = buildList {
                if (youtubeStudyActive) add("YouTube")
                if (browserStudyActive) add("Browser")
            }.joinToString(" + ")
            ControlToggleTile(
                title = "Study Mode",
                subtitle = when {
                    activeStudyTargets.isNotEmpty() && pausedAppsLabel.isNotEmpty() ->
                        "$activeStudyTargets · $pausedAppsLabel"
                    (examForcesYoutubeStudy || examForcesBrowserStudy) &&
                        !policy.youtubeStudyModeEnabled &&
                        !policy.browserStudyModeEnabled ->
                        "Exam Mode · $activeStudyTargets study only"
                    youtubeStudyActive && browserStudyActive ->
                        "YouTube + Browser · Study only"
                    youtubeStudyActive ->
                        "YouTube · Study videos only"
                    browserStudyActive ->
                        "Browser · Study sites only"
                    policy.studyModeEnabled && policy.studyModeBlockedPackages.isNotEmpty() ->
                        "${appCountLabel(policy.studyModeBlockedPackages.size)} paused"
                    policy.studyModeEnabled ->
                        "Active"
                    else ->
                        "YouTube, Browser & app focus"
                },
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                checked = youtubeStudyActive || browserStudyActive || policy.studyModeEnabled,
                activeColor = ElectricIndigo,
                iconContainerBg = IndigoTintBg,
                iconTintOverride = ElectricIndigo,
                onRowClick = { showStudyModeSheet = true },
                onCheckedChange = { enable ->
                    if (enable) {
                        onToggleYoutubeStudyMode(true)
                        showStudyModeSheet = true
                    } else {
                        if (policy.youtubeStudyModeEnabled) {
                            onToggleYoutubeStudyMode(false)
                        }
                        if (policy.browserStudyModeEnabled) {
                            onToggleBrowserStudyMode(false)
                        }
                        if (policy.studyModeEnabled) {
                            onToggleStudyMode(false, null)
                        }
                        if (!policy.youtubeStudyModeEnabled &&
                            !policy.browserStudyModeEnabled &&
                            !policy.studyModeEnabled &&
                            examActive
                        ) {
                            showStudyModeSheet = true
                        }
                    }
                }
            )

            ControlToggleTile(
                title = "Cut Social Internet",
                subtitle = when {
                    !policy.cutAllSocialInternet && policy.cutSocialInternetPackages.isNotEmpty() ->
                        "${appCountLabel(policy.cutSocialInternetPackages.size)} selected"
                    !policy.cutAllSocialInternet ->
                        "Off"
                    !policy.protectionEnabled ->
                        "Paused"
                    !isVpnReady ->
                        "Allow VPN to cut internet"
                    policy.dnsFilterEnabled && policy.cutSocialInternetPackages.isNotEmpty() ->
                        "${appCountLabel(policy.cutSocialInternetPackages.size)} blocked"
                    policy.dnsFilterEnabled ->
                        "All social blocked"
                    else ->
                        "Paused"
                },
                icon = Icons.Rounded.PublicOff,
                checked = policy.cutAllSocialInternet,
                activeColor = if (policy.cutAllSocialInternet && (!policy.protectionEnabled || !isVpnReady)) AmberWarn else ElectricIndigo,
                iconContainerBg = if (policy.cutAllSocialInternet && (!policy.protectionEnabled || !isVpnReady)) AmberBg else IndigoTintBg,
                iconTintOverride = if (policy.cutAllSocialInternet) AmberWarn else ElectricIndigo,
                onRowClick = { showCutSocialSheet = true },
                onCheckedChange = { enable ->
                    if (enable) {
                        showCutSocialSheet = true
                    } else {
                        onToggleCutAllSocialInternet(false, null)
                    }
                }
            )

            val safeVisualActive = policy.protectionEnabled && safeBrowsingOn && isVpnReady
            ControlToggleTile(
                title = "Safe Browsing",
                subtitle = when {
                    !policy.dnsFilterEnabled -> "Off"
                    safeBrowsingOn && !policy.protectionEnabled -> "Paused"
                    safeBrowsingOn && !isVpnReady -> "Allow VPN to force SafeSearch"
                    policy.blockSocialWeb -> "Safe + Social"
                    safeBrowsingOn -> "Strict SafeSearch On"
                    else -> "Off"
                },
                icon = Icons.Rounded.Search,
                checked = safeBrowsingOn,
                activeColor = if (safeBrowsingOn && !safeVisualActive) AmberWarn else EmeraldSafe,
                iconContainerBg = if (safeBrowsingOn && !safeVisualActive) AmberBg else EmeraldBg,
                iconTintOverride = if (safeBrowsingOn && !safeVisualActive) AmberWarn else EmeraldText,
                onRowClick = if (safeBrowsingOn && !isVpnReady) onRequestVpnPermission else null,
                onCheckedChange = onToggleSafeBrowsing
            )

            ControlToggleTile(
                title = "Doomscroll Guard",
                subtitle = when {
                    !policy.doomscrollGuardEnabled -> "Off"
                    !policy.protectionEnabled -> "Paused"
                    else -> "Break after ${policy.doomscrollReelsThreshold} Reels"
                },
                icon = Icons.Rounded.Speed,
                checked = policy.doomscrollGuardEnabled,
                activeColor = ElectricIndigo,
                iconContainerBg = IndigoTintBg,
                iconTintOverride = ElectricIndigo,
                onRowClick = { showDoomscrollDialog = true },
                onCheckedChange = { enabled ->
                    if (enabled) showDoomscrollDialog = true else onToggleDoomscrollGuard(false, null)
                }
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SlateCard,
                shadowElevation = 2.dp,
                border = BorderStroke(1.dp, SlateBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenSchedules)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(IndigoTintBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = ElectricIndigo,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Schedules",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                policy.prayerReminders.enabledMask != 0 -> "Prayer reminders on"
                                enabledSchedules > 0 -> "$enabledSchedules active"
                                else -> "Bedtime, focus & prayer"
                            },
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
            }
        }

        Text(
            text = "Security",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.padding(top = 6.dp)
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ControlToggleTile(
                title = "Boot PIN Lock",
                subtitle = if (policy.requirePinAfterBoot) "On restart" else "Off",
                icon = Icons.Rounded.RestartAlt,
                checked = policy.requirePinAfterBoot,
                activeColor = ElectricIndigo,
                iconContainerBg = IndigoTintBg,
                iconTintOverride = ElectricIndigo,
                onCheckedChange = onToggleRequirePinAfterBoot
            )

            ControlToggleTile(
                title = "Power Menu Lock",
                subtitle = if (policy.blockPowerMenu) "PIN required" else "Off",
                icon = Icons.Rounded.PowerSettingsNew,
                checked = policy.blockPowerMenu,
                activeColor = AmberTrack,
                iconContainerBg = AmberBg,
                iconTintOverride = AmberWarn,
                onCheckedChange = onToggleBlockPowerMenu
            )

            val guardBadgeBg = if (isParentTamperGuardReady) EmeraldBg else AmberBg
            val guardTint = if (isParentTamperGuardReady) EmeraldText else AmberWarn
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SlateCard,
                shadowElevation = 2.dp,
                border = BorderStroke(1.dp, SlateBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenParentTamperGuard)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(guardBadgeBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = guardTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Uninstall PIN Guard",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isParentTamperGuardReady) "Protected" else "Tap to setup",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = guardBadgeBg,
                        border = BorderStroke(1.dp, guardTint.copy(alpha = 0.3f))
                    ) {
                        Text(
                            text = if (isParentTamperGuardReady) "Active" else "Enable",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = guardTint,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            val hideMode = policy.effectiveHideAppMode()
            val isAppHidden = hideMode != HideAppMode.VISIBLE
            ControlToggleTile(
                title = if (isAppHidden) "Restore ShieldGuard Icon" else "Hide Child App",
                subtitle = when (hideMode) {
                    HideAppMode.VISIBLE -> "App icon visible on child phone"
                    HideAppMode.STEALTH_CALCULATOR -> "Hidden as Calculator decoy"
                    HideAppMode.HIDDEN_NO_ICON -> "Child app icon hidden"
                },
                icon = if (isAppHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                checked = isAppHidden,
                activeColor = if (isAppHidden) EmeraldSafe else ElectricIndigo,
                iconContainerBg = if (isAppHidden) EmeraldBg else IndigoTintBg,
                iconTintOverride = if (isAppHidden) EmeraldText else ElectricIndigo,
                onCheckedChange = onToggleHideChildApp
            )

            ControlToggleTile(
                title = "Anti-Bypass Guard",
                subtitle = when {
                    !policy.antiBypassGuardEnabled -> "Off"
                    !policy.protectionEnabled -> "Paused"
                    else -> "Blocks VPN, Proxy & Cloner bypasses"
                },
                icon = Icons.Rounded.Security,
                checked = policy.antiBypassGuardEnabled,
                activeColor = if (policy.antiBypassGuardEnabled && !policy.protectionEnabled) AmberWarn else EmeraldSafe,
                iconContainerBg = if (policy.antiBypassGuardEnabled && !policy.protectionEnabled) AmberBg else EmeraldBg,
                iconTintOverride = if (policy.antiBypassGuardEnabled && !policy.protectionEnabled) AmberWarn else EmeraldText,
                onCheckedChange = onToggleAntiBypassGuard
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
    }

    if (showDoomscrollDialog) {
        DoomscrollLimitDialog(
            initialLimit = policy.doomscrollReelsThreshold,
            isEnabled = policy.doomscrollGuardEnabled,
            onDismiss = { showDoomscrollDialog = false },
            onSave = { limit ->
                showDoomscrollDialog = false
                onToggleDoomscrollGuard(true, limit)
            },
            onTurnOff = {
                showDoomscrollDialog = false
                onToggleDoomscrollGuard(false, null)
            }
        )
    }

    if (showStudyModeSheet) {
        StudyModeSheet(
            policy = policy,
            youtubeSyncedIcon = child.installedAppIcons[ChildDevicePolicy.YOUTUBE_PACKAGE],
            onDismiss = { showStudyModeSheet = false },
            onToggleYoutubeStudy = onToggleYoutubeStudyMode,
            onToggleBrowserStudy = onToggleBrowserStudyMode,
            onOpenAppLockPicker = {
                showStudyModeSheet = false
                showStudyModePicker = true
            },
            onStartSavedAppLock = if (policy.studyModeBlockedPackages.isNotEmpty() && !policy.studyModeEnabled) {
                {
                    showStudyModeSheet = false
                    onToggleStudyMode(true, policy.studyModeBlockedPackages)
                }
            } else null,
            onTurnOffAppLock = {
                onToggleStudyMode(false, null)
            }
        )
    }

    if (showStudyModePicker) {
        AppSelectionGridDialog(
            title = "Study Mode App Lock",
            subtitlePrefix = "Tap apps to block during Study Mode",
            quickSelectLabel = "Distracting",
            quickSelectPredicate = ::isStudyDistractingApp,
            child = child,
            isCurrentlyEnabled = policy.studyModeEnabled,
            initialSelection = policy.studyModeBlockedPackages,
            fallbackEnabledSelection = child.policy.effectiveStudyModeBlockedPackages(),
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

    if (showCutSocialSheet) {
        ModeOverviewSheet(
            title = "Cut Social Internet",
            headline = "Select apps to cut internet",
            description = when {
                policy.cutAllSocialInternet && policy.cutSocialInternetPackages.isNotEmpty() ->
                    "Internet cut for ${appCountLabel(policy.cutSocialInternetPackages.size)}"
                policy.cutAllSocialInternet ->
                    "Internet cut for all social apps"
                else ->
                    "Choose specific social or browser apps to block internet access"
            },
            icon = Icons.Rounded.PublicOff,
            isCurrentlyEnabled = policy.cutAllSocialInternet,
            selectedCount = policy.cutSocialInternetPackages.size,
            startLabel = "Cut Internet",
            turnOffLabel = "Restore Social Internet",
            onDismiss = { showCutSocialSheet = false },
            onTurnOff = {
                showCutSocialSheet = false
                onToggleCutAllSocialInternet(false, null)
            },
            onStartSaved = if (policy.cutSocialInternetPackages.isNotEmpty() && !policy.cutAllSocialInternet) {
                {
                    showCutSocialSheet = false
                    onToggleCutAllSocialInternet(true, policy.cutSocialInternetPackages)
                }
            } else null,
            onOpenPicker = {
                showCutSocialSheet = false
                showCutSocialPicker = true
            }
        )
    }

    if (showCutSocialPicker) {
        AppSelectionGridDialog(
            title = "Cut Social Internet",
            subtitlePrefix = "Tap apps to cut internet",
            quickSelectLabel = "All Social",
            quickSelectPredicate = { row -> SocialAppCatalog.isSocialPackage(row.packageName) || !row.isGame && row.countsReels },
            child = child,
            isCurrentlyEnabled = policy.cutAllSocialInternet,
            initialSelection = policy.cutSocialInternetPackages,
            fallbackEnabledSelection = child.policy.effectiveCutSocialInternetPackages(),
            onDismiss = { showCutSocialPicker = false },
            onTurnOff = {
                showCutSocialPicker = false
                onToggleCutAllSocialInternet(false, null)
            },
            onConfirmSelection = { selected ->
                showCutSocialPicker = false
                onToggleCutAllSocialInternet(true, selected)
            }
        )
    }
}

@Composable
private fun DoomscrollLimitDialog(
    initialLimit: Int,
    isEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
    onTurnOff: () -> Unit
) {
    val presets = listOf(20, 30, 50)
    var custom by rememberSaveable { mutableStateOf(initialLimit !in presets) }
    var input by rememberSaveable { mutableStateOf(initialLimit.toString()) }
    val limit = input.toIntOrNull()?.takeIf { it in DoomscrollLimit.range }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        icon = { Icon(Icons.Rounded.Speed, contentDescription = null, tint = ElectricIndigo) },
        title = { Text("Doomscroll Guard") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Start a 5-minute break after this many Reels in 10 minutes.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = !custom && limit == preset,
                            onClick = {
                                input = preset.toString()
                                custom = false
                            },
                            label = { Text(preset.toString()) }
                        )
                    }
                    FilterChip(selected = custom, onClick = { custom = true }, label = { Text("Custom") })
                }
                if (custom) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.filter(Char::isDigit).take(3) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Reels") },
                        supportingText = { Text("1–500 Reels") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = input.isNotEmpty() && limit == null
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { limit?.let(onSave) }, enabled = limit != null) {
                Text(if (isEnabled) "Save" else "Turn on")
            }
        },
        dismissButton = {
            Row {
                if (isEnabled) {
                    TextButton(onClick = onTurnOff) { Text("Turn off", color = CrimsonAlert) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun ControlToggleTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    activeColor: Color,
    iconContainerBg: Color,
    iconTintOverride: Color,
    onRowClick: (() -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    val tint by animateColorAsState(
        targetValue = if (checked) iconTintOverride else TextSecondary,
        animationSpec = tween(220),
        label = "controlTileTint"
    )
    val iconBoxBg by animateColorAsState(
        targetValue = if (checked) iconContainerBg else SlateCardElevated,
        animationSpec = tween(220),
        label = "controlTileBg"
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SlateCard,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, SlateBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onRowClick?.invoke() ?: onCheckedChange(!checked) }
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
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconBoxBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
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
                modifier = Modifier.scale(0.9f),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = activeColor,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = SlateBorder,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudyModeSheet(
    policy: ChildDevicePolicy,
    youtubeSyncedIcon: String?,
    onDismiss: () -> Unit,
    onToggleYoutubeStudy: (Boolean) -> Unit,
    onToggleBrowserStudy: (Boolean) -> Unit,
    onOpenAppLockPicker: () -> Unit,
    onStartSavedAppLock: (() -> Unit)?,
    onTurnOffAppLock: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val youtubeEffectiveOn = policy.isYoutubeStudyFilterActive()
    val browserEffectiveOn = policy.isBrowserStudyFilterActive()
    val examForcedYoutube = !policy.youtubeStudyModeEnabled && policy.isExamModeActive()
    val examForcedBrowser = !policy.browserStudyModeEnabled && policy.isExamModeActive()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SlateCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Study Mode",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Study videos play freely; distractions pause for PIN",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StudyFilterSourceCard(
                    title = "YouTube",
                    subtitle = when {
                        examForcedYoutube -> "Active via Exam Mode"
                        youtubeEffectiveOn -> "Study videos only"
                        else -> "Tap to filter content"
                    },
                    checked = youtubeEffectiveOn,
                    enabled = !examForcedYoutube,
                    onClick = { onToggleYoutubeStudy(!policy.youtubeStudyModeEnabled) },
                    onCheckedChange = onToggleYoutubeStudy,
                    modifier = Modifier.weight(1f),
                    iconContent = {
                        ManagedAppIcon(
                            packageName = ChildDevicePolicy.YOUTUBE_PACKAGE,
                            size = 42.dp,
                            syncedIcon = youtubeSyncedIcon
                        )
                    }
                )

                StudyFilterSourceCard(
                    title = "Browser",
                    subtitle = when {
                        examForcedBrowser -> "Active via Exam Mode"
                        browserEffectiveOn -> "Study sites only"
                        else -> "Tap to filter web"
                    },
                    checked = browserEffectiveOn,
                    enabled = !examForcedBrowser,
                    onClick = { onToggleBrowserStudy(!policy.browserStudyModeEnabled) },
                    onCheckedChange = onToggleBrowserStudy,
                    modifier = Modifier.weight(1f),
                    iconContent = {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (browserEffectiveOn) ElectricIndigo.copy(alpha = 0.14f) else SlateCard),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = "Browser Study Filter",
                                tint = ElectricIndigo,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                )
            }

            HorizontalDivider(color = SlateBorder)

            Surface(
                shape = RoundedCornerShape(16.dp),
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
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(IndigoTintBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = null,
                            tint = ElectricIndigo,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pause Other Apps",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                policy.studyModeEnabled && policy.studyModeBlockedPackages.isNotEmpty() ->
                                    "${appCountLabel(policy.studyModeBlockedPackages.size)} paused"
                                policy.studyModeEnabled -> "App lock active"
                                policy.studyModeBlockedPackages.isNotEmpty() ->
                                    "${appCountLabel(policy.studyModeBlockedPackages.size)} saved"
                                else -> "Optional distracting app lock"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (policy.studyModeEnabled) {
                        TextButton(onClick = onTurnOffAppLock) {
                            Text("Off", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                        }
                    } else if (onStartSavedAppLock != null) {
                        TextButton(onClick = onStartSavedAppLock) {
                            Text("Start", color = ElectricIndigo, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenAppLockPicker,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SlateBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (policy.studyModeBlockedPackages.isNotEmpty()) "Edit" else "Apps",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudyFilterSourceCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    iconContent: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (checked) IndigoTintBg else SlateCardElevated,
        border = BorderStroke(
            width = if (checked) 1.5.dp else 1.dp,
            color = if (checked) ElectricIndigo.copy(alpha = 0.55f) else SlateBorder
        ),
        modifier = modifier
            .height(114.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                iconContent()
                Switch(
                    checked = checked,
                    enabled = enabled,
                    onCheckedChange = onCheckedChange,
                    modifier = Modifier.scale(0.84f),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ElectricIndigo,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = SlateBorder,
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (checked) ElectricIndigo else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeOverviewSheet(
    title: String,
    headline: String,
    description: String,
    icon: ImageVector,
    isCurrentlyEnabled: Boolean,
    selectedCount: Int,
    startLabel: String,
    turnOffLabel: String,
    onDismiss: () -> Unit,
    onTurnOff: () -> Unit,
    onStartSaved: (() -> Unit)? = null,
    onOpenPicker: () -> Unit
) {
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
                .padding(horizontal = 22.dp)
                .padding(bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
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

            Spacer(modifier = Modifier.height(4.dp))

            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(IndigoTintBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ElectricIndigo,
                    modifier = Modifier.size(44.dp)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            if (onStartSaved != null) {
                Button(
                    onClick = onStartSaved,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text("$startLabel (${appCountLabel(selectedCount)})", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenPicker,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, SlateBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Edit Selected Apps ($selectedCount)", fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.padding(start = 8.dp).size(18.dp)
                    )
                }
            } else {
                Button(
                    onClick = onOpenPicker,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        if (selectedCount > 0) "Select Custom Apps ($selectedCount)" else "Select Apps",
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.padding(start = 8.dp).size(18.dp)
                    )
                }
            }

            if (isCurrentlyEnabled) {
                OutlinedButton(
                    onClick = onTurnOff,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(turnOffLabel, color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private enum class StudyFilter(val label: String) {
    ALL("All"),
    SOCIAL("Social & Video"),
    GAMES("Games"),
    BROWSERS("Browsers")
}

private fun appCountLabel(count: Int): String = if (count == 1) "1 app" else "$count apps"

private fun isStudyDistractingApp(row: AppControlRow): Boolean {
    return SocialAppCatalog.isSocialPackage(row.packageName) ||
        row.countsReels ||
        row.isGame ||
        row.category == "Reels & Video" ||
        row.category == "Social Network" ||
        row.category == "Messaging" ||
        row.category == "Dating & Adult"
}

@Composable
internal fun AppSelectionGridDialog(
    title: String,
    subtitlePrefix: String,
    quickSelectLabel: String,
    quickSelectPredicate: (AppControlRow) -> Boolean,
    child: ChildDeviceDashboardState,
    isCurrentlyEnabled: Boolean,
    initialSelection: Set<String>,
    fallbackEnabledSelection: Set<String>,
    onDismiss: () -> Unit,
    onTurnOff: () -> Unit,
    onConfirmSelection: (Set<String>) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(StudyFilter.ALL) }
    val rawCandidates = remember(child.installedApps, child.installedGamePackages) {
        installedAppControlRows(child)
    }
    var selectedPackages by remember(child.policy.childDeviceId, title) {
        val initialPackages = if (isCurrentlyEnabled && initialSelection.isEmpty()) {
            rawCandidates.map { it.packageName }.filter { it in fallbackEnabledSelection }.toSet()
        } else {
            initialSelection.map(SocialAppCatalog::canonicalPackageFor).toSet()
        }
        mutableStateOf(initialPackages)
    }

    val candidates = remember(rawCandidates, child.socialAppUsageMs, initialSelection) {
        val initialSet = initialSelection.mapTo(hashSetOf(), SocialAppCatalog::canonicalPackageFor)
        rawCandidates.sortedWith(
            compareBy<AppControlRow>(
                { row -> if (row.packageName in initialSet) 0 else 1 },
                { row ->
                    when {
                        isStudyDistractingApp(row) -> 0
                        row.category == "Browsers" -> 1
                        else -> 2
                    }
                },
                { row -> -(child.socialAppUsageMs[row.packageName] ?: 0L) },
                { row -> row.name.lowercase() }
            )
        )
    }

    val filtered = remember(candidates, searchQuery, activeFilter) {
        val q = searchQuery.trim().lowercase()
        candidates.filter { row ->
            val matchesFilter = when (activeFilter) {
                StudyFilter.ALL -> true
                StudyFilter.SOCIAL -> isStudyDistractingApp(row) && !row.isGame
                StudyFilter.GAMES -> row.isGame
                StudyFilter.BROWSERS -> row.category == "Browsers"
            }
            val matchesQuery = q.isBlank() ||
                row.name.lowercase().contains(q) ||
                row.category.lowercase().contains(q) ||
                row.packageName.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = SlateCard,
            border = BorderStroke(1.dp, SlateBorder),
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 420.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$subtitlePrefix (${selectedPackages.size} selected)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search apps...", fontSize = 13.sp) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudyFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = { Text(filter.label, maxLines = 1, fontSize = 11.5.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricIndigo,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.height(32.dp)
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = {
                            selectedPackages = candidates.filter(quickSelectPredicate).map { it.packageName }.toSet()
                        },
                        label = { Text(quickSelectLabel, maxLines = 1, fontSize = 11.5.sp) },
                        modifier = Modifier.height(32.dp)
                    )
                    FilterChip(
                        selected = false,
                        onClick = { selectedPackages = emptySet() },
                        label = { Text("Clear", maxLines = 1, fontSize = 11.5.sp) },
                        modifier = Modifier.height(32.dp)
                    )
                }

                if (filtered.isEmpty()) {
                    Text(
                        text = if (candidates.isEmpty()) {
                            "No apps synced yet."
                        } else {
                            "No apps match the current filter."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 18.dp, horizontal = 4.dp)
                    )
                } else {
                    // Compact 3-row viewport (fourth row requires scrolling) without gray tile boxes.
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 244.dp)
                    ) {
                        gridItems(items = filtered, key = { it.packageName }) { app ->
                            val isChecked = app.packageName in selectedPackages
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .toggleable(value = isChecked, role = Role.Checkbox) { checked ->
                                        selectedPackages = if (checked) {
                                            selectedPackages + app.packageName
                                        } else {
                                            selectedPackages - app.packageName
                                        }
                                    }
                                    .padding(horizontal = 2.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(contentAlignment = Alignment.TopEnd) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(13.dp))
                                            .then(
                                                if (isChecked) {
                                                    Modifier.border(2.dp, ElectricIndigo, RoundedCornerShape(13.dp))
                                                } else {
                                                    Modifier
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        ManagedAppIcon(
                                            packageName = app.packageName,
                                            size = 42.dp,
                                            syncedIcon = child.installedAppIcons[app.packageName]
                                        )
                                    }
                                    if (isChecked) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = ElectricIndigo,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .background(SlateCard, CircleShape)
                                        )
                                    }
                                }
                                Text(
                                    text = app.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = if (isChecked) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isChecked) ElectricIndigo else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = SlateBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isCurrentlyEnabled) {
                        TextButton(onClick = onTurnOff) {
                            Text("Turn Off", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Button(
                        enabled = selectedPackages.isNotEmpty(),
                        onClick = { onConfirmSelection(selectedPackages) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricIndigo,
                            contentColor = Color.White
                        )
                    ) {
                        Text(
                            text = if (isCurrentlyEnabled) {
                                "Save (${selectedPackages.size})"
                            } else {
                                "Start (${selectedPackages.size})"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
