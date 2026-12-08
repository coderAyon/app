package com.example.app.domain.model

enum class ScheduleType {
    BEDTIME_LOCK,
    STUDY_MODE
}

data class ScheduleRule(
    val id: String,
    val label: String,
    val type: ScheduleType,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val enabled: Boolean
) {
    companion object {
        fun defaults(): List<ScheduleRule> = listOf(
            ScheduleRule(
                id = "bedtime_default",
                label = "Bedtime Lock",
                type = ScheduleType.BEDTIME_LOCK,
                startHour = 23,
                startMinute = 0,
                endHour = 6,
                endMinute = 0,
                enabled = false
            ),
            ScheduleRule(
                id = "study_default",
                label = "Study Hours",
                type = ScheduleType.STUDY_MODE,
                startHour = 16,
                startMinute = 0,
                endHour = 18,
                endMinute = 0,
                enabled = false
            )
        )
    }
}

enum class SecurityAlertType {
    TAMPER_ATTEMPT,
    REELS_LIMIT_REACHED,
    DOOMSCROLL_BURST,
    WEBSITE_BLOCKED,
    SCHEDULE_TRIGGERED,
    OFFLINE_DISCONNECT,
    DEVICE_LINKED,
    DEVICE_UNLINKED
}

data class SecurityAlert(
    val id: String = "",
    val type: SecurityAlertType = SecurityAlertType.TAMPER_ATTEMPT,
    val title: String = "",
    val detail: String = "",
    val timestamp: Long = 0L
)

enum class BonusRequestStatus {
    PENDING,
    APPROVED,
    DECLINED
}

data class BonusRequest(
    val id: String = "",
    val childDeviceId: String = "",
    val requestedReels: Int = 15,
    val reason: String = "",
    val targetPackage: String = "",
    val status: BonusRequestStatus = BonusRequestStatus.PENDING,
    val createdAt: Long = 0L
)

data class DailyLogPoint(
    val date: String,
    val dailyReelsCount: Int,
    val totalScreenTimeMs: Long,
    val wellbeingScore: Int
)

enum class HideAppMode {
    VISIBLE,
    STEALTH_CALCULATOR,
    HIDDEN_NO_ICON;

    companion object {
        fun fromRaw(raw: String?, fallbackHidden: Boolean): HideAppMode {
            val match = entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
            if (match != null) return match
            return if (fallbackHidden) STEALTH_CALCULATOR else VISIBLE
        }
    }
}

