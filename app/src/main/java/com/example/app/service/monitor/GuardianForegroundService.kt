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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class GuardianForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var policyObserverJob: Job? = null
    private var localEnforcementJob: Job? = null
    private var telemetryLoopJob: Job? = null
    private var networkCallbackRegistered = false
    private var screenReceiverRegistered = false

    private val container by lazy { (application as GuardianApplication).container }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    serviceScope.launch {
                        val policy = container.policyDao.getPolicy()?.toDomain() ?: return@launch
                        container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                    }
                }
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            serviceScope.launch {
                val childId = container.preferences.getOrCreateChildDeviceId()
                if (container.preferences.isChildPaired()) {
                    container.firebaseRepository.flushPendingEvents(childId)
                    collectAndSyncTelemetryOnce()
                    startPresenceAndRemoteListener()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        startForegroundCompat()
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

        startForegroundCompat()
        startPresenceAndRemoteListener()
        serviceScope.launch {
            val policy = container.policyDao.getPolicy()?.toDomain()
            val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
            if (policy != null) {
                container.policyEnforcementCoordinator.applyPolicy(policy, today?.dailyReelsCount ?: 0)
            }
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startLocalEnforcementObserver() {
        localEnforcementJob?.cancel()
        localEnforcementJob = serviceScope.launch {
            val todayKey = AppPreferences.todayDateKey()
            combine(
                container.policyDao.observePolicy(),
                container.dailyUsageDao.observeByDate(todayKey)
            ) { policyEntity, usageEntity ->
                policyEntity?.toDomain() to (usageEntity?.dailyReelsCount ?: 0)
            }.collectLatest { (policy, reelsCount) ->
                if (policy != null) {
                    container.policyEnforcementCoordinator.applyPolicy(policy, reelsCount)
                }
            }
        }
    }

    private fun startPresenceAndRemoteListener() {
        val childId = container.preferences.getOrCreateChildDeviceId()
        if (!container.preferences.isChildPaired() || childId.isBlank()) return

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
            container.firebaseRepository.observeChildPolicyEvents(childId).collectLatest { event ->
                when (event) {
                    is com.example.app.domain.model.ChildPolicySyncEvent.Updated -> {
                        val remotePolicy = event.policy
                        container.policyDao.upsertPolicy(PolicyEntity.fromDomain(remotePolicy))
                        val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
                        container.policyEnforcementCoordinator.applyPolicy(
                            remotePolicy,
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

    private fun stopSelfWithCleanup() {
        policyObserverJob?.cancel()
        localEnforcementJob?.cancel()
        telemetryLoopJob?.cancel()
        container.presenceManager.stopChildPresence()
        container.policyEnforcementCoordinator.overlayLockManager.hideOverlay()
        stopForeground(STOP_FOREGROUND_REMOVE)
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
        val policy = container.policyDao.getPolicy()?.toDomain() ?: return
        val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
        container.policyEnforcementCoordinator.applyPolicy(policy, today?.dailyReelsCount ?: 0)
    }

    private suspend fun collectAndSyncTelemetryOnce() {
        if (!container.preferences.isChildPaired()) return
        val childId = container.preferences.getOrCreateChildDeviceId()
        val now = System.currentTimeMillis()
        val dateKey = AppPreferences.todayDateKey(now)

        val screenSnapshot = container.usageStatsCollector.collectTodayScreenTime(now)
        val dailyEntity: DailyUsageEntity = container.dailyUsageDao.updateScreenTimeMetrics(
            date = dateKey,
            totalScreenTimeMs = screenSnapshot.totalScreenTimeMs,
            facebookTimeMs = screenSnapshot.facebookTimeMs,
            instagramTimeMs = screenSnapshot.instagramTimeMs,
            youtubeTimeMs = screenSnapshot.youtubeTimeMs,
            tiktokTimeMs = screenSnapshot.tiktokTimeMs,
            nowMs = now
        )

        val networkStats = container.networkUsageCollector.collectTodayNetworkUsage(now)
        if (networkStats.isNotEmpty()) {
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
            container.appNetworkUsageDao.upsertAll(entities)
        }

        val (batteryLevel, isCharging) = readBatteryStatus()
        container.presenceManager.updateChildLiveTelemetry(
            childDeviceId = childId,
            batteryLevel = batteryLevel,
            isCharging = isCharging,
            activeAppPackage = screenSnapshot.currentForegroundPackage,
            activeAppName = screenSnapshot.currentForegroundName
        )

        val policy = container.policyDao.getPolicy()?.toDomain()
        if (policy != null) {
            container.policyEnforcementCoordinator.applyPolicy(policy, dailyEntity.dailyReelsCount)
        }

        container.firebaseRepository.pushChildTelemetry(
            childDeviceId = childId,
            dateKey = dateKey,
            dailyUsage = dailyEntity,
            reelsLimit = policy?.reelsLimit ?: 100,
            networkStats = networkStats,
            batteryLevel = batteryLevel,
            isCharging = isCharging,
            activeAppPackage = screenSnapshot.currentForegroundPackage,
            activeAppName = screenSnapshot.currentForegroundName,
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
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ShieldGuard Background Protection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Maintains parental safety limits, offline enforcement, and sync."
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            101,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle("ShieldGuard Protection Active")
            .setContentText("Digital wellbeing limits and remote rules are protected.")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.example.app.monitor.STOP"
        private const val CHANNEL_ID = "shieldguard_protection"
        private const val NOTIFICATION_ID = 4201
        private const val TELEMETRY_INTERVAL_MS = 25_000L

        fun start(context: Context) {
            val intent = Intent(context.applicationContext, GuardianForegroundService::class.java)
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context.applicationContext, GuardianForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.applicationContext.startService(intent) }
        }
    }
}
