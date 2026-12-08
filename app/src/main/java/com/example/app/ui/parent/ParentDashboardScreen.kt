package com.example.app.ui.parent

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.ScheduleRule
import com.example.app.ui.components.CircularParentAvatar
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.OnlineStatusBadge
import com.example.app.ui.components.PhoneMiniatureThumbnail
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@Composable
fun ParentDashboardScreen(
    uiState: ParentUiState,
    onSelectChild: (String) -> Unit,
    onOpenPairSheet: () -> Unit,
    onClosePairSheet: () -> Unit,
    onRegeneratePairCode: () -> Unit,
    onOpenProfileSheet: () -> Unit,
    onCloseProfileSheet: () -> Unit,
    onSaveProfile: (String, String) -> Unit,
    onOpenEditDevice: (String) -> Unit,
    onCloseEditDevice: () -> Unit,
    onSaveDeviceProfile: (String, String, String, String, String) -> Unit,
    onOpenAlertsSheet: () -> Unit,
    onCloseAlertsSheet: () -> Unit,
    onOpenSchedulesSheet: () -> Unit,
    onCloseSchedulesSheet: () -> Unit,
    onSaveSchedules: (List<ScheduleRule>) -> Unit,
    onOpenAllDevicesSheet: () -> Unit,
    onCloseAllDevicesSheet: () -> Unit,
    onRespondToBonusRequest: (BonusRequest, Boolean) -> Unit,
    onToggleDeviceLock: (Boolean) -> Unit,
    onToggleStudyMode: (Boolean) -> Unit,
    onToggleCutAllSocialInternet: (Boolean) -> Unit,
    onToggleDoomscrollGuard: (Boolean) -> Unit,
    onApplyReelsLimit: (Int) -> Unit,
    onToggleAppLock: (String, Boolean) -> Unit,
    onToggleInternetKillSwitch: (String, Boolean) -> Unit,
    onUpdateDnsShield: (Boolean, Boolean, Boolean, Set<String>) -> Unit,
    onAddBlockedDomain: (String) -> Unit,
    onRemoveBlockedDomain: (String) -> Unit,
    onToggleHideChildApp: (Boolean, HideAppMode) -> Unit,
    onToggleProtection: (Boolean) -> Unit,
    onToggleRequirePinAfterBoot: (Boolean) -> Unit,
    onToggleBlockPowerMenu: (Boolean) -> Unit,
    onUnlinkChild: () -> Unit,
    onDismissBanner: () -> Unit,
    onSwitchRole: () -> Unit,
    onSignOut: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showUnlinkConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showHideAppConfirmDialog by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val displayName = uiState.parentNickname.ifBlank {
        uiState.parentEmail.substringBefore('@').ifBlank { "Parent" }
    }

    LaunchedEffect(uiState.statusBanner) {
        val msg = uiState.statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onDismissBanner()
    }

    Scaffold(
        containerColor = MidnightSlate,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars),
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(MidnightDeep, MidnightSlate.copy(alpha = 0.96f))
                        )
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenProfileSheet)
                                .padding(vertical = 2.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularParentAvatar(
                                nickname = displayName,
                                avatarBase64 = uiState.parentAvatarBase64,
                                size = 44.dp
                            )
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Parent Console • Tap to edit",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (uiState.selectedChild != null) {
                                Box(modifier = Modifier.padding(end = 2.dp)) {
                                    IconButton(onClick = onOpenAlertsSheet) {
                                        Icon(
                                            imageVector = Icons.Rounded.Notifications,
                                            contentDescription = "Alerts & Requests",
                                            tint = TextPrimary
                                        )
                                    }
                                    if (uiState.pendingBonusRequests.isNotEmpty() || uiState.securityAlerts.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(top = 10.dp, end = 10.dp)
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (uiState.pendingBonusRequests.isNotEmpty()) EmeraldSafe
                                                    else CrimsonAlert
                                                )
                                        )
                                    }
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onOpenPairSheet),
                                shape = RoundedCornerShape(12.dp),
                                color = ElectricIndigo.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, IndigoSoft.copy(alpha = 0.55f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.QrCode2,
                                        contentDescription = "Pair Child",
                                        tint = IndigoSoft,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Pair",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = IndigoSoft
                                    )
                                }
                            }

                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Menu",
                                        tint = TextPrimary
                                    )
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Edit Profile & Photo") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.AccountCircle, contentDescription = null)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenProfileSheet()
                                        }
                                    )
                                    if (uiState.selectedChild != null) {
                                        val hideMode = uiState.selectedChild?.policy?.effectiveHideAppMode() ?: HideAppMode.VISIBLE
                                        val isAppHidden = hideMode != HideAppMode.VISIBLE
                                        DropdownMenuItem(
                                            text = { Text("Rename & Device Photo") },
                                            leadingIcon = {
                                                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null)
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                uiState.selectedChild?.let { onOpenEditDevice(it.policy.childDeviceId) }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    when (hideMode) {
                                                        HideAppMode.VISIBLE -> "Hide Child App"
                                                        HideAppMode.STEALTH_CALCULATOR -> "Restore ShieldGuard Icon"
                                                        HideAppMode.HIDDEN_NO_ICON -> "Show Child App"
                                                    }
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = if (isAppHidden) {
                                                        Icons.Rounded.Visibility
                                                    } else {
                                                        Icons.Rounded.VisibilityOff
                                                    },
                                                    contentDescription = null,
                                                    tint = if (isAppHidden) EmeraldSafe else IndigoSoft
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                if (isAppHidden) {
                                                    onToggleHideChildApp(false, HideAppMode.VISIBLE)
                                                } else {
                                                    showHideAppConfirmDialog = true
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Unlink Selected Child") },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = null,
                                                    tint = CrimsonAlert
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                showUnlinkConfirmDialog = true
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Switch Role") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onSwitchRole()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Sign Out") },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onSignOut()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.pairedDevices.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        TopDeviceSelectorBar(
                            devices = uiState.pairedDevices,
                            selectedChildId = uiState.selectedChildId,
                            onSelectChild = onSelectChild,
                            onToggleProtection = onToggleProtection,
                            onOpenAllDevices = onOpenAllDevicesSheet
                        )
                    }
                }
            }
        },
        bottomBar = {
            if (uiState.selectedChild != null) {
                NavigationBar(containerColor = MidnightDeep) {
                    val navColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = IndigoSoft,
                        indicatorColor = ElectricIndigo,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.Dashboard, contentDescription = null) },
                        label = { Text("Overview") },
                        colors = navColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.PlayCircle, contentDescription = null) },
                        label = { Text("Social & Reels") },
                        colors = navColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Rounded.DataUsage, contentDescription = null) },
                        label = { Text("Network & Data") },
                        colors = navColors
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
                val activeChild = uiState.selectedChild
                if (activeChild == null) {
                    EmptyPairedDevicesState(
                        onPairNow = onOpenPairSheet,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    AnimatedContent(
                        targetState = selectedTab to activeChild.policy.childDeviceId,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 20 }) togetherWith
                                fadeOut(tween(150))
                        },
                        label = "parentDashboardTabTransition"
                    ) { (tab, _) ->
                        when (tab) {
                            0 -> OverviewTab(
                                child = activeChild,
                                allDevices = uiState.pairedDevices,
                                sevenDayLogs = uiState.sevenDayLogs,
                                pendingBonusRequests = uiState.pendingBonusRequests,
                                processingBonusRequestIds = uiState.processingBonusRequestIds,
                                onSelectChild = onSelectChild,
                                onEditDevice = onOpenEditDevice,
                                onOpenAllDevices = onOpenAllDevicesSheet,
                                onRespondToBonusRequest = onRespondToBonusRequest,
                                onToggleDeviceLock = onToggleDeviceLock,
                                onToggleStudyMode = onToggleStudyMode,
                                onToggleCutAllSocialInternet = onToggleCutAllSocialInternet,
                                onToggleSafeBrowsing = { enabled ->
                                    onUpdateDnsShield(
                                        enabled,
                                        activeChild.policy.blockSocialWeb,
                                        if (enabled) true else activeChild.policy.blockAdultDomains,
                                        activeChild.policy.blockedDomains
                                    )
                                },
                                onToggleDoomscrollGuard = onToggleDoomscrollGuard,
                                onToggleProtection = onToggleProtection,
                                onToggleRequirePinAfterBoot = onToggleRequirePinAfterBoot,
                                onToggleBlockPowerMenu = onToggleBlockPowerMenu,
                                onOpenSchedules = onOpenSchedulesSheet
                            )
                            1 -> SocialControlTab(
                                child = activeChild,
                                onApplyReelsLimit = onApplyReelsLimit,
                                onToggleAppLock = onToggleAppLock
                            )
                            2 -> NetworkMonitorTab(
                                child = activeChild,
                                onToggleInternetKillSwitch = onToggleInternetKillSwitch,
                                onUpdateDnsShield = onUpdateDnsShield,
                                onAddBlockedDomain = onAddBlockedDomain,
                                onRemoveBlockedDomain = onRemoveBlockedDomain
                            )
                        }
                    }
                }
            }
        }
    }

    if (uiState.showPairSheet) {
        PairChildSheet(
            session = uiState.pairingSession,
            isGenerating = uiState.isGeneratingPairCode,
            errorMessage = uiState.pairingError,
            onRegenerate = onRegeneratePairCode,
            onDismiss = onClosePairSheet
        )
    }

    if (uiState.showProfileSheet) {
        ParentProfileSheet(
            currentNickname = displayName,
            currentAvatarBase64 = uiState.parentAvatarBase64,
            email = uiState.parentEmail,
            isSaving = uiState.isSavingProfile,
            onSave = onSaveProfile,
            onDismiss = onCloseProfileSheet
        )
    }

    if (uiState.showAlertsSheet && uiState.selectedChild != null) {
        AlertsAndRequestsSheet(
            childName = uiState.selectedChild!!.policy.deviceName,
            alerts = uiState.securityAlerts,
            bonusRequests = uiState.bonusRequests,
            processingBonusRequestIds = uiState.processingBonusRequestIds,
            onRespondToRequest = onRespondToBonusRequest,
            onDismiss = onCloseAlertsSheet
        )
    }

    if (uiState.showSchedulesSheet && uiState.selectedChild != null) {
        SchedulesSheet(
            schedules = uiState.selectedChild!!.policy.schedules,
            onSaveSchedules = onSaveSchedules,
            onDismiss = onCloseSchedulesSheet
        )
    }

    val editingDevice = uiState.editingDevice
    if (editingDevice != null) {
        EditDeviceSheet(
            device = editingDevice,
            isSaving = uiState.isSavingDeviceProfile,
            errorMessage = uiState.deviceProfileError,
            onSave = onSaveDeviceProfile,
            onDismiss = onCloseEditDevice
        )
    }

    if (uiState.showAllDevicesSheet && uiState.pairedDevices.isNotEmpty()) {
        AllDevicesSheet(
            devices = uiState.pairedDevices,
            selectedChildId = uiState.selectedChildId,
            onSelectChild = onSelectChild,
            onEditDevice = onOpenEditDevice,
            onDismiss = onCloseAllDevicesSheet
        )
    }

    val unlinkTarget = uiState.selectedChild
    if (showUnlinkConfirmDialog && unlinkTarget != null) {
        AlertDialog(
            onDismissRequest = { showUnlinkConfirmDialog = false },
            containerColor = SlateCard,
            title = { Text("Unlink ${unlinkTarget.policy.deviceName}?") },
            text = {
                Text(
                    "Removing this phone deletes its link from your dashboard. Keep it linked if you want to keep managing it without scanning QR again.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnlinkConfirmDialog = false
                        onUnlinkChild()
                    }
                ) {
                    Text("Unlink", color = CrimsonAlert, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnlinkConfirmDialog = false }) {
                    Text("Keep Linked", color = TextPrimary)
                }
            }
        )
    }

    val hideTarget = uiState.selectedChild
    if (showHideAppConfirmDialog && hideTarget != null) {
        var selectedHideMode by rememberSaveable { mutableStateOf(HideAppMode.STEALTH_CALCULATOR) }
        AlertDialog(
            onDismissRequest = { showHideAppConfirmDialog = false },
            containerColor = SlateCard,
            title = { Text("Hide ShieldGuard on ${hideTarget.policy.deviceName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Choose how ShieldGuard disappears from the child's home screen and app drawer:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightSlate,
                        border = BorderStroke(
                            1.dp,
                            if (selectedHideMode == HideAppMode.STEALTH_CALCULATOR) IndigoSoft else SlateBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedHideMode = HideAppMode.STEALTH_CALCULATOR }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(
                                selected = selectedHideMode == HideAppMode.STEALTH_CALCULATOR,
                                onClick = { selectedHideMode = HideAppMode.STEALTH_CALCULATOR },
                                colors = RadioButtonDefaults.colors(selectedColor = EmeraldSafe)
                            )
                            Column {
                                Text(
                                    text = "Disguise as Calculator (Recommended)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Removes ShieldGuard name & icon on all Android 10–16 phones, replacing it with a working Calculator. Enter your 4-digit PIN + '=' inside Calculator to open.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightSlate,
                        border = BorderStroke(
                            1.dp,
                            if (selectedHideMode == HideAppMode.HIDDEN_NO_ICON) IndigoSoft else SlateBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedHideMode = HideAppMode.HIDDEN_NO_ICON }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(
                                selected = selectedHideMode == HideAppMode.HIDDEN_NO_ICON,
                                onClick = { selectedHideMode = HideAppMode.HIDDEN_NO_ICON },
                                colors = RadioButtonDefaults.colors(selectedColor = IndigoSoft)
                            )
                            Column {
                                Text(
                                    text = "Remove All Icons (Android ≤9 / Custom)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Removes every launcher icon. Note: stock Android 10–16 automatically shows a fallback App Info icon if no launcher alias exists.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showHideAppConfirmDialog = false
                        onToggleHideChildApp(true, selectedHideMode)
                    }
                ) {
                    Text("Apply Hide Mode", color = IndigoSoft, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showHideAppConfirmDialog = false }) {
                    Text("Cancel", color = TextPrimary)
                }
            }
        )
    }
}

@Composable
private fun TopDeviceSelectorBar(
    devices: List<ChildDeviceDashboardState>,
    selectedChildId: String,
    onSelectChild: (String) -> Unit,
    onToggleProtection: (Boolean) -> Unit,
    onOpenAllDevices: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (devices.size > 1) {
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenAllDevices),
                shape = RoundedCornerShape(14.dp),
                color = ElectricIndigo.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, IndigoSoft.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search devices",
                        tint = IndigoSoft,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Find (${devices.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = IndigoSoft
                    )
                }
            }
        }
        devices.forEach { device ->
            val selected = device.policy.childDeviceId == selectedChildId
            val presence = device.presence
            val profile = device.policy.resolvePhoneProfile()
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectChild(device.policy.childDeviceId) },
                shape = RoundedCornerShape(14.dp),
                color = if (selected) ElectricIndigo.copy(alpha = 0.22f) else SlateCard,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) IndigoSoft else SlateBorder
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PhoneMiniatureThumbnail(
                        profile = profile,
                        photoBase64 = device.policy.devicePhotoBase64,
                        isOnline = presence.online,
                        showOnlineDot = true,
                        width = 24.dp,
                        height = 28.dp
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = profile.displayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            OnlineStatusBadge(isOnline = presence.online)
                            if (selected) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (device.policy.protectionEnabled) {
                                        EmeraldSafe.copy(alpha = 0.14f)
                                    } else {
                                        AmberWarn.copy(alpha = 0.16f)
                                    }
                                ) {
                                    Text(
                                        text = if (device.policy.protectionEnabled) "ON" else "OFF",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (device.policy.protectionEnabled) EmeraldSafe else AmberWarn,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (!device.policy.protectionEnabled) {
                                    "Linked • Protection Paused"
                                } else if (presence.online) {
                                    "Active: ${presence.activeAppName.ifBlank { "Idle" }}"
                                } else {
                                    "Seen: ${Formatters.formatLastSeen(presence.lastSeen)}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (!device.policy.protectionEnabled) AmberWarn else TextSecondary
                            )

                            if (presence.batteryLevel >= 0) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = if (presence.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                        contentDescription = null,
                                        tint = if (presence.batteryLevel <= 15) CrimsonAlert else EmeraldSafe,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "${presence.batteryLevel}%",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = TextPrimary
                                    )
                                }
                            }
                        }
                    }

                    if (selected) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Switch(
                            checked = device.policy.protectionEnabled,
                            onCheckedChange = onToggleProtection,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = EmeraldSafe,
                                uncheckedThumbColor = AmberWarn,
                                uncheckedTrackColor = AmberWarn.copy(alpha = 0.22f),
                                uncheckedBorderColor = AmberWarn.copy(alpha = 0.65f)
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPairedDevicesState(
    onPairNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    GuardianCard(
        modifier = modifier
            .widthIn(max = 460.dp)
            .padding(24.dp),
        borderColor = ElectricIndigo.copy(alpha = 0.45f)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(ElectricIndigo.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddLink,
                    contentDescription = null,
                    tint = IndigoSoft,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "No Child Devices Paired Yet",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Generate a QR code or 6-digit code, then open ShieldGuard in Child Mode on the child's phone to link permanently.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onPairNow,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Generate Pairing QR & Code", fontWeight = FontWeight.Bold)
            }
        }
    }
}
