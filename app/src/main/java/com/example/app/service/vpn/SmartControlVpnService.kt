package com.example.app.service.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.app.MainActivity
import com.example.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.IOException

class SmartControlVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var packetLoopJob: Job? = null
    private var currentBlockedPackages: Set<String> = emptySet()

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpnTunnel()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_OR_UPDATE, null -> {
                val packages = intent?.getStringArrayListExtra(EXTRA_BLOCKED_PACKAGES)?.toSet() ?: emptySet()
                if (packages.isEmpty()) {
                    stopVpnTunnel()
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundWithNotification(packages.size)
                establishOrRebuildTunnel(packages)
            }
        }
        return START_STICKY
    }

    private fun startForegroundWithNotification(blockedCount: Int) {
        val notification = buildNotification(blockedCount)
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

    private fun establishOrRebuildTunnel(requestedPackages: Set<String>) {
        if (requestedPackages == currentBlockedPackages && vpnInterface != null) {
            return
        }

        if (prepare(this) != null) {
            stopVpnTunnel()
            stopSelf()
            return
        }

        tearDownInterfaceOnly()

        val builder = Builder()
            .setSession("ShieldGuard Selective Firewall")
            .setMtu(1500)
            .addAddress("10.111.222.1", 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("10.111.222.2")

        runCatching {
            builder.addAddress("fd00:1:fd00:1::1", 64)
            builder.addRoute("::", 0)
        }

        // CRITICAL: addAllowedApplication() puts ONLY blocked social apps onto the sinkhole TUN.
        // If 0 packages succeed, we MUST NOT call establish(), otherwise all device traffic would route here.
        var addedCount = 0
        val effectiveSet = LinkedHashSet<String>()
        for (pkg in requestedPackages) {
            try {
                builder.addAllowedApplication(pkg)
                effectiveSet.add(pkg)
                addedCount++
            } catch (_: PackageManager.NameNotFoundException) {
                // App not installed on child device
            }
        }

        if (addedCount == 0) {
            currentBlockedPackages = emptySet()
            _blockedPackagesFlow.value = emptySet()
            _isVpnRunning.value = false
            stopForegroundCompat()
            stopSelf()
            return
        }

        val tun = runCatching { builder.establish() }.getOrNull()
        if (tun == null) {
            currentBlockedPackages = emptySet()
            _blockedPackagesFlow.value = emptySet()
            _isVpnRunning.value = false
            stopForegroundCompat()
            stopSelf()
            return
        }

        vpnInterface = tun
        currentBlockedPackages = effectiveSet
        _blockedPackagesFlow.value = effectiveSet
        _isVpnRunning.value = true

        packetLoopJob = serviceScope.launch {
            val buffer = ByteArray(32_767)
            val input = FileInputStream(tun.fileDescriptor)
            try {
                while (isActive && vpnInterface === tun) {
                    val readBytes = input.read(buffer)
                    if (readBytes < 0) break
                    // Packets from internet-blocked social apps are intentionally discarded here.
                }
            } catch (_: IOException) {
                // Expected when interface closes during stop/rebuild
            } finally {
                runCatching { input.close() }
            }
        }
    }

    private fun tearDownInterfaceOnly() {
        packetLoopJob?.cancel()
        packetLoopJob = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
    }

    private fun stopVpnTunnel() {
        tearDownInterfaceOnly()
        currentBlockedPackages = emptySet()
        _blockedPackagesFlow.value = emptySet()
        _isVpnRunning.value = false
        stopForegroundCompat()
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onRevoke() {
        stopVpnTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpnTunnel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ShieldGuard Selective Network Shield",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Selectively restricts internet for parent-blocked social media apps."
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(blockedCount: Int): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            102,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle("ShieldGuard Network Shield Active")
            .setContentText("Internet restricted for $blockedCount selected app(s)")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        const val ACTION_START_OR_UPDATE = "com.example.app.vpn.START_OR_UPDATE"
        const val ACTION_STOP = "com.example.app.vpn.STOP"
        const val EXTRA_BLOCKED_PACKAGES = "extra_blocked_packages"

        private const val CHANNEL_ID = "shieldguard_vpn_channel"
        private const val NOTIFICATION_ID = 4202

        private val _isVpnRunning = MutableStateFlow(false)
        val isVpnRunning: StateFlow<Boolean> = _isVpnRunning.asStateFlow()

        private val _blockedPackagesFlow = MutableStateFlow<Set<String>>(emptySet())
        val blockedPackagesFlow: StateFlow<Set<String>> = _blockedPackagesFlow.asStateFlow()

        fun startOrUpdate(context: Context, blockedPackages: Set<String>) {
            if (blockedPackages.isEmpty()) {
                stop(context)
                return
            }
            if (prepare(context) != null) return
            val intent = Intent(context, SmartControlVpnService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putStringArrayListExtra(EXTRA_BLOCKED_PACKAGES, ArrayList(blockedPackages))
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            if (!_isVpnRunning.value) return
            val intent = Intent(context, SmartControlVpnService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
