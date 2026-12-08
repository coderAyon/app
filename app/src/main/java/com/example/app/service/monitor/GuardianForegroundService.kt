package com.example.app.service.monitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.app.GuardianApplication
import com.example.app.MainActivity
import com.example.app.R
import com.example.app.data.local.AppNetworkUsageEntity
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.DailyUsageEntity
import com.example.app.data.local.PolicyEntity
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.HideAppMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class GuardianForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val listenerLock = Any()
    private val telemetryMutex = Mutex()
    private val currentDateKeyFlow = MutableStateFlow(AppPreferences.todayDateKey())
    private var policyObserverJob: Job? = null
    private var localEnforcementJob: Job? = null
    private var telemetryLoopJob: Job? = null
    private var networkCallbackRegistered = false
    private var screenReceiverRegistered = false
    @Volatile
    private var lastPrunedDateKey: String = ""

    @Volatile
    private var lastNotifiedKey: String? = null

    private val container by lazy { (application as GuardianApplication).container }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    serviceScope.launch {
                        val policy = container.policyDao.getPolicy()?.toDomain()
                        if (policy != null) {
                            container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                        } else {
                            container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeededWithoutPolicy()
                        }
                    }
                }
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!container.preferences.isChildPaired()) return
            startPresenceAndRemoteListener()
            serviceScope.launch {
                val childId = container.preferences.getOrCreateChildDeviceId()
                if (container.preferences.isChildPaired()) {
                    runCatching { container.firebaseRepository.flushPendingEvents(childId) }
                    runCatching { collectAndSyncTelemetryOnce() }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        if (!startForegroundCompat()) {
            stopSelf()
            return
        }
        registerScreenReceiver()
        registerConnectivityMonitor()
        startLocalEnforcementObserver()
        startPresenceAndRemoteListener()
        startTelemetryLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfWithCleanup()
            return START_NOT_STICKY
        }

        if (container.preferences.getRole() != AppRole.CHILD || !container.preferences.isChildPaired()) {
            stopSelfWithCleanup()
            return START_NOT_STICKY
        }

        if (!startForegroundCompat()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (localEnforcementJob?.isActive != true) {
            startLocalEnforcementObserver()
        }
        if (telemetryLoopJob?.isActive != true) {
            startTelemetryLoop()
        }
        startPresenceAndRemoteListener()
        serviceScope.launch {
            if (!container.preferences.isChildPaired()) return@launch
            val policy = container.policyDao.getPolicy()?.toDomain()
            val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
            if (policy != null) {
                container.policyEnforcementCoordinator.applyPolicy(policy, today?.dailyReelsCount ?: 0)
            } else {
                container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeededWithoutPolicy()
            }
        }
        return START_STICKY
    }

    private fun startForegroundCompat(): Boolean {
        val notification = buildNotification()
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.getOrDefault(false)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun startLocalEnforcementObserver() {
        localEnforcementJob?.cancel()
        localEnforcementJob = serviceScope.launch {
            combine(
                container.policyDao.observePolicy(),
                currentDateKeyFlow.flatMapLatest { dateKey ->
                    container.dailyUsageDao.observeByDate(dateKey)
                }
            ) { policyEntity, usageEntity ->
                policyEntity?.toDomain() to (usageEntity?.dailyReelsCount ?: 0)
            }.collectLatest { (policy, reelsCount) ->
                if (policy != null && container.preferences.isChildPaired()) {
                    container.policyEnforcementCoordinator.applyPolicy(policy, reelsCount)
                }
            }
        }
    }

    private fun startPresenceAndRemoteListener() {
        val childId = container.preferences.getOrCreateChildDeviceId()
        if (!container.preferences.isChildPaired() || childId.isBlank()) return

        synchronized(listenerLock) {
            val (batteryLevel, isCharging) = readBatteryStatus()
            container.presenceManager.startChildPresence(
                childDeviceId = childId,
                batteryLevel = batteryLevel,
                isCharging = isCharging,
                activeAppPackage = "",
                activeAppName = "Protected Idle"
            )

            if (policyObserverJob?.isActive == true) return
            policyObserverJob = serviceScope.launch {
                container.firebaseRepository.observeChildPolicyEvents(childId).collect { event ->
                    when (event) {
                        is com.example.app.domain.model.ChildPolicySyncEvent.Updated -> {
                            if (!container.preferences.isChildPaired()) return@collect
                            val remotePolicy = event.policy
                            container.policyDao.upsertRemotePolicyPreservingLocalWindows(
                                PolicyEntity.fromDomain(remotePolicy)
                            )
                            val updatedLocal = container.policyDao.getPolicy()?.toDomain() ?: remotePolicy
                            val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
                            refreshStealthNotificationIfNeeded(
                                isHidden = updatedLocal.effectiveHideAppMode() != HideAppMode.VISIBLE,
                                isProtectionPaused = !updatedLocal.protectionEnabled
                            )
                            container.policyEnforcementCoordinator.applyPolicy(
                                updatedLocal,
                                today?.dailyReelsCount ?: 0
                            )
                        }

                        com.example.app.domain.model.ChildPolicySyncEvent.UnlinkedByParent -> {
                            container.childUnlinkManager.unlinkLocally(deleteRemoteDocument = false)
                            stopSelfWithCleanup()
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
        }
        localEnforcementJob?.cancel()
        telemetryLoopJob?.cancel()
        container.presenceManager.stopChildPresence()
        container.policyEnforcementCoordinator.overlayLockManager.hideOverlay()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun startTelemetryLoop() {
        telemetryLoopJob?.cancel()
        telemetryLoopJob = serviceScope.launch {
            while (isActive) {
                runCatching { enforceLocalPolicySnapshot() }
                runCatching { collectAndSyncTelemetryOnce() }
                delay(TELEMETRY_INTERVAL_MS)
            }
        }
    }

    private suspend fun enforceLocalPolicySnapshot() {
        if (!container.preferences.isChildPaired()) return
        val todayKey = AppPreferences.todayDateKey()
        currentDateKeyFlow.value = todayKey
        val policy = container.policyDao.getPolicy()?.toDomain() ?: return
        val today = container.dailyUsageDao.getByDate(todayKey)
        container.policyEnforcementCoordinator.applyPolicy(policy, today?.dailyReelsCount ?: 0)
    }

    private suspend fun collectAndSyncTelemetryOnce() = telemetryMutex.withLock {
        if (!container.preferences.isChildPaired()) return@withLock
        val childId = container.preferences.getOrCreateChildDeviceId()
        val now = System.currentTimeMillis()
        val dateKey = AppPreferences.todayDateKey(now)
        currentDateKeyFlow.value = dateKey

        if (lastPrunedDateKey != dateKey) {
            lastPrunedDateKey = dateKey
            val cutoffKey = AppPreferences.todayDateKey(now - 7L * 24L * 3_600_000L)
            runCatching {
                container.appNetworkUsageDao.deleteOlderThan(cutoffKey)
                container.dailyUsageDao.deleteOlderThan(cutoffKey)
            }
        }

        val screenSnapshot = container.usageStatsCollector.collectTodayScreenTime(now)
        val networkStats = container.networkUsageCollector.collectTodayNetworkUsage(now)
        if (!container.preferences.isChildPaired()) return@withLock

        val dailyEntity: DailyUsageEntity = container.dailyUsageDao.updateScreenTimeMetrics(
            date = dateKey,
            totalScreenTimeMs = screenSnapshot.totalScreenTimeMs,
            facebookTimeMs = screenSnapshot.facebookTimeMs,
            instagramTimeMs = screenSnapshot.instagramTimeMs,
            youtubeTimeMs = screenSnapshot.youtubeTimeMs,
            tiktokTimeMs = screenSnapshot.tiktokTimeMs,
            nowMs = now
        )

        if (networkStats.isNotEmpty() && container.preferences.isChildPaired()) {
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
            container.appNetworkUsageDao.upsertPreservingMax(entities)
        }

        val (batteryLevel, isCharging) = readBatteryStatus()
        val policy = container.policyDao.getPolicy()?.toDomain()
        val effectiveAppName = if (policy?.protectionEnabled == false) {
            "Protection Paused"
        } else {
            screenSnapshot.currentForegroundName
        }
        if (!container.preferences.isChildPaired()) return@withLock
        container.presenceManager.updateChildLiveTelemetry(
            childDeviceId = childId,
            batteryLevel = batteryLevel,
            isCharging = isCharging,
            activeAppPackage = screenSnapshot.currentForegroundPackage,
            activeAppName = effectiveAppName
        )

        if (policy != null && container.preferences.isChildPaired()) {
            refreshStealthNotificationIfNeeded(
                isHidden = policy.effectiveHideAppMode() != HideAppMode.VISIBLE,
                isProtectionPaused = !policy.protectionEnabled
            )
            container.policyEnforcementCoordinator.applyPolicy(policy, dailyEntity.dailyReelsCount)
        }

        if (!container.preferences.isChildPaired()) return@withLock
        container.firebaseRepository.pushChildTelemetry(
            childDeviceId = childId,
            dateKey = dateKey,
            dailyUsage = dailyEntity,
            reelsLimit = policy?.reelsLimit ?: 100,
            networkStats = networkStats,
            batteryLevel = batteryLevel,
            isCharging = isCharging,
            activeAppPackage = screenSnapshot.currentForegroundPackage,
            activeAppName = effectiveAppName,
            extraAppUsageMs = screenSnapshot.packageUsageMs
        )
    }

    private fun readBatteryStatus(): Pair<Int, Boolean> {
        val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    private fun registerConnectivityMonitor() {
        if (networkCallbackRegistered) return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        }
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        screenReceiverRegistered = true
    }

    override fun onDestroy() {
        if (networkCallbackRegistered) {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            runCatching { cm?.unregisterNetworkCallback(networkCallback) }
            networkCallbackRegistered = false
        }
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        container.presenceManager.stopChildPresence()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
            val channel = NotificationChannel(
                CHANNEL_ID,
                "System Sync Service",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Background system optimization."
                setShowBadge(false)
                setSound(null, null)
                enableLights(false)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun refreshStealthNotificationIfNeeded(
        isHidden: Boolean,
        isProtectionPaused: Boolean
    ) {
        val key = "${isHidden}_$isProtectionPaused"
        if (lastNotifiedKey == key) return
        lastNotifiedKey = key
        val manager = getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification(isHidden, isProtectionPaused)) }
    }

    private fun buildNotification(
        isHidden: Boolean = container.preferences.getChildHideAppMode() != HideAppMode.VISIBLE,
        isProtectionPaused: Boolean = !container.preferences.isProtectionEnabled()
    ): Notification {
        lastNotifiedKey = "${isHidden}_$isProtectionPaused"
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            101,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (isHidden || !isProtectionPaused) {
            "Android System Service"
        } else {
            "Device Sync Paused"
        }
        val content = if (isProtectionPaused && !isHidden) {
            "Background sync ready"
        } else {
            "Background optimization active"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_system_sync)
            .setContentTitle(title)
            .setContentText(content)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFAULT)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.example.app.monitor.STOP"
        private const val LEGACY_CHANNEL_ID = "shieldguard_protection"
        private const val CHANNEL_ID = "system_bg_sync_v2"
        private const val NOTIFICATION_ID = 4201
        private const val TELEMETRY_INTERVAL_MS = 25_000L

        fun start(context: Context) {
            val intent = Intent(context.applicationContext, GuardianForegroundService::class.java)
            runCatching { ContextCompat.startForegroundService(context.applicationContext, intent) }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                appCtx.stopService(Intent(appCtx, GuardianForegroundService::class.java))
            }
        }
    }
}
