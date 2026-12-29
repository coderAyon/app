package com.example.app.ui.personal

import android.os.PowerManager
import com.example.app.domain.model.ScheduleRule
import com.example.app.domain.model.PrayerReminderSettings
import com.example.app.ui.components.appSwitchColors
import com.example.app.ui.components.CardSurface
import com.example.app.ui.components.HeaderIconButton
import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.PolicyEntity
import com.example.app.di.AppContainer
import com.example.app.domain.model.*
import com.example.app.service.accessibility.GuardianAccessibilityService
import com.example.app.service.admin.DeviceAdminHelper
import com.example.app.service.monitor.GuardianForegroundService
import com.example.app.service.monitor.ShieldNotificationHiderService
import com.example.app.service.reminders.PrayerReminderAlarm
import com.example.app.service.vpn.SmartControlVpnService
import com.example.app.ui.child.StealthCalculatorScreen
import com.example.app.ui.components.LockDialog
import com.example.app.ui.components.PinEntryPanel
import com.example.app.ui.components.lockBackdrop
import com.example.app.ui.components.ShieldGuardEmblem
import com.example.app.ui.components.ShieldGuardHeroBadge
import com.example.app.ui.components.ignoreBatteryOptimizationIntent
import com.example.app.ui.components.invalidateLocalAppIcon
import com.example.app.ui.components.notificationAccessIntent
import com.example.app.ui.components.openProtectionAccessibilitySettings
import com.example.app.ui.components.protectionAppInfoIntent
import com.example.app.ui.components.usageAccessIntent
import com.example.app.ui.parent.*
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonalDashboard(container: AppContainer, launchedFromStealthAlias: Boolean = false) {
    val context = LocalContext.current
    val prefs = container.preferences
    val db = remember { container.database }
    val dao = remember(db) { db.policyDao() }
    val scope = rememberCoroutineScope()
    val policyFlow = remember(dao) { dao.observePolicy() }
    val entity by policyFlow.collectAsStateWithLifecycle(initialValue = null)
    val policy = remember(entity) { entity?.toDomain() }
    val hasReelsLimit = policy?.let { current ->
        current.hasGlobalReelsLimit() || current.perAppReelsLimits.keys.any { current.customReelsLimitForPackage(it) != null }
    } == true
    var signedIn by rememberSaveable { mutableStateOf(false) }
    // When to ask for the PIN again after the app left the screen; 0 while it is in front.
    var signOutAtElapsedMs by rememberSaveable { mutableLongStateOf(0L) }
    remember {
        if (signedIn && PersonalSessionPolicy.isExpired(signOutAtElapsedMs, SystemClock.elapsedRealtime())) signedIn = false
        true
    }
    var awaitingExternalSettingsResult by remember { mutableStateOf(false) }
    val activated by prefs.setupCompleteFlow.collectAsStateWithLifecycle()
    var activating by remember { mutableStateOf(false) }
    var welcoming by remember { mutableStateOf(false) }
    val dashboardReveal = remember { Animatable(1f) }
    var pinDialog by remember { mutableStateOf<String?>(null) }
    var schedulesOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var alertsOpen by remember { mutableStateOf(false) }
    var editingName by remember { mutableStateOf(false) }
    var appearanceOpen by remember { mutableStateOf(false) }
    var showReelsActivation by rememberSaveable { mutableStateOf(false) }
    val floatingCounterEnabled by prefs.personalUsageCounterEnabled.collectAsStateWithLifecycle()
    val floatingCounterOpacity by prefs.personalUsageCounterOpacity.collectAsStateWithLifecycle()
    var accessibilityReady by remember(context) {
        mutableStateOf(GuardianAccessibilityService.isServiceEnabled(context))
    }
    var overlayReady by remember(context) { mutableStateOf(Settings.canDrawOverlays(context)) }
    var usageAccessReady by remember(context) { mutableStateOf(container.usageStatsCollector.hasUsageAccessPermission()) }
    var vpnReady by remember { mutableStateOf(false) }
    var adminReady by remember(context) { mutableStateOf(DeviceAdminHelper.isAdminActive(context)) }
    var notificationAccessReady by remember(context) {
        mutableStateOf(ShieldNotificationHiderService.isNotificationAccessEnabled(context))
    }
    val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
    fun runsInBackground() = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    var batteryReady by remember(context) { mutableStateOf(runsInBackground()) }
    fun refreshPermissions() {
        accessibilityReady = GuardianAccessibilityService.isServiceEnabled(context)
        overlayReady = Settings.canDrawOverlays(context)
        usageAccessReady = container.usageStatsCollector.hasUsageAccessPermission()
        vpnReady = runCatching { VpnService.prepare(context) == null }.getOrDefault(false)
        adminReady = DeviceAdminHelper.isAdminActive(context)
        notificationAccessReady = ShieldNotificationHiderService.isNotificationAccessEnabled(context)
        batteryReady = runsInBackground()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (signedIn && PersonalSessionPolicy.isExpired(signOutAtElapsedMs, SystemClock.elapsedRealtime())) {
                        signedIn = false
                    }
                    signOutAtElapsedMs = 0L
                }
                Lifecycle.Event.ON_RESUME -> {
                    awaitingExternalSettingsResult = false
                }
                Lifecycle.Event.ON_STOP -> {
                    val isConfigChange = (context as? ComponentActivity)?.isChangingConfigurations == true
                    if (!isConfigChange && signedIn) {
                        signOutAtElapsedMs = PersonalSessionPolicy.signOutAt(
                            leftAtElapsedMs = SystemClock.elapsedRealtime(),
                            sentToPermissionScreen = awaitingExternalSettingsResult
                        )
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LifecycleResumeEffect(context) {
        refreshPermissions()
        onPauseOrDispose { }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        awaitingExternalSettingsResult = false
        val hadVpn = vpnReady
        refreshPermissions()
        if (prefs.isProtectionEnabled() && prefs.isChildSetupComplete()) {
            if (hadVpn != vpnReady) {
                GuardianForegroundService.notifyVpnPermissionChanged(context)
            } else if (accessibilityReady) {
                GuardianForegroundService.start(context)
            }
        }
    }
    fun openSettings(intent: Intent, fallback: Intent = protectionAppInfoIntent(context)) {
        awaitingExternalSettingsResult = true
        runCatching { permissionLauncher.launch(intent) }
            .onFailure {
                runCatching { permissionLauncher.launch(fallback) }
                    .onFailure { awaitingExternalSettingsResult = false }
            }
    }

    fun change(transform: (ChildDevicePolicy) -> ChildDevicePolicy) {
        scope.launch {
            val syncState = db.withTransaction {
                val current = dao.getPolicy()?.toDomain() ?: return@withTransaction null
                val updated = transform(current).copy(updatedAt = System.currentTimeMillis())
                dao.upsertPolicy(PolicyEntity.fromDomain(updated))
                updated.protectionEnabled.takeIf { it != current.protectionEnabled } to updated.antiBypassGuardEnabled
            }
            if (prefs.isPersonalUse() && syncState != null) {
                syncState.first?.let(prefs::setProtectionEnabled)
                prefs.setAntiBypassGuardEnabled(syncState.second)
                GuardianForegroundService.start(context)
            }
        }
    }

    fun saveReelsLimit(limited: Boolean, transform: (ChildDevicePolicy) -> ChildDevicePolicy) {
        change(transform)
        if (limited) {
            if (policy?.protectionEnabled == false) showReelsActivation = true
            else if (!accessibilityReady || !overlayReady) settingsOpen = true
        }
    }

    fun enableReelsProtection() {
        change { it.copy(protectionEnabled = true) }
        if (!accessibilityReady || (hasReelsLimit && !overlayReady)) settingsOpen = true
    }

    fun activatePersonalProtection() {
        refreshPermissions()
        if (activating || !accessibilityReady || !usageAccessReady || !overlayReady || !adminReady) return
        activating = true
        welcoming = policy?.childSetupComplete != true
        scope.launch {
            try {
                val activatedPolicy = db.withTransaction {
                    val current = dao.getPolicy()?.toDomain() ?: return@withTransaction null
                    current.copy(
                        childSetupComplete = true,
                        // Off after the first setup, until the user turns it on from the dashboard.
                        // Coming back from the other mode keeps what was chosen before.
                        protectionEnabled = current.isEffectiveProtectionOn(),
                        updatedAt = System.currentTimeMillis()
                    ).also { dao.upsertPolicy(PolicyEntity.fromDomain(it)) }
                }
                if (activatedPolicy != null && prefs.isPersonalUse()) {
                    if (prefs.getChildUsageSessionStartMs() <= 0L) {
                        prefs.setChildUsageSessionStartMs(System.currentTimeMillis())
                    }
                    prefs.setProtectionEnabled(activatedPolicy.protectionEnabled)
                    prefs.setAntiBypassGuardEnabled(activatedPolicy.antiBypassGuardEnabled)
                    settingsOpen = false
                    prefs.markChildSetupCompletedOnce()
                    prefs.setChildSetupComplete(true)
                    GuardianAccessibilityService.resetSessionState()
                }
            } finally {
                activating = false
            }
        }
    }

    LaunchedEffect(signedIn, activated) {
        if (signedIn && activated && prefs.isPersonalUse()) GuardianForegroundService.start(context)
    }
    val canAutoActivatePersonal = PermissionRetentionPolicy.shouldAutoActivatePersonalSetup(
        hasCompletedSetupOnce = prefs.hasCompletedChildSetupOnce(),
        accessibilityGranted = accessibilityReady,
        usageAccessGranted = usageAccessReady,
        overlayGranted = overlayReady,
        deviceAdminGranted = adminReady
    )

    LaunchedEffect(signedIn, activated, canAutoActivatePersonal, activating) {
        if (signedIn && !activated && !activating && canAutoActivatePersonal) {
            activatePersonalProtection()
        }
    }
    LaunchedEffect(signedIn, activated, adminReady) {
        if (signedIn && activated && !adminReady && !prefs.isTamperBypassActive()) settingsOpen = true
    }

    val autoActivatingPersonal = signedIn && !activated && canAutoActivatePersonal

    val stage = when {
        !signedIn -> 0
        policy == null || autoActivatingPersonal -> 1
        !activated -> 2
        else -> 3
    }

    val permissions: @Composable (Boolean) -> Unit = { firstSetup ->
        fun dismissPermissions() {
            if (firstSetup && !activating) prefs.setRole(AppRole.UNASSIGNED)
            else if (!firstSetup) settingsOpen = false
        }
        BackHandler(enabled = firstSetup, onBack = ::dismissPermissions)
        PersonalProtectionScreen(
            accessibilityReady = accessibilityReady,
            usageReady = usageAccessReady,
            overlayReady = overlayReady,
            vpnReady = vpnReady,
            adminReady = adminReady,
            notificationAccessReady = notificationAccessReady,
            batteryReady = batteryReady,
            prayerReminders = (policy?.prayerReminders?.enabledMask ?: 0) != 0,
            onAccessibility = {
                awaitingExternalSettingsResult = true
                openProtectionAccessibilitySettings(context) { permissionLauncher.launch(it) }
            },
            onAppInfo = { openSettings(protectionAppInfoIntent(context)) },
            onUsageAccess = { openSettings(usageAccessIntent(context), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
            onOverlay = {
                openSettings(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)),
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                )
            },
            onVpn = {
                val prepareIntent = VpnService.prepare(context)
                if (prepareIntent != null) openSettings(prepareIntent)
                else if (!firstSetup) GuardianForegroundService.notifyVpnPermissionChanged(context)
            },
            onNotificationAccess = {
                openSettings(notificationAccessIntent(context), Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
            onBattery = {
                openSettings(ignoreBatteryOptimizationIntent(context), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            },
            onAdmin = {
                openSettings(DeviceAdminHelper.createActivationIntent(context, personalUse = true))
            },
            onDismiss = ::dismissPermissions,
            onActivate = if (firstSetup) ::activatePersonalProtection else null,
            activating = activating
        )
    }

    val personalEasing = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    Box(Modifier.fillMaxSize()) {
    AnimatedContent(
        targetState = stage,
        modifier = Modifier.graphicsLayer {
            scaleX = 0.95f + 0.05f * dashboardReveal.value
            scaleY = scaleX
        },
        transitionSpec = {
            (fadeIn(tween(240, easing = personalEasing)) +
                slideInHorizontally(tween(280, easing = personalEasing)) {
                    if (targetState >= initialState) it / 12 else -it / 12
                }) togetherWith
                (fadeOut(tween(150)) +
                    slideOutHorizontally(tween(150)) {
                        if (targetState >= initialState) -it / 16 else it / 16
                    })
        },
        label = "personalStageTransition"
    ) { currentStage ->
        when (currentStage) {
            0 -> {
                val creating = prefs.getPersonalPinHash().isEmpty()
                if (!creating && (launchedFromStealthAlias || prefs.getChildHideAppMode() != HideAppMode.VISIBLE)) {
                    StealthCalculatorScreen(
                        onVerifyParentPin = { pin ->
                            PinHasher.verifyPin(pin, prefs.getOrCreateChildDeviceId(), prefs.getPersonalPinHash()).also { signedIn = it }
                        },
                        onLongPressEquals = { askFingerprint(context) { signedIn = true } }
                    )
                } else {
                    PersonalPinPanel(
                        creating = creating,
                        onCancel = { prefs.setRole(AppRole.UNASSIGNED) },
                        onResetPin = if (!creating) ({ newPin ->
                            prefs.setPersonalPinHash(PinHasher.hashPin(newPin, prefs.getOrCreateChildDeviceId()))
                            signedIn = true
                        }) else null,
                        onFingerprintVerified = if (!creating) ({ signedIn = true }) else null
                    ) { pin ->
                        if (creating) {
                            scope.launch {
                                val id = prefs.getOrCreateChildDeviceId()
                                val hardware = prefs.readDeviceHardwareSnapshot()
                                dao.upsertPolicy(PolicyEntity.fromDomain(ChildDevicePolicy(
                                    childDeviceId = id, parentId = "personal", deviceName = "This phone",
                                    deviceManufacturer = hardware.manufacturer, deviceModel = hardware.model,
                                    androidVersion = hardware.androidVersion,
                                    childSetupComplete = false, protectionEnabled = false,
                                    requirePinAfterBoot = false, blockPowerMenu = false, dnsFilterEnabled = false
                                )))
                                prefs.setPersonalPinHash(PinHasher.hashPin(pin, prefs.getOrCreateChildDeviceId()))
                                signedIn = true
                            }
                            true
                        } else {
                            PinHasher.verifyPin(pin, prefs.getOrCreateChildDeviceId(), prefs.getPersonalPinHash()).also { signedIn = it }
                        }
                    }
                }
            }

            1 -> {
                Box(
                    Modifier.fillMaxSize().background(MidnightSlate),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = ElectricIndigo)
                }
            }

            2 -> permissions(true)

            else -> {
                val activePolicy = policy ?: return@AnimatedContent
                val protectionActive = activePolicy.isEffectiveProtectionOn()
                LaunchedEffect(activePolicy.childSetupComplete) {
                    if (activePolicy.childSetupComplete && prefs.isPersonalUse() && !prefs.isChildSetupComplete()) {
                        prefs.setChildSetupComplete(true)
                    }
                }
                val nav = rememberDashboardPagerController()
                val pagesToPreload = rememberPagerPreloadCount()
                val bottomNavVisibility = rememberBottomBarScrollVisibilityState(nav)
                val loadDayUsage: suspend (Long) -> UsageDayDetail? = remember(container) {
                    { dayStart ->
                        withContext(Dispatchers.IO) {
                            runCatching { container.usageStatsCollector.collectDayDetail(dayStart) }.getOrNull()
                        }
                    }
                }

    var inventory by remember { mutableStateOf(InstalledAppInventory(emptyMap(), emptySet())) }
    var usage by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var activeApp by remember { mutableStateOf(if (protectionActive) "Idle" else "Protection Paused") }
    var batteryStatus by remember(context) {
        mutableStateOf(
            if (protectionActive) GuardianForegroundService.readDeviceBatteryStatus(context)
            else -1 to false
        )
    }
    var protectionNotice by remember { mutableStateOf<String?>(null) }
    var network by remember { mutableStateOf<List<AppNetworkStats>>(emptyList()) }
    LaunchedEffect(protectionNotice) {
        if (protectionNotice != null) {
            delay(4_500L)
            protectionNotice = null
        }
    }
    fun warnIfProtectionPaused(featureName: String) {
        if (activePolicy.protectionEnabled) return
        protectionNotice = "Protection is OFF. Please turn on Protection for $featureName."
        Toast.makeText(context, "Please turn on Protection", Toast.LENGTH_SHORT).show()
    }
    var todayKey by remember { mutableStateOf(AppPreferences.todayDateKey()) }
    val dailyFlow = remember(db, todayKey) { db.dailyUsageDao().observeByDate(todayKey) }
    val daily by dailyFlow.collectAsStateWithLifecycle(initialValue = null)
    val logsFlow = remember(db) { db.dailyUsageDao().observeRecentDays(WELLBEING_HISTORY_DAYS) }
    val logs by logsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var inventoryRevision by remember { mutableIntStateOf(0) }
    var inventoryResumedOnce by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        if (inventoryResumedOnce) {
            inventoryRevision++
        } else {
            inventoryResumedOnce = true
        }
        onPauseOrDispose { }
    }
    DisposableEffect(context, protectionActive) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                intent.data?.schemeSpecificPart?.let(::invalidateLocalAppIcon)
                inventoryRevision++
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        val batteryReceiver = if (protectionActive) {
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    batteryStatus = GuardianForegroundService.readDeviceBatteryStatus(context, intent)
                }
            }.also { registered ->
                ContextCompat.registerReceiver(
                    context,
                    registered,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    ContextCompat.RECEIVER_EXPORTED
                )
            }
        } else {
            batteryStatus = -1 to false
            null
        }
        onDispose {
            context.unregisterReceiver(receiver)
            batteryReceiver?.let { registered -> runCatching { context.unregisterReceiver(registered) } }
        }
    }
    LaunchedEffect(db, inventoryRevision) {
        if (inventoryRevision > 0) delay(350)
        withContext(Dispatchers.IO) {
            runCatching { container.usageStatsCollector.readInstalledAppInventory(forLocalDisplay = true) }
        }.getOrNull()?.let { inventory = it }
    }
    LaunchedEffect(db, protectionActive) {
        todayKey = AppPreferences.todayDateKey()
        if (!protectionActive) {
            batteryStatus = -1 to false
            activeApp = "Protection Paused"
            return@LaunchedEffect
        }
        while (true) {
            todayKey = AppPreferences.todayDateKey()
            batteryStatus = GuardianForegroundService.readDeviceBatteryStatus(context)
            withContext(Dispatchers.IO) {
                runCatching { container.usageStatsCollector.collectTodayScreenTime() }
            }.getOrNull()?.let { screen ->
                usage = screen.packageUsageMs
                activeApp = screen.currentForegroundName
            }
            delay(5_000)
        }
    }
    LaunchedEffect(db, protectionActive) {
        if (!protectionActive) return@LaunchedEffect
        // Wait for the swipe to settle so loading data never competes with the tab animation.
        snapshotFlow { nav.pagerState.settledPage == 3 }.collectLatest { networkTabOpen ->
            while (networkTabOpen) {
                withContext(Dispatchers.IO) {
                    runCatching { container.networkUsageCollector.collectTodayNetworkUsage() }
                }.getOrNull()?.let { bytes ->
                    network = bytes
                }
                delay(5_000)
            }
        }
    }
    val totalUsageMs = remember(usage) { usage.values.sum() }
    val latestDashboard = remember(activePolicy, activeApp, batteryStatus, daily, inventory, totalUsageMs, usage, network) {
        ChildDeviceDashboardState(
            policy = activePolicy,
            presence = ChildPresence(
                online = true,
                batteryLevel = batteryStatus.first,
                isCharging = batteryStatus.second,
                activeAppName = activeApp
            ).sanitizeForPolicy(activePolicy),
            dailyReelsCount = daily?.dailyReelsCount ?: 0,
            perAppReelsCount = daily?.perAppReelsMap().orEmpty(),
            installedApps = inventory.apps, installedGamePackages = inventory.gamePackages, installedAppIcons = inventory.icons,
            installedSocialPackages = inventory.socialPackages,
            totalScreenTimeMs = daily?.totalScreenTimeMs ?: totalUsageMs,
            socialAppUsageMs = usage, appNetworkStats = network, lastTelemetryAt = activePolicy.updatedAt,
            wellbeingScore = WellbeingScorer.computeScore(daily?.dailyReelsCount ?: 0, activePolicy.reelsLimit,
                daily?.totalScreenTimeMs ?: totalUsageMs, daily?.doomscrollBursts ?: 0)
        )
    }
    val dashboard = nav.holdWhileSliding(latestDashboard)
    val latestHistory = remember(logs, activePolicy.reelsLimit) {
        logs.map {
            DailyLogPoint(it.date, it.dailyReelsCount, it.totalScreenTimeMs,
                WellbeingScorer.computeScore(it.dailyReelsCount, activePolicy.reelsLimit, it.totalScreenTimeMs, it.doomscrollBursts),
                it.appUsageMap())
        }
    }
    val history = nav.holdWhileSliding(latestHistory)
    fun saveSchedules(rules: List<ScheduleRule>, prayers: PrayerReminderSettings) {
        val needsOverlayForBedtime = rules.any { it.enabled && it.type == ScheduleType.BEDTIME_LOCK } &&
            !Settings.canDrawOverlays(context)
        val effectiveRules = if (needsOverlayForBedtime) {
            rules.map { rule ->
                if (rule.enabled && rule.type == ScheduleType.BEDTIME_LOCK) {
                    rule.copy(enabled = false)
                } else {
                    rule
                }
            }
        } else {
            rules
        }
        change { it.copy(schedules = effectiveRules, prayerReminders = prayers) }
        val alarmReady = PrayerReminderAlarm.canScheduleExact(context)
        val notificationsReady = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (needsOverlayForBedtime) {
            Toast.makeText(
                context,
                "Study Hours & reminders saved. Allow Display over other apps to enable Bedtime Lock.",
                Toast.LENGTH_LONG
            ).show()
            settingsOpen = true
        } else if (prayers.enabledMask != 0 && (!alarmReady || !notificationsReady)) {
            settingsOpen = true
        }
    }
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightSlate)
            .safeDrawingPadding()
            .nestedScroll(bottomNavVisibility.nestedScrollConnection),
        containerColor = MidnightSlate,
        topBar = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ShieldGuardEmblem(
                        size = 42.dp,
                        cornerRadius = 14.dp,
                        foregroundScale = 1.24f
                    )
                    Text(
                        "ShieldGuard", modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = TextPrimary
                    )
                    Box {
                        HeaderIconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Menu", tint = TextPrimary)
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            shape = RoundedCornerShape(22.dp),
                            containerColor = SlateCard,
                            shadowElevation = 4.dp,
                            border = BorderStroke(1.dp, SlateBorder),
                            modifier = Modifier.widthIn(min = 220.dp)
                        ) {
                            PersonalMenuItem("App appearance", Icons.Outlined.Visibility) { menuOpen = false; appearanceOpen = true }
                            PersonalMenuItem("Activity alerts", Icons.Outlined.Notifications) { menuOpen = false; alertsOpen = true }
                            PersonalMenuItem(
                                "Permissions", Icons.Outlined.VerifiedUser,
                                if (hasReelsLimit && (!accessibilityReady || !overlayReady)) "Reels setup needed" else null
                            ) { menuOpen = false; settingsOpen = true }
                            HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), color = SlateBorder)
                            PersonalMenuItem("Change Personal PIN", Icons.Outlined.LockReset) { menuOpen = false; pinDialog = "change" }
                            PersonalMenuItem("Unlock uninstall", Icons.Outlined.DeleteOutline) { menuOpen = false; pinDialog = "uninstall" }
                            PersonalMenuItem("Switch use mode", Icons.Rounded.SwapHoriz) { menuOpen = false; pinDialog = "exit" }
                        }
                    }
                }
            }
        },
        bottomBar = {
            ShieldGuardBottomNav(
                selectedTab = nav.selectedTab,
                selectTab = nav.selectTab,
                visible = bottomNavVisibility.isVisible
            )
        }
    ) { padding ->
        val bottomPadding = padding.calculateBottomPadding()
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).imePadding(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                HorizontalPager(
                    state = nav.pagerState,
                    beyondViewportPageCount = pagesToPreload,
                    key = { it },
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (page) {
                    0 -> OverviewTab(dashboard, listOf(dashboard), history, {}, { editingName = true }, { editingName = true },
                        { active ->
                            if (active && (hasReelsLimit || floatingCounterEnabled)) enableReelsProtection()
                            else change { it.copy(protectionEnabled = active) }
                        }, isOverviewVisible = { nav.isOverviewActive }, bottomContentPadding = bottomPadding,
                        loadDayUsage = loadDayUsage)
                    1 -> ControlsTab(
                        child = dashboard,
                        isPersonal = true,
                        onToggleDeviceLock = { lock ->
                            if (lock && !Settings.canDrawOverlays(context)) {
                                settingsOpen = true
                            } else {
                                if (lock) warnIfProtectionPaused("Phone Lock")
                                change { it.copy(isDeviceLocked = lock, emergencyUnlockedUntilMs = 0L, lockUpdatedAt = System.currentTimeMillis()) }
                            }
                        },
                        onToggleStudyMode = { enabled, apps ->
                            if (enabled) warnIfProtectionPaused("Study Mode")
                            change { it.copy(studyModeEnabled = enabled, studyModeBlockedPackages = apps ?: it.studyModeBlockedPackages) }
                        },
                        onToggleYoutubeStudyMode = { enabled ->
                            if (enabled) {
                                warnIfProtectionPaused("YouTube Study Mode")
                                if (!accessibilityReady || !overlayReady) settingsOpen = true
                            }
                            change { it.copy(youtubeStudyModeEnabled = enabled) }
                        },
                        onToggleBrowserStudyMode = { enabled ->
                            if (enabled) {
                                warnIfProtectionPaused("Browser Study Mode")
                                if (!accessibilityReady || !overlayReady) settingsOpen = true
                            }
                            change { it.copy(browserStudyModeEnabled = enabled) }
                        },
                        onToggleCutAllSocialInternet = { enabled, apps ->
                            if (enabled) {
                                warnIfProtectionPaused("Cut Social Internet")
                                VpnService.prepare(context)?.let(::openSettings)
                            }
                            change {
                                val stillNeedsVpn = it.blockAdultDomains ||
                                    it.blockSocialWeb ||
                                    it.internetBlockedPackages.isNotEmpty() ||
                                    it.blockedDomains.isNotEmpty()
                                it.copy(
                                    cutAllSocialInternet = enabled,
                                    cutSocialInternetPackages = apps ?: it.cutSocialInternetPackages,
                                    // The filter now runs for the cut alone; Safe Browsing stays off if it was off.
                                    blockAdultDomains = it.blockAdultDomains && it.dnsFilterEnabled,
                                    dnsFilterEnabled = if (enabled) true else stillNeedsVpn
                                )
                            }
                        },
                        onToggleSafeBrowsing = { enabled ->
                            if (enabled) {
                                warnIfProtectionPaused("Safe Browsing")
                                VpnService.prepare(context)?.let(::openSettings)
                            }
                            change {
                                val stillNeedsVpn = it.cutAllSocialInternet ||
                                    it.internetBlockedPackages.isNotEmpty() ||
                                    it.blockSocialWeb ||
                                    it.blockedDomains.isNotEmpty()
                                it.copy(
                                    dnsFilterEnabled = if (enabled) true else stillNeedsVpn,
                                    blockAdultDomains = enabled
                                )
                            }
                        },
                        onToggleDoomscrollGuard = { enabled, limit ->
                            if (enabled) warnIfProtectionPaused("Doomscroll Guard")
                            change {
                                it.copy(doomscrollGuardEnabled = enabled, doomscrollReelsThreshold = limit ?: it.doomscrollReelsThreshold,
                                    mindfulBreakUntilMs = if (enabled) it.mindfulBreakUntilMs else 0L)
                            }
                        },
                        onToggleRequirePinAfterBoot = { enabled ->
                            if (enabled && !Settings.canDrawOverlays(context)) {
                                settingsOpen = true
                            } else {
                                if (enabled) warnIfProtectionPaused("Boot PIN Lock")
                                change { it.copy(requirePinAfterBoot = enabled) }
                            }
                        },
                        onToggleBlockPowerMenu = { enabled ->
                            if (enabled && (!accessibilityReady || !overlayReady)) {
                                settingsOpen = true
                            } else {
                                if (enabled) warnIfProtectionPaused("Power Menu Lock")
                                change { it.copy(blockPowerMenu = enabled) }
                            }
                        },
                        onToggleHideChildApp = { hide ->
                            // The dialog says how to open ShieldGuard again before the icon changes.
                            if (hide) appearanceOpen = true
                            else change { it.copy(hideAppIcon = false, hideAppMode = HideAppMode.VISIBLE) }
                        },
                        onToggleAntiBypassGuard = { enabled ->
                            if (enabled && (!accessibilityReady || !overlayReady)) {
                                settingsOpen = true
                            } else {
                                if (enabled) warnIfProtectionPaused("Anti-Bypass Guard")
                                change { it.copy(antiBypassGuardEnabled = enabled) }
                            }
                        },
                        isVpnReady = vpnReady,
                        onRequestVpnPermission = { VpnService.prepare(context)?.let(::openSettings) },
                        isParentTamperGuardReady = accessibilityReady && usageAccessReady && overlayReady && adminReady,
                        onOpenParentTamperGuard = { settingsOpen = true },
                        onOpenSchedules = { schedulesOpen = true },
                        onSavePrayerReminders = { saveSchedules(activePolicy.schedules, it) },
                        bottomContentPadding = bottomPadding
                    )
                    2 -> SocialControlTab(dashboard,
                        { limit -> saveReelsLimit(limit > 0) { it.copy(reelsLimit = limit) } },
                        { pkg, limit ->
                            saveReelsLimit(limit != null) { it.copy(perAppReelsLimits = it.perAppReelsLimits.withLimit(pkg, limit)) }
                        },
                        { pkg, limit ->
                            if (limit != null) {
                                warnIfProtectionPaused("App Limit")
                                if (!accessibilityReady || !usageAccessReady || !overlayReady) {
                                    settingsOpen = true
                                }
                            }
                            change { it.copy(perAppTimeLimitsMinutes = it.perAppTimeLimitsMinutes.withLimit(pkg, limit)) }
                        },
                        { pkg, blocked ->
                            if (blocked) {
                                warnIfProtectionPaused("App Lock")
                                if (!accessibilityReady || !overlayReady) settingsOpen = true
                            }
                            change { it.copy(blockedPackages = it.blockedPackages.withItem(pkg, blocked)) }
                        },
                        bottomContentPadding = bottomPadding,
                        reelsNotice = when {
                            !hasReelsLimit && !floatingCounterEnabled -> null
                            !activePolicy.protectionEnabled -> if (floatingCounterEnabled) {
                                "Turn on Protection to show the counter" to "Turn on"
                            } else {
                                "Turn on Protection to count Reels" to "Turn on"
                            }
                            !accessibilityReady -> "Allow Accessibility to count Reels" to "Set up"
                            !overlayReady && hasReelsLimit -> "Allow display over apps for the limit screen" to "Set up"
                            !usageAccessReady && floatingCounterEnabled -> "Allow Usage access to show app time" to "Set up"
                            else -> null
                        },
                        onReelsNoticeAction = {
                            if (!activePolicy.protectionEnabled) enableReelsProtection() else settingsOpen = true
                        },
                        floatingCounter = {
                            FloatingCounterSetting(
                                enabled = floatingCounterEnabled,
                                opacity = floatingCounterOpacity,
                                onOpacityChange = prefs::setPersonalUsageCounterOpacity,
                                onChange = { enabled ->
                                    prefs.setPersonalUsageCounterEnabled(enabled)
                                    if (enabled && activePolicy.protectionEnabled && !accessibilityReady) settingsOpen = true
                                }
                            )
                        }
                    )
                    3 -> NetworkMonitorTab(
                        child = dashboard,
                        onToggleAppLock = { pkg, blocked ->
                            if (blocked) warnIfProtectionPaused("App Lock")
                            change { it.copy(blockedPackages = it.blockedPackages.withItem(pkg, blocked)) }
                        },
                        onToggleInternetKillSwitch = { pkg, cut ->
                            if (cut) {
                                warnIfProtectionPaused("Internet Block")
                                VpnService.prepare(context)?.let(::openSettings)
                            }
                            change {
                                val nextPkgs = it.internetBlockedPackages.withItem(pkg, cut)
                                val stillNeedsVpn = nextPkgs.isNotEmpty() ||
                                    it.cutAllSocialInternet ||
                                    it.blockAdultDomains ||
                                    it.blockSocialWeb ||
                                    it.blockedDomains.isNotEmpty()
                                it.copy(
                                    internetBlockedPackages = nextPkgs,
                                    blockAdultDomains = it.blockAdultDomains && it.dnsFilterEnabled,
                                    dnsFilterEnabled = if (cut) true else stillNeedsVpn
                                )
                            }
                        },
                        onUpdateDnsShield = { enabled, social, adult ->
                            if (enabled == true || social == true || adult == true) {
                                warnIfProtectionPaused("DNS Shield")
                                VpnService.prepare(context)?.let(::openSettings)
                            }
                            change {
                                it.copy(dnsFilterEnabled = enabled ?: it.dnsFilterEnabled,
                                    blockSocialWeb = social ?: it.blockSocialWeb, blockAdultDomains = adult ?: it.blockAdultDomains)
                            }
                        },
                        onAddBlockedDomain = { domain -> change { it.copy(blockedDomains = it.blockedDomains + domain.trim().lowercase()) } },
                        onRemoveBlockedDomain = { domain -> change { it.copy(blockedDomains = it.blockedDomains - domain) } },
                        isVpnReady = vpnReady,
                        onRequestVpnPermission = {
                            VpnService.prepare(context)?.let(::openSettings)
                                ?: GuardianForegroundService.notifyVpnPermissionChanged(context)
                        },
                        bottomContentPadding = bottomPadding
                    )
                    }
                }
            }
        }
    }
    AnimatedVisibility(
        visible = protectionNotice != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .safeDrawingPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        val msg = protectionNotice.orEmpty()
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
                Surface(shape = CircleShape, color = IndigoTintBg) {
                    Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Notifications, null, tint = ElectricIndigo, modifier = Modifier.size(18.dp))
                    }
                }
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        protectionNotice = null
                        change { it.copy(protectionEnabled = true) }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Turn on", fontWeight = FontWeight.Bold, color = ElectricIndigo)
                }
            }
        }
    }
    }
    if (showReelsActivation) {
        AlertDialog(
            onDismissRequest = { showReelsActivation = false },
            title = { Text("Turn on Protection?") },
            text = { Text("Your Reels limit is saved. Turn on Protection to start counting and enforcing it.") },
            confirmButton = {
                TextButton(onClick = { showReelsActivation = false; enableReelsProtection() }) { Text("Turn on") }
            },
            dismissButton = {
                TextButton(onClick = { showReelsActivation = false }) { Text("Keep paused") }
            },
            containerColor = SlateCard
        )
    }
    if (schedulesOpen) {
        SchedulesSheet(
            schedules = activePolicy.schedules,
            onSaveSchedules = { rules -> saveSchedules(rules, activePolicy.prayerReminders) },
            onDismiss = { schedulesOpen = false },
            childDeviceId = activePolicy.childDeviceId
        )
    }
    if (editingName) {
        EditDeviceSheet(device = dashboard, isSaving = false,
            onSave = { _, name, product, finish, photo ->
                change { it.copy(deviceName = name, productName = product, phoneFinish = finish, devicePhotoBase64 = photo) }
                editingName = false
            }, onDismiss = { editingName = false })
    }
    if (appearanceOpen) {
        AlertDialog(
            onDismissRequest = { appearanceOpen = false },
            title = { Text("App appearance") },
            text = { Text("With calculator appearance enabled, enter your Personal PIN followed by = to open the dashboard.") },
            confirmButton = { TextButton(onClick = {
                change { it.copy(hideAppIcon = true, hideAppMode = HideAppMode.STEALTH_CALCULATOR) }
                appearanceOpen = false
            }) { Text("Use calculator") } },
            dismissButton = { TextButton(onClick = {
                change { it.copy(hideAppIcon = false, hideAppMode = HideAppMode.VISIBLE) }
                appearanceOpen = false
            }) { Text("Show ShieldGuard") } }
        )
    }
    if (alertsOpen) {
        val flow = remember { prefs.observeParentActivityAlerts("personal") }
        val alerts by flow.collectAsStateWithLifecycle(initialValue = emptyList())
        AlertDialog(onDismissRequest = { alertsOpen = false }, title = { Text("Activity alerts") },
            text = {
                if (alerts.isEmpty()) Text("No alerts yet.") else LazyColumn(Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(alerts) { alert ->
                        Column {
                            Text(alert.title, style = MaterialTheme.typography.titleSmall)
                            Text(alert.detail)
                            if (alert.timestamp > 0L) {
                                Text(
                                    if (System.currentTimeMillis() - alert.timestamp < 60_000L) "Just now" else android.text.format.DateUtils.getRelativeTimeSpanString(alert.timestamp).toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { alertsOpen = false }) { Text("Done") } })
    }
    if (settingsOpen) permissions(false)
    val pinAction = pinDialog
    if (pinAction != null) {
        fun runVerifiedAction() {
            when (pinAction) {
                "change" -> pinDialog = "new"
                "uninstall" -> {
                    prefs.grantTamperBypass(3 * 60_000L)
                    pinDialog = null
                    Toast.makeText(context, "Uninstall settings unlocked for 3 minutes", Toast.LENGTH_LONG).show()
                }
                else -> {
                    pinDialog = null
                    GuardianForegroundService.stop(context)
                    SmartControlVpnService.stop(context)
                    container.overlayLockManager.hideOverlay()
                    GuardianAccessibilityService.resetSessionState()
                    prefs.setRole(AppRole.UNASSIGNED)
                }
            }
        }
        LockDialog(onDismissRequest = { pinDialog = null }) {
            PersonalPinPanel(
                creating = pinAction == "new",
                onCancel = { pinDialog = null },
                fullScreen = false,
                onFingerprintVerified = if (pinAction != "new") ::runVerifiedAction else null
            ) { pin ->
                if (pinAction == "new") {
                    prefs.setPersonalPinHash(PinHasher.hashPin(pin, prefs.getOrCreateChildDeviceId()))
                    pinDialog = null
                    true
                } else if (!PinHasher.verifyPin(pin, prefs.getOrCreateChildDeviceId(), prefs.getPersonalPinHash())) {
                    false
                } else {
                    runVerifiedAction()
                    true
                }
            }
        }
    }
            }
        }
    }
        if (welcoming) {
            PersonalReadyOverlay(ready = activated && stage == 3, reveal = dashboardReveal) { welcoming = false }
        }
    }
}

