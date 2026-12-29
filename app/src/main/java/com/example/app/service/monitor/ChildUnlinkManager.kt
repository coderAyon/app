package com.example.app.service.monitor

import android.content.Context
import com.example.app.data.local.AppNetworkUsageDao
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.DailyUsageDao
import com.example.app.data.local.PendingSyncEventDao
import com.example.app.data.local.PolicyDao
import com.example.app.data.remote.FirebasePresenceManager
import com.example.app.data.remote.FirebaseRepository
import com.example.app.service.vpn.SmartControlVpnService
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Coordinates idempotent teardown of child protection state whether triggered locally by PIN or
 * remotely when the parent deletes the device link.
 */
class ChildUnlinkManager(
    private val context: Context,
    private val preferences: AppPreferences,
    private val policyDao: PolicyDao,
    private val dailyUsageDao: DailyUsageDao,
    private val networkUsageDao: AppNetworkUsageDao,
    private val pendingSyncEventDao: PendingSyncEventDao,
    private val firebaseRepository: FirebaseRepository,
    private val presenceManager: FirebasePresenceManager,
    private val overlayLockManager: OverlayLockManager
) {
    private val appContext = context.applicationContext
    private val mutex = Mutex()

    suspend fun unlinkLocally(
        deleteRemoteDocument: Boolean,
        reason: String = "child_unlink"
    ) = mutex.withLock {
        withContext(NonCancellable) {
            if (preferences.isPersonalUse() && reason != "forced_personal_teardown") {
                // Never allow background child-unlink listeners to tear down Personal Mode.
                return@withContext
            }
            val childId = preferences.getOrCreateChildDeviceId()
            val cachedParentId = preferences.getChildParentId()
            val currentlyPaired = preferences.isChildPaired()
            val hasLocalPolicy = policyDao.getPolicy() != null
            if (!deleteRemoteDocument && !currentlyPaired && !hasLocalPolicy) {
                return@withContext
            }

            val wasPersonal = preferences.isPersonalUse()
            preferences.clearChildBinding()
            if (reason == FirebaseRepository.REASON_CHILD_UNINSTALL) preferences.clearLastLinkedDeviceId()
            if (!wasPersonal) {
                overlayLockManager.hideOverlay()
                SmartControlVpnService.stop(appContext)
            }
            presenceManager.setExplicitOffline(childId)

            if (deleteRemoteDocument && childId.isNotBlank()) {
                val remoteResult = withTimeoutOrNull(REMOTE_DELETE_TIMEOUT_MS) {
                    firebaseRepository.unlinkChildDevice(
                        childDeviceId = childId,
                        reason = reason,
                        knownParentId = cachedParentId
                    )
                }
                if (remoteResult?.isSuccess != true) {
                    preferences.addPendingRemoteUnlink(childId)
                }
            } else if (childId.isNotBlank()) {
                preferences.removePendingRemoteUnlink(childId)
            }

            AppIconManager.ensureLauncherVisible(appContext)
            // Keep Device Admin & OS permissions intact across unlinks/switches so re-linking does not re-prompt.
            GuardianForegroundService.stop(appContext)
            presenceManager.stopChildPresence()
            policyDao.clearAll()
            dailyUsageDao.clearAll()
            networkUsageDao.clearAll()
            pendingSyncEventDao.clearAll()
            com.example.app.service.accessibility.GuardianAccessibilityService.resetSessionState()
        }
    }

    companion object {
        private const val REMOTE_DELETE_TIMEOUT_MS = 5_000L
    }
}
