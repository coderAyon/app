package com.example.app.service.admin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.service.monitor.GuardianForegroundService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            val prefs = AppPreferences(context)
            if (prefs.getRole() == AppRole.CHILD && prefs.isChildPaired() && prefs.isChildSetupComplete()) {
                runCatching { GuardianForegroundService.start(context) }
            }
        }
    }
}