@Composable
private fun FloatingCounterSetting(
    enabled: Boolean,
    opacity: Int,
    onOpacityChange: (Int) -> Unit,
    onChange: (Boolean) -> Unit
) {
    var previewOpacity by remember(opacity) { mutableFloatStateOf(opacity.toFloat()) }
    CardSurface(
        shape = RoundedCornerShape(22.dp),
        color = if (enabled) IndigoTintBg else SlateCard
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = onChange)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(shape = RoundedCornerShape(14.dp), color = IndigoTintBg) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Pin, null, tint = ElectricIndigo, modifier = Modifier.size(21.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text("Floating counter", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        if (enabled) "Tap for the icon. Hold to move or close." else "Shows Reels or limited app time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Switch(checked = enabled, onCheckedChange = null, thumbContent = {}, colors = appSwitchColors())
            }
            if (enabled) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp)) {
                    HorizontalDivider(color = SlateBorder)
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Opacity", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text("${previewOpacity.roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                        Box(
                            Modifier.size(31.dp).background(Color(0xFF132037).copy(alpha = previewOpacity / 100f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("8", color = Color(0xFFFFA65D), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Slider(
                        value = previewOpacity,
                        onValueChange = { previewOpacity = it },
                        onValueChangeFinished = { onOpacityChange(previewOpacity.roundToInt()) },
                        valueRange = 35f..100f
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonalMenuItem(label: String, icon: ImageVector, detail: String? = null, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Column {
                Text(label, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        },
        leadingIcon = {
            Surface(shape = RoundedCornerShape(9.dp), color = IndigoTintBg) {
                Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = ElectricIndigo, modifier = Modifier.size(18.dp))
                }
            }
        },
        onClick = onClick
    )
}

private fun Map<String, Int>.withLimit(pkg: String, limit: Int?): Map<String, Int> {
    val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
    val otherLimits = filterKeys { SocialAppCatalog.canonicalPackageFor(it) != canonical }
    return if (limit == null) otherLimits else otherLimits + (canonical to limit)
}

private fun Set<String>.withItem(item: String, add: Boolean): Set<String> {
    val canonical = SocialAppCatalog.canonicalPackageFor(item)
    val otherApps = filterNot { SocialAppCatalog.canonicalPackageFor(it) == canonical }.toSet()
    return if (add) otherApps + canonical else otherApps
}

private fun askFingerprint(context: Context, onVerified: () -> Unit) {
    BiometricAuthHelper.promptFingerprint(
        context = context,
        onSuccess = onVerified,
        onError = { message ->
            if (message != null) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    )
}

// Kept outside the page: closing the app and opening it again must not give new tries.
private var attempts by mutableIntStateOf(0)
private var locked by mutableStateOf(false)

@Composable
private fun PersonalPinPanel(
    creating: Boolean,
    onCancel: (() -> Unit)?,
    fullScreen: Boolean = true,
    onResetPin: ((String) -> Unit)? = null,
    onFingerprintVerified: (() -> Unit)? = null,
    onSubmit: (String) -> Boolean
) {
    val context = LocalContext.current
    var resetPinMode by rememberSaveable(creating) { mutableStateOf(false) }
    val effectiveCreating = creating || resetPinMode
    var firstPin by remember(effectiveCreating) { mutableStateOf<String?>(null) }
    var error by remember(effectiveCreating) { mutableStateOf<String?>(null) }
    val canResetWithBiometric = remember(context) {
        BiometricAuthHelper.canUseDeviceBiometricOrCredential(context)
    }
    val credentialResetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            locked = false
            attempts = 0
            error = null
            firstPin = null
            resetPinMode = true
        } else {
            error = "Device lock verification cancelled."
        }
    }
    LaunchedEffect(locked) { if (locked) { delay(30_000); attempts = 0; locked = false } }
    Box(
        modifier = if (fullScreen) Modifier.fillMaxSize().lockBackdrop().safeDrawingPadding()
            else Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.widthIn(max = 400.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (fullScreen) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    ShieldGuardHeroBadge(
                        haloSize = 86.dp,
                        innerHaloSize = 74.dp,
                        iconSize = 58.dp,
                        iconCornerRadius = 17.dp,
                        foregroundScale = 1.15f
                    )
                    Text(
                        text = "ShieldGuard",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Screen Wellbeing & Safe Protection",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary
                    )
                }
            }
            key(effectiveCreating, firstPin != null) {
                val confirming = effectiveCreating && firstPin != null
                PinEntryPanel(
                    title = when {
                        confirming -> "Confirm Personal PIN"
                        resetPinMode -> "Create New Personal PIN"
                        creating -> "Create a Personal PIN"
                        else -> "Enter Personal PIN"
                    },
                    subtitle = if (confirming) "Enter the same 4 digits again." else "4-digit security code",
                    errorMessage = if (locked) "Try again in 30 seconds." else error,
                    enabled = !locked,
                    onDismiss = if (resetPinMode) ({
                        resetPinMode = false
                        firstPin = null
                        error = null
                    }) else if (!effectiveCreating && !locked && onCancel != null && fullScreen) {
                        null
                    } else if (!locked) {
                        onCancel
                    } else {
                        null
                    },
                    secondaryActionText = if (!effectiveCreating && !locked && onCancel != null && fullScreen) "Switch Mode" else null,
                    onSecondaryAction = if (!effectiveCreating && !locked && fullScreen) onCancel else null,
                    requireManualSubmit = true,
                    submitOnFourthDigit = !effectiveCreating && fullScreen,
                    submitButtonText = when {
                        confirming -> "Slide to Save PIN"
                        effectiveCreating -> "Slide to Continue"
                        else -> "Slide to Unlock"
                    },
                    onFingerprint = if (!effectiveCreating && onFingerprintVerified != null) ({
                        askFingerprint(context, onFingerprintVerified)
                    }) else null,
                    onPinInputChanged = { if (!locked) error = null },
                    onPinComplete = { entered ->
                        if (effectiveCreating && !confirming) {
                            firstPin = entered
                        } else if (confirming && entered != firstPin) {
                            error = "PINs did not match. Enter your new PIN again."
                            firstPin = null
                        } else if (resetPinMode) {
                            resetPinMode = false
                            attempts = 0
                            locked = false
                            firstPin = null
                            onResetPin?.invoke(entered)
                        } else if (!onSubmit(entered)) {
                            attempts++
                            locked = attempts >= 5
                            error = "Incorrect Personal PIN."
                        }
                    }
                )
            }
            if (!effectiveCreating && fullScreen && canResetWithBiometric && onResetPin != null) {
                TextButton(
                    onClick = {
                        BiometricAuthHelper.authenticateDeviceFingerprint(
                            context = context,
                            subtitle = "Verify your device lock to reset your Personal PIN.",
                            onSuccess = {
                                locked = false
                                attempts = 0
                                error = null
                                firstPin = null
                                resetPinMode = true
                            },
                            onError = { msg -> error = msg },
                            onFallbackCredentialIntent = { credIntent ->
                                runCatching { credentialResetLauncher.launch(credIntent) }
                                    .onFailure { error = "Unable to open device lock prompt." }
                            }
                        )
                    }
                ) {
                    Icon(Icons.Outlined.LockReset, contentDescription = null, modifier = Modifier.size(16.dp), tint = ElectricIndigo)
                    Spacer(Modifier.width(6.dp))
                    Text("Forgot PIN? Verify Device Lock", color = ElectricIndigo, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
