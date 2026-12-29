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
) {
    /** Alerts made on this phone have no id, so an empty id says nothing. */
    fun repeats(earlier: SecurityAlert): Boolean =
        (id.isNotBlank() && id == earlier.id) ||
            (type == earlier.type && title == earlier.title && kotlin.math.abs(timestamp - earlier.timestamp) < 15_000L)
}

enum class BonusRequestStatus {
    PENDING,
    APPROVED,
    DECLINED
}

enum class BonusRequestType {
    REELS_EXTENSION,
    APP_ACCESS_MINUTES
}

data class BonusRequest(
    val id: String = "",
    val childDeviceId: String = "",
    val requestedReels: Int = 15,
    val requestedMinutes: Int = 0,
    val requestType: BonusRequestType = BonusRequestType.REELS_EXTENSION,
    val reason: String = "",
    val targetPackage: String = "",
    val deviceName: String = "",
    val targetAppName: String = "",
    val usedTodayScreenTimeMs: Long = 0L,
    val targetAppUsageMs: Long = 0L,
    val watchedReelsCount: Int = 0,
    val currentLimitValue: Int = 0,
    val status: BonusRequestStatus = BonusRequestStatus.PENDING,
    val createdAt: Long = 0L,
    val resolvedAt: Long = 0L
)

