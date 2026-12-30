package com.example.app.service.monitor

import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.app.GuardianApplication
import com.example.app.data.local.AppNetworkUsageEntity
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.DailyUsageEntity
import com.example.app.data.local.PolicyEntity
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.InstalledAppInventory
import com.example.app.service.reminders.PrayerReminderAlarm
import com.example.app.domain.model.ChildTelemetryGate
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.service.accessibility.AntiBypassDetector
import com.example.app.service.accessibility.GuardianAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

class GuardianForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val listenerLock = Any()
    private val receiverLock = Any()
    private val telemetryMutex = Mutex()
    private val currentDateKeyFlow = MutableStateFlow(AppPreferences.todayDateKey())
    private var policyObserverJob: Job? = null
    private var bonusObserverJob: Job? = null
    private var parentStatusObserverJob: Job? = null
    private var localEnforcementJob: Job? = null
    private var telemetryLoopJob: Job? = null
    private val telemetryWakeSignal = Channel<Unit>(Channel.CONFLATED)
    private var networkCallbackRegistered = false
    private var screenReceiverRegistered = false
    @Volatile
    private var lastPrunedDateKey: String = ""

    @Volatile
    private var installedInventory: InstalledAppInventory? = null

    private val installedAppsRevision = java.util.concurrent.atomic.AtomicLong()
    private var syncedInstalledAppsRevision = -1L
    private var lastInstalledAppsRefreshElapsedMs: Long = 0L

    @Volatile
    private var lastSelfHealActivationElapsedMs: Long = 0L

    private var packageChangeReceiverRegistered = false

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            installedAppsRevision.incrementAndGet()
            if (intent?.action != Intent.ACTION_PACKAGE_ADDED) return
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            val addedPkg = intent.data?.schemeSpecificPart?.trim().orEmpty()
            if (addedPkg.isBlank() || addedPkg == packageName) return
            val prefs = container.preferences
            if (!prefs.isLocalProtectionDevice() ||
                !prefs.isChildSetupComplete() ||
                !prefs.isProtectionEnabled() ||
                !prefs.isAntiBypassGuardEnabled() ||
                prefs.isTamperBypassActive()
            ) {
                return
            }
            serviceScope.launch {
                val label = container.usageStatsCollector.resolveAppLabel(addedPkg)
                if (!AntiBypassDetector.isBypassAppPackage(addedPkg, label)) return@launch
                if (prefs.getRole() == AppRole.CHILD && prefs.isChildPaired()) {
                    val childId = prefs.getOrCreateChildDeviceId()
                    container.firebaseRepository.pushSecurityAlert(
                        childDeviceId = childId,
                        alert = SecurityAlert(
                            type = SecurityAlertType.TAMPER_ATTEMPT,
                            title = "Bypass App Installed",
                            detail = "Detected installation of $label ($addedPkg) while Anti-Bypass Guard is active.",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                }
                com.example.app.service.monitor.TamperPinActivity.launch(
                    context = applicationContext,
                    actionLabel = "bypass app install ($label)"
                )
            }
        }
    }

    private val localBinder = LocalBinder()

    inner class LocalBinder : Binder() {
        fun getService(): GuardianForegroundService = this@GuardianForegroundService
    }

    private val container by lazy { (application as GuardianApplication).container }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (!isActiveTelemetryAllowed()) return
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    telemetryWakeSignal.trySend(Unit)
                    serviceScope.launch {
                        val policy = container.policyDao.getPolicy()?.toDomain()
                        if (!isActiveTelemetryAllowed(policy)) return@launch
                        if (policy != null) {
                            container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                        } else {
                            container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeededWithoutPolicy()
                        }
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    GuardianAccessibilityService.clearLiveForeground(resetToIdle = false)
                    if (!container.preferences.isPersonalUse() && isActiveTelemetryAllowed()) {
                        container.presenceManager.updateChildLiveTelemetry(
                            childDeviceId = container.preferences.getOrCreateChildDeviceId(),
                            batteryLevel = -1,
                            isCharging = false,
                            activeAppPackage = "",
                            activeAppName = "Screen Off"
                        )
                    }
                }
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!container.preferences.isLocalProtectionDevice()) return
            startPresenceAndRemoteListener()
            serviceScope.launch {
                val childId = container.preferences.getOrCreateChildDeviceId()
                if (container.preferences.isChildSetupComplete() &&
                    container.preferences.isPendingActivationSync() &&
                    childId.isNotBlank()
                ) {
                    val synced = container.firebaseRepository.syncChildSetupActivated(
                        childDeviceId = childId,
                        setupComplete = true,
                        protectionEnabled = container.preferences.isProtectionEnabled()
                    )
                    if (synced.isSuccess) {
                        container.preferences.setPendingActivationSync(false)
                    }
                }
                if (isActiveTelemetryAllowed()) {
                    runCatching { container.firebaseRepository.flushPendingEvents(childId) }
                    runCatching { collectAndSyncTelemetryOnce() }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        clearAllAppNotifications(this)
        ensureMonitoringActive()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        clearAllAppNotifications(this)
        if (intent?.action == ACTION_STOP) {
            stopSelfWithCleanup()
            return START_NOT_STICKY
        }

        if (!container.preferences.isLocalProtectionDevice()) {
            stopSelfWithCleanup()
            return START_NOT_STICKY
        }

        ensureMonitoringActive()
        serviceScope.launch {
            if (!container.preferences.isLocalProtectionDevice()) return@launch
            val policy = container.policyDao.getPolicy()?.toDomain()
            val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
            if (policy != null) {
                container.policyEnforcementCoordinator.applyPolicy(
                    policy,
                    today?.dailyReelsCount ?: 0,
                    today?.perAppReelsMap().orEmpty()
                )
            } else {
                container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeededWithoutPolicy()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder {
        clearAllAppNotifications(this)
        ensureMonitoringActive()
        return localBinder
    }

    private fun isActiveTelemetryAllowed(policy: ChildDevicePolicy? = null): Boolean {
        if (container.preferences.isPersonalUse()) {
            return container.preferences.isChildSetupComplete() && (policy?.protectionEnabled ?: container.preferences.isProtectionEnabled())
        }
        return ChildTelemetryGate.shouldStreamTelemetry(
            role = container.preferences.getRole(),
            isChildPaired = container.preferences.isChildPaired(),
            isChildSetupComplete = container.preferences.isChildSetupComplete(),
            isProtectionEnabled = container.preferences.isProtectionEnabled(),
            policyProtectionEnabled = policy?.protectionEnabled
        )
    }

    internal fun ensureMonitoringActive() {
        if (!container.preferences.isLocalProtectionDevice()) {
            return
        }
        if (!container.preferences.isPersonalUse()) registerConnectivityMonitor()
        synchronized(listenerLock) {
            if (localEnforcementJob?.isActive != true) {
                startLocalEnforcementObserver()
            }
        }
        if (container.preferences.isPersonalUse()) {
            syncMonitoringMode()
            return
        }
        startPresenceAndRemoteListener()
        if (container.preferences.isChildSetupComplete() && container.preferences.isPendingActivationSync()) {
            val childId = container.preferences.getOrCreateChildDeviceId()
            if (childId.isNotBlank()) {
                serviceScope.launch {
                    val synced = container.firebaseRepository.syncChildSetupActivated(
                        childDeviceId = childId,
                        setupComplete = true,
                        protectionEnabled = container.preferences.isProtectionEnabled()
                    )
                    if (synced.isSuccess) {
                        container.preferences.setPendingActivationSync(false)
                    }
                }
            }
        }
        syncMonitoringMode()
    }

    internal fun syncMonitoringMode(policy: ChildDevicePolicy? = null) {
        if (!container.preferences.isLocalProtectionDevice()) {
            stopSelfWithCleanup()
            return
        }
        val childId = container.preferences.getOrCreateChildDeviceId()
        if (isActiveTelemetryAllowed(policy)) {
            registerScreenReceiver()
            registerPackageChangeReceiver()
            val (batteryLevel, isCharging) = readBatteryStatus()
            val liveForeground = GuardianAccessibilityService.getLiveForegroundAppIfRecent()
            if (!container.preferences.isPersonalUse()) container.presenceManager.startChildPresence(
                childDeviceId = childId,
                batteryLevel = batteryLevel,
                isCharging = isCharging,
                activeAppPackage = liveForeground?.first ?: "",
                activeAppName = liveForeground?.second ?: "Protected Idle"
            )
            synchronized(listenerLock) {
                if (telemetryLoopJob?.isActive != true) {
                    startTelemetryLoop()
                }
            }
        } else {
            pauseTelemetryAndPresence(childId)
        }
    }

    private fun pauseTelemetryAndPresence(childId: String) {
        installedAppsRevision.incrementAndGet()
        synchronized(listenerLock) {
            telemetryLoopJob?.cancel()
            telemetryLoopJob = null
        }
        unregisterScreenReceiver()
        unregisterPackageChangeReceiver()
        GuardianAccessibilityService.clearLiveForeground(resetToIdle = false)
        if (childId.isNotBlank() && !container.preferences.isPersonalUse()) {
            container.presenceManager.setProtectionPausedOffline(childId)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun startLocalEnforcementObserver() {
        localEnforcementJob?.cancel()
        localEnforcementJob = serviceScope.launch {
            container.preferences.roleFlow.flatMapLatest {
                combine(
                    container.policyDao.observePolicy(),
                    currentDateKeyFlow.flatMapLatest { dateKey ->
                        container.dailyUsageDao.observeByDate(dateKey)
                    }
                ) { policyEntity, usageEntity ->
                    Triple(
                        policyEntity?.toDomain(),
                        usageEntity?.dailyReelsCount ?: 0,
                        usageEntity?.perAppReelsMap().orEmpty()
                    )
                }
            }.collectLatest { (policy, reelsCount, perAppReels) ->
                if (policy != null && container.preferences.isLocalProtectionDevice()) {
                    container.policyEnforcementCoordinator.applyPolicy(policy, reelsCount, perAppReels)
                    syncMonitoringMode(policy)
                }
            }
        }
    }

    private fun startPresenceAndRemoteListener() {
        val childId = container.preferences.getOrCreateChildDeviceId()
        if (!container.preferences.isChildPaired() || childId.isBlank()) return

        synchronized(listenerLock) {
            if (isActiveTelemetryAllowed()) {
                val (batteryLevel, isCharging) = readBatteryStatus()
                val liveForeground = GuardianAccessibilityService.getLiveForegroundAppIfRecent()
                container.presenceManager.startChildPresence(
                    childDeviceId = childId,
                    batteryLevel = batteryLevel,
                    isCharging = isCharging,
                    activeAppPackage = liveForeground?.first ?: "",
                    activeAppName = liveForeground?.second ?: "Protected Idle"
                )
            } else {
                container.presenceManager.setProtectionPausedOffline(childId)
            }

            if (bonusObserverJob?.isActive != true) {
                bonusObserverJob = serviceScope.launch {
                    container.firebaseRepository.observeChildLatestBonusRequest(childId).collect { latestReq ->
                        if (container.preferences.isChildPaired()) {
                            container.policyEnforcementCoordinator.onLatestBonusRequestUpdated(latestReq)
                        }
                    }
                }
            }

            if (parentStatusObserverJob?.isActive != true) {
                val parentId = container.preferences.getChildParentId()
                if (parentId.isNotBlank()) {
                    parentStatusObserverJob = serviceScope.launch {
                        var lastHeartbeat: Pair<Long, Long>? = null
                        container.presenceManager.observeParentStatus(parentId).collectLatest { parentStatus ->
                            if (!container.preferences.isChildPaired()) return@collectLatest
                            val pairedAtMs = container.policyDao.getPolicy()?.toDomain()?.pairedAt
                                ?.takeIf { it > 0L }
                                ?: container.preferences.getChildUsageSessionStartMs()
                            val validWindow = parentStatus.removalStartedAt <= 0L ||
                                pairedAtMs <= 0L ||
                                parentStatus.removalStartedAt >= pairedAtMs - 5_000L
                            if (validWindow && parentStatus.removalStartedAt > 0L && parentStatus.removalHeartbeatAt > 0L) {
                                val prev = lastHeartbeat
                                if (prev == null || prev.first != parentStatus.removalHeartbeatAt) {
                                    lastHeartbeat = parentStatus.removalHeartbeatAt to android.os.SystemClock.elapsedRealtime()
                                }
                            } else {
                                lastHeartbeat = null
                            }
                            if (parentStatus.hasConfirmedRemoval(pairedAtMs)) {
                                container.childUnlinkManager.unlinkLocally(
                                    deleteRemoteDocument = true,
                                    reason = "parent_uninstall"
                                )
                                stop(applicationContext)
                                return@collectLatest
                            }
                            if (!validWindow || parentStatus.removalStartedAt <= 0L) return@collectLatest
                            while (container.preferences.isChildPaired()) {
                                val nowServerMs = container.presenceManager.currentServerTimeMs()
                                val elapsedMs = android.os.SystemClock.elapsedRealtime()
                                val offlineWaitMs = parentStatus.msUntilOfflineUninstallConfirmed(nowServerMs, pairedAtMs)
                                val heartbeatWaitMs = lastHeartbeat?.second?.let { beatElapsed ->
                                    (com.example.app.domain.model.ChildPresence.REMOVAL_HEARTBEAT_TIMEOUT_MS - (elapsedMs - beatElapsed))
                                        .coerceAtLeast(0L)
                                }
                                if (parentStatus.wasUninstalled(nowServerMs, pairedAtMs) || heartbeatWaitMs == 0L) {
                                    container.childUnlinkManager.unlinkLocally(
                                        deleteRemoteDocument = true,
                                        reason = "parent_uninstall"
                                    )
                                    stop(applicationContext)
                                    return@collectLatest
                                }
                                val waitMs = listOfNotNull(offlineWaitMs, heartbeatWaitMs)
                                    .minOrNull()
                                    ?: com.example.app.domain.model.ChildPresence.REMOVAL_POLL_MAX_MS
                                delay(
                                    waitMs.coerceIn(
                                        com.example.app.domain.model.ChildPresence.REMOVAL_POLL_MIN_MS,
                                        com.example.app.domain.model.ChildPresence.REMOVAL_POLL_MAX_MS
                                    )
                                )
                            }
                        }
                    }
                }
            }

            if (policyObserverJob?.isActive == true) return
            policyObserverJob = serviceScope.launch {
                container.firebaseRepository.observeChildPolicyEvents(childId).collect { event ->
                    when (event) {
                        is com.example.app.domain.model.ChildPolicySyncEvent.Updated -> {
                            if (!container.preferences.isChildPaired()) return@collect
                            val remotePolicy = event.policy
                            if (container.preferences.getChildUsageSessionStartMs() <= 0L && remotePolicy.pairedAt > 0L) {
                                container.preferences.setChildUsageSessionStartMs(remotePolicy.pairedAt)
                            }
                            container.policyDao.upsertRemotePolicyPreservingLocalWindows(
                                PolicyEntity.fromDomain(remotePolicy)
                            )
                            val rawLocal = container.policyDao.getPolicy()?.toDomain() ?: remotePolicy
                            val localSetupCompleted = container.preferences.isChildSetupComplete()
                            val needsRemoteHeal = localSetupCompleted &&
                                (!remotePolicy.childSetupComplete ||
                                    (container.preferences.isPendingActivationSync() && !remotePolicy.protectionEnabled))
                            val updatedLocal = if (needsRemoteHeal) {
                                if (!container.preferences.isProtectionEnabled()) {
                                    container.preferences.setProtectionEnabled(true)
                                }
                                val healed = rawLocal.copy(
                                    childSetupComplete = true,
                                    protectionEnabled = true
                                )
                                container.policyDao.upsertPolicy(PolicyEntity.fromDomain(healed))
                                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                                if (nowElapsed - lastSelfHealActivationElapsedMs >= 8_000L) {
                                    lastSelfHealActivationElapsedMs = nowElapsed
                                    serviceScope.launch(Dispatchers.IO) {
                                        val synced = container.firebaseRepository.syncChildSetupActivated(
                                            childDeviceId = childId,
                                            setupComplete = true,
                                            protectionEnabled = true
                                        )
                                        if (synced.isSuccess) {
                                            container.preferences.setPendingActivationSync(false)
                                        }
                                    }
                                }
                                healed
                            } else {
                                rawLocal
                            }
                            if (updatedLocal.parentNickname.isNotBlank() || updatedLocal.parentAvatarBase64.isNotBlank()) {
                                container.preferences.setChildParentProfile(
                                    updatedLocal.parentNickname,
                                    updatedLocal.parentAvatarBase64
                                )
                            }
                            val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
                            container.policyEnforcementCoordinator.applyPolicy(
                                updatedLocal,
                                today?.dailyReelsCount ?: 0,
                                today?.perAppReelsMap().orEmpty()
                            )
                            syncMonitoringMode(updatedLocal)
                        }

                        com.example.app.domain.model.ChildPolicySyncEvent.UnlinkedByParent -> {
                            container.childUnlinkManager.unlinkLocally(deleteRemoteDocument = false)
                            stop(applicationContext)
                        }
                    }
                }
            }
        }
    }

    private fun stopSelfWithCleanup() {
        synchronized(listenerLock) {
            policyObserverJob?.cancel()
            policyObserverJob = null
            bonusObserverJob?.cancel()
            bonusObserverJob = null
            parentStatusObserverJob?.cancel()
            parentStatusObserverJob = null
        }
        localEnforcementJob?.cancel()
        telemetryLoopJob?.cancel()
        container.presenceManager.stopChildPresence()
        container.policyEnforcementCoordinator.overlayLockManager.hideOverlay()
        installedInventory = null
        syncedInstalledAppsRevision = -1L
        lastInstalledAppsRefreshElapsedMs = 0L
        lastSelfHealActivationElapsedMs = 0L
        lastPrunedDateKey = ""
        com.example.app.service.vpn.SmartControlVpnService.stop(this)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        clearAllAppNotifications(this)
        stopSelf()
    }

    private fun startTelemetryLoop() {
        telemetryLoopJob?.cancel()
        telemetryLoopJob = serviceScope.launch {
            val powerManager = getSystemService(PowerManager::class.java)
            while (isActive) {
                val interactive = powerManager?.isInteractive != false
                if (interactive) {
                    clearAllAppNotifications(this@GuardianForegroundService)
                    runCatching { enforceLocalPolicySnapshot() }
                    runCatching { collectAndSyncTelemetryOnce() }
                } else {
                    // Screen is off: skip heavy UsageStats/NetworkStats IPC & RTDB writes, keep schedule/lock check light.
                    runCatching { enforceLocalPolicySnapshot() }
                }
                val waitMs = if (interactive) TELEMETRY_INTERVAL_MS else TELEMETRY_SCREEN_OFF_INTERVAL_MS
                withTimeoutOrNull(waitMs) { telemetryWakeSignal.receive() }
            }
        }
    }

    private suspend fun enforceLocalPolicySnapshot() {
        val prefs = container.preferences
        if (!prefs.isLocalProtectionDevice()) return
        val role = prefs.getRole()
        val db = container.database
        val todayKey = AppPreferences.todayDateKey()
        currentDateKeyFlow.value = todayKey
        val policy = db.policyDao().getPolicy()?.toDomain() ?: return
        val today = db.dailyUsageDao().getByDate(todayKey)
        if (prefs.getRole() != role) return
        container.policyEnforcementCoordinator.applyPolicy(
            policy,
            today?.dailyReelsCount ?: 0,
            today?.perAppReelsMap().orEmpty()
        )
    }

    private suspend fun collectAndSyncTelemetryOnce() = telemetryMutex.withLock {
        val prefs = container.preferences
        if (!prefs.isLocalProtectionDevice()) return@withLock
        val role = prefs.getRole()
        val isPersonal = role == AppRole.PERSONAL
        val db = container.database
        val policyDao = db.policyDao()
        val usageDao = db.dailyUsageDao()
        val netUsageDao = db.appNetworkUsageDao()
        val childId = prefs.getOrCreateChildDeviceId()
        val prePolicy = policyDao.getPolicy()?.toDomain()
        if (prefs.getRole() != role) return@withLock
        if (!isActiveTelemetryAllowed(prePolicy)) {
            pauseTelemetryAndPresence(childId)
            return@withLock
        }
        val now = System.currentTimeMillis()
        val dateKey = AppPreferences.todayDateKey(now)
        currentDateKeyFlow.value = dateKey

        if (lastPrunedDateKey != dateKey) {
            lastPrunedDateKey = dateKey
            val cutoffKey = AppPreferences.todayDateKey(now - 7L * 24L * 3_600_000L)
            val usageCutoffKey = AppPreferences.todayDateKey(now - USAGE_HISTORY_DAYS * 24L * 3_600_000L)
            runCatching {
                netUsageDao.deleteOlderThan(cutoffKey)
                usageDao.deleteOlderThan(usageCutoffKey)
            }
        }

        // Runs beside the sync so that a slow connection cannot hold it up.
        serviceScope.launch { container.reelsRulesLoader.refreshIfDue(container.firebaseRepository.isOnline()) }

        val screenSnapshot = container.usageStatsCollector.collectTodayScreenTime(now)
        val networkStats = container.networkUsageCollector.collectTodayNetworkUsage(now)
        if (prefs.getRole() != role) return@withLock
        if (!isActiveTelemetryAllowed()) {
            pauseTelemetryAndPresence(childId)
            return@withLock
        }

        val dailyEntity: DailyUsageEntity = usageDao.updateScreenTimeMetrics(
            date = dateKey,
            totalScreenTimeMs = screenSnapshot.totalScreenTimeMs,
            facebookTimeMs = screenSnapshot.facebookTimeMs,
            instagramTimeMs = screenSnapshot.instagramTimeMs,
            youtubeTimeMs = screenSnapshot.youtubeTimeMs,
            tiktokTimeMs = screenSnapshot.tiktokTimeMs,
            nowMs = now,
            // A linked phone only shares the apps that its parent sees in the app list.
            appUsageMs = installedInventory?.takeIf { !isPersonal }
                ?.let { inventory -> screenSnapshot.packageUsageMs.filterKeys { it in inventory.apps } }
                ?: screenSnapshot.packageUsageMs
        )

        if (networkStats.isNotEmpty() && isActiveTelemetryAllowed() && prefs.getRole() == role) {
            val entities = networkStats.map { item ->
                AppNetworkUsageEntity(
                    date = dateKey,
                    packageName = item.packageName,
                    appName = item.appName,
                    wifiBytes = item.wifiBytes,
                    mobileBytes = item.mobileBytes,
                    isSocialApp = item.isSocialApp,
                    lastUpdatedAt = now,
                    syncedToRemote = false
                )
            }
            netUsageDao.upsertPreservingMax(entities)
        }

        val policy = policyDao.getPolicy()?.toDomain()
        if (prefs.getRole() != role) return@withLock
        if (!isActiveTelemetryAllowed(policy)) {
            pauseTelemetryAndPresence(childId)
            return@withLock
        }
        if (isPersonal || prefs.isPersonalUse()) return@withLock
        val (batteryLevel, isCharging) = readBatteryStatus()
        val latestDailyEntity = usageDao.getByDate(dateKey) ?: dailyEntity
        val liveA11yForeground = GuardianAccessibilityService.getLiveForegroundAppIfRecent(maxAgeMs = 120_000L)
        val effectivePkg = liveA11yForeground?.first ?: screenSnapshot.currentForegroundPackage
        val effectiveAppName = liveA11yForeground?.second ?: screenSnapshot.currentForegroundName
        container.presenceManager.updateChildLiveTelemetry(
            childDeviceId = childId,
            batteryLevel = batteryLevel,
            isCharging = isCharging,
            activeAppPackage = effectivePkg,
            activeAppName = effectiveAppName
        )

        if (policy != null && isActiveTelemetryAllowed(policy) && prefs.getRole() == role) {
            container.policyEnforcementCoordinator.applyPolicy(
                policy,
                latestDailyEntity.dailyReelsCount,
                latestDailyEntity.perAppReelsMap()
            )
        }

        if (!isActiveTelemetryAllowed(policy) || prefs.getRole() != role) {
            pauseTelemetryAndPresence(childId)
            return@withLock
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        val revision = installedAppsRevision.get()
        val installedAppsToSync = if (
            revision != syncedInstalledAppsRevision ||
            nowElapsed - lastInstalledAppsRefreshElapsedMs >= INSTALLED_APPS_REFRESH_MS
        ) {
            runCatching { container.usageStatsCollector.readInstalledAppInventory() }.getOrNull()
        } else {
            null
        }
        val installed = installedAppsToSync ?: installedInventory
        val syncedDailyEntity = usageDao.getByDate(dateKey) ?: latestDailyEntity
        if (prefs.getRole() != role) return@withLock
        val vpnReady = runCatching { android.net.VpnService.prepare(this) == null }.getOrDefault(false)
        val result = container.firebaseRepository.pushChildTelemetry(
            childDeviceId = childId,
            dateKey = dateKey,
            dailyUsage = syncedDailyEntity,
            reelsLimit = policy?.reelsLimit ?: 0,
            networkStats = networkStats,
            batteryLevel = batteryLevel,
            isCharging = isCharging,
            activeAppPackage = effectivePkg,
            activeAppName = effectiveAppName,
            extraAppUsageMs = installed?.let { inventory -> screenSnapshot.packageUsageMs.filterKeys { it in inventory.apps } }
                ?: screenSnapshot.packageUsageMs,
            installedApps = installedAppsToSync,
            includeAppUsageMaps = true,
            vpnReady = vpnReady
        )
        if (result.getOrDefault(false) && installedAppsToSync != null) {
            installedInventory = installedAppsToSync
            syncedInstalledAppsRevision = revision
            lastInstalledAppsRefreshElapsedMs = nowElapsed
        }
    }

    private fun readBatteryStatus(): Pair<Int, Boolean> = readDeviceBatteryStatus(this)

    private fun registerConnectivityMonitor() {
        synchronized(receiverLock) {
            if (networkCallbackRegistered) return
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            runCatching {
                cm.registerDefaultNetworkCallback(networkCallback)
                networkCallbackRegistered = true
            }
        }
    }

    private fun registerScreenReceiver() {
        synchronized(receiverLock) {
            if (screenReceiverRegistered) return
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenReceiverRegistered = true
        }
    }

    private fun unregisterScreenReceiver() {
        synchronized(receiverLock) {
            if (!screenReceiverRegistered) return
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
    }

    private fun registerPackageChangeReceiver() {
        synchronized(receiverLock) {
            if (packageChangeReceiverRegistered) return
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(
                this,
                packageChangeReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            packageChangeReceiverRegistered = true
        }
    }

    private fun unregisterPackageChangeReceiver() {
        synchronized(receiverLock) {
            if (!packageChangeReceiverRegistered) return
            runCatching { unregisterReceiver(packageChangeReceiver) }
            packageChangeReceiverRegistered = false
        }
    }

    override fun onDestroy() {
        synchronized(receiverLock) {
            if (networkCallbackRegistered) {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                runCatching { cm?.unregisterNetworkCallback(networkCallback) }
                networkCallbackRegistered = false
            }
        }
        unregisterScreenReceiver()
        unregisterPackageChangeReceiver()
        synchronized(bindLock) {
            bindGeneration++
            if (activeInstance === this) {
                activeInstance = null
                isBound = false
                isBinding = false
            }
        }
        container.presenceManager.stopChildPresence()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val USAGE_HISTORY_DAYS = 31L

        fun readDeviceBatteryStatus(context: Context, intent: Intent? = null): Pair<Int, Boolean> {
            val batteryIntent = intent ?: runCatching {
                context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }.getOrNull()
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else -1
            val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            return pct to charging
        }

        const val ACTION_STOP = "com.example.app.monitor.STOP"
        private const val ACTION_LOCAL_BIND = "com.example.app.monitor.LOCAL_BIND"
        private val LEGACY_CHANNEL_IDS = listOf(
            "shieldguard_protection",
            "system_bg_sync_v2",
            "shieldguard_vpn_channel",
            "system_net_sync_v2"
        )
        private const val NOTIFICATION_ID = 4201
        private const val TELEMETRY_INTERVAL_MS = 20_000L
        private const val TELEMETRY_SCREEN_OFF_INTERVAL_MS = 60_000L
        private const val INSTALLED_APPS_REFRESH_MS = 180_000L

        private val bindLock = Any()
        @Volatile
        private var isBound = false
        @Volatile
        private var isBinding = false
        @Volatile
        private var bindGeneration = 0L
        @Volatile
        private var activeInstance: GuardianForegroundService? = null

        private val serviceConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val instance = (service as? LocalBinder)?.getService()
                var stale = false
                synchronized(bindLock) {
                    if (!isBinding && !isBound) {
                        stale = true
                    } else {
                        isBound = instance != null
                        isBinding = false
                        activeInstance = instance
                    }
                }
                if (stale) {
                    instance?.stopSelfWithCleanup()
                    return
                }
                instance?.ensureMonitoringActive()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                synchronized(bindLock) {
                    isBound = false
                    isBinding = false
                    activeInstance = null
                }
            }

            override fun onBindingDied(name: ComponentName?) {
                onServiceDisconnected(name)
            }

            override fun onNullBinding(name: ComponentName?) {
                onServiceDisconnected(name)
            }
        }

        fun clearAllAppNotifications(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching {
                manager.cancel(NOTIFICATION_ID)
                manager.activeNotifications.filterNot {
                    it.tag == PrayerReminderAlarm.NOTIFICATION_TAG || it.id == PrayerReminderAlarm.RINGING_ID
                }
                    .forEach { manager.cancel(it.tag, it.id) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching {
                    manager.notificationChannels?.filterNot { it.id == PrayerReminderAlarm.CHANNEL_ID }?.forEach { ch ->
                        runCatching { manager.deleteNotificationChannel(ch.id) }
                    }
                }
                LEGACY_CHANNEL_IDS.forEach { channelId ->
                    runCatching { manager.deleteNotificationChannel(channelId) }
                }
            }
        }

        fun start(context: Context) {
            val appCtx = context.applicationContext
            clearAllAppNotifications(appCtx)
            synchronized(bindLock) {
                val currentInstance = activeInstance
                if (isBound && currentInstance != null) {
                    currentInstance.ensureMonitoringActive()
                    return
                }
                if (isBinding) {
                    return
                }
                bindGeneration++
                val bindIntent = Intent(appCtx, GuardianForegroundService::class.java).apply {
                    action = ACTION_LOCAL_BIND
                }
                val bound = runCatching {
                    appCtx.bindService(
                        bindIntent,
                        serviceConnection,
                        Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT
                    )
                }.getOrDefault(false)
                if (bound) {
                    isBinding = true
                } else {
                    // Fallback without calling startForegroundService so no notification is posted
                    runCatching {
                        appCtx.startService(Intent(appCtx, GuardianForegroundService::class.java))
                    }
                }
            }
        }

        fun syncProtectionState(context: Context) {
            val appCtx = context.applicationContext
            val currentInstance = synchronized(bindLock) { activeInstance }
            if (currentInstance != null) {
                currentInstance.syncMonitoringMode()
            } else {
                start(appCtx)
            }
        }

        fun notifyVpnPermissionChanged(context: Context) {
            val appCtx = context.applicationContext
            val currentInstance = synchronized(bindLock) { activeInstance }
            if (currentInstance != null) {
                currentInstance.serviceScope.launch {
                    val policy = currentInstance.container.policyDao.getPolicy()?.toDomain()
                    if (policy != null) {
                        val today = currentInstance.container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
                        currentInstance.container.policyEnforcementCoordinator.applyPolicy(
                            policy,
                            today?.dailyReelsCount ?: 0,
                            today?.perAppReelsMap().orEmpty()
                        )
                    }
                    runCatching { currentInstance.collectAndSyncTelemetryOnce() }
                }
            } else {
                start(appCtx)
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            clearAllAppNotifications(appCtx)
            val svcToStop: GuardianForegroundService?
            synchronized(bindLock) {
                bindGeneration++
                if (isBound || isBinding) {
                    runCatching { appCtx.unbindService(serviceConnection) }
                }
                isBound = false
                isBinding = false
                svcToStop = activeInstance
                activeInstance = null
            }
            svcToStop?.stopSelfWithCleanup()
            runCatching {
                appCtx.stopService(Intent(appCtx, GuardianForegroundService::class.java))
            }
        }
    }
}
