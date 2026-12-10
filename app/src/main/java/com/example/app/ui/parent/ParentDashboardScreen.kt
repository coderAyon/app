package com.example.app.ui.parent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LinkOff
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
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import kotlin.math.absoluteValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.BonusRequestType
import com.example.app.domain.model.ChildDeviceCatalogEntry
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.PinHasher
import com.example.app.domain.model.ScheduleRule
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
    onToggleStudyMode: (Boolean, Set<String>?) -> Unit,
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
    onUnlinkAllChildren: () -> Unit = {},
    onRelinkCatalogDevice: (ChildDeviceCatalogEntry) -> Unit = {},
    onRemoveCatalogDevice: (String) -> Unit = {},
    onChangePinWithCurrentPin: (currentPin: String, newPin: String, onCompleted: () -> Unit) -> Unit = { _, _, _ -> },
    onResetPinWithPassword: (email: String, password: String, newPin: String, onCompleted: () -> Unit) -> Unit = { _, _, _, _ -> },
    onResetPinWithFingerprint: (newPin: String, onCompleted: () -> Unit) -> Unit = { _, _ -> },
    onSendPasswordResetEmail: (email: String) -> Unit = {},
    onClearPinResetError: () -> Unit = {},
    onDismissBanner: () -> Unit,
    onSwitchRole: () -> Unit,
    onSignOut: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showUnlinkConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showUnlinkAllConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showHideAppConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showResetPinDialog by rememberSaveable { mutableStateOf(false) }
    var showTamperGuardDialog by rememberSaveable { mutableStateOf(false) }
    var overviewReplayTick by remember { mutableIntStateOf(0) }
    var hadOpenOverlay by remember { mutableStateOf(false) }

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

    val anyOverlayOpen = uiState.showPairSheet ||
        uiState.showProfileSheet ||
        uiState.showAlertsSheet ||
        uiState.showSchedulesSheet ||
        uiState.showAllDevicesSheet ||
        uiState.editingChildDeviceId != null ||
        showResetPinDialog ||
        showTamperGuardDialog ||
        showUnlinkConfirmDialog ||
        showUnlinkAllConfirmDialog ||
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
            val activeChild = uiState.selectedChild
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
                androidx.compose.animation.AnimatedContent(
                    targetState = if (activeChild == null) 0 else selectedTab,
                    transitionSpec = {
                        val ease = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                        (fadeIn(tween(240, easing = ease)) +
                            slideInVertically(tween(240, easing = ease)) { it / 6 }) togetherWith
                            fadeOut(tween(130))
                    },
                    label = "dashboardHeaderTransition"
                ) { headerTab ->
                    Column(
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 10.dp)
                    ) {
                        when (headerTab) {
                            1 -> {
                                val childPolicy = activeChild?.policy
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Social & Reels",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "${childPolicy?.deviceName ?: "Child"} • Limits & app controls",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val customRulesCount = childPolicy?.perAppReelsLimits?.size ?: 0
                                    val blockedAppsCount = childPolicy?.blockedPackages?.size ?: 0
                                    val badgeText = when {
                                        childPolicy?.isEffectiveProtectionOn() == false -> "Paused"
                                        customRulesCount > 0 -> "$customRulesCount Custom"
                                        blockedAppsCount > 0 -> "$blockedAppsCount Blocked"
                                        childPolicy?.hasGlobalReelsLimit() == true -> "${childPolicy.reelsLimit} Cap"
                                        else -> "Active"
                                    }
                                    val badgeColor = if (childPolicy?.isEffectiveProtectionOn() == false) AmberWarn else IndigoSoft
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = badgeColor.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = badgeColor,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }

                            2 -> {
                                val childPolicy = activeChild?.policy
                                val dnsOn = childPolicy?.dnsFilterEnabled == true
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Network & Data",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "${childPolicy?.deviceName ?: "Child"} • Data & safe browsing",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val shieldColor = if (dnsOn) EmeraldSafe else TextSecondary
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = shieldColor.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, shieldColor.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = if (dnsOn) "DNS Shield ON" else "DNS Off",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = shieldColor,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }

                            else -> {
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
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            if (isParentTamperGuardReady) {
                                                                "Uninstall & Data Guard (Active)"
                                                            } else {
                                                                "Enable Uninstall & Data Guard"
                                                            }
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Rounded.VerifiedUser,
                                                            contentDescription = null,
                                                            tint = if (isParentTamperGuardReady) EmeraldSafe else AmberWarn
                                                        )
                                                    },
                                                    onClick = {
                                                        showOverflowMenu = false
                                                        refreshParentTamperPermissions()
                                                        showTamperGuardDialog = true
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
                                                if (uiState.deviceCatalog.isNotEmpty() || uiState.pairedDevices.isNotEmpty()) {
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                if (uiState.deviceCatalog.isNotEmpty()) {
                                                                    "All & Saved Catalog (${uiState.deviceCatalog.size})"
                                                                } else {
                                                                    "All Paired Devices"
                                                                }
                                                            )
                                                        },
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Smartphone,
                                                                contentDescription = null,
                                                                tint = IndigoSoft
                                                            )
                                                        },
                                                        onClick = {
                                                            showOverflowMenu = false
                                                            onOpenAllDevicesSheet()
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
                    val pagerState = rememberPagerState(
                        initialPage = selectedTab.coerceIn(0, 2),
                        pageCount = { 3 }
                    )
                    LaunchedEffect(pagerState.settledPage) {
                        if (selectedTab != pagerState.settledPage) {
                            selectedTab = pagerState.settledPage
                        }
                    }
                    LaunchedEffect(selectedTab) {
                        val targetPage = selectedTab.coerceIn(0, 2)
                        if (pagerState.currentPage != targetPage) {
                            pagerState.animateScrollToPage(
                                page = targetPage,
                                animationSpec = spring(
                                    dampingRatio = 0.88f,
                                    stiffness = 360f
                                )
                            )
                        }
                    }
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = 2,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                            .absoluteValue
                            .coerceIn(0f, 1f)
                        val pageAlpha = 1f - (0.28f * pageOffset)
                        val pageScale = 1f - (0.038f * pageOffset)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha = pageAlpha
                                    scaleX = pageScale
                                    scaleY = pageScale
                                }
                        ) {
                            when (page) {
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
                                    isParentTamperGuardReady = isParentTamperGuardReady,
                                    onOpenParentTamperGuard = {
                                        refreshParentTamperPermissions()
                                        showTamperGuardDialog = true
                                    },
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

    if (uiState.showAllDevicesSheet && (uiState.pairedDevices.isNotEmpty() || uiState.deviceCatalog.isNotEmpty())) {
        AllDevicesSheet(
            devices = uiState.pairedDevices,
            selectedChildId = uiState.selectedChildId,
            onSelectChild = onSelectChild,
            onEditDevice = onOpenEditDevice,
            onDismiss = onCloseAllDevicesSheet,
            catalogDevices = uiState.deviceCatalog,
            onRelinkCatalogDevice = onRelinkCatalogDevice,
            onRemoveCatalogDevice = onRemoveCatalogDevice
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
    val prefs = remember(context) { AppPreferences(context) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onRefreshStatus()
    }
    var pendingAdminAction by remember { mutableStateOf<ParentAdminPinAction?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    val hasUninstallGuard = hasDeviceAdmin || hasAccessibility
    val hasFullDataAndUninstallGuard = hasAccessibility && hasOverlay

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        title = { Text("Uninstall & Clear Data Guard") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = when {
                        hasFullDataAndUninstallGuard ->
                            "Full PIN protection is active. Clearing app data or uninstalling requires your 4-digit Parent PIN."
                        hasDeviceAdmin && hasOverlay ->
                            "Uninstall PIN Lock is active via Device Admin + Overlay. Tap Device Admin or the Uninstall button below to turn it OFF anytime with Parent PIN."
                        hasAccessibility ->
                            "Accessibility PIN Guard is active (locks Uninstall & Clear Data). Allow Display Over Other Apps (1) for instant overlay lock."
                        hasDeviceAdmin ->
                            "Device Admin Uninstall Lock is active. Tap option 2 or the Uninstall button below with Parent PIN if Android restricts Settings."
                        else ->
                            "Allow Display Over Other Apps + Device Admin Uninstall Lock below so uninstalling requires your 4-digit Parent PIN (you can deactivate it here anytime with PIN)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasUninstallGuard) EmeraldSafe else TextSecondary
                )

                ParentGuardPermissionCard(
                    title = "1. Display Over Other Apps (Recommended)",
                    subtitle = "Shows the Parent PIN lock immediately over Settings & Uninstall prompts.",
                    icon = Icons.Rounded.Layers,
                    isGranted = hasOverlay,
                    onClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { launcher.launch(intent) }.onFailure { openParentAppInfo(context) }
                    }
                )

                ParentGuardPermissionCard(
                    title = "2. Device Admin Uninstall Lock",
                    subtitle = if (hasDeviceAdmin) {
                        "Active — Tap here with Parent PIN to turn OFF (even if Android Settings shows restricted)."
                    } else {
                        "Locks uninstall at OS level. Can be turned OFF here anytime with Parent PIN."
                    },
                    icon = Icons.Rounded.AdminPanelSettings,
                    isGranted = hasDeviceAdmin,
                    allowClickWhenGranted = true,
                    grantedActionText = "Turn OFF",
                    onClick = {
                        if (hasDeviceAdmin) {
                            pinError = null
                            pendingAdminAction = ParentAdminPinAction.DISABLE_ADMIN
                        } else {
                            runCatching {
                                launcher.launch(DeviceAdminHelper.createActivationIntent(context))
                            }
                        }
                    }
                )

                ParentGuardPermissionCard(
                    title = "3. Accessibility PIN Guard (Optional Clear Data)",
                    subtitle = "Also guards in-Settings Clear Data & App List actions. Android 13+ sideloads may require Restricted Settings.",
                    icon = Icons.Rounded.AccessibilityNew,
                    isGranted = hasAccessibility,
                    onClick = {
                        runCatching { launcher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                            .onFailure { openParentAppInfo(context) }
                    }
                )

                if (!hasAccessibility || hasDeviceAdmin) {
                    OutlinedButton(
                        onClick = { openParentAppInfo(context) },
                        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(10.dp),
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
                            text = "App Info ⋮ -> Allow Restricted Settings",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberWarn
                        )
                    }
                }

                if (hasDeviceAdmin || hasAccessibility) {
                    OutlinedButton(
                        onClick = {
                            pinError = null
                            pendingAdminAction = ParentAdminPinAction.DISABLE_ADMIN_AND_UNINSTALL
                        },
                        border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = IndigoSoft),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Turn OFF Admin & Uninstall (Parent PIN)",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                if (pairedDeviceCount > 0) {
                    OutlinedButton(
                        onClick = onDisconnectAllChildren,
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonAlert),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Disconnect All ($pairedDeviceCount) Before Uninstall",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (hasUninstallGuard) EmeraldSafe else ElectricIndigo
                )
            ) {
                Text(if (hasUninstallGuard) "Done" else "Close", fontWeight = FontWeight.Bold)
            }
        }
    )

    val action = pendingAdminAction
    if (action != null) {
        Dialog(
            onDismissRequest = { pendingAdminAction = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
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
                    subtitle = "Enter your 4-digit Parent PIN to unlock.",
                    errorMessage = pinError,
                    requireManualSubmit = true,
                    submitButtonText = "Slide to Confirm",
                    onDismiss = { pendingAdminAction = null },
                    onPinInputChanged = { pinError = null },
                    onPinComplete = { enteredPin ->
                        val (pid, expectedHash) = prefs.resolveEffectiveParentAuthPair()
                        val valid = expectedHash.isBlank() || PinHasher.verifyPin(enteredPin, pid, expectedHash)
                        if (!valid) {
                            pinError = "Incorrect 4-digit Parent PIN"
                        } else {
                            pinError = null
                            pendingAdminAction = null
                            prefs.grantTamperBypass(3 * 60_000L)
                            DeviceAdminHelper.removeActiveAdminIfEnabled(context)
                            onRefreshStatus()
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

@Composable
private fun ParentGuardPermissionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isGranted: Boolean,
    allowClickWhenGranted: Boolean = false,
    grantedActionText: String = "Active",
    onClick: () -> Unit
) {
    val accent = if (isGranted) EmeraldSafe else ElectricIndigo
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isGranted) EmeraldBg.copy(alpha = 0.3f) else MidnightSlate,
        border = BorderStroke(1.dp, accent.copy(alpha = if (isGranted) 0.55f else 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !isGranted || allowClickWhenGranted, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isGranted) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = if (isGranted) EmeraldSafe else IndigoSoft,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Text(
                text = if (isGranted) grantedActionText else "Allow",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (isGranted) EmeraldSafe else IndigoSoft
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
                    Text("Pair New Device (QR & Code)", fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenTamperGuard,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        (if (isTamperGuardReady) EmeraldSafe else AmberWarn).copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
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