data class DailyLogPoint(
    val date: String,
    val dailyReelsCount: Int,
    val totalScreenTimeMs: Long,
    val wellbeingScore: Int,
    /** Screen time by package; empty when the phone did not record it for that day. */
    val appUsageMs: Map<String, Long> = emptyMap()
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
    val reelsLimit: Int = 0,
    val isDeviceLocked: Boolean = false,
    val studyModeEnabled: Boolean = false,
    val youtubeStudyModeEnabled: Boolean = false,
    val browserStudyModeEnabled: Boolean = false,
    // Exam Mode was removed. Both fields stay so that saved databases and cloud records still match.
    val examModeEnabled: Boolean = false,
    val examDateMs: Long = 0L,
    val studyModeBlockedPackages: Set<String> = emptySet(),
    val cutAllSocialInternet: Boolean = false,
    val cutSocialInternetPackages: Set<String> = emptySet(),
    val blockedPackages: Set<String> = emptySet(),
    val internetBlockedPackages: Set<String> = emptySet(),
    val emergencyUnlockedUntilMs: Long = 0L,
    val dnsFilterEnabled: Boolean = true,
    val blockSocialWeb: Boolean = false,
    val blockAdultDomains: Boolean = true,
    val blockedDomains: Set<String> = emptySet(),
    val doomscrollGuardEnabled: Boolean = true,
    val doomscrollReelsThreshold: Int = DoomscrollLimit.DEFAULT,
    val prayerReminders: PrayerReminderSettings = PrayerReminderSettings(),
    val mindfulBreakUntilMs: Long = 0L,
    val hideAppIcon: Boolean = false,
    val hideAppMode: HideAppMode = if (hideAppIcon) HideAppMode.STEALTH_CALCULATOR else HideAppMode.VISIBLE,
    val protectionEnabled: Boolean = true,
    val childSetupComplete: Boolean = true,
    val requirePinAfterBoot: Boolean = true,
    val blockPowerMenu: Boolean = true,
    val antiBypassGuardEnabled: Boolean = true,
    val lockUpdatedAt: Long = 0L,
    val lockSequence: Long = 0L,
    val schedules: List<ScheduleRule> = ScheduleRule.defaults(),
    val perAppReelsLimits: Map<String, Int> = emptyMap(),
    val perAppTimeLimitsMinutes: Map<String, Int> = emptyMap(),
    val perAppTempUnlockUntilMs: Map<String, Long> = emptyMap(),
    val pairedAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun hasGlobalReelsLimit(): Boolean = reelsLimit in 1..500

    fun isYoutubeStudyFilterActive(): Boolean =
        youtubeStudyModeEnabled

    fun isBrowserStudyFilterActive(): Boolean =
        browserStudyModeEnabled

    fun activeSalahPause(nowMs: Long = System.currentTimeMillis()): ActivePrayerPause? =
        PrayerTimetable.activePrayerPauseWindow(prayerReminders, nowMs)

    fun isGlobalReelsLimitExceeded(
        totalDailyReels: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!hasGlobalReelsLimit()) return false
        val effective = reelsLimit.coerceIn(1, 500)
        return totalDailyReels >= effective
    }

    fun customReelsLimitForPackage(packageName: String): Int? {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return null
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        return perAppReelsLimits[canonical]?.coerceIn(1, 500)
    }

    fun timeLimitForPackage(packageName: String): Int? {
        if (packageName.isBlank()) return null
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        return perAppTimeLimitsMinutes[canonical]?.takeIf { it in 1..1440 }
    }

    fun dailyAppTimeLimit(packageName: String): DailyAppTimeLimit? {
        val minutes = timeLimitForPackage(packageName) ?: return null
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        return DailyAppTimeLimit(minutes, perAppTempUnlockUntilMs[canonical] ?: 0L)
    }

    fun resolvedReelsLimitAndCount(
        packageName: String,
        totalDailyReels: Int = 0,
        perAppReelsCount: Map<String, Int> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): Pair<Int, Int> {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return 0 to 0
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        val customBase = customReelsLimitForPackage(canonical)
        val effectiveCustom = customBase
        val effectiveGlobal = if (hasGlobalReelsLimit()) reelsLimit else null
        val appCount = perAppReelsCount[canonical] ?: 0
        val customExceeded = effectiveCustom != null && appCount >= effectiveCustom
        val globalExceeded = effectiveGlobal != null && totalDailyReels >= effectiveGlobal
        return when {
            effectiveCustom != null && (customExceeded || !globalExceeded) -> effectiveCustom to appCount
            effectiveGlobal != null -> effectiveGlobal to totalDailyReels
            effectiveCustom != null -> effectiveCustom to appCount
            else -> 0 to 0
        }
    }

    fun effectiveReelsLimitForPackage(
        packageName: String,
        nowMs: Long = System.currentTimeMillis(),
        totalDailyReels: Int = 0,
        perAppReelsCount: Map<String, Int> = emptyMap()
    ): Int = resolvedReelsLimitAndCount(packageName, totalDailyReels, perAppReelsCount, nowMs).first

    fun isReelsLimitExceededForApp(
        packageName: String,
        totalDailyReels: Int,
        perAppReelsCount: Map<String, Int> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return false
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        val customLimit = customReelsLimitForPackage(canonical)
        val customExceeded = customLimit != null &&
            (perAppReelsCount[canonical] ?: 0) >= customLimit
        return customExceeded || isGlobalReelsLimitExceeded(totalDailyReels, nowMs)
    }

    fun isAnyReelsLimitExceeded(
        totalDailyReels: Int,
        perAppReelsCount: Map<String, Int> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (isGlobalReelsLimitExceeded(totalDailyReels, nowMs)) return true
        return firstExceededCustomPackage(perAppReelsCount, nowMs) != null
    }

    fun firstExceededCustomPackage(
        perAppReelsCount: Map<String, Int> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): String? {
        for ((rawPkg, rawCap) in perAppReelsLimits) {
            if (!SocialAppCatalog.isShortFormCapablePackage(rawPkg)) continue
            val canonical = SocialAppCatalog.canonicalPackageFor(rawPkg)
            val count = perAppReelsCount[canonical] ?: 0
            if (count >= rawCap.coerceIn(1, 500)) return canonical
        }
        return null
    }

    fun currentReelsCountForApp(
        packageName: String,
        totalDailyReels: Int,
        perAppReelsCount: Map<String, Int> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): Int = resolvedReelsLimitAndCount(packageName, totalDailyReels, perAppReelsCount, nowMs).second
    fun isEffectiveProtectionOn(): Boolean = childSetupComplete && protectionEnabled

    fun effectiveHideAppMode(): HideAppMode {
        return when {
            !hideAppIcon -> HideAppMode.VISIBLE
            hideAppMode == HideAppMode.VISIBLE -> HideAppMode.STEALTH_CALCULATOR
            else -> hideAppMode
        }
    }

    fun isPackageTemporarilyUnlocked(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (packageName.isBlank()) return false
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        return (perAppTempUnlockUntilMs[canonical] ?: 0L) > nowMs
    }

    fun activeTempUnlockedPackages(nowMs: Long = System.currentTimeMillis()): Set<String> {
        if (perAppTempUnlockUntilMs.isEmpty()) return emptySet()
        val unlockedCanonical = perAppTempUnlockUntilMs.entries
            .filter { it.value > nowMs }
            .map { SocialAppCatalog.canonicalPackageFor(it.key) }
            .filter { it.isNotBlank() }
            .toSet()
        return if (unlockedCanonical.isEmpty()) emptySet() else SocialAppCatalog.expandWithAliases(unlockedCanonical)
    }

    fun effectiveStudyModeBlockedPackages(): Set<String> {
        return if (studyModeBlockedPackages.isNotEmpty()) {
            SocialAppCatalog.expandWithAliases(studyModeBlockedPackages)
        } else {
            SocialAppCatalog.allTrackedPackagesIncludingAliases()
        }
    }

    fun effectiveBlockedPackages(
        scheduleStudyActive: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): Set<String> {
        val base = SocialAppCatalog.expandWithAliases(blockedPackages)
        val studyAdded = if (studyModeEnabled || scheduleStudyActive) {
            val studySet = effectiveStudyModeBlockedPackages()
            if (isYoutubeStudyFilterActive()) {
                studySet - SocialAppCatalog.expandWithAliases(setOf(YOUTUBE_PACKAGE))
            } else {
                studySet
            }
        } else {
            emptySet()
        }
        val combined = base + studyAdded
        val tempUnlocked = activeTempUnlockedPackages(nowMs)
        return if (tempUnlocked.isEmpty()) combined else combined - tempUnlocked
    }

    companion object {
        const val YOUTUBE_PACKAGE = "com.google.android.youtube"
    }

    fun effectiveCutSocialInternetPackages(): Set<String> {
        if (!cutAllSocialInternet) return emptySet()
        return if (cutSocialInternetPackages.isEmpty()) {
            SocialAppCatalog.allTrackedPackagesIncludingAliases()
        } else {
            SocialAppCatalog.expandWithAliases(cutSocialInternetPackages)
        }
    }

    fun effectiveInternetBlockedPackages(): Set<String> {
        if (!dnsFilterEnabled) return emptySet()

        val base = SocialAppCatalog.expandWithAliases(internetBlockedPackages)
        return base + effectiveCutSocialInternetPackages()
    }

    /** Sites the browser guard closes once the reels limit is used up. */
    fun reelsBlockedWebDomains(dailyReelsCount: Int, perAppReelsCount: Map<String, Int>): Set<String> {
        val candidates = if (isGlobalReelsLimitExceeded(dailyReelsCount)) {
            SocialAppCatalog.allPrimaryPackages() + perAppReelsLimits.keys
        } else {
            perAppReelsLimits.keys
        }
        return candidates.flatMapTo(linkedSetOf()) { pkg ->
            if (isReelsLimitExceededForApp(pkg, dailyReelsCount, perAppReelsCount)) {
                BlockedDomainsCatalog.domainsForPackage(pkg) - "messenger.com"
            } else {
                emptySet()
            }
        }
    }

    fun effectiveBlockedDomains(
        dailyReelsCount: Int = 0,
        scheduleStudyActive: Boolean = false,
        perAppReelsCount: Map<String, Int> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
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

        val studyActive = studyModeEnabled || scheduleStudyActive
        val forceAllSocialByStudy = studyActive && studyModeBlockedPackages.isEmpty()
        val cutSocialAllMode = cutAllSocialInternet && cutSocialInternetPackages.isEmpty()

        if (cutSocialAllMode || forceAllSocialByStudy) {
            val internetBlocked = effectiveInternetBlockedPackages()
            val tempUnlockedDomains = if (forceAllSocialByStudy && !cutSocialAllMode && !isGlobalReelsLimitExceeded(dailyReelsCount)) {
                activeTempUnlockedPackages(nowMs)
                    .filter { pkg ->
                        pkg !in internetBlocked &&
                            !isReelsLimitExceededForApp(pkg, dailyReelsCount, perAppReelsCount)
                    }
                    .flatMap { pkg -> BlockedDomainsCatalog.domainsForPackage(pkg) }
                    .toSet()
            } else {
                emptySet()
            }
            val allowedYoutubeDomains = if (isYoutubeStudyFilterActive() &&
                YOUTUBE_PACKAGE !in internetBlocked &&
                YOUTUBE_PACKAGE !in SocialAppCatalog.expandWithAliases(blockedPackages)
            ) {
                BlockedDomainsCatalog.domainsForPackage(YOUTUBE_PACKAGE)
            } else {
                emptySet()
            }
            domains.addAll(BlockedDomainsCatalog.ALL_SOCIAL_WEB_DOMAINS - tempUnlockedDomains - allowedYoutubeDomains)
            for (pkg in internetBlocked) {
                domains.addAll(BlockedDomainsCatalog.domainsForPackage(pkg))
            }
        } else {
            val packagesToBlockWeb = LinkedHashSet<String>()
            packagesToBlockWeb.addAll(effectiveInternetBlockedPackages())
            packagesToBlockWeb.addAll(effectiveBlockedPackages(scheduleStudyActive, nowMs))
            for (pkg in packagesToBlockWeb) {
                domains.addAll(BlockedDomainsCatalog.domainsForPackage(pkg))
            }
        }
        // A used-up reels limit is not added here: DNS works for the whole phone, so it would also stop
        // long videos and the feed inside the apps. The app itself stops reels, the browser guard the sites.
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
    val activeAppName: String = "Idle",
    val vpnReady: Boolean? = null,
    /** When the uninstall of the app was allowed with the PIN on that phone. 0 = never. */
    val removalStartedAt: Long = 0L,
    /** Set the instant the child taps the final uninstall / clear-data confirmation button. 0 = none. */
    val removalConfirmedAt: Long = 0L,
    /** Short-lived heartbeat timestamp written only during the active post-PIN uninstall window. 0 = inactive. */
    val removalHeartbeatAt: Long = 0L
) {
    /** True when explicit uninstall/clear-data confirmation is fresh for the current link/removal attempt. */
    fun hasConfirmedRemoval(minValidAtMs: Long = 0L): Boolean =
        removalConfirmedAt > 0L &&
            (removalStartedAt == 0L || removalConfirmedAt >= removalStartedAt - REMOVAL_CLOCK_TOLERANCE_MS) &&
            (minValidAtMs <= 0L || removalConfirmedAt >= minValidAtMs - REMOVAL_CLOCK_TOLERANCE_MS)

    /** The peer explicitly confirmed removal, or went away right after its uninstall was allowed and stayed away. */
    fun wasUninstalled(nowMs: Long, minValidAtMs: Long = 0L): Boolean =
        hasConfirmedRemoval(minValidAtMs) ||
            (!online && removalStartedAt > 0L &&
                (minValidAtMs <= 0L || removalStartedAt >= minValidAtMs - REMOVAL_CLOCK_TOLERANCE_MS) &&
                lastSeen >= removalStartedAt - REMOVAL_CLOCK_TOLERANCE_MS &&
                lastSeen - removalStartedAt <= REMOVAL_WINDOW_MS && nowMs - lastSeen >= REMOVAL_CONFIRM_MS)

    /** Exact wait remaining before offline uninstall confirmation triggers, or null when not applicable. */
    fun msUntilOfflineUninstallConfirmed(nowMs: Long, minValidAtMs: Long = 0L): Long? {
        if (hasConfirmedRemoval(minValidAtMs)) return 0L
        if (online || removalStartedAt <= 0L) return null
        if (minValidAtMs > 0L && removalStartedAt < minValidAtMs - REMOVAL_CLOCK_TOLERANCE_MS) return null
        if (lastSeen < removalStartedAt - REMOVAL_CLOCK_TOLERANCE_MS || lastSeen - removalStartedAt > REMOVAL_WINDOW_MS) {
            return null
        }
        return (REMOVAL_CONFIRM_MS - (nowMs - lastSeen)).coerceAtLeast(0L)
    }

    companion object {
        /** The PIN allows an uninstall for three minutes; keep a wider window for delayed server events. */
        const val REMOVAL_WINDOW_MS = 5 * 60_000L
        /** Confirm offline uninstall 12s after lastSeen (down from 60s; process restarts after Device Admin off take ~2-4s). */
        const val REMOVAL_CONFIRM_MS = 12_000L
        /** During the 3-minute post-PIN uninstall window only, the child pings every 2s so dead apps are caught fast. */
        const val REMOVAL_HEARTBEAT_INTERVAL_MS = 2_000L
        /** 7+ missed 2s pings after an uninstall-PIN unlock means the app was killed/uninstalled even before TCP onDisconnect fires. */
        const val REMOVAL_HEARTBEAT_TIMEOUT_MS = 15_000L
        const val REMOVAL_POLL_MIN_MS = 250L
        const val REMOVAL_POLL_MAX_MS = 5_000L
        private const val REMOVAL_CLOCK_TOLERANCE_MS = 5_000L
    }

    fun sanitizeForPolicy(policy: ChildDevicePolicy): ChildPresence {
        if (policy.isEffectiveProtectionOn()) return this
        return ChildPresence(
            online = false,
            lastSeen = lastSeen,
            batteryLevel = -1,
            isCharging = false,
            activeAppPackage = "",
            activeAppName = if (!policy.childSetupComplete) {
                "Allow Permissions on Child"
            } else {
                "Protection Paused"
            },
            vpnReady = vpnReady
        )
    }
}

