package com.example.app.service.monitor

import android.content.Context
import android.net.VpnService
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.PolicyDao
import com.example.app.data.remote.FirebaseRepository
import com.example.app.domain.model.ChildDevicePolicy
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
    private var lastRemoteLockState: Boolean = false

    fun applyPolicy(policy: ChildDevicePolicy, dailyReelsCount: Int) {
        val now = System.currentTimeMillis()
        val shouldLockDevice = policy.isRemoteLockActive(now)

        if (shouldLockDevice) {
            if (!lastRemoteLockState) {
                DeviceAdminHelper.lockNow(appContext)
            }
            if (!overlayLockManager.isShowing() ||
                overlayLockManager.currentMode() != LockOverlayMode.DEVICE_LOCKED
            ) {
                overlayLockManager.showDeviceLocked {
                    handleEmergencyPinUnlock(policy.childDeviceId)
                }
            }
        } else {
            if (overlayLockManager.currentMode() == LockOverlayMode.DEVICE_LOCKED) {
                overlayLockManager.hideOverlay()
            }
        }
        lastRemoteLockState = shouldLockDevice

        if (overlayLockManager.currentMode() == LockOverlayMode.REELS_LIMIT_REACHED &&
            dailyReelsCount < policy.reelsLimit
        ) {
            overlayLockManager.hideOverlay()
        }

        val internetBlocked = policy.effectiveInternetBlockedPackages()
        if (internetBlocked.isNotEmpty() && VpnService.prepare(appContext) == null) {
            SmartControlVpnService.startOrUpdate(appContext, internetBlocked)
        } else {
            SmartControlVpnService.stop(appContext)
        }
    }

    fun ensureDeviceLockOverlayIfNeeded(policy: ChildDevicePolicy) {
        if (policy.isRemoteLockActive()) {
            overlayLockManager.showDeviceLocked {
                handleEmergencyPinUnlock(policy.childDeviceId)
            }
        }
    }

    fun handleEmergencyPinUnlock(childDeviceId: String) {
        val now = System.currentTimeMillis()
        val unlockedUntil = now + EMERGENCY_UNLOCK_DURATION_MS
        preferences.grantTamperBypass(EMERGENCY_UNLOCK_DURATION_MS)
        lastRemoteLockState = false
        scope.launch {
            policyDao.updateLockState(
                locked = false,
                unlockedUntilMs = unlockedUntil,
                updatedAt = now
            )
            if (childDeviceId.isNotBlank()) {
                firebaseRepository.pushEmergencyUnlock(childDeviceId, unlockedUntil)
            }
        }
    }

    fun grantShortOverrideBypass() {
        preferences.grantTamperBypass(OVERRIDE_BYPASS_DURATION_MS)
    }

    companion object {
        private const val EMERGENCY_UNLOCK_DURATION_MS = 10 * 60_000L
        private const val OVERRIDE_BYPASS_DURATION_MS = 5 * 60_000L
    }
}
