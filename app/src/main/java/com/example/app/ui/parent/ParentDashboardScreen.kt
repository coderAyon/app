package com.example.app.ui.parent

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.BonusRequestType
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.ScheduleRule
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.ui.components.CircularParentAvatar
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.OnlineStatusBadge
import com.example.app.ui.components.PhoneMiniatureThumbnail
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import kotlinx.coroutines.delay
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
    onInspectExtendRequest: (BonusRequest) -> Unit = {},
    onCloseExtendRequestPopup: () -> Unit = {},
    onDismissLiveNotification: () -> Unit = {},
    onDismissAlert: (SecurityAlert) -> Unit = {},
    onClearAllAlerts: () -> Unit = {},
    onToggleDeviceLock: (Boolean) -> Unit,
    onToggleStudyMode: (Boolean) -> Unit,
    onToggleCutAllSocialInternet: (Boolean) -> Unit,
    onToggleDoomscrollGuard: (Boolean) -> Unit,
    onApplyReelsLimit: (Int) -> Unit,
    onSetAppReelsLimit: (String, Int?) -> Unit = { _, _ -> },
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
    onChangePinWithCurrentPin: (currentPin: String, newPin: String, onCompleted: () -> Unit) -> Unit = { _, _, _ -> },
    onResetPinWithPassword: (email: String, password: String, newPin: String, onCompleted: () -> Unit) -> Unit = { _, _, _, _ -> },
    onClearPinResetError: () -> Unit = {},
    onDismissBanner: () -> Unit,
    onSwitchRole: () -> Unit,
    onSignOut: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showUnlinkConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showHideAppConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showResetPinDialog by rememberSaveable { mutableStateOf(false) }
    var overviewReplayTick by remember { mutableIntStateOf(0) }
    var hadOpenOverlay by remember { mutableStateOf(false) }
    val anyOverlayOpen = uiState.showPairSheet ||
        uiState.showProfileSheet ||
        uiState.showAlertsSheet ||
        uiState.showSchedulesSheet ||
        uiState.showAllDevicesSheet ||
        uiState.editingChildDeviceId != null ||
        showResetPinDialog ||
        showUnlinkConfirmDialog ||
        showHideAppConfirmDialog
    LaunchedEffect(anyOverlayOpen, selectedTab) {
        if (anyOverlayOpen) {
            hadOpenOverlay = true
        } else if (hadOpenOverlay && selectedTab == 0) {
            hadOpenOverlay = false
            overviewReplayTick++
        } else if (!anyOverlayOpen) {
            hadOpenOverlay = false
        }
    }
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
                        .animateContentSize(animationSpec = tween(220))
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
                            Box(modifier = Modifier.padding(end = 2.dp)) {
                                IconButton(onClick = onOpenAlertsSheet) {
                                    Icon(
                                        imageVector = Icons.Rounded.Notifications,
                                        contentDescription = "Alerts & Requests",
                                        tint = TextPrimary
                                    )
                                }
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = uiState.pendingBonusRequests.isNotEmpty() || uiState.hasUnreadAlerts,
                                    enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.5f, animationSpec = tween(180)),
                                    exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.5f, animationSpec = tween(140)),
                                    modifier = Modifier.align(Alignment.TopEnd)
                                ) {
                                    Box(
                                        modifier = Modifier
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
                                    DropdownMenuItem(
                                        text = { Text("Reset / Change Parent PIN") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.LockReset,
                                                contentDescription = null,
                                                tint = IndigoSoft
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onClearPinResetError()
                                            showResetPinDialog = true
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
                                        text = { Text("Add More Device") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.QrCode2,
                                                contentDescription = null,
                                                tint = IndigoSoft
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenPairSheet()
                                        }
                                    )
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
                            val tabDelta = targetState.first - initialState.first
                            if (tabDelta != 0) {
                                val dir = if (tabDelta > 0) 1 else -1
                                (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(180, easing = FastOutSlowInEasing)) { width ->
                                        dir * (width / 12)
                                    }) togetherWith
                                    (fadeOut(tween(120)) +
                                        slideOutHorizontally(tween(120)) { width ->
                                            -dir * (width / 14)
                                        })
                            } else {
                                (fadeIn(tween(170)) + scaleIn(initialScale = 0.98f, animationSpec = tween(170))) togetherWith
                                    fadeOut(tween(110))
                            }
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
                                replayKey = overviewReplayTick,
                                onSelectChild = onSelectChild,
                                onEditDevice = onOpenEditDevice,
                                onOpenAllDevices = onOpenAllDevicesSheet,
                                onRespondToBonusRequest = onRespondToBonusRequest,
                                onInspectBonusRequest = onInspectExtendRequest,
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
                                onSetAppReelsLimit = onSetAppReelsLimit,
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

                // Floating live Android-style heads-up notification (swipe left/right to dismiss)
                val liveNotice = uiState.activeLiveNotification
                LaunchedEffect(liveNotice) {
                    if (liveNotice is ParentLiveNotification.AlertNotice) {
                        delay(5_000L)
                        onDismissLiveNotification()
                    }
                }
                AnimatedVisibility(
                    visible = liveNotice != null,
                    enter = slideInVertically { -it } + fadeIn(tween(200)),
                    exit = slideOutVertically { -it } + fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (liveNotice != null) {
                        val noticeKey = when (liveNotice) {
                            is ParentLiveNotification.ExtendRequest -> "req_${liveNotice.request.id}"
                            is ParentLiveNotification.AlertNotice -> "alert_${liveNotice.alert.timestamp}_${liveNotice.alert.title}"
                        }
                        key(noticeKey) {
                            ParentLiveHeadsUpBanner(
                                notification = liveNotice,
                                processingBonusRequestIds = uiState.processingBonusRequestIds,
                                onInspectRequest = onInspectExtendRequest,
                                onRespondRequest = onRespondToBonusRequest,
                                onOpenAlerts = onOpenAlertsSheet,
                                onDismiss = onDismissLiveNotification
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

    if (uiState.showAlertsSheet) {
        AlertsAndRequestsSheet(
            childName = uiState.selectedChild?.policy?.deviceName.orEmpty(),
            pairedDevices = uiState.pairedDevices,
            alerts = uiState.securityAlerts,
            bonusRequests = uiState.bonusRequests,
            processingBonusRequestIds = uiState.processingBonusRequestIds,
            onRespondToRequest = onRespondToBonusRequest,
            onInspectRequest = onInspectExtendRequest,
            onDismissAlert = onDismissAlert,
            onClearAllAlerts = onClearAllAlerts,
            onDismiss = onCloseAlertsSheet
        )
    }

    val popupRequest = uiState.selectedExtendRequestForPopup
    if (popupRequest != null) {
        val liveRequest = uiState.bonusRequests.firstOrNull { it.id == popupRequest.id } ?: popupRequest
        val targetDevice = uiState.pairedDevices
            .firstOrNull { it.policy.childDeviceId == liveRequest.childDeviceId }
        ExtendRequestDetailDialog(
            request = liveRequest,
            deviceState = targetDevice,
            isProcessing = liveRequest.id in uiState.processingBonusRequestIds,
            onRespond = { approved -> onRespondToBonusRequest(liveRequest, approved) },
            onDismiss = onCloseExtendRequestPopup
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

    if (showResetPinDialog) {
        ChangeOrResetParentPinDialog(
            email = uiState.parentEmail,
            isLoading = uiState.isResettingPin,
            remoteError = uiState.pinResetError,
            onClearRemoteError = onClearPinResetError,
            onDismiss = {
                onClearPinResetError()
                showResetPinDialog = false
            },
            onChangeWithCurrentPin = { oldPin, newPin ->
                onChangePinWithCurrentPin(oldPin, newPin) {
                    showResetPinDialog = false
                }
            },
            onResetWithPassword = { accountEmail, password, newPin ->
                onResetPinWithPassword(accountEmail, password, newPin) {
                    showResetPinDialog = false
                }
            }
        )
    }
}

@Composable
private fun ChangeOrResetParentPinDialog(
    email: String,
    isLoading: Boolean,
    remoteError: String?,
    onClearRemoteError: () -> Unit = {},
    onDismiss: () -> Unit,
    onChangeWithCurrentPin: (currentPin: String, newPin: String) -> Unit,
    onResetWithPassword: (email: String, password: String, newPin: String) -> Unit
) {
    var usePasswordRecovery by rememberSaveable { mutableStateOf(false) }
    var currentPin by rememberSaveable { mutableStateOf("") }
    var accountEmail by rememberSaveable(email) { mutableStateOf(email) }
    var accountPassword by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var newPin by rememberSaveable { mutableStateOf("") }
    var confirmPin by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    val activeError = localError ?: remoteError

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        containerColor = SlateCard,
        title = { Text("Reset / Change Parent PIN") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !usePasswordRecovery,
                        onClick = { usePasswordRecovery = false; localError = null; onClearRemoteError() },
                        label = {
                            Text(
                                text = "Current PIN",
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricIndigo,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = usePasswordRecovery,
                        onClick = { usePasswordRecovery = true; localError = null; onClearRemoteError() },
                        label = {
                            Text(
                                text = "Use Password",
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricIndigo,
                            selectedLabelColor = Color.White
                        )
                    )
                }

                if (!usePasswordRecovery) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { input ->
                            currentPin = input.filter { it.isDigit() }.take(4)
                            localError = null
                            onClearRemoteError()
                        },
                        label = { Text("Current 4-Digit PIN") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = accountEmail,
                        onValueChange = { accountEmail = it; localError = null; onClearRemoteError() },
                        label = { Text("Account Email") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = accountPassword,
                        onValueChange = { accountPassword = it; localError = null; onClearRemoteError() },
                        label = { Text("Account Password") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = newPin,
                    onValueChange = { input ->
                        newPin = input.filter { it.isDigit() }.take(4)
                        localError = null
                        onClearRemoteError()
                    },
                    label = { Text("New 4-Digit PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { input ->
                        confirmPin = input.filter { it.isDigit() }.take(4)
                        localError = null
                        onClearRemoteError()
                    },
                    label = { Text("Confirm New PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Updates your Parent PIN and syncs it automatically to all paired child phones.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                if (!activeError.isNullOrBlank()) {
                    Text(
                        text = activeError,
                        style = MaterialTheme.typography.bodySmall,
                        color = CrimsonAlert
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isLoading,
                onClick = {
                    when {
                        !usePasswordRecovery && currentPin.length != 4 ->
                            localError = "Enter your current 4-digit PIN."
                        usePasswordRecovery && accountEmail.isBlank() ->
                            localError = "Enter your account email."
                        usePasswordRecovery && accountPassword.length < 6 ->
                            localError = "Enter your account password (min 6 chars)."
                        newPin.length != 4 ->
                            localError = "New PIN must be 4 digits."
                        newPin != confirmPin ->
                            localError = "New PINs do not match."
                        usePasswordRecovery ->
                            onResetWithPassword(accountEmail.trim(), accountPassword, newPin)
                        else ->
                            onChangeWithCurrentPin(currentPin, newPin)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Update & Sync PIN", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isLoading, onClick = onDismiss) {
                Text("Cancel", color = TextPrimary)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ParentLiveHeadsUpBanner(
    notification: ParentLiveNotification,
    processingBonusRequestIds: Set<String>,
    onInspectRequest: (BonusRequest) -> Unit,
    onRespondRequest: (BonusRequest, Boolean) -> Unit,
    onOpenAlerts: () -> Unit,
    onDismiss: () -> Unit
) {
    val dismissState = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.StartToEnd ||
            dismissState.currentValue == SwipeToDismissBoxValue.EndToStart
        ) {
            onDismiss()
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        backgroundContent = { Box(modifier = Modifier.fillMaxSize()) }
    ) {
        when (notification) {
            is ParentLiveNotification.ExtendRequest -> {
                val req = notification.request
                val isProcessing = req.id in processingBonusRequestIds
                val amountText = if (req.requestType == BonusRequestType.APP_ACCESS_MINUTES) {
                    "+${req.requestedMinutes} Min Access"
                } else {
                    "+${req.requestedReels} Extra Reels"
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SlateCard,
                    border = BorderStroke(1.2.dp, EmeraldSafe.copy(alpha = 0.85f)),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onInspectRequest(req) }
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(EmeraldBg.copy(alpha = 0.7f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Timer,
                                    contentDescription = null,
                                    tint = EmeraldSafe,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${notification.deviceName} • Extend Request",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$amountText • Tap for details or swipe to hide",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldSafe
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close banner",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onRespondRequest(req, false) },
                                enabled = !isProcessing,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Reject", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = { onRespondRequest(req, true) },
                                enabled = !isProcessing,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe),
                                contentPadding = PaddingValues(vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Accept", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            is ParentLiveNotification.AlertNotice -> {
                val alert = notification.alert
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SlateCard,
                    border = BorderStroke(1.2.dp, AmberWarn.copy(alpha = 0.8f)),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onOpenAlerts)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = AmberWarn,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = alert.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = alert.detail.ifBlank { "${notification.deviceName} • Swipe to dismiss" },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss notification",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtendRequestDetailDialog(
    request: BonusRequest,
    deviceState: ChildDeviceDashboardState?,
    isProcessing: Boolean,
    onRespond: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val deviceName = request.deviceName.ifBlank {
        deviceState?.policy?.deviceName ?: "Child Device"
    }
    val deviceProfile = deviceState?.policy?.resolvePhoneProfile()
    val modelInfo = listOfNotNull(
        deviceProfile?.productName?.takeIf { it.isNotBlank() },
        deviceProfile?.modelName?.takeIf { it.isNotBlank() }
    ).distinct().joinToString(" • ")

    val canonicalTarget = if (request.targetPackage.isNotBlank()) {
        SocialAppCatalog.canonicalPackageFor(request.targetPackage)
    } else {
        ""
    }
    val appLabel = request.targetAppName.ifBlank {
        when {
            canonicalTarget.isNotBlank() ->
                SocialAppCatalog.findByPackage(canonicalTarget)?.displayName
                    ?: deviceState?.installedApps?.get(canonicalTarget)
                    ?: canonicalTarget.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            else -> "Daily Reels Limit"
        }
    }

    val liveScreenTimeMs = deviceState?.totalScreenTimeMs ?: 0L
    val totalScreenTimeMs = maxOf(request.usedTodayScreenTimeMs, liveScreenTimeMs)

    val liveAppUsageMs = if (canonicalTarget.isNotBlank()) {
        deviceState?.socialAppUsageMs?.get(canonicalTarget) ?: 0L
    } else {
        0L
    }
    val appUsageMs = maxOf(request.targetAppUsageMs, liveAppUsageMs)

    val watchedReels = if (canonicalTarget.isNotBlank()) {
        maxOf(request.watchedReelsCount, deviceState?.perAppReelsCount?.get(canonicalTarget) ?: 0)
    } else {
        maxOf(request.watchedReelsCount, deviceState?.dailyReelsCount ?: 0)
    }
    val limitCount = if (request.currentLimitValue > 0) {
        request.currentLimitValue
    } else if (canonicalTarget.isNotBlank()) {
        deviceState?.policy?.effectiveReelsLimitForPackage(canonicalTarget) ?: 100
    } else {
        deviceState?.policy?.reelsLimit ?: 100
    }

    val requestedLabel = if (request.requestType == BonusRequestType.APP_ACCESS_MINUTES) {
        "+${request.requestedMinutes} Minutes Access"
    } else {
        "+${request.requestedReels} Extra Reels"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SlateCard,
            border = BorderStroke(1.2.dp, SlateBorder),
            shadowElevation = 16.dp,
            modifier = Modifier
                .widthIn(max = 390.dp)
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header with top-right Cross (X) close icon button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(EmeraldBg.copy(alpha = 0.7f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = EmeraldSafe,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Extend Limit Request",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = requestedLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldSafe,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close popup",
                            tint = TextSecondary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MidnightSlate,
                    border = BorderStroke(1.dp, SlateBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExtendInfoRow(
                            icon = Icons.Rounded.Smartphone,
                            label = "Device",
                            value = if (modelInfo.isNotBlank()) "$deviceName ($modelInfo)" else deviceName
                        )
                        ExtendInfoRow(
                            icon = Icons.Rounded.PlayCircle,
                            label = "App / Limit Scope",
                            value = appLabel
                        )
                        ExtendInfoRow(
                            icon = Icons.Rounded.Timer,
                            label = "Already Watched Today",
                            value = buildString {
                                append("Screen: ${Formatters.formatDurationMs(totalScreenTimeMs)}")
                                if (canonicalTarget.isNotBlank() && appUsageMs > 0L) {
                                    append(" • App: ${Formatters.formatDurationMs(appUsageMs)}")
                                }
                                if (request.requestType == BonusRequestType.REELS_EXTENSION) {
                                    append(" • $watchedReels/$limitCount Reels")
                                }
                            }
                        )
                        ExtendInfoRow(
                            icon = Icons.Rounded.AccessTime,
                            label = "Request Sent Time",
                            value = "${Formatters.formatExactTime(request.createdAt)} (${Formatters.formatLastSeen(request.createdAt)})"
                        )
                    }
                }

                if (request.reason.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightDeep,
                        border = BorderStroke(1.dp, SlateBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Note: ${request.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (request.status == BonusRequestStatus.PENDING) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onRespond(false) },
                            enabled = !isProcessing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reject", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { onRespond(true) },
                            enabled = !isProcessing,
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
    }
}

@Composable
private fun ExtendInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = IndigoSoft,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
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
