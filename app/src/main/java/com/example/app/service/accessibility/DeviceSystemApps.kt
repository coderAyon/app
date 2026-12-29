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
    data class Found(
        val settings: Set<String>,
        val launchers: Set<String>,
        /** What this phone calls its date page and the switches on it, in its own language. */
        val datePageTitles: Set<String> = emptySet(),
        val datePageControls: Set<String> = emptySet()
    )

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
        return Found(
            settings,
            launchers,
            wordsFrom(context, settings, DATE_TITLE_KEYS),
            wordsFrom(context, settings, DATE_CONTROL_KEYS)
        )
    }

    private fun wordsFrom(context: Context, packages: Set<String>, keys: List<String>): Set<String> =
        packages.flatMap { pkg ->
            runCatching {
                val words = context.packageManager.getResourcesForApplication(pkg)
                keys.mapNotNull { key ->
                    words.getIdentifier(key, "string", pkg).takeIf { it != 0 }?.let { words.getString(it) }
                }
            }.getOrDefault(emptyList())
        }.map { it.trim().lowercase(java.util.Locale.ROOT) }.filter { it.length > 1 }.toSet()

    private val DATE_TITLE_KEYS = listOf("date_and_time", "date_and_time_settings_title")
    private val DATE_CONTROL_KEYS = listOf(
        "date_time_auto", "date_time_set_date", "date_time_set_date_title", "date_time_set_time", "date_time_set_time_title",
        "date_time_set_timezone", "date_time_set_timezone_title", "zone_auto"
    )

    private fun packagesFor(context: Context, intent: Intent, systemOnly: Boolean): List<String> = runCatching {
        context.packageManager.queryIntentActivities(intent, 0).mapNotNull { it.activityInfo }
            .filter { !systemOnly || (it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
            .map { it.packageName }
    }.getOrDefault(emptyList())

    private val NEVER_SETTINGS = setOf("android", "com.android.systemui", "com.android.vending")
}
