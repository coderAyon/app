package com.example.app.ui.parent

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.draw.drawBehind
import com.example.app.ui.components.HeaderIconButton
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.app.ui.components.PrimaryButton
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.BonusRequestType
import com.example.app.domain.model.DailyLogPoint
import com.example.app.domain.model.ChildDeviceCatalogEntry
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.PinHasher
import com.example.app.domain.model.ScheduleRule
import com.example.app.domain.model.PrayerReminderSettings
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.service.accessibility.GuardianAccessibilityService
import com.example.app.service.admin.DeviceAdminHelper
import com.example.app.ui.components.CircularParentAvatar
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.OnlineStatusBadge
import com.example.app.ui.components.PhoneMiniatureThumbnail
import com.example.app.ui.components.PinEntryPanel
import com.example.app.ui.components.LockDialog
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import kotlinx.coroutines.delay
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SwitchOffTrack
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
    onSaveSchedules: (List<ScheduleRule>, PrayerReminderSettings) -> Unit,
    onOpenAllDevicesSheet: () -> Unit,
    onCloseAllDevicesSheet: () -> Unit,
    onRespondToBonusRequest: (BonusRequest, Boolean) -> Unit,
    onInspectExtendRequest: (BonusRequest) -> Unit = {},
    onCloseExtendRequestPopup: () -> Unit = {},
    onDismissLiveNotification: () -> Unit = {},
    onDismissAlert: (SecurityAlert) -> Unit = {},
    onClearAllAlerts: () -> Unit = {},
    onToggleDeviceLock: (Boolean) -> Unit,
    onToggleStudyMode: (Boolean, Set<String>?) -> Unit,
    onToggleCutAllSocialInternet: (Boolean, Set<String>?) -> Unit,
    onToggleDoomscrollGuard: (Boolean, Int?) -> Unit,
    onApplyReelsLimit: (Int) -> Unit,
    onSetAppReelsLimit: (String, Int?) -> Unit = { _, _ -> },
    onSetAppTimeLimit: (String, Int?) -> Unit,
    onToggleAppLock: (String, Boolean) -> Unit,
    onToggleYoutubeStudyMode: (Boolean) -> Unit = {},
    onToggleBrowserStudyMode: (Boolean) -> Unit = {},
    onToggleInternetKillSwitch: (String, Boolean) -> Unit,
    onUpdateDnsShield: (Boolean?, Boolean?, Boolean?) -> Unit,
    onAddBlockedDomain: (String) -> Unit,
    onRemoveBlockedDomain: (String) -> Unit,
    onToggleHideChildApp: (Boolean, HideAppMode) -> Unit,
    onToggleProtection: (Boolean) -> Unit,
    onToggleRequirePinAfterBoot: (Boolean) -> Unit,
    onToggleBlockPowerMenu: (Boolean) -> Unit,
    onToggleAntiBypassGuard: (Boolean) -> Unit = {},
    onUnlinkChild: () -> Unit,
    onUnlinkAllChildren: () -> Unit = {},
    onRelinkCatalogDevice: (ChildDeviceCatalogEntry) -> Unit = {},
    onRemoveCatalogDevice: (String) -> Unit = {},
    onChangePinWithCurrentPin: (currentPin: String, newPin: String, onCompleted: () -> Unit) -> Unit = { _, _, _ -> },
    onResetPinWithPassword: (email: String, password: String, newPin: String, onCompleted: () -> Unit) -> Unit = { _, _, _, _ -> },
    onResetPinWithFingerprint: (newPin: String, onCompleted: () -> Unit) -> Unit = { _, _ -> },
    onSendPasswordResetEmail: (email: String) -> Unit = {},
    onClearPinResetError: () -> Unit = {},
    onDismissBanner: () -> Unit,
    onPairedDeviceShown: () -> Unit,
    onSwitchRole: () -> Unit,
    onOpenPersonalUse: (() -> Unit)? = null,
    onLoadHistory: suspend (childDeviceId: String, days: Int) -> List<DailyLogPoint>? = { _, _ -> null },
    onSignOut: () -> Unit
) {
    val nav = rememberDashboardPagerController()
    val toastContext = androidx.compose.ui.platform.LocalContext.current
    var pausedLockNotice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pausedLockNotice) {
        if (pausedLockNotice != null) {
            delay(4_500L)
            pausedLockNotice = null
        }
    }
    fun notifyIfChildProtectionOff(active: Boolean) {
        if (active && uiState.selectedChild?.policy?.protectionEnabled == false) {
            pausedLockNotice = "Protection is OFF — Please turn on Protection"
            android.widget.Toast.makeText(toastContext, "Please turn on Protection", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showUnlinkConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showUnlinkAllConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showHideAppConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showResetPinDialog by rememberSaveable { mutableStateOf(false) }
    var showTamperGuardDialog by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasParentOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasParentAccessibility by remember { mutableStateOf(GuardianAccessibilityService.isServiceEnabled(context)) }
    var hasParentDeviceAdmin by remember { mutableStateOf(DeviceAdminHelper.isAdminActive(context)) }

    fun refreshParentTamperPermissions() {
        hasParentOverlay = Settings.canDrawOverlays(context)
        hasParentAccessibility = GuardianAccessibilityService.isServiceEnabled(context)
        hasParentDeviceAdmin = DeviceAdminHelper.isAdminActive(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshParentTamperPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isParentTamperGuardReady = hasParentDeviceAdmin || hasParentAccessibility

    val snackbarHostState = remember { SnackbarHostState() }

    val displayName = uiState.parentNickname.ifBlank {
        uiState.parentEmail.substringBefore('@').ifBlank { "Parent" }
    }

    LaunchedEffect(uiState.statusBanner) {
        val msg = uiState.statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onDismissBanner()
    }

    val pagesToPreload = rememberPagerPreloadCount()
    val deviceLink = remember { DeviceLinkState() }
    // The choice is applied once the connecting screen covers the old device.
    val switchChild: (String) -> Unit = { id ->
        val target = uiState.pairedDevices.firstOrNull { it.policy.childDeviceId == id }
        if (target != null && id != uiState.selectedChildId) {
            deviceLink.show(DeviceLinkKind.SWITCH, target, previous = uiState.selectedChild)
        }
    }
    LaunchedEffect(uiState.justPairedChildId, uiState.pairedDevices) {
        val pairedId = uiState.justPairedChildId ?: return@LaunchedEffect
        val device = uiState.pairedDevices.firstOrNull { it.policy.childDeviceId == pairedId } ?: return@LaunchedEffect
        deviceLink.show(DeviceLinkKind.PAIRED, device)
        onPairedDeviceShown()
    }
    val currentSelectedChild = uiState.selectedChild
    val lastShownChild = remember(uiState.parentId) { mutableStateOf<ChildDeviceDashboardState?>(null) }
    val previousShownChild = lastShownChild.value
    val autoSwitchAfterUnlink = previousShownChild != null &&
        currentSelectedChild != null &&
        previousShownChild.policy.childDeviceId != currentSelectedChild.policy.childDeviceId &&
        uiState.pairedDevices.none { it.policy.childDeviceId == previousShownChild.policy.childDeviceId } &&
        uiState.justPairedChildId == null
    LaunchedEffect(uiState.selectedChildId, uiState.pairedDevices, uiState.justPairedChildId, uiState.parentId) {
        if (autoSwitchAfterUnlink && deviceLink.request == null) {
            deviceLink.show(DeviceLinkKind.UNLINK_SWITCH, currentSelectedChild, previous = previousShownChild)
        }
        lastShownChild.value = currentSelectedChild
    }
    val setupComplete = uiState.selectedChild?.policy?.childSetupComplete
    val lastSetup = remember { arrayOf<Pair<String, Boolean?>>("" to null) }
    LaunchedEffect(uiState.selectedChildId, setupComplete) {
        val (lastId, wasComplete) = lastSetup[0]
        lastSetup[0] = uiState.selectedChildId to setupComplete
        val child = uiState.selectedChild
        // The child just finished granting permissions while this device is open.
        if (child != null && lastId == uiState.selectedChildId && wasComplete == false && setupComplete == true &&
            deviceLink.request == null
        ) deviceLink.show(DeviceLinkKind.READY, child)
    }
    val bottomNavVisibility = rememberBottomBarScrollVisibilityState(
        nav = nav,
        resetKey = uiState.selectedChild?.policy?.childDeviceId
    )

    Scaffold(
        containerColor = MidnightSlate,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(modifier = Modifier.padding(12.dp)) { Text(data.visuals.message, color = MaterialTheme.colorScheme.inverseOnSurface) }
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars)
            .nestedScroll(bottomNavVisibility.nestedScrollConnection),
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MidnightSlate),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 6.dp)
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
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(onClick = onOpenProfileSheet)
                                .padding(vertical = 2.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularParentAvatar(
                                nickname = displayName,
                                avatarBase64 = uiState.parentAvatarBase64,
                                size = 46.dp
                            )
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Parent Console",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box {
                                HeaderIconButton(onClick = onOpenAlertsSheet) {
                                    Icon(
                                        imageVector = Icons.Outlined.Notifications,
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
                                HeaderIconButton(onClick = { showOverflowMenu = true }) {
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
                                        text = { Text("Profile") },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.AccountCircle, contentDescription = null)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenProfileSheet()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (uiState.pairedDevices.isNotEmpty()) {
                                                    "Devices (${uiState.pairedDevices.size})"
                                                } else {
                                                    "Devices"
                                                }
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Smartphone,
                                                contentDescription = null,
                                                tint = ElectricIndigo
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenAllDevicesSheet()
                                        }
                                    )
                                    if (uiState.selectedChild != null) {
                                        DropdownMenuItem(
                                            text = { Text("Unlink Selected Child") },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Outlined.DeleteOutline,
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
                                    if (uiState.pairedDevices.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("Disconnect All Before Uninstall") },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.LinkOff,
                                                    contentDescription = null,
                                                    tint = CrimsonAlert
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                showUnlinkAllConfirmDialog = true
                                            }
                                        )
                                    }
                                    if (onOpenPersonalUse != null) {
                                        DropdownMenuItem(
                                            text = { Text("For personal use") },
                                            onClick = {
                                                showOverflowMenu = false
                                                onOpenPersonalUse()
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Switch use mode") },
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
                ShieldGuardBottomNav(
                    selectedTab = nav.selectedTab,
                    selectTab = nav.selectTab,
                    visible = bottomNavVisibility.isVisible
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = innerPadding.calculateTopPadding(),
                    bottom = if (uiState.selectedChild == null) innerPadding.calculateBottomPadding() else 0.dp
                )
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
                val pageState = nav.holdWhileSliding(uiState, uiState.selectedChildId)
                val activeChild = pageState.selectedChild
                if (activeChild == null) {
                    EmptyPairedDevicesState(
                        catalogDevices = uiState.deviceCatalog,
                        onPairNow = onOpenPairSheet,
                        onRelinkCatalogDevice = onRelinkCatalogDevice,
                        onRemoveCatalogDevice = onRemoveCatalogDevice,
                        isTamperGuardReady = isParentTamperGuardReady,
                        onOpenTamperGuard = {
                            refreshParentTamperPermissions()
                            showTamperGuardDialog = true
                        },
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    HorizontalPager(
                        state = nav.pagerState,
                        beyondViewportPageCount = pagesToPreload,
                        key = { it },
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            val progress = deviceLink.reveal.value
                            if (progress != 1f) {
                                scaleX = 0.96f + 0.04f * progress
                                scaleY = scaleX
                            }
                        }
                    ) { page ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            when (page) {
                                0 -> OverviewTab(
                                    child = activeChild,
                                    allDevices = pageState.pairedDevices,
                                    sevenDayLogs = pageState.sevenDayLogs,
                                    onSelectChild = onSelectChild,
                                    onEditDevice = onOpenEditDevice,
                                    onOpenAllDevices = onOpenAllDevicesSheet,
                                    onToggleProtection = onToggleProtection,
                                    onRequestUnlinkDevice = { showUnlinkConfirmDialog = true },
                                    isOverviewVisible = { nav.isOverviewActive },
                                    bottomContentPadding = innerPadding.calculateBottomPadding(),
                                    loadHistory = { days -> onLoadHistory(activeChild.policy.childDeviceId, days) }
                                )
                                1 -> ControlsTab(
                                    child = activeChild,
                                    onToggleDeviceLock = { lock ->
                                        notifyIfChildProtectionOff(lock)
                                        onToggleDeviceLock(lock)
                                    },
                                    onToggleStudyMode = { enabled, apps ->
                                        notifyIfChildProtectionOff(enabled)
                                        onToggleStudyMode(enabled, apps)
                                    },
                                    onToggleYoutubeStudyMode = { enabled ->
                                        notifyIfChildProtectionOff(enabled)
                                        onToggleYoutubeStudyMode(enabled)
                                    },
                                    onToggleBrowserStudyMode = { enabled ->
                                        notifyIfChildProtectionOff(enabled)
                                        onToggleBrowserStudyMode(enabled)
                                    },
                                    onToggleCutAllSocialInternet = { cut, apps ->
                                        notifyIfChildProtectionOff(cut)
                                        onToggleCutAllSocialInternet(cut, apps)
                                    },
                                    onToggleSafeBrowsing = { enabled ->
                                        notifyIfChildProtectionOff(enabled)
                                        val policy = activeChild.policy
                                        val stillNeedsVpn = policy.cutAllSocialInternet ||
                                            policy.internetBlockedPackages.isNotEmpty() ||
                                            policy.blockSocialWeb ||
                                            policy.blockedDomains.isNotEmpty()
                                        onUpdateDnsShield(
                                            if (enabled) true else stillNeedsVpn,
                                            null,
                                            enabled
                                        )
                                    },
                                    onToggleDoomscrollGuard = onToggleDoomscrollGuard,
                                    onToggleRequirePinAfterBoot = onToggleRequirePinAfterBoot,
                                    onToggleBlockPowerMenu = onToggleBlockPowerMenu,
                                    onToggleAntiBypassGuard = onToggleAntiBypassGuard,
                                    isVpnReady = activeChild.presence.vpnReady ?: true,
                                    isParentTamperGuardReady = isParentTamperGuardReady,
                                    onOpenParentTamperGuard = {
                                        refreshParentTamperPermissions()
                                        showTamperGuardDialog = true
                                    },
                                    onToggleHideChildApp = { hide ->
                                        if (hide) {
                                            showHideAppConfirmDialog = true
                                        } else {
                                            onToggleHideChildApp(false, HideAppMode.VISIBLE)
                                        }
                                    },
                                    onOpenSchedules = onOpenSchedulesSheet,
                                    onSavePrayerReminders = { onSaveSchedules(activeChild.policy.schedules, it) },
                                    bottomContentPadding = innerPadding.calculateBottomPadding()
                                )
                                2 -> SocialControlTab(
                                    child = activeChild,
                                    onApplyReelsLimit = onApplyReelsLimit,
                                    onSetAppReelsLimit = onSetAppReelsLimit,
                                    onSetAppTimeLimit = { pkg, limit ->
                                        notifyIfChildProtectionOff(limit != null)
                                        onSetAppTimeLimit(pkg, limit)
                                    },
                                    onToggleAppLock = { pkg, blocked ->
                                        notifyIfChildProtectionOff(blocked)
                                        onToggleAppLock(pkg, blocked)
                                    },
                                    bottomContentPadding = innerPadding.calculateBottomPadding()
                                )
                                3 -> NetworkMonitorTab(
                                    child = activeChild,
                                    onToggleAppLock = { pkg, blocked ->
                                        notifyIfChildProtectionOff(blocked)
                                        onToggleAppLock(pkg, blocked)
                                    },
                                    onToggleInternetKillSwitch = onToggleInternetKillSwitch,
                                    onUpdateDnsShield = onUpdateDnsShield,
                                    onAddBlockedDomain = onAddBlockedDomain,
                                    onRemoveBlockedDomain = onRemoveBlockedDomain,
                                    isVpnReady = activeChild.presence.vpnReady ?: true,
                                    bottomContentPadding = innerPadding.calculateBottomPadding()
                                )
                            }
                        }
                    }
                }

                val liveNotice = uiState.activeLiveNotification
                LaunchedEffect(liveNotice) {
                    if (liveNotice != null) {
                        delay(6_000L)
                        onDismissLiveNotification()
                    }
                }
                AnimatedContent(
                    targetState = liveNotice,
                    contentKey = { notice ->
                        when (notice) {
                            is ParentLiveNotification.ExtendRequest -> notice.request.id
                            is ParentLiveNotification.AlertNotice -> notice.alert.timestamp
                            null -> null
                        }
                    },
                    transitionSpec = {
                        (slideInVertically(tween(270, easing = FastOutSlowInEasing)) { -it / 3 } +
                            fadeIn(tween(210))) togetherWith
                            (slideOutVertically(tween(190)) { -it / 3 } + fadeOut(tween(150)))
                    },
                    modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 14.dp, vertical = 8.dp),
                    label = "parentHeadsUp"
                ) { notice ->
                    if (notice != null) {
                        ParentLiveHeadsUpBanner(
                            notification = notice,
                            processingBonusRequestIds = uiState.processingBonusRequestIds,
                            onInspectRequest = onInspectExtendRequest,
                            onRespondRequest = onRespondToBonusRequest,
                            onOpenAlerts = onOpenAlertsSheet,
                            onDismiss = onDismissLiveNotification
                        )
                    }
                }
                AnimatedVisibility(
                    visible = pausedLockNotice != null && liveNotice == null,
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = SlateCard,
                        border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.45f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Outlined.Notifications, null, tint = ElectricIndigo, modifier = Modifier.size(20.dp))
                            Text(
                                text = pausedLockNotice.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    pausedLockNotice = null
                                    onToggleProtection(true)
                                }
                            ) {
                                Text("Turn on", fontWeight = FontWeight.Bold, color = ElectricIndigo)
                            }
                        }
                    }
                }
            }
        }
    }

    // Cover the dashboard until the connecting screen starts after pairing or when the active device is unlinked.
    if (uiState.pairedDevices.any { it.policy.childDeviceId == uiState.justPairedChildId } ||
        (autoSwitchAfterUnlink && deviceLink.request == null)
    ) {
        Box(Modifier.fillMaxSize().background(MidnightSlate))
    }
    DeviceLinkOverlay(deviceLink, uiState.selectedChildId) { request ->
        when (request.kind) {
            DeviceLinkKind.SWITCH -> onSelectChild(request.device.policy.childDeviceId)
            DeviceLinkKind.UNLINK_SWITCH -> nav.pagerState.scrollToPage(0)
            DeviceLinkKind.PAIRED -> nav.pagerState.scrollToPage(0)
            DeviceLinkKind.READY -> Unit
        }
    }

    if (uiState.showPairSheet) {
        val relinkLabel = uiState.pairingSession?.relinkDeviceName?.takeIf { it.isNotBlank() }
            ?: uiState.relinkTargetDevice?.deviceName.orEmpty()
        PairChildSheet(
            session = uiState.pairingSession,
            isGenerating = uiState.isGeneratingPairCode,
            errorMessage = uiState.pairingError,
            onRegenerate = onRegeneratePairCode,
            onDismiss = onClosePairSheet,
            relinkDeviceName = relinkLabel
        )
    }

    if (uiState.showProfileSheet) {
        ParentProfileSheet(
            currentNickname = displayName,
            currentAvatarBase64 = uiState.parentAvatarBase64,
            email = uiState.parentEmail,
            isSaving = uiState.isSavingProfile,
            onSave = onSaveProfile,
            onOpenResetPin = {
                onCloseProfileSheet()
                onClearPinResetError()
                showResetPinDialog = true
            },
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

    val schedulePolicy = uiState.selectedChild?.policy
    if (uiState.showSchedulesSheet && schedulePolicy != null) {
        SchedulesSheet(
            schedules = schedulePolicy.schedules,
            onSaveSchedules = { rules -> onSaveSchedules(rules, schedulePolicy.prayerReminders) },
            onDismiss = onCloseSchedulesSheet,
            childDeviceId = schedulePolicy.childDeviceId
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

    if (uiState.showAllDevicesSheet) {
        AllDevicesSheet(
            devices = uiState.pairedDevices,
            selectedChildId = uiState.selectedChildId,
            onSelectChild = switchChild,
            onEditDevice = onOpenEditDevice,
            onAddDevice = {
                onCloseAllDevicesSheet()
                onOpenPairSheet()
            },
            unlinkedDevices = uiState.deviceCatalog,
            onRelink = onRelinkCatalogDevice,
            onRemoveUnlinked = onRemoveCatalogDevice,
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

    if (showUnlinkAllConfirmDialog) {
        val count = uiState.pairedDevices.size
        AlertDialog(
            onDismissRequest = { showUnlinkAllConfirmDialog = false },
            containerColor = SlateCard,
            title = { Text("Disconnect All Child Devices?") },
            text = {
                Text(
                    "All paired child phones ($count) will immediately unlink, stop their ShieldGuard VPN connection, and return to pairing mode. Use this before uninstalling ShieldGuard from this Parent phone.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnlinkAllConfirmDialog = false
                        onUnlinkAllChildren()
                    }
                ) {
                    Text("Disconnect All", color = CrimsonAlert, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnlinkAllConfirmDialog = false }) {
                    Text("Cancel", color = TextPrimary)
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
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightSlate,
                        border = BorderStroke(
                            1.dp,
                            if (selectedHideMode == HideAppMode.STEALTH_CALCULATOR) IndigoSoft else SlateBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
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
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightSlate,
                        border = BorderStroke(
                            1.dp,
                            if (selectedHideMode == HideAppMode.HIDDEN_NO_ICON) IndigoSoft else SlateBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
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
        ParentPinRecoveryDialog(
            title = "Reset / Change Parent PIN",
            initialEmail = uiState.parentEmail,
            allowCurrentPinMode = true,
            isLoading = uiState.isResettingPin,
            isSendingResetEmail = uiState.isSendingResetEmail,
            resetEmailMessage = uiState.resetEmailMessage,
            remoteError = uiState.pinResetError,
            onClearRemoteError = onClearPinResetError,
            onDismiss = {
                onClearPinResetError()
                showResetPinDialog = false
            },
            onSubmitCurrentPin = { oldPin, newPin ->
                onChangePinWithCurrentPin(oldPin, newPin) {
                    showResetPinDialog = false
                }
            },
            onSubmitFingerprint = { newPin ->
                onResetPinWithFingerprint(newPin) {
                    showResetPinDialog = false
                }
            },
            onSubmitPassword = { accountEmail, password, newPin ->
                onResetPinWithPassword(accountEmail, password, newPin) {
                    showResetPinDialog = false
                }
            },
            onSendResetEmail = onSendPasswordResetEmail
        )
    }

    if (showTamperGuardDialog) {
        ParentTamperGuardDialog(
            hasOverlay = hasParentOverlay,
            hasAccessibility = hasParentAccessibility,
            hasDeviceAdmin = hasParentDeviceAdmin,
            pairedDeviceCount = uiState.pairedDevices.size,
            onDisconnectAllChildren = {
                showTamperGuardDialog = false
                showUnlinkAllConfirmDialog = true
            },
            onRefreshStatus = { refreshParentTamperPermissions() },
            onDismiss = { showTamperGuardDialog = false }
        )
    }
}

private enum class ParentAdminPinAction {
    DISABLE_ADMIN,
    DISABLE_ADMIN_AND_UNINSTALL
}

@Composable
private fun ParentTamperGuardDialog(
    hasOverlay: Boolean,
    hasAccessibility: Boolean,
    hasDeviceAdmin: Boolean,
    pairedDeviceCount: Int,
    onDisconnectAllChildren: () -> Unit,
    onRefreshStatus: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { AppPreferences(context) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onRefreshStatus()
        scope.launch {
            delay(180L)
            onRefreshStatus()
            delay(320L)
            onRefreshStatus()
        }
    }
    var pendingAdminAction by remember { mutableStateOf<ParentAdminPinAction?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var optimisticAdminOff by remember { mutableStateOf(false) }

    LaunchedEffect(hasDeviceAdmin) {
        if (!hasDeviceAdmin) {
            optimisticAdminOff = false
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            onRefreshStatus()
            delay(350L)
        }
    }

    val effectiveAdminActive = hasDeviceAdmin && !optimisticAdminOff
    val hasUninstallGuard = effectiveAdminActive || hasAccessibility

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Uninstall & Data Guard",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (hasUninstallGuard) EmeraldBg else AmberBg
                ) {
                    Text(
                        text = if (hasUninstallGuard) "Active" else "Off",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (hasUninstallGuard) EmeraldText else AmberWarn,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ParentGuardPermissionCard(
                    title = "Display Over Apps",
                    subtitle = "Instant PIN overlay",
                    icon = Icons.Rounded.Layers,
                    isGranted = hasOverlay,
                    onClick = {
                        if (hasOverlay) {
                            prefs.grantTamperBypass(60_000L)
                        }
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { launcher.launch(intent) }.onFailure { openParentAppInfo(context) }
                    }
                )

                ParentGuardPermissionCard(
                    title = "Device Admin Lock",
                    subtitle = "OS uninstall protection",
                    icon = Icons.Outlined.AdminPanelSettings,
                    isGranted = effectiveAdminActive,
                    onClick = {
                        if (effectiveAdminActive) {
                            pinError = null
                            pendingAdminAction = ParentAdminPinAction.DISABLE_ADMIN
                        } else {
                            optimisticAdminOff = false
                            runCatching {
                                launcher.launch(DeviceAdminHelper.createActivationIntent(context))
                            }
                        }
                    }
                )

                ParentGuardPermissionCard(
                    title = "Accessibility Guard",
                    subtitle = "Clear data & Settings lock",
                    icon = Icons.Rounded.AccessibilityNew,
                    isGranted = hasAccessibility,
                    onClick = {
                        if (hasAccessibility) {
                            prefs.grantTamperBypass(60_000L)
                        }
                        runCatching { launcher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                            .onFailure { openParentAppInfo(context) }
                    }
                )

                if (!hasAccessibility || effectiveAdminActive) {
                    OutlinedButton(
                        onClick = {
                            if (hasUninstallGuard) prefs.grantTamperBypass(60_000L)
                            openParentAppInfo(context)
                        },
                        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = AmberWarn,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Allow Restricted Settings",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = AmberWarn
                        )
                    }
                }

                if (effectiveAdminActive || hasAccessibility) {
                    OutlinedButton(
                        onClick = {
                            pinError = null
                            pendingAdminAction = ParentAdminPinAction.DISABLE_ADMIN_AND_UNINSTALL
                        },
                        border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricIndigo),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Uninstall with Parent PIN",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (pairedDeviceCount > 0) {
                    OutlinedButton(
                        onClick = onDisconnectAllChildren,
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonAlert),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Disconnect All ($pairedDeviceCount)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (hasUninstallGuard) EmeraldSafe else ElectricIndigo,
                    contentColor = Color.White
                )
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    )

    val action = pendingAdminAction
    if (action != null) {
        LockDialog(onDismissRequest = { pendingAdminAction = null }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                PinEntryPanel(
                    title = if (action == ParentAdminPinAction.DISABLE_ADMIN_AND_UNINSTALL) {
                        "Uninstall ShieldGuard"
                    } else {
                        "Turn OFF Device Admin"
                    },
                    subtitle = "Enter 4-digit Parent PIN to unlock.",
                    errorMessage = pinError,
                    requireManualSubmit = true,
                    submitButtonText = "Slide to Confirm",
                    onDismiss = { pendingAdminAction = null },
                    onPinInputChanged = { pinError = null },
                    onPinComplete = { enteredPin ->
                        val (pid, expectedHash) = prefs.resolveEffectiveParentAuthPair()
                        val valid = pid.isNotBlank() && expectedHash.isNotBlank() && PinHasher.verifyPin(enteredPin, pid, expectedHash)
                        if (!valid) {
                            pinError = "Incorrect 4-digit Parent PIN"
                        } else {
                            pinError = null
                            pendingAdminAction = null
                            optimisticAdminOff = true
                            prefs.grantTamperBypass(3 * 60_000L)
                            DeviceAdminHelper.removeActiveAdminIfEnabled(context)
                            onRefreshStatus()
                            scope.launch {
                                repeat(6) {
                                    delay(140L)
                                    onRefreshStatus()
                                }
                            }
                            if (action == ParentAdminPinAction.DISABLE_ADMIN_AND_UNINSTALL) {
                                onDismiss()
                                val uninstallIntent = Intent(
                                    Intent.ACTION_DELETE,
                                    Uri.parse("package:${context.packageName}")
                                )
                                runCatching { context.startActivity(uninstallIntent) }
                            }
                        }
                    }
                )
            }
        }
    }
}

/**
 * Holds the tab state without reading it, so a tab change redraws only the pieces that use it
 * (the bottom bar, the open page) and not the whole dashboard in the middle of the animation.
 */
@Stable
internal class DashboardPagerController(
    val pagerState: PagerState,
    selectedTabState: State<Int>,
    isOverviewActiveState: State<Boolean>,
    val selectTab: (Int) -> Unit
) {
    val selectedTab: Int by selectedTabState
    val isOverviewActive: Boolean by isOverviewActiveState

    /**
     * Returns [value], but keeps the previous one while tabs slide. The child phone reports every few seconds,
     * and rebuilding all four tabs in the middle of a slide makes it stutter. The latest value shows once it settles.
     */
    @Composable
    fun <T> holdWhileSliding(value: T, key: Any? = Unit): T {
        val shown = remember(key) { mutableStateOf(value) }
        val latest by rememberUpdatedState(value)
        LaunchedEffect(shown) {
            snapshotFlow { pagerState.isScrollInProgress }.collect { sliding -> if (!sliding) shown.value = latest }
        }
        // Not observed: a slide starting or ending must not rebuild the screen by itself.
        if (Snapshot.withoutReadObservation { pagerState.isScrollInProgress }) return shown.value
        SideEffect { shown.value = value }
        return value
    }
}

/** Builds the other tabs one at a time after the first is on screen, instead of all in one frame. */
@Composable
internal fun rememberPagerPreloadCount(): Int {
    var count by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        delay(450L)
        repeat(3) {
            count++
            delay(220L)
        }
    }
    return count
}

@Composable
internal fun rememberDashboardPagerController(): DashboardPagerController {
    val pagerState = rememberPagerState(pageCount = { 4 })
    var pendingClickTab by remember { mutableStateOf<Int?>(null) }
    // Watched here, not read while composing: reading it would rebuild the whole screen when a slide starts and ends.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }.collect { (scrolling, settledPage) ->
            if (!scrolling || settledPage == pendingClickTab) pendingClickTab = null
        }
    }
    val selectedTab = remember {
        derivedStateOf {
            pendingClickTab ?: if (pagerState.isScrollInProgress && pagerState.targetPage != pagerState.settledPage) {
                pagerState.targetPage
            } else {
                pagerState.currentPage
            }
        }
    }
    val isOverviewActive = remember {
        derivedStateOf { !pagerState.isScrollInProgress && pagerState.settledPage == 0 }
    }
    val navigationScope = rememberCoroutineScope()
    val selectTab: (Int) -> Unit = remember(pagerState, navigationScope) {
        { page ->
            if (page != pagerState.currentPage || pagerState.isScrollInProgress) {
                pendingClickTab = page
                navigationScope.launch {
                    pagerState.animateToDashboardTab(page)
                }
            }
        }
    }
    return remember(pagerState, selectTab) {
        DashboardPagerController(pagerState, selectedTab, isOverviewActive, selectTab)
    }
}

internal suspend fun PagerState.animateToDashboardTab(page: Int) {
    val distance = kotlin.math.abs(page - currentPage)
    animateScrollToPage(
        page = page,
        animationSpec = tween(
            durationMillis = 280 + 50 * (distance - 1).coerceAtLeast(0),
            easing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
        )
    )
}

private val ShieldGuardBottomNavHeight = 68.dp

@Stable
internal class BottomBarScrollVisibilityState(
    private val hideThresholdPx: Float,
    private val showThresholdPx: Float
) {
    var isVisible by mutableStateOf(true)
        private set

    private var accumulatedDeltaY = 0f

    fun show() {
        accumulatedDeltaY = 0f
        if (!isVisible) isVisible = true
    }

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            if (kotlin.math.abs(consumed.y) <= kotlin.math.abs(consumed.x)) {
                if (source == NestedScrollSource.UserInput &&
                    !isVisible &&
                    available.y > kotlin.math.abs(available.x) &&
                    available.y > 0f
                ) {
                    accumulateAndToggle(available.y)
                }
                return Offset.Zero
            }

            if (source == NestedScrollSource.UserInput ||
                (source == NestedScrollSource.SideEffect && kotlin.math.abs(consumed.y) >= 4f)
            ) {
                accumulateAndToggle(consumed.y)
            }
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            accumulatedDeltaY = 0f
            return Velocity.Zero
        }
    }

    private fun accumulateAndToggle(deltaY: Float) {
        if ((deltaY < 0f && accumulatedDeltaY > 0f) || (deltaY > 0f && accumulatedDeltaY < 0f)) {
            accumulatedDeltaY = 0f
        }
        accumulatedDeltaY += deltaY
        if (accumulatedDeltaY <= -hideThresholdPx) {
            if (isVisible) isVisible = false
            accumulatedDeltaY = 0f
        } else if (accumulatedDeltaY >= showThresholdPx) {
            if (!isVisible) isVisible = true
            accumulatedDeltaY = 0f
        }
    }
}

@Composable
internal fun rememberBottomBarScrollVisibilityState(
    nav: DashboardPagerController,
    resetKey: Any? = Unit
): BottomBarScrollVisibilityState {
    val density = LocalDensity.current
    val hideThresholdPx = with(density) { 12.dp.toPx() }
    val showThresholdPx = with(density) { 6.dp.toPx() }
    val state = remember(hideThresholdPx, showThresholdPx) {
        BottomBarScrollVisibilityState(
            hideThresholdPx = hideThresholdPx,
            showThresholdPx = showThresholdPx
        )
    }
    LaunchedEffect(nav, resetKey) {
        snapshotFlow { nav.selectedTab }.collect { state.show() }
    }
    return state
}

@Composable
internal fun ShieldGuardBottomNav(
    selectedTab: Int,
    selectTab: (Int) -> Unit,
    visible: Boolean = true,
    containerColor: Color = SlateCard,
    shadowElevation: Dp = 0.dp
) {
    val hideProgress by animateFloatAsState(
        targetValue = if (visible) 0f else 1f,
        animationSpec = tween(durationMillis = 220, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "bottomNavHideProgress"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ShieldGuardBottomNavHeight)
            .clipToBounds()
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = containerColor,
            shadowElevation = shadowElevation,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = size.height * hideProgress
                    alpha = if (hideProgress >= 0.995f) 0f else 1f - (hideProgress * 0.12f)
                }
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockedNavTabItem(
                        label = "Overview",
                        selectedIcon = Icons.Rounded.Home,
                        unselectedIcon = Icons.Outlined.Home,
                        selected = selectedTab == 0,
                        interactive = visible,
                        onClick = { selectTab(0) },
                        modifier = Modifier.weight(1f)
                    )
                    DockedNavTabItem(
                        label = "Controls",
                        selectedIcon = Icons.Rounded.GridView,
                        unselectedIcon = Icons.Outlined.GridView,
                        selected = selectedTab == 1,
                        interactive = visible,
                        onClick = { selectTab(1) },
                        modifier = Modifier.weight(1f)
                    )
                    DockedNavTabItem(
                        label = "Social & Reels",
                        selectedIcon = Icons.Rounded.PlayCircle,
                        unselectedIcon = Icons.Outlined.PlayCircle,
                        selected = selectedTab == 2,
                        interactive = visible,
                        onClick = { selectTab(2) },
                        modifier = Modifier.weight(1f)
                    )
                    DockedNavTabItem(
                        label = "Network & Data",
                        selectedIcon = Icons.Rounded.BarChart,
                        unselectedIcon = Icons.Outlined.BarChart,
                        selected = selectedTab == 3,
                        interactive = visible,
                        onClick = { selectTab(3) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DockedNavTabItem(
    label: String,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    selected: Boolean,
    interactive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // These animated values are only read while drawing, so a tab change does not rebuild the bar every frame.
    val contentTint = animateColorAsState(
        targetValue = if (selected) ElectricIndigo else TextSecondary,
        animationSpec = tween(180, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "dockedNavTint"
    )
    val pillColor = animateColorAsState(
        targetValue = if (selected) IndigoTintBg else IndigoTintBg.copy(alpha = 0f),
        animationSpec = tween(180),
        label = "dockedNavPill"
    )
    val iconScale = animateFloatAsState(
        targetValue = if (selected) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "dockedNavScale"
    )
    Box(
        modifier = modifier
            .fillMaxHeight()
            .then(if (interactive) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .drawBehind { drawRect(pillColor.value) }
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = rememberVectorPainter(if (selected) selectedIcon else unselectedIcon),
                    contentDescription = null,
                    tint = { contentTint.value },
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            scaleX = iconScale.value
                            scaleY = iconScale.value
                        }
                )
            }
            BasicText(
                text = label,
                style = LocalTextStyle.current.merge(
                    fontSize = 11.sp,
                    letterSpacing = (-0.3).sp,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
                ),
                color = { contentTint.value },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ParentGuardPermissionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isGranted: Boolean,
    onClick: () -> Unit
) {
    val iconTint = if (isGranted) EmeraldText else ElectricIndigo
    val iconBg = if (isGranted) EmeraldBg else IndigoTintBg
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SlateCard,
        border = BorderStroke(1.dp, if (isGranted) EmeraldSafe.copy(alpha = 0.45f) else SlateBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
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
                    .clip(RoundedCornerShape(13.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isGranted) Icons.Rounded.CheckCircle else icon,
                    contentDescription = null,
                    tint = iconTint,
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
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                thumbContent = {},
                checked = isGranted,
                onCheckedChange = { onClick() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = EmeraldSafe,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = SwitchOffTrack,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
    }
}

private fun openParentAppInfo(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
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
                    shape = RoundedCornerShape(22.dp),
                    color = SlateCard,
                    border = BorderStroke(1.dp, EmeraldSafe.copy(alpha = 0.28f)),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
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
                                    imageVector = Icons.Outlined.Timer,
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
                                    text = amountText,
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
                                shape = RoundedCornerShape(13.dp),
                                contentPadding = PaddingValues(vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Reject", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = { onRespondRequest(req, true) },
                                enabled = !isProcessing,
                                shape = RoundedCornerShape(13.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe, contentColor = Color.White),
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
                    shape = RoundedCornerShape(22.dp),
                    color = SlateCard,
                    border = BorderStroke(1.2.dp, AmberWarn.copy(alpha = 0.8f)),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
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
        deviceState?.policy?.effectiveReelsLimitForPackage(canonicalTarget) ?: 0
    } else {
        deviceState?.policy?.reelsLimit ?: 0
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
                                imageVector = Icons.Outlined.Timer,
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
                    shape = RoundedCornerShape(16.dp),
                    color = MidnightSlate,
                    border = BorderStroke(1.dp, SlateBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExtendInfoRow(
                            icon = Icons.Outlined.Smartphone,
                            label = "Device",
                            value = if (modelInfo.isNotBlank()) "$deviceName ($modelInfo)" else deviceName
                        )
                        ExtendInfoRow(
                            icon = Icons.Rounded.PlayCircle,
                            label = "App / Limit Scope",
                            value = appLabel
                        )
                        ExtendInfoRow(
                            icon = Icons.Outlined.Timer,
                            label = "Already Watched Today",
                            value = buildString {
                                append("Screen: ${Formatters.formatDurationMs(totalScreenTimeMs)}")
                                if (canonicalTarget.isNotBlank() && appUsageMs > 0L) {
                                    append(" • App: ${Formatters.formatDurationMs(appUsageMs)}")
                                }
                                if (request.requestType == BonusRequestType.REELS_EXTENSION) {
                                    if (limitCount > 0) {
                                        append(" • $watchedReels/$limitCount Reels")
                                    } else {
                                        append(" • $watchedReels Reels")
                                    }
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
                        shape = RoundedCornerShape(14.dp),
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
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reject", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { onRespond(true) },
                            enabled = !isProcessing,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe, contentColor = Color.White),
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
    catalogDevices: List<ChildDeviceCatalogEntry> = emptyList(),
    onPairNow: () -> Unit,
    onRelinkCatalogDevice: (ChildDeviceCatalogEntry) -> Unit = {},
    onRemoveCatalogDevice: (String) -> Unit = {},
    isTamperGuardReady: Boolean = false,
    onOpenTamperGuard: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GuardianCard(
            modifier = Modifier.fillMaxWidth(),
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
                    text = if (catalogDevices.isNotEmpty()) {
                        "No Active Child Devices"
                    } else {
                        "No Child Devices Paired Yet"
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (catalogDevices.isNotEmpty()) {
                        "Previously connected devices are saved below. Tap Re-link on any phone below or pair a new device."
                    } else {
                        "Generate a QR code or 6-digit code, then open ShieldGuard in Child Mode on the child's phone to link permanently."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                PrimaryButton(
                    onClick = onPairNow,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pair New Device (QR & Code)", fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenTamperGuard,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        1.dp,
                        (if (isTamperGuardReady) EmeraldSafe else AmberWarn).copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = if (isTamperGuardReady) EmeraldSafe else AmberWarn,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isTamperGuardReady) {
                            "Uninstall & Data PIN Guard Active"
                        } else {
                            "Enable Uninstall & Data PIN Guard"
                        },
                        color = if (isTamperGuardReady) EmeraldSafe else AmberWarn,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (catalogDevices.isNotEmpty()) {
            GuardianCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = SlateBorder
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Previously Linked Devices Catalog (${catalogDevices.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Re-link a previous phone to restore its device name, photo, and saved restrictions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    catalogDevices.forEach { entry ->
                        CatalogDeviceCard(
                            entry = entry,
                            onRelink = { onRelinkCatalogDevice(entry) },
                            onRemove = { onRemoveCatalogDevice(entry.childDeviceId) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
