package com.example.app.service.monitor

import android.content.Context
import android.net.VpnService
import android.provider.Settings
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.DailyUsageDao
import com.example.app.data.local.PolicyDao
import com.example.app.data.remote.FirebaseRepository
import com.example.app.data.remote.UsageStatsCollector
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.BonusRequestType
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.service.admin.DeviceAdminHelper
import com.example.app.service.vpn.SmartControlVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PolicyEnforcementCoordinator(
    private val context: Context,
    private val preferences: AppPreferences,
    private val policyDao: PolicyDao,
    private val dailyUsageDao: DailyUsageDao,
    private val usageStatsCollector: UsageStatsCollector,
    private val firebaseRepository: FirebaseRepository,
    val overlayLockManager: OverlayLockManager
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val policyApplyLock = Any()

    @Volatile
    private var lastLockActiveState: Boolean = false
    private var lastPolicyRefreshSignature: String = ""
    private var lastLockedApps: Set<String>? = null

    @Volatile
    private var bootAlertSentThisSession: Boolean = false

    init {
        overlayLockManager.onPinBruteForceAttempt = { attempts ->
            val childId = preferences.getOrCreateChildDeviceId()
            if (preferences.getRole() == AppRole.CHILD && preferences.isChildPaired() && childId.isNotBlank()) {
                scope.launch {
                    firebaseRepository.pushSecurityAlert(
                        childDeviceId = childId,
                        alert = SecurityAlert(
                            type = SecurityAlertType.TAMPER_ATTEMPT,
                            title = "Multiple Wrong PIN Attempts",
                            detail = "Detected $attempts consecutive incorrect Parent PIN entries on lock screen.",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    fun applyPolicy(
        policy: ChildDevicePolicy,
        dailyReelsCount: Int,
        perAppReelsCount: Map<String, Int> = emptyMap()
    ) = synchronized(policyApplyLock) {
        if (!preferences.isLocalProtectionDevice() ||
            (preferences.isPersonalUse() && !preferences.isChildSetupComplete())
        ) {
            lastPolicyRefreshSignature = ""
            SmartControlVpnService.stop(appContext)
            overlayLockManager.hideOverlay()
            return
        }
        lastLockedApps?.let { before ->
            if (before != policy.blockedPackages) preferences.endContentOverrideForNewLocks(before, policy.blockedPackages)
        }
        lastLockedApps = policy.blockedPackages
        val effectiveHideMode = policy.effectiveHideAppMode()
        preferences.setChildHideAppMode(effectiveHideMode)
        AppIconManager.syncLauncherVisibility(
            context = appContext,
            hideAppMode = effectiveHideMode,
            hideAppIcon = policy.hideAppIcon,
            role = preferences.getRole(),
            isChildPaired = preferences.isChildPaired()
        )
        preferences.setProtectionEnabled(policy.protectionEnabled)
        if (!policy.protectionEnabled) {
            SmartControlVpnService.stop(appContext)
            if (overlayLockManager.currentMode() != LockOverlayMode.TAMPER_PIN_PROMPT) {
                overlayLockManager.hideOverlay()
            }
            lastLockActiveState = false
            lastPolicyRefreshSignature = ""
            bootAlertSentThisSession = false
            return
        }
        val now = System.currentTimeMillis()
        preferences.setBootSecuritySettings(
            requirePinAfterBoot = policy.requirePinAfterBoot,
            blockPowerMenu = policy.blockPowerMenu
        )
        preferences.setAntiBypassGuardEnabled(policy.antiBypassGuardEnabled)

        val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
        val shouldLockDevice = policy.isAnyDeviceLockActive(
            nowMs = now,
            scheduleLockActive = scheduleState.isBedtimeLocked
        )
        val shouldRequireBootPin = evaluateBootPinLockState(
            requirePinAfterBoot = policy.requirePinAfterBoot,
            childDeviceId = policy.childDeviceId
        )

        if (shouldLockDevice && !preferences.isLocalEmergencyUnlockActive(policy.isDeviceLocked, policy.lockUpdatedAt, now)) {
            if (!lastLockActiveState || (!Settings.canDrawOverlays(appContext) && now - lastLockScreenTriggerAtMs >= 60_000L)) {
                lastLockScreenTriggerAtMs = now
                DeviceAdminHelper.lockNow(appContext)
            }
            if (!overlayLockManager.isShowing() ||
                overlayLockManager.currentMode() != LockOverlayMode.DEVICE_LOCKED
            ) {
                val scheduleMsg = if (!policy.isDeviceLocked && scheduleState.isBedtimeLocked) {
                    "Bedtime Lock schedule is active. Enter ${if (preferences.isPersonalUse()) "Personal" else "Parent"} PIN to unlock early."
                } else {
                    null
                }
                overlayLockManager.showDeviceLocked(subtitleOverride = scheduleMsg) {
                    handleEmergencyPinUnlock(policy.childDeviceId)
                }
            }
        } else if (shouldRequireBootPin) {
            if (!Settings.canDrawOverlays(appContext)) {
                DeviceAdminHelper.lockNow(appContext)
            }
            if (!overlayLockManager.isShowing() ||
                overlayLockManager.currentMode() != LockOverlayMode.BOOT_PIN_REQUIRED
            ) {
                overlayLockManager.showBootPinRequired {
                    handleBootPinVerified()
                }
            }
        } else {
            val active = overlayLockManager.currentMode()
            if (active == LockOverlayMode.DEVICE_LOCKED || active == LockOverlayMode.BOOT_PIN_REQUIRED) {
                overlayLockManager.hideOverlay()
            }
        }
        lastLockActiveState = shouldLockDevice

        if (overlayLockManager.currentMode() == LockOverlayMode.REELS_LIMIT_REACHED) {
            val lockedTarget = overlayLockManager.currentTargetKey()
            val stillExceeded = if (lockedTarget.contains('.')) {
                policy.isReelsLimitExceededForApp(lockedTarget, dailyReelsCount, perAppReelsCount)
            } else {
                policy.isGlobalReelsLimitExceeded(dailyReelsCount)
            }
            if (!stillExceeded) {
                overlayLockManager.hideOverlay()
            }
        }

        if (overlayLockManager.currentMode() == LockOverlayMode.APP_BLOCKED) {
            val lockedTarget = overlayLockManager.currentTargetKey()
            val canonicalPkg = if (lockedTarget.contains('.')) {
                SocialAppCatalog.canonicalPackageFor(lockedTarget)
            } else {
                ""
            }
            val blockedNow = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)
            if (canonicalPkg.isNotBlank() &&
                canonicalPkg !in blockedNow &&
                policy.activeSalahPause(now) == null
            ) {
                overlayLockManager.hideOverlay()
            }
        }

        if (overlayLockManager.currentMode() == LockOverlayMode.APP_TIME_LIMIT_REACHED) {
            val key = overlayLockManager.currentTargetKey().split(':', limit = 3)
            val target = key.first()
            if (policy.timeLimitForPackage(target) != key.getOrNull(1)?.toIntOrNull() ||
                policy.isPackageTemporarilyUnlocked(target, now) || key.getOrNull(2) != AppPreferences.todayDateKey(now)
            ) {
                overlayLockManager.hideOverlay()
            }
        }

        if (overlayLockManager.currentMode() == LockOverlayMode.MINDFUL_BREAK &&
            !policy.isMindfulBreakActive(now)
        ) {
            overlayLockManager.hideOverlay()
        }

        if (overlayLockManager.currentMode() == LockOverlayMode.STUDY_CONTENT_PAUSED &&
            !policy.isYoutubeStudyFilterActive()
        ) {
            overlayLockManager.hideOverlay()
        }

        if (overlayLockManager.currentMode() == LockOverlayMode.BROWSER_BLOCKED &&
            overlayLockManager.currentTargetKey().startsWith("BROWSER:STUDY:") &&
            !policy.isBrowserStudyFilterActive()
        ) {
            overlayLockManager.hideOverlay()
        }

        val internetBlocked = policy.effectiveInternetBlockedPackages()
        val blockedDomains = policy.effectiveBlockedDomains(
            dailyReelsCount = dailyReelsCount,
            scheduleStudyActive = scheduleState.isStudyModeActive,
            perAppReelsCount = perAppReelsCount,
            nowMs = now
        )
        if ((internetBlocked.isNotEmpty() || blockedDomains.isNotEmpty()) &&
            VpnService.prepare(appContext) == null
        ) {
            SmartControlVpnService.startOrUpdate(
                context = appContext,
                blockedPackages = internetBlocked,
                blockedDomains = blockedDomains,
                blockAdultHeuristics = policy.dnsFilterEnabled && policy.blockAdultDomains
            )
        } else {
            SmartControlVpnService.stop(appContext)
        }

        val activeSalahPrayer = policy.activeSalahPause(now)?.prayer?.name.orEmpty()
        val blockedNowSorted = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now).sorted()
        val refreshSignature = buildString {
            append(policy.childDeviceId).append('|')
            append(policy.isYoutubeStudyFilterActive()).append('|')
            append(policy.studyModeEnabled).append('|')
            append(scheduleState.isStudyModeActive).append('|')
            append(policy.reelsLimit).append('|')
            append(policy.perAppReelsLimits.entries.sortedBy { it.key }.joinToString(",")).append('|')
            append(policy.perAppTimeLimitsMinutes.entries.sortedBy { it.key }.joinToString(",")).append('|')
            append(policy.activeTempUnlockedPackages(now).sorted().joinToString(",")).append('|')
            append(blockedNowSorted.joinToString(",")).append('|')
            append(activeSalahPrayer).append('|')
            append(policy.isMindfulBreakActive(now)).append('|')
            append(policy.dnsFilterEnabled).append('|')
            append(policy.blockSocialWeb).append('|')
            append(policy.blockAdultDomains).append('|')
            append(policy.cutAllSocialInternet).append('|')
            append(policy.blockedDomains.sorted().joinToString(","))
        }
        if (refreshSignature != lastPolicyRefreshSignature) {
            lastPolicyRefreshSignature = refreshSignature
            com.example.app.service.accessibility.GuardianAccessibilityService.notifyPolicyUpdated()
        }
    }

    fun ensureDeviceLockOverlayIfNeeded(policy: ChildDevicePolicy) {
        if (!policy.protectionEnabled) {
            if (overlayLockManager.currentMode() != LockOverlayMode.TAMPER_PIN_PROMPT) {
                overlayLockManager.hideOverlay()
            }
            return
        }
        val now = System.currentTimeMillis()
        val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
        if (policy.isAnyDeviceLockActive(now, scheduleState.isBedtimeLocked) &&
            !preferences.isLocalEmergencyUnlockActive(policy.isDeviceLocked, policy.lockUpdatedAt, now)
        ) {
            val scheduleMsg = if (!policy.isDeviceLocked && scheduleState.isBedtimeLocked) {
                "Bedtime Lock schedule is active. Enter ${if (preferences.isPersonalUse()) "Personal" else "Parent"} PIN to unlock early."
            } else {
                null
            }
            overlayLockManager.showDeviceLocked(subtitleOverride = scheduleMsg) {
                handleEmergencyPinUnlock(policy.childDeviceId)
            }
            return
        }
        if (evaluateBootPinLockState(policy.requirePinAfterBoot, policy.childDeviceId)) {
            overlayLockManager.showBootPinRequired {
                handleBootPinVerified()
            }
        }
    }

    fun ensureDeviceLockOverlayIfNeededWithoutPolicy() {
        if (!preferences.isProtectionEnabled()) {
            if (overlayLockManager.currentMode() != LockOverlayMode.TAMPER_PIN_PROMPT) {
                overlayLockManager.hideOverlay()
            }
            return
        }
        val fallbackPolicy = ChildDevicePolicy(
            childDeviceId = preferences.getOrCreateChildDeviceId(),
            parentId = preferences.getChildParentId(),
            requirePinAfterBoot = preferences.isRequirePinAfterBootEnabled(),
            blockPowerMenu = preferences.isBlockPowerMenuEnabled()
        )
        if (evaluateBootPinLockState(fallbackPolicy.requirePinAfterBoot, fallbackPolicy.childDeviceId)) {
            overlayLockManager.showBootPinRequired {
                handleBootPinVerified()
            }
        }
    }

    fun isBootPinLockPending(requirePinAfterBoot: Boolean = preferences.isRequirePinAfterBootEnabled()): Boolean {
        val currentBootCount = BootPinGuard.readSystemBootCount(appContext)
        return BootPinGuard.shouldRequireBootPin(
            role = preferences.getRole(),
            isChildPaired = preferences.isLocalProtectionDevice(),
            isSetupComplete = preferences.isChildSetupComplete(),
            requirePinAfterBoot = requirePinAfterBoot,
            pendingBootPin = preferences.isPendingBootPinVerification(),
            currentBootCount = currentBootCount,
            lastVerifiedBootCount = preferences.getLastVerifiedBootCount(),
            currentElapsedMs = android.os.SystemClock.elapsedRealtime(),
            lastVerifiedElapsedMs = preferences.getLastVerifiedElapsedMs(),
            protectionEnabled = preferences.isProtectionEnabled()
        )
    }

    private fun evaluateBootPinLockState(
        requirePinAfterBoot: Boolean,
        childDeviceId: String
    ): Boolean {
        if (!preferences.isProtectionEnabled()) return false
        val currentBootCount = BootPinGuard.readSystemBootCount(appContext)
        if (!requirePinAfterBoot) {
            if (preferences.isPendingBootPinVerification()) {
                preferences.clearBootPinLock(currentBootCount)
            }
            return false
        }
        val active = BootPinGuard.shouldRequireBootPin(
            role = preferences.getRole(),
            isChildPaired = preferences.isLocalProtectionDevice(),
            isSetupComplete = preferences.isChildSetupComplete(),
            requirePinAfterBoot = true,
            pendingBootPin = preferences.isPendingBootPinVerification(),
            currentBootCount = currentBootCount,
            lastVerifiedBootCount = preferences.getLastVerifiedBootCount(),
            currentElapsedMs = android.os.SystemClock.elapsedRealtime(),
            lastVerifiedElapsedMs = preferences.getLastVerifiedElapsedMs(),
            protectionEnabled = preferences.isProtectionEnabled()
        )
        if (active) {
            if (!preferences.isPendingBootPinVerification()) {
                preferences.markBootPinPending(currentBootCount)
            }
            if (!bootAlertSentThisSession && childDeviceId.isNotBlank()) {
                bootAlertSentThisSession = true
                scope.launch {
                    firebaseRepository.pushSecurityAlert(
                        childDeviceId = childDeviceId,
                        alert = SecurityAlert(
                            type = SecurityAlertType.TAMPER_ATTEMPT,
                            title = "Phone Restarted — Shield PIN Required",
                            detail = "Paired phone restarted or powered on; 4-digit Parent PIN lock engaged.",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
        return active
    }

    fun handleBootPinVerified() {
        BootPinGuard.markBootUnlocked(appContext, preferences)
        bootAlertSentThisSession = false
    }

    @Volatile
    private var lastLockScreenTriggerAtMs: Long = 0L

    /** Opens the phone. App limits, blocks and Study Mode go on; each of their popups takes the PIN itself. */
    fun handleEmergencyPinUnlock(childDeviceId: String) {
        val now = System.currentTimeMillis()
        val unlockedUntil = now + EMERGENCY_UNLOCK_DURATION_MS
        preferences.markLocalEmergencyUnlock(unlockedUntil, now)
        BootPinGuard.markBootUnlocked(appContext, preferences)
        bootAlertSentThisSession = false
        lastLockActiveState = false
        scope.launch {
            policyDao.updateLockState(
                locked = false,
                unlockedUntilMs = unlockedUntil,
                updatedAt = now
            )
            policyDao.updateMindfulBreak(untilMs = 0L, updatedAt = now)
            if (childDeviceId.isNotBlank() && !preferences.isPersonalUse()) {
                firebaseRepository.pushEmergencyUnlock(childDeviceId, unlockedUntil)
            }
        }
    }

    /** Ends the break only. Limits, blocked apps and Study Mode stay as they are. */
    fun endMindfulBreak() {
        scope.launch { policyDao.updateMindfulBreak(untilMs = 0L, updatedAt = System.currentTimeMillis()) }
    }

    /** Opens only [packageName] for five minutes. */
    fun grantShortOverrideBypass(packageName: String) {
        val now = System.currentTimeMillis()
        preferences.grantContentOverrideBypass(packageName, OVERRIDE_BYPASS_DURATION_MS)
        scope.launch {
            policyDao.updateMindfulBreak(untilMs = 0L, updatedAt = now)
        }
    }

    fun requestCustomExtension(
        childDeviceId: String,
        requestType: BonusRequestType = BonusRequestType.REELS_EXTENSION,
        requestedReels: Int = 15,
        requestedMinutes: Int = 0,
        reason: String = "Limit reached",
        targetPackage: String = ""
    ) {
        if (childDeviceId.isBlank()) {
            overlayLockManager.notifyBonusRequestFailed("Device is not paired.")
            return
        }
        scope.launch {
            val now = System.currentTimeMillis()
            val canonicalPkg = if (targetPackage.isNotBlank()) {
                SocialAppCatalog.canonicalPackageFor(targetPackage)
            } else {
                ""
            }
            val policy = policyDao.getPolicy()?.toDomain()
            val today = dailyUsageDao.getByDate(AppPreferences.todayDateKey(now))
            val screenSnapshot = runCatching { usageStatsCollector.collectTodayScreenTime(now) }.getOrNull()
            val totalScreenTimeMs = maxOf(today?.totalScreenTimeMs ?: 0L, screenSnapshot?.totalScreenTimeMs ?: 0L)
            val appUsageMs = if (canonicalPkg.isNotBlank()) {
                screenSnapshot?.packageUsageMs?.get(canonicalPkg) ?: 0L
            } else {
                0L
            }
            val perAppMap = today?.perAppReelsMap().orEmpty()
            val totalReels = today?.dailyReelsCount ?: 0
            val watchedCount = if (canonicalPkg.isNotBlank()) {
                policy?.currentReelsCountForApp(canonicalPkg, totalReels, perAppMap) ?: totalReels
            } else {
                totalReels
            }
            val limitValue = if (requestType == BonusRequestType.APP_ACCESS_MINUTES) {
                0
            } else if (canonicalPkg.isNotBlank()) {
                policy?.effectiveReelsLimitForPackage(canonicalPkg) ?: 0
            } else {
                policy?.reelsLimit ?: 0
            }
            val resolvedDeviceName = policy?.deviceName?.takeIf { it.isNotBlank() }
                ?: preferences.getChildDeviceName()
            val resolvedAppName = if (canonicalPkg.isNotBlank()) {
                usageStatsCollector.resolveAppLabel(canonicalPkg)
            } else {
                "Daily Reels"
            }

            firebaseRepository.submitBonusRequest(
                childDeviceId = childDeviceId,
                requestedReels = requestedReels,
                requestedMinutes = requestedMinutes,
                requestType = requestType,
                reason = reason,
                targetPackage = canonicalPkg,
                deviceName = resolvedDeviceName,
                targetAppName = resolvedAppName,
                usedTodayScreenTimeMs = totalScreenTimeMs,
                targetAppUsageMs = appUsageMs,
                watchedReelsCount = watchedCount,
                currentLimitValue = limitValue
            ).onFailure { err ->
                overlayLockManager.notifyBonusRequestFailed(
                    err.message ?: "Could not reach Parent right now."
                )
            }
        }
    }

    fun onLatestBonusRequestUpdated(request: BonusRequest?) {
        request ?: return
        if (request.status == BonusRequestStatus.PENDING) return
        val decisionTs = maxOf(request.resolvedAt, request.createdAt)
        overlayLockManager.updateBonusRequestDecision(request.status, decisionTs)
    }

    fun requestBonusReels(
        childDeviceId: String,
        requestedReels: Int = 15,
        reason: String = "Limit reached",
        targetPackage: String = ""
    ) {
        requestCustomExtension(
            childDeviceId = childDeviceId,
            requestType = BonusRequestType.REELS_EXTENSION,
            requestedReels = requestedReels,
            requestedMinutes = 0,
            reason = reason,
            targetPackage = targetPackage
        )
    }

    companion object {
        private const val EMERGENCY_UNLOCK_DURATION_MS = 10 * 60_000L
        private const val OVERRIDE_BYPASS_DURATION_MS = 5 * 60_000L
    }
}
