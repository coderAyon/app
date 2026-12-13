package com.example.app.service.monitor

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole

/**
 * Pure policy decision helpers and Android BOOT_COUNT integration for requiring the 4-digit Parent PIN
 * after any device reboot, force-off, or battery-drain restart while Child Mode is paired.
 */
object BootPinGuard {

    fun readSystemBootCount(context: Context): Int {
        return runCatching {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.BOOT_COUNT,
                -1
            )
        }.getOrDefault(-1)
    }

    fun shouldRequireBootPin(
        role: AppRole,
        isChildPaired: Boolean,
        isSetupComplete: Boolean,
        requirePinAfterBoot: Boolean,
        pendingBootPin: Boolean,
        currentBootCount: Int,
        lastVerifiedBootCount: Int,
        currentElapsedMs: Long = -1L,
        lastVerifiedElapsedMs: Long = -1L,
        protectionEnabled: Boolean = true
    ): Boolean {
        if (!protectionEnabled) return false
        if ((role != AppRole.PERSONAL && (role != AppRole.CHILD || !isChildPaired)) || !isSetupComplete) return false
        if (!requirePinAfterBoot) return false
        if (pendingBootPin) return true
        if (currentBootCount > 0 && lastVerifiedBootCount > 0) {
            return currentBootCount != lastVerifiedBootCount
        }
        return currentElapsedMs >= 0L &&
            lastVerifiedElapsedMs > 0L &&
            currentElapsedMs < lastVerifiedElapsedMs
    }

    fun evaluateBootCompletedTrigger(
        role: AppRole,
        isChildPaired: Boolean,
        isSetupComplete: Boolean,
        requirePinAfterBoot: Boolean,
        currentBootCount: Int,
        lastVerifiedBootCount: Int,
        lastTriggeredBootCount: Int,
        protectionEnabled: Boolean = true,
        currentElapsedMs: Long = -1L,
        lastVerifiedElapsedMs: Long = -1L
    ): Boolean {
        if (!protectionEnabled) return false
        if ((role != AppRole.PERSONAL && (role != AppRole.CHILD || !isChildPaired)) || !isSetupComplete) return false
        if (!requirePinAfterBoot) return false
        if (currentBootCount > 0) {
            if (currentBootCount == lastVerifiedBootCount) return false
            if (currentBootCount == lastTriggeredBootCount) return false
        } else if (currentElapsedMs >= 0L && lastVerifiedElapsedMs > 0L && currentElapsedMs >= lastVerifiedElapsedMs) {
            return false
        }
        return true
    }

    fun syncOnBootCompleted(context: Context, preferences: AppPreferences): Boolean {
        val currentBootCount = readSystemBootCount(context)
        val shouldTrigger = evaluateBootCompletedTrigger(
            role = preferences.getRole(),
            isChildPaired = preferences.isChildPaired(),
            isSetupComplete = preferences.isChildSetupComplete(),
            requirePinAfterBoot = preferences.isRequirePinAfterBootEnabled(),
            currentBootCount = currentBootCount,
            lastVerifiedBootCount = preferences.getLastVerifiedBootCount(),
            lastTriggeredBootCount = preferences.getLastTriggeredBootCount(),
            protectionEnabled = preferences.isProtectionEnabled(),
            currentElapsedMs = SystemClock.elapsedRealtime(),
            lastVerifiedElapsedMs = preferences.getLastVerifiedElapsedMs()
        )
        if (shouldTrigger) {
            preferences.markBootPinPending(currentBootCount)
        }
        return shouldTrigger
    }

    fun syncBaselineForCurrentBoot(context: Context, preferences: AppPreferences) {
        val currentBootCount = readSystemBootCount(context)
        preferences.ensureBaselineBootCount(currentBootCount)
    }

    fun markBootUnlocked(context: Context, preferences: AppPreferences) {
        val currentBootCount = readSystemBootCount(context)
        preferences.markBootPinVerified(currentBootCount)
    }
}
