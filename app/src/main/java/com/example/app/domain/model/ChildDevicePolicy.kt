package com.example.app.domain.model

data class ChildDevicePolicy(
    val childDeviceId: String = "",
    val parentId: String = "",
    val deviceName: String = "Child Phone",
    val parentPinHash: String = "",
    val reelsLimit: Int = 100,
    val isDeviceLocked: Boolean = false,
    val studyModeEnabled: Boolean = false,
    val cutAllSocialInternet: Boolean = false,
    val blockedPackages: Set<String> = emptySet(),
    val internetBlockedPackages: Set<String> = emptySet(),
    val emergencyUnlockedUntilMs: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun effectiveBlockedPackages(): Set<String> {
        val base = SocialAppCatalog.expandWithAliases(blockedPackages)
        return if (studyModeEnabled) {
            base + SocialAppCatalog.allTrackedPackagesIncludingAliases()
        } else {
            base
        }
    }

    fun effectiveInternetBlockedPackages(): Set<String> {
        val base = SocialAppCatalog.expandWithAliases(internetBlockedPackages)
        return if (cutAllSocialInternet) {
            base + SocialAppCatalog.allTrackedPackagesIncludingAliases()
        } else {
            base
        }
    }

    fun isRemoteLockActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        return isDeviceLocked && nowMs > emergencyUnlockedUntilMs
    }
}

data class ChildPresence(
    val online: Boolean = false,
    val lastSeen: Long = 0L,
    val batteryLevel: Int = -1,
    val isCharging: Boolean = false,
    val activeAppPackage: String = "",
    val activeAppName: String = "Idle"
)

data class AppNetworkStats(
    val packageName: String,
    val appName: String,
    val wifiBytes: Long,
    val mobileBytes: Long,
    val isSocialApp: Boolean
) {
    val totalBytes: Long get() = wifiBytes + mobileBytes
}

data class ChildDeviceDashboardState(
    val policy: ChildDevicePolicy,
    val presence: ChildPresence = ChildPresence(),
    val dailyReelsCount: Int = 0,
    val totalScreenTimeMs: Long = 0L,
    val socialAppUsageMs: Map<String, Long> = emptyMap(),
    val appNetworkStats: List<AppNetworkStats> = emptyList(),
    val lastTelemetryAt: Long = 0L
)

data class PairingCodeSession(
    val code: String,
    val parentId: String,
    val parentPinHash: String,
    val qrPayload: String,
    val createdAt: Long,
    val expiresAt: Long
)
