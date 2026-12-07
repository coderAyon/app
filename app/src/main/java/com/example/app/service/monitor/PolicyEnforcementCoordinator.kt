package com.example.app.service.monitor

import android.content.Context
import android.net.VpnService
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.PolicyDao
import com.example.app.data.remote.FirebaseRepository
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ScheduleEvaluator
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

    @Volatile
    private var lastLockActiveState: Boolean = false

    fun applyPolicy(policy: ChildDevicePolicy, dailyReelsCount: Int) {
        val now = System.currentTimeMillis()
        val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
        val shouldLockDevice = policy.isAnyDeviceLockActive(
            nowMs = now,
            scheduleLockActive = scheduleState.isBedtimeLocked
        )

        if (shouldLockDevice) {
            if (!lastLockActiveState) {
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
        } else {
            if (overlayLockManager.currentMode() == LockOverlayMode.DEVICE_LOCKED) {
                overlayLockManager.hideOverlay()
            }
        }
        lastLockActiveState = shouldLockDevice

        if (overlayLockManager.currentMode() == LockOverlayMode.REELS_LIMIT_REACHED &&
            dailyReelsCount < policy.reelsLimit
        ) {
            overlayLockManager.hideOverlay()
        }

        if (overlayLockManager.currentMode() == LockOverlayMode.MINDFUL_BREAK &&
            !policy.isMindfulBreakActive(now)
        ) {
            overlayLockManager.hideOverlay()
        }

        val internetBlocked = policy.effectiveInternetBlockedPackages()
        val blockedDomains = policy.effectiveBlockedDomains(
            dailyReelsCount = dailyReelsCount,
            scheduleStudyActive = scheduleState.isStudyModeActive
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

        AppIconManager.syncLauncherVisibility(
            context = appContext,
            hideAppIcon = policy.hideAppIcon,
            role = preferences.getRole(),
            isChildPaired = preferences.isChildPaired()
        )
    }

    fun ensureDeviceLockOverlayIfNeeded(policy: ChildDevicePolicy) {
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
        }
    }

    fun handleEmergencyPinUnlock(childDeviceId: String) {
        val now = System.currentTimeMillis()
        val unlockedUntil = now + EMERGENCY_UNLOCK_DURATION_MS
        preferences.grantContentOverrideBypass(EMERGENCY_UNLOCK_DURATION_MS)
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

    fun requestBonusReels(childDeviceId: String, requestedReels: Int = 15, reason: String = "Limit reached") {
        if (childDeviceId.isBlank()) return
        scope.launch {
            firebaseRepository.submitBonusRequest(
                childDeviceId = childDeviceId,
                requestedReels = requestedReels,
                reason = reason
            )
        }
    }

    companion object {
        private const val EMERGENCY_UNLOCK_DURATION_MS = 10 * 60_000L
        private const val OVERRIDE_BYPASS_DURATION_MS = 5 * 60_000L
    }
}