object ChildTelemetryGate {
    fun shouldStreamTelemetry(
        role: AppRole,
        isChildPaired: Boolean,
        isChildSetupComplete: Boolean,
        isProtectionEnabled: Boolean,
        policyProtectionEnabled: Boolean? = null
    ): Boolean {
        if (role != AppRole.CHILD) return false
        if (!isChildPaired || !isChildSetupComplete) return false
        if (!isProtectionEnabled) return false
        if (policyProtectionEnabled == false) return false
        return true
    }
}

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
    val installedGamePackages: Set<String> = emptySet(),
    val installedAppIcons: Map<String, String> = emptyMap(),
    val totalScreenTimeMs: Long = 0L,
    val socialAppUsageMs: Map<String, Long> = emptyMap(),
    val appNetworkStats: List<AppNetworkStats> = emptyList(),
    val wellbeingScore: Int = 100,
    val lastTelemetryAt: Long = 0L,
    val latestBonusRequest: BonusRequest? = null,
    val installedSocialPackages: Set<String> = SocialAppCatalog.socialPackagesFor(installedApps, installedGamePackages)
)

data class PairingCodeSession(
    val code: String,
    val parentId: String,
    val parentPinHash: String,
    val qrPayload: String,
    val createdAt: Long,
    val expiresAt: Long,
    val relinkDeviceName: String = "",
    val linkKey: String = ""
)