data class ChildDevicePolicy(
    val childDeviceId: String = "",
    val parentId: String = "",
    val deviceName: String = "Child Phone",
    val deviceManufacturer: String = "",
    val deviceModel: String = "",
    val productName: String = "",
    val androidVersion: String = "",
    val phoneFinish: String = "",
    val devicePhotoBase64: String = "",
    val parentNickname: String = "",
    val parentAvatarBase64: String = "",
    val parentPinHash: String = "",
    val reelsLimit: Int = 100,
    val isDeviceLocked: Boolean = false,
    val studyModeEnabled: Boolean = false,
    val cutAllSocialInternet: Boolean = false,
    val blockedPackages: Set<String> = emptySet(),
    val internetBlockedPackages: Set<String> = emptySet(),
    val emergencyUnlockedUntilMs: Long = 0L,
    val dnsFilterEnabled: Boolean = true,
    val blockSocialWeb: Boolean = true,
    val blockAdultDomains: Boolean = true,
    val blockedDomains: Set<String> = emptySet(),
    val doomscrollGuardEnabled: Boolean = true,
    val mindfulBreakUntilMs: Long = 0L,
    val hideAppIcon: Boolean = false,
    val hideAppMode: HideAppMode = if (hideAppIcon) HideAppMode.STEALTH_CALCULATOR else HideAppMode.VISIBLE,
    val protectionEnabled: Boolean = true,
    val requirePinAfterBoot: Boolean = true,
    val blockPowerMenu: Boolean = true,
    val lockUpdatedAt: Long = 0L,
    val schedules: List<ScheduleRule> = ScheduleRule.defaults(),
    val perAppReelsLimits: Map<String, Int> = emptyMap(),
    val pairedAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun customReelsLimitForPackage(packageName: String): Int? {
        if (packageName.isBlank()) return null
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        return perAppReelsLimits[canonical]?.coerceIn(1, 500)
    }

    fun effectiveReelsLimitForPackage(packageName: String): Int {
        return customReelsLimitForPackage(packageName) ?: reelsLimit.coerceIn(1, 500)
    }

    fun isReelsLimitExceededForApp(
        packageName: String,
        totalDailyReels: Int,
        perAppReelsCount: Map<String, Int> = emptyMap()
    ): Boolean {
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        val customLimit = customReelsLimitForPackage(canonical)
        return if (customLimit != null) {
            (perAppReelsCount[canonical] ?: 0) >= customLimit
        } else {
            totalDailyReels >= reelsLimit.coerceIn(1, 500)
        }
    }

    fun isAnyReelsLimitExceeded(
        totalDailyReels: Int,
        perAppReelsCount: Map<String, Int> = emptyMap()
    ): Boolean {
        if (totalDailyReels >= reelsLimit.coerceIn(1, 500)) return true
        return firstExceededCustomPackage(perAppReelsCount) != null
    }

    fun firstExceededCustomPackage(perAppReelsCount: Map<String, Int> = emptyMap()): String? {
        for ((rawPkg, rawCap) in perAppReelsLimits) {
            val canonical = SocialAppCatalog.canonicalPackageFor(rawPkg)
            val count = perAppReelsCount[canonical] ?: 0
            if (count >= rawCap.coerceIn(1, 500)) return canonical
        }
        return null
    }

    fun currentReelsCountForApp(
        packageName: String,
        totalDailyReels: Int,
        perAppReelsCount: Map<String, Int> = emptyMap()
    ): Int {
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        return if (customReelsLimitForPackage(canonical) != null) {
            perAppReelsCount[canonical] ?: 0
        } else {
            totalDailyReels
        }
    }
    fun effectiveHideAppMode(): HideAppMode {
        return when {
            !hideAppIcon -> HideAppMode.VISIBLE
            hideAppMode == HideAppMode.VISIBLE -> HideAppMode.STEALTH_CALCULATOR
            else -> hideAppMode
        }
    }

    fun effectiveBlockedPackages(scheduleStudyActive: Boolean = false): Set<String> {
        val base = SocialAppCatalog.expandWithAliases(blockedPackages)
        return if (studyModeEnabled || scheduleStudyActive) {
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

    fun effectiveBlockedDomains(
        dailyReelsCount: Int = 0,
        scheduleStudyActive: Boolean = false,
        perAppReelsCount: Map<String, Int> = emptyMap()
    ): Set<String> {
        if (!dnsFilterEnabled) return emptySet()

        val domains = LinkedHashSet<String>()
        for (custom in blockedDomains) {
            val clean = BlockedDomainsCatalog.normalizeDomain(custom)
            if (clean.isNotBlank()) domains.add(clean)
        }

        if (blockAdultDomains) {
            domains.addAll(BlockedDomainsCatalog.ADULT_AND_GAMBLING_DOMAINS)
            domains.addAll(BlockedDomainsCatalog.DOH_BYPASS_DOMAINS)
        }

        // Only sinkhole all social domains system-wide during active Study Mode, Cut-All Internet,
        // or Daily Limit exhaustion — browser-only `blockSocialWeb` is enforced by BrowserGuardDetector
        // so native apps (like YouTube) remain unrestricted at full speed when permitted.
        if (studyModeEnabled ||
            scheduleStudyActive ||
            cutAllSocialInternet ||
            dailyReelsCount >= reelsLimit
        ) {
            domains.addAll(BlockedDomainsCatalog.ALL_SOCIAL_WEB_DOMAINS)
        } else {
            val packagesToBlockWeb = LinkedHashSet<String>()
            packagesToBlockWeb.addAll(effectiveInternetBlockedPackages())
            packagesToBlockWeb.addAll(effectiveBlockedPackages(scheduleStudyActive))
            for ((rawPkg, rawCap) in perAppReelsLimits) {
                val canonical = SocialAppCatalog.canonicalPackageFor(rawPkg)
                if ((perAppReelsCount[canonical] ?: 0) >= rawCap.coerceIn(1, 500)) {
                    packagesToBlockWeb.addAll(SocialAppCatalog.expandWithAliases(setOf(canonical)))
                }
            }
            for (pkg in packagesToBlockWeb) {
                domains.addAll(BlockedDomainsCatalog.domainsForPackage(pkg))
            }
        }
        return domains
    }

    fun isRemoteLockActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        return isDeviceLocked && nowMs > emergencyUnlockedUntilMs
    }

    fun isAnyDeviceLockActive(
        nowMs: Long = System.currentTimeMillis(),
        scheduleLockActive: Boolean = false
    ): Boolean {
        return (isDeviceLocked || scheduleLockActive) && nowMs > emergencyUnlockedUntilMs
    }

    fun isMindfulBreakActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        return doomscrollGuardEnabled && nowMs < mindfulBreakUntilMs
    }

    fun resolvePhoneProfile(): ResolvedPhoneProfile {
        return DeviceHardwareCatalog.resolveProfile(
            childDeviceId = childDeviceId,
            deviceName = deviceName,
            manufacturer = deviceManufacturer,
            model = deviceModel,
            explicitProductName = productName,
            explicitFinish = phoneFinish,
            androidVersion = androidVersion
        )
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
    val perAppReelsCount: Map<String, Int> = emptyMap(),
    val installedApps: Map<String, String> = emptyMap(),
    val totalScreenTimeMs: Long = 0L,
    val socialAppUsageMs: Map<String, Long> = emptyMap(),
    val appNetworkStats: List<AppNetworkStats> = emptyList(),
    val wellbeingScore: Int = 100,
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

sealed class ChildPolicySyncEvent {
    data class Updated(val policy: ChildDevicePolicy) : ChildPolicySyncEvent()
    data object UnlinkedByParent : ChildPolicySyncEvent()
}

object ChildRemoteSyncEvaluator {
    fun evaluateDocumentSnapshot(
        exists: Boolean,
        isFromCache: Boolean,
        hasParentId: Boolean,
        parsedPolicy: ChildDevicePolicy?
    ): ChildPolicySyncEvent? {
        if (!exists || !hasParentId) {
            return if (!isFromCache) ChildPolicySyncEvent.UnlinkedByParent else null
        }
        return parsedPolicy?.let { ChildPolicySyncEvent.Updated(it) }
    }
}

object AppListSortOrder {
    /**
     * Keeps Network & Data rows stationary when kill-switches are toggled so an app
     * does not jump to the top of the scroll list immediately on toggle.
     */
    fun sortNetworkStatsStably(stats: List<AppNetworkStats>): List<AppNetworkStats> {
        return stats.sortedWith(
            compareByDescending<AppNetworkStats> { it.totalBytes > 0L }
                .thenByDescending { SocialAppCatalog.isSocialPackage(it.packageName) }
                .thenByDescending { it.totalBytes }
                .thenBy { it.appName.lowercase() }
        )
    }
}

object IntMapCodec {
    fun encode(map: Map<String, Int>): String {
        if (map.isEmpty()) return "{}"
        val deduped = LinkedHashMap<String, Int>()
        for ((rawKey, value) in map) {
            val cleanKey = SocialAppCatalog.canonicalPackageFor(rawKey.trim())
            if (cleanKey.isBlank() || value <= 0) continue
            deduped[cleanKey] = maxOf(deduped[cleanKey] ?: 0, value)
        }
        if (deduped.isEmpty()) return "{}"
        val sb = StringBuilder("{")
        var first = true
        for ((cleanKey, value) in deduped) {
            if (!first) sb.append(',')
            first = false
            val escaped = cleanKey.replace("\\", "\\\\").replace("\"", "")
            sb.append('"').append(escaped).append("\":").append(value)
        }
        sb.append('}')
        return sb.toString()
    }

    fun decode(raw: String?): Map<String, Int> {
        if (raw.isNullOrBlank()) return emptyMap()
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return emptyMap()
        val body = trimmed.substring(1, trimmed.length - 1).trim()
        if (body.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        for (pair in body.split(',')) {
            val colonIdx = pair.lastIndexOf(':')
            if (colonIdx <= 0) continue
            val key = pair.substring(0, colonIdx)
                .trim()
                .removeSurrounding("\"")
                .replace("\\\\", "\\")
                .trim()
            val numStr = pair.substring(colonIdx + 1).trim()
            val num = numStr.toIntOrNull() ?: numStr.toDoubleOrNull()?.toInt() ?: continue
            if (key.isNotBlank() && num > 0) {
                val canonical = SocialAppCatalog.canonicalPackageFor(key)
                out[canonical] = maxOf(out[canonical] ?: 0, num)
            }
        }
        return out
    }
}
