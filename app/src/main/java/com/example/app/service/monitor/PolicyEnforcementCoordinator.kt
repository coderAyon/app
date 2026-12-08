package com.example.app.service.monitor

import android.content.Context
import android.net.VpnService
import android.provider.Settings
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.PolicyDao
import com.example.app.data.remote.FirebaseRepository
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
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
    private val firebaseRepository: FirebaseRepository,
    val overlayLockManager: OverlayLockManager
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val policyApplyLock = Any()

    @Volatile
    private var lastLockActiveState: Boolean = false

    @Volatile
    private var bootAlertSentThisSession: Boolean = false

    init {
        overlayLockManager.onPinBruteForceAttempt = { attempts ->
            val childId = preferences.getOrCreateChildDeviceId()
            if (preferences.isChildPaired() && childId.isNotBlank()) {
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
        if (preferences.getRole() != AppRole.CHILD || !preferences.isChildPaired()) {
            SmartControlVpnService.stop(appContext)
            overlayLockManager.hideOverlay()
            return
        }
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
            bootAlertSentThisSession = false
            return
        }
        val now = System.currentTimeMillis()
        preferences.setBootSecuritySettings(
            requirePinAfterBoot = policy.requirePinAfterBoot,
            blockPowerMenu = policy.blockPowerMenu
        )

        val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
        val shouldLockDevice = policy.isAnyDeviceLockActive(
            nowMs = now,
            scheduleLockActive = scheduleState.isBedtimeLocked
        )
        val shouldRequireBootPin = evaluateBootPinLockState(
            requirePinAfterBoot = policy.requirePinAfterBoot,
            childDeviceId = policy.childDeviceId
        )

        if (shouldLockDevice) {
            if (!lastLockActiveState || !Settings.canDrawOverlays(appContext)) {
                DeviceAdminHelper.lockNow(appContext)
            }
            if (!overlayLockManager.isShowing() ||
                overlayLockManager.currentMode() != LockOverlayMode.DEVICE_LOCKED
            ) {
                val scheduleMsg = if (!policy.isDeviceLocked && scheduleState.isBedtimeLocked) {
                    "Bedtime Lock schedule is active. Enter Parent PIN to unlock early."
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
                dailyReelsCount >= policy.reelsLimit
            }
            if (!stillExceeded) {
                overlayLockManager.hideOverlay()
            }
        }

        if (overlayLockManager.currentMode() == LockOverlayMode.MINDFUL_BREAK &&
            !policy.isMindfulBreakActive(now)
        ) {
            overlayLockManager.hideOverlay()
        }

        val internetBlocked = policy.effectiveInternetBlockedPackages()
        val blockedDomains = policy.effectiveBlockedDomains(
            dailyReelsCount = dailyReelsCount,
            scheduleStudyActive = scheduleState.isStudyModeActive,
            perAppReelsCount = perAppReelsCount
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
        if (policy.isAnyDeviceLockActive(now, scheduleState.isBedtimeLocked)) {
            val scheduleMsg = if (!policy.isDeviceLocked && scheduleState.isBedtimeLocked) {
                "Bedtime Lock schedule is active. Enter Parent PIN to unlock early."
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
            parentId = preferences.getParentId(),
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
            isChildPaired = preferences.isChildPaired(),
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
            isChildPaired = preferences.isChildPaired(),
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

    fun handleEmergencyPinUnlock(childDeviceId: String) {
        val now = System.currentTimeMillis()
        val unlockedUntil = now + EMERGENCY_UNLOCK_DURATION_MS
        preferences.grantContentOverrideBypass(EMERGENCY_UNLOCK_DURATION_MS)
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
            if (childDeviceId.isNotBlank()) {
                firebaseRepository.pushEmergencyUnlock(childDeviceId, unlockedUntil)
            }
        }
    }

    fun grantShortOverrideBypass() {
        val now = System.currentTimeMillis()
        preferences.grantContentOverrideBypass(OVERRIDE_BYPASS_DURATION_MS)
        scope.launch {
            policyDao.updateMindfulBreak(untilMs = 0L, updatedAt = now)
        }
    }

    fun requestBonusReels(
        childDeviceId: String,
        requestedReels: Int = 15,
        reason: String = "Limit reached",
        targetPackage: String = ""
    ) {
        if (childDeviceId.isBlank()) return
        scope.launch {
            firebaseRepository.submitBonusRequest(
                childDeviceId = childDeviceId,
                requestedReels = requestedReels,
                reason = reason,
                targetPackage = targetPackage
            )
        }
    }

    companion object {
        private const val EMERGENCY_UNLOCK_DURATION_MS = 10 * 60_000L
        private const val OVERRIDE_BYPASS_DURATION_MS = 5 * 60_000L
    }
}
