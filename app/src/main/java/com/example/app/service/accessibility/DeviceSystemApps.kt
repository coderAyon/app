package com.example.app.service.accessibility

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings

/**
 * Asks the phone itself which apps show its Settings, App info, uninstall dialog and home screen, so the guard
 * does not depend on a list of brands and Android versions.
 */
internal object DeviceSystemApps {
    data class Found(val settings: Set<String>, val launchers: Set<String>)

    fun find(context: Context): Found {
        val own = Uri.fromParts("package", context.packageName, null)
        val settings = listOf(
            Intent(Settings.ACTION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, own),
            Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
            Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent(Intent.ACTION_DELETE, own),
            @Suppress("DEPRECATION") Intent(Intent.ACTION_UNINSTALL_PACKAGE, own)
        ).flatMap { packagesFor(context, it, systemOnly = true) }.toSet() - NEVER_SETTINGS - context.packageName
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        // Settings has a small home page of its own for the moments after a restart.
        val launchers = packagesFor(context, home, systemOnly = false).toSet() - settings - context.packageName
        return Found(settings, launchers)
    }

    private fun packagesFor(context: Context, intent: Intent, systemOnly: Boolean): List<String> = runCatching {
        context.packageManager.queryIntentActivities(intent, 0).mapNotNull { it.activityInfo }
            .filter { !systemOnly || (it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
            .map { it.packageName }
    }.getOrDefault(emptyList())

    private val NEVER_SETTINGS = setOf("android", "com.android.systemui", "com.android.vending")
}
