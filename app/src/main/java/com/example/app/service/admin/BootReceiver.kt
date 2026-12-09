package com.example.app.service.admin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.example.app.GuardianApplication
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.HideAppMode
import com.example.app.service.monitor.AppIconManager
import com.example.app.service.monitor.BootPinGuard
import com.example.app.service.monitor.GuardianForegroundService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val prefs = (context.applicationContext as? GuardianApplication)?.container?.preferences
            ?: AppPreferences(context)
        val activeChild = prefs.getRole() == AppRole.CHILD &&
            prefs.isChildPaired() &&
            prefs.isChildSetupComplete()
        if (!activeChild) return

        val savedHideMode = prefs.getChildHideAppMode()
        AppIconManager.syncLauncherVisibility(
            context = context,
            hideAppMode = savedHideMode,
            hideAppIcon = savedHideMode != HideAppMode.VISIBLE,
            role = prefs.getRole(),
            isChildPaired = prefs.isChildPaired()
        )

        when (action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                if (prefs.isProtectionEnabled()) {
                    BootPinGuard.syncOnBootCompleted(context, prefs)
                }
                runCatching { GuardianForegroundService.start(context) }
            }

            ACTION_QUICKBOOT_POWERON,
            ACTION_HTC_QUICKBOOT_POWERON -> {
                val bootCount = BootPinGuard.readSystemBootCount(context)
                val sameBootAlreadyVerified = if (bootCount > 0) {
                    bootCount == prefs.getLastVerifiedBootCount()
                } else {
                    val lastEl = prefs.getLastVerifiedElapsedMs()
                    lastEl > 0L && SystemClock.elapsedRealtime() >= lastEl
                }
                if (prefs.isProtectionEnabled() && !sameBootAlreadyVerified) {
                    BootPinGuard.syncOnBootCompleted(context, prefs)
                }
                runCatching { GuardianForegroundService.start(context) }
            }

            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                BootPinGuard.syncBaselineForCurrentBoot(context, prefs)
                runCatching { GuardianForegroundService.start(context) }
            }
        }
    }

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        private const val ACTION_HTC_QUICKBOOT_POWERON = "com.htc.intent.action.QUICKBOOT_POWERON"
    }
}
