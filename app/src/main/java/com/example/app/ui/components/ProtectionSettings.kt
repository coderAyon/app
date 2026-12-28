package com.example.app.ui.components

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.app.service.monitor.ShieldNotificationHiderService

internal fun protectionAppInfoIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

/** What to do when Android greys out the switch because the app was installed from an APK file. */
internal fun restrictedSettingsSteps(serviceName: String): String =
    "1. In Accessibility, tap the grey $serviceName once, then close the message.\n" +
        "2. Tap Open App Info below, then the three-dot menu (⋮) and Allow restricted settings.\n" +
        "3. Come back, open Accessibility again and turn on $serviceName."

/** ShieldGuard's own switch where the phone has such a page (Android 10+). */
internal fun usageAccessIntent(context: Context): Intent =
    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", context.packageName, null))

/** ShieldGuard's own notification access page on Android 11+, the list of apps before that. */
internal fun notificationAccessIntent(context: Context): Intent =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            ComponentName(context, ShieldNotificationHiderService::class.java).flattenToString()
        )
    } else {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }

@SuppressLint("BatteryLife")
internal fun ignoreBatteryOptimizationIntent(context: Context): Intent =
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", context.packageName, null))

internal fun openProtectionAccessibilitySettings(context: Context, launch: (Intent) -> Unit) {
    runCatching { launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        .onFailure { runCatching { launch(protectionAppInfoIntent(context)) } }
}
