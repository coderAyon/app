package com.example.app.ui.child

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.app.R
import com.example.app.domain.model.ChildPermissionType
import com.example.app.domain.model.PermissionCheckItem
import com.example.app.service.admin.DeviceAdminHelper
import com.example.app.ui.components.CircularParentAvatar
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.PermissionStatusBadge
import com.example.app.ui.components.SlideActionBar
import com.example.app.ui.components.notificationAccessIntent
import com.example.app.ui.components.openProtectionAccessibilitySettings
import com.example.app.ui.components.protectionAppInfoIntent
import com.example.app.ui.components.restrictedSettingsSteps
import com.example.app.ui.components.usageAccessIntent
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChildSetupWizardScreen(
    uiState: ChildUiState,
    onRefreshPermissions: () -> Unit,
    onCompleteSetup: () -> Unit,
    onPairedRevealFinished: () -> Unit = {},
    showBackToProtection: Boolean = false,
    onBackToProtection: (() -> Boolean)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val activityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onRefreshPermissions()
    }

    val vpnLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onRefreshPermissions()
    }

    fun launchPermission(type: ChildPermissionType) {
        when (type) {
            ChildPermissionType.DEVICE_ADMIN -> {
                runCatching {
                    activityLauncher.launch(DeviceAdminHelper.createActivationIntent(context))
                }.onFailure { openAppInfoSettings(context) }
            }
            ChildPermissionType.ACCESSIBILITY -> {
                openProtectionAccessibilitySettings(context) { activityLauncher.launch(it) }
            }
            ChildPermissionType.USAGE_ACCESS -> {
                runCatching {
                    activityLauncher.launch(usageAccessIntent(context))
                }.onFailure {
                    runCatching { activityLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                        .onFailure { openAppInfoSettings(context) }
                }
            }
            ChildPermissionType.OVERLAY -> {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
                runCatching { activityLauncher.launch(intent) }.onFailure {
                    runCatching {
                        activityLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                    }.onFailure { openAppInfoSettings(context) }
                }
            }
            ChildPermissionType.VPN -> {
                val prepareIntent = runCatching { VpnService.prepare(context) }.getOrNull()
                if (prepareIntent != null) {
                    runCatching { vpnLauncher.launch(prepareIntent) }
                        .onFailure { openAppInfoSettings(context) }
                } else {
                    onRefreshPermissions()
                }
            }
            ChildPermissionType.BATTERY_OPTIMIZATION -> {
                launchBatteryOptimizationIntent(context) { intent ->
                    activityLauncher.launch(intent)
                }
            }
            ChildPermissionType.NOTIFICATIONS -> {
                runCatching {
                    activityLauncher.launch(notificationAccessIntent(context))
                }.onFailure {
                    runCatching { activityLauncher.launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                        .onFailure { openAppInfoSettings(context) }
                }
            }
        }
    }

    AnimatedContent(
        targetState = uiState.justPairedRevealPending && !showBackToProtection,
        transitionSpec = {
            (fadeIn(tween(380)) + slideInVertically(tween(380)) { it / 16 }) togetherWith
                fadeOut(tween(260))
        },
        label = "pairingRevealToWizard"
    ) { showRevealScreen ->
        if (showRevealScreen) {
            PairingSuccessRevealStage(
                deviceName = uiState.deviceName,
                parentNickname = uiState.parentNickname.ifBlank { "Parent" },
                parentAvatarBase64 = uiState.parentAvatarBase64,
                onRevealFinished = onPairedRevealFinished
            )
        } else {
            val allowedPermissions = remember(uiState.permissions) {
                uiState.permissions.filter { it.isGranted }
            }
            val grantedSetNow = remember(allowedPermissions) {
                allowedPermissions.map { it.type }.toSet()
            }

            // Track newly granted permissions briefly so they fill to 100% green before sliding out.
            var previousGrantedTypes by remember { mutableStateOf(grantedSetNow) }
            var settlingGrantedTypes by remember { mutableStateOf<Set<ChildPermissionType>>(emptySet()) }
            LaunchedEffect(grantedSetNow) {
                val newlyGranted = grantedSetNow - previousGrantedTypes
                previousGrantedTypes = grantedSetNow
                if (newlyGranted.isNotEmpty()) {
                    settlingGrantedTypes = settlingGrantedTypes + newlyGranted
                    delay(620L)
                    settlingGrantedTypes = settlingGrantedTypes - newlyGranted
                }
            }

            val visiblePendingPermissions = remember(uiState.permissions, settlingGrantedTypes) {
                uiState.permissions.filter { !it.isGranted || it.type in settlingGrantedTypes }
            }

            // Protection starts only after the parent/user drags the Slide-to-Activate bar below.

            // Staggered one-by-one reveal when entering checklist after pairing animation.
            var revealedSlots by remember(uiState.childDeviceId) { mutableIntStateOf(0) }
            LaunchedEffect(visiblePendingPermissions.size, showRevealScreen) {
                if (revealedSlots < visiblePendingPermissions.size) {
                    for (slot in (revealedSlots + 1)..visiblePendingPermissions.size) {
                        delay(115L)
                        revealedSlots = slot
                    }
                }
            }

            var showOverflowMenu by remember { mutableStateOf(false) }
            var showAllowedSheet by rememberSaveable { mutableStateOf(false) }
            var showRestrictedHelpDialog by rememberSaveable { mutableStateOf(false) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(MidnightSlate, MidnightDeep)))
                    .safeDrawingPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                    // Header row with title + 3-dot Allowed Permissions menu
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (showBackToProtection && onBackToProtection != null) {
                                IconButton(onClick = { onBackToProtection() }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back",
                                        tint = TextPrimary
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "Protection Permissions",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = if (visiblePendingPermissions.isEmpty()) {
                                        "All permissions allowed & stored"
                                    } else {
                                        "Hold or tap each item to fill & enable"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = EmeraldBg.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, EmeraldSafe.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { showAllowedSheet = true }
                            ) {
                                Text(
                                    text = "${allowedPermissions.size}/${uiState.permissions.size}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = EmeraldSafe,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }

                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Setup Menu",
                                        tint = TextPrimary
                                    )
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text("Allowed Permissions (${allowedPermissions.size})")
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.VerifiedUser,
                                                contentDescription = null,
                                                tint = EmeraldSafe
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            showAllowedSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Allow Restricted Settings") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Info,
                                                contentDescription = null,
                                                tint = AmberWarn
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            openAppInfoSettings(context)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Smooth Animated Progress Card
                    GuardianCard(borderColor = ElectricIndigo.copy(alpha = 0.45f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Setup Progress",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${uiState.grantedCount} / ${uiState.permissions.size} Allowed",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = if (uiState.allMandatoryGranted) EmeraldSafe else IndigoSoft
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        val targetProgress = if (uiState.permissions.isEmpty()) 0f
                        else uiState.grantedCount.toFloat() / uiState.permissions.size.toFloat()
                        val animatedProgress by animateFloatAsState(
                            targetValue = targetProgress,
                            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                            label = "setupProgressFill"
                        )
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            color = if (uiState.allMandatoryGranted) EmeraldSafe else ElectricIndigo,
                            trackColor = SlateBorder.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }

                    val accessibilityStillPending = uiState.permissions.any {
                        it.type == ChildPermissionType.ACCESSIBILITY && !it.isGranted
                    }
                    AnimatedVisibility(visible = accessibilityStillPending) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AmberBg.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { showRestrictedHelpDialog = !showRestrictedHelpDialog }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = AmberWarn,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Accessibility switch grey or blocked?",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = if (showRestrictedHelpDialog) "Hide" else "Guide",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AmberWarn
                                    )
                                }
                                AnimatedVisibility(visible = showRestrictedHelpDialog) {
                                    Column(modifier = Modifier.padding(top = 8.dp)) {
                                        Text(
                                            text = restrictedSettingsSteps(stringResource(R.string.accessibility_service_label)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        OutlinedButton(
                                            onClick = { openAppInfoSettings(context) },
                                            shape = RoundedCornerShape(13.dp),
                                            border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.65f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "Open App Info",
                                                color = AmberWarn,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Pending permissions appear one-by-one and animate away when granted
                    uiState.permissions.forEachIndexed { originalIdx, item ->
                        key(item.type) {
                            val isSettlingGranted = item.type in settlingGrantedTypes
                            val shouldShowPending = !item.isGranted || isSettlingGranted
                            val visiblePos = visiblePendingPermissions.indexOfFirst { it.type == item.type }
                            val isRevealed = isSettlingGranted || (visiblePos in 0 until revealedSlots)

                            AnimatedVisibility(
                                visible = shouldShowPending && isRevealed,
                                enter = fadeIn(tween(340)) +
                                    slideInVertically(tween(340)) { it / 2 } +
                                    scaleIn(initialScale = 0.94f, animationSpec = tween(320)),
                                exit = fadeOut(tween(320)) +
                                    slideOutHorizontally(tween(340)) { it / 3 } +
                                    shrinkVertically(tween(340))
                            ) {
                                HoldToFillPermissionCard(
                                    item = item,
                                    displayIndex = if (visiblePos >= 0) visiblePos + 1 else originalIdx + 1,
                                    forceFullBar = isSettlingGranted,
                                    onTriggerLaunch = { launchPermission(item.type) }
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = visiblePendingPermissions.isEmpty() && uiState.allMandatoryGranted,
                        enter = fadeIn(tween(380)) + expandVertically(tween(380)) + scaleIn(initialScale = 0.95f)
                    ) {
                        GuardianCard(
                            borderColor = EmeraldSafe.copy(alpha = 0.65f),
                            containerColor = EmeraldBg.copy(alpha = 0.35f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(EmeraldSafe.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldSafe,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "All Permissions Allowed!",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = if (showBackToProtection) {
                                            "${allowedPermissions.size} permissions saved inside ⋮ Allowed Permissions"
                                        } else {
                                            "Slide right below to activate protection."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    }
                    // Always at the bottom of the screen, whatever the list above does.
                    val remainingCoreCount = visiblePendingPermissions.count { it.isMandatory }
                    if (showBackToProtection && onBackToProtection != null) {
                        Button(
                            onClick = { onBackToProtection() },
                            enabled = uiState.allMandatoryGranted,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldSafe,
                                contentColor = Color.White,
                                disabledContainerColor = SlateCard
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (uiState.allMandatoryGranted) {
                                    "Return to Active Protection"
                                } else {
                                    "Allow $remainingCoreCount Remaining Core Permission(s)"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        var isSlideActivated by remember(uiState.childDeviceId) { mutableStateOf(false) }
                        SlideActionBar(
                            canSlide = uiState.allMandatoryGranted && !isSlideActivated,
                            isCompleted = isSlideActivated,
                            readyText = "Slide to Activate Protection",
                            lockedText = if (remainingCoreCount > 0) {
                                "Allow $remainingCoreCount Core Permission(s) First"
                            } else {
                                "Allow Required Permissions First"
                            },
                            completedText = "Protection Activated!",
                            onCompleted = {
                                isSlideActivated = true
                                onCompleteSetup()
                            }
                        )
                    }

                }
            }

            if (showAllowedSheet) {
                val allowedSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showAllowedSheet = false },
                    sheetState = allowedSheetState,
                    containerColor = SlateCard
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                            .padding(bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Allowed Permissions",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                            Text(
                                text = "${allowedPermissions.size} Active",
                                style = MaterialTheme.typography.labelLarge,
                                color = EmeraldSafe
                            )
                        }
                        Text(
                            text = "Permissions you grant automatically move here so your main checklist stays clean.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        if (allowedPermissions.isEmpty()) {
                            GuardianCard {
                                Text(
                                    text = "No permissions allowed yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Hold or tap any permission card in the setup list to grant access.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        } else {
                            allowedPermissions.forEach { grantedItem ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = SlateCard,
                                    border = BorderStroke(1.dp, EmeraldSafe.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            showAllowedSheet = false
                                            launchPermission(grantedItem.type)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(EmeraldSafe.copy(alpha = 0.16f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = permissionIcon(grantedItem.type),
                                                contentDescription = null,
                                                tint = EmeraldSafe,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = grantedItem.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = TextPrimary
                                            )
                                            Text(
                                                text = "Allowed • Tap to inspect settings",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary
                                            )
                                        }
                                        PermissionStatusBadge(isGranted = true)
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PairingSuccessRevealStage(
    deviceName: String,
    parentNickname: String,
    parentAvatarBase64: String,
    onRevealFinished: () -> Unit
) {
    val scaleAnim = remember { Animatable(0.45f) }
    val barFillAnim = remember { Animatable(0f) }
    val transition = rememberInfiniteTransition(label = "revealAura")
    val ringScale by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "revealRing"
    )

    LaunchedEffect(Unit) {
        launch {
            scaleAnim.animateTo(1f, animationSpec = spring(dampingRatio = 0.52f, stiffness = 260f))
        }
        barFillAnim.animateTo(1f, animationSpec = tween(durationMillis = 1750, easing = FastOutSlowInEasing))
        delay(220L)
        onRevealFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(EmeraldSafe.copy(alpha = 0.18f), MidnightSlate, MidnightDeep)
                )
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(160.dp)
                    .scale(scaleAnim.value),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .scale(ringScale)
                        .clip(CircleShape)
                        .background(EmeraldSafe.copy(alpha = 0.12f))
                )
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(ElectricIndigo.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = EmeraldSafe,
                        modifier = Modifier.size(46.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = EmeraldBg.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, EmeraldSafe.copy(alpha = 0.55f))
            ) {
                Text(
                    text = "PAIRING CONFIRMED",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldSafe,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                )
            }

            Text(
                text = "Connected with $parentNickname",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )

            Surface(
                shape = RoundedCornerShape(50),
                color = SlateCard,
                border = BorderStroke(1.dp, SlateBorder)
            ) {
                Row(
                    modifier = Modifier.padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularParentAvatar(
                        nickname = parentNickname,
                        avatarBase64 = parentAvatarBase64,
                        size = 34.dp
                    )
                    Text(
                        text = "$deviceName linked",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            LinearProgressIndicator(
                progress = { barFillAnim.value },
                color = EmeraldSafe,
                trackColor = SlateBorder.copy(alpha = 0.5f),
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
            )
            Text(
                text = "Preparing protection steps...",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun HoldToFillPermissionCard(
    item: PermissionCheckItem,
    displayIndex: Int,
    forceFullBar: Boolean,
    onTriggerLaunch: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val fillAnim = remember { Animatable(if (forceFullBar || item.isGranted) 1f else 0f) }
    var isHolding by remember { mutableStateOf(false) }
    var launchCoolingDown by remember { mutableStateOf(false) }

    LaunchedEffect(forceFullBar, item.isGranted) {
        if (forceFullBar || item.isGranted) {
            fillAnim.animateTo(1f, animationSpec = tween(380, easing = FastOutSlowInEasing))
        }
    }

    val fillRatio = fillAnim.value.coerceIn(0f, 1f)
    val borderTint = when {
        forceFullBar || item.isGranted -> EmeraldSafe.copy(alpha = 0.8f)
        fillRatio > 0.05f -> IndigoSoft.copy(alpha = 0.75f)
        else -> SlateBorder
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .pointerInput(item.type, item.isGranted, forceFullBar, launchCoolingDown) {
                if (item.isGranted || forceFullBar || launchCoolingDown) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isHolding = true
                    var triggeredThisGesture = false
                    val chargeJob = scope.launch {
                        fillAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 520, easing = LinearEasing)
                        )
                        if (isHolding && !triggeredThisGesture && !launchCoolingDown) {
                            triggeredThisGesture = true
                            launchCoolingDown = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            isHolding = false
                            onTriggerLaunch()
                            delay(450L)
                            fillAnim.snapTo(0f)
                            launchCoolingDown = false
                        }
                    }
                    val up = waitForUpOrCancellation()
                    isHolding = false
                    if (up != null && !triggeredThisGesture && !launchCoolingDown) {
                        triggeredThisGesture = true
                        launchCoolingDown = true
                        chargeJob.cancel()
                        scope.launch {
                            fillAnim.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                            )
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTriggerLaunch()
                            delay(450L)
                            fillAnim.snapTo(0f)
                            launchCoolingDown = false
                        }
                    } else if (up == null && fillAnim.value < 0.99f) {
                        chargeJob.cancel()
                        scope.launch {
                            fillAnim.animateTo(0f, animationSpec = tween(180))
                        }
                    }
                }
            },
        shape = RoundedCornerShape(18.dp),
        color = SlateCard,
        border = BorderStroke(1.dp, borderTint)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Animated full-height charging/loading bar sweep across the card
            if (fillRatio > 0.01f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fillRatio)
                            .background(
                                Brush.horizontalGradient(
                                    colors = if (forceFullBar || item.isGranted) {
                                        listOf(
                                            EmeraldSafe.copy(alpha = 0.28f),
                                            EmeraldSafe.copy(alpha = 0.44f)
                                        )
                                    } else {
                                        listOf(
                                            ElectricIndigo.copy(alpha = 0.25f),
                                            EmeraldSafe.copy(alpha = 0.38f)
                                        )
                                    }
                                )
                            )
                    )
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                (if (forceFullBar || item.isGranted) EmeraldSafe else ElectricIndigo)
                                    .copy(alpha = 0.18f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (forceFullBar || item.isGranted) {
                                Icons.Rounded.CheckCircle
                            } else {
                                permissionIcon(item.type)
                            },
                            contentDescription = null,
                            tint = if (forceFullBar || item.isGranted) EmeraldSafe else IndigoSoft,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "$displayIndex. ${item.title}",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (forceFullBar || item.isGranted) {
                        PermissionStatusBadge(isGranted = true)
                    } else {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = ElectricIndigo.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, IndigoSoft.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TouchApp,
                                    contentDescription = null,
                                    tint = IndigoSoft,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (isHolding) "Filling..." else "Hold / Allow",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = IndigoSoft
                                )
                            }
                        }
                    }
                }

                // Sleek bottom progress bar edge filling left-to-right on hold / tap / grant
                LinearProgressIndicator(
                    progress = { fillRatio },
                    color = if (forceFullBar || item.isGranted) EmeraldSafe else IndigoSoft,
                    trackColor = SlateBorder.copy(alpha = 0.25f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }
        }
    }
}

private fun permissionIcon(type: ChildPermissionType) = when (type) {
    ChildPermissionType.DEVICE_ADMIN -> Icons.Outlined.AdminPanelSettings
    ChildPermissionType.ACCESSIBILITY -> Icons.Rounded.AccessibilityNew
    ChildPermissionType.USAGE_ACCESS -> Icons.Rounded.QueryStats
    ChildPermissionType.OVERLAY -> Icons.Rounded.Layers
    ChildPermissionType.VPN -> Icons.Rounded.VpnLock
    ChildPermissionType.BATTERY_OPTIMIZATION -> Icons.Rounded.BatteryChargingFull
    ChildPermissionType.NOTIFICATIONS -> Icons.Rounded.NotificationsOff
}

private fun openAppInfoSettings(context: Context) {
    val intent = protectionAppInfoIntent(context).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

@SuppressLint("BatteryLife")
private fun launchBatteryOptimizationIntent(
    context: Context,
    launch: (Intent) -> Unit
) {
    val direct = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    )
    runCatching { launch(direct) }.onFailure {
        runCatching { launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            .onFailure { openAppInfoSettings(context) }
    }
}