/** What the person who opened an invite sees before joining. */
data class InvitePreview(
    val parentName: String,
    val problem: String? = null
)

data class ChildDeviceCatalogEntry(
    val childDeviceId: String = "",
    val parentId: String = "",
    val deviceName: String = "",
    val deviceManufacturer: String = "",
    val deviceModel: String = "",
    val productName: String = "",
    val androidVersion: String = "",
    val phoneFinish: String = "",
    val devicePhotoBase64: String = "",
    val pairedAt: Long = 0L,
    val unlinkedAt: Long = 0L,
    val unlinkedReason: String = "",
    val reelsLimit: Int = 0,
    val perAppReelsLimits: Map<String, Int> = emptyMap(),
    val perAppTimeLimitsMinutes: Map<String, Int> = emptyMap(),
    val blockedPackages: Set<String> = emptySet(),
    val blockedDomains: Set<String> = emptySet(),
    val internetBlockedPackages: Set<String> = emptySet(),
    val dnsFilterEnabled: Boolean = true,
    val blockSocialWeb: Boolean = false,
    val blockAdultDomains: Boolean = true,
    val studyModeBlockedPackages: Set<String> = emptySet(),
    val cutSocialInternetPackages: Set<String> = emptySet(),
    val hideAppMode: HideAppMode = HideAppMode.VISIBLE,
    val doomscrollGuardEnabled: Boolean = true,
    val doomscrollReelsThreshold: Int = DoomscrollLimit.DEFAULT,
    val prayerReminders: PrayerReminderSettings = PrayerReminderSettings(),
    val youtubeStudyModeEnabled: Boolean = false,
    val browserStudyModeEnabled: Boolean = false,
    val examModeEnabled: Boolean = false,
    val examDateMs: Long = 0L,
    val requirePinAfterBoot: Boolean = true,
    val blockPowerMenu: Boolean = true,
    val antiBypassGuardEnabled: Boolean = true,
    val schedules: List<ScheduleRule> = emptyList()
) {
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

private object PackageNumberMapCodec {
    fun <T : Number> encode(map: Map<String, T>, isPositive: (T) -> Boolean, maxValue: (T, T) -> T): String {
        if (map.isEmpty()) return "{}"
        val deduped = LinkedHashMap<String, T>()
        for ((rawKey, value) in map) {
            val cleanKey = SocialAppCatalog.canonicalPackageFor(rawKey.trim())
            if (cleanKey.isBlank() || !isPositive(value)) continue
            val existing = deduped[cleanKey]
            deduped[cleanKey] = if (existing == null) value else maxValue(existing, value)
        }
        if (deduped.isEmpty()) return "{}"
        val sb = StringBuilder("{")
        var first = true
        for ((cleanKey, value) in deduped) {
            if (!first) sb.append(',')
            first = false
            val escaped = cleanKey.replace("\\", "\\\\").replace("\"", "")
            sb.append('"').append(escaped).append("\":").append(value.toString())
        }
        sb.append('}')
        return sb.toString()
    }

    fun <T : Number> decode(
        raw: String?,
        parseValue: (String) -> T?,
        isPositive: (T) -> Boolean,
        maxValue: (T, T) -> T
    ): Map<String, T> {
        if (raw.isNullOrBlank()) return emptyMap()
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return emptyMap()
        val body = trimmed.substring(1, trimmed.length - 1).trim()
        if (body.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, T>()
        for (pair in body.split(',')) {
            val colonIdx = pair.lastIndexOf(':')
            if (colonIdx <= 0) continue
            val key = pair.substring(0, colonIdx)
                .trim()
                .removeSurrounding("\"")
                .replace("\\\\", "\\")
                .trim()
            val num = parseValue(pair.substring(colonIdx + 1).trim()) ?: continue
            if (key.isNotBlank() && isPositive(num)) {
                val canonical = SocialAppCatalog.canonicalPackageFor(key)
                val prev = out[canonical]
                out[canonical] = if (prev == null) num else maxValue(prev, num)
            }
        }
        return out
    }
}

object IntMapCodec {
    fun encode(map: Map<String, Int>): String =
        PackageNumberMapCodec.encode(map, isPositive = { it > 0 }, maxValue = ::maxOf)

    fun decode(raw: String?): Map<String, Int> =
        PackageNumberMapCodec.decode(
            raw = raw,
            parseValue = { s -> s.toIntOrNull() ?: s.toDoubleOrNull()?.toInt() },
            isPositive = { it > 0 },
            maxValue = ::maxOf
        )
}

object LongMapCodec {
    fun encode(map: Map<String, Long>): String =
        PackageNumberMapCodec.encode(map, isPositive = { it > 0L }, maxValue = ::maxOf)

    fun decode(raw: String?): Map<String, Long> =
        PackageNumberMapCodec.decode(
            raw = raw,
            parseValue = { s -> s.toLongOrNull() ?: s.toDoubleOrNull()?.toLong() },
            isPositive = { it > 0L },
            maxValue = ::maxOf
        )
}
