package com.example.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

internal fun protectionAppInfoIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

internal fun openProtectionAccessibilitySettings(context: Context, launch: (Intent) -> Unit) {
    runCatching { launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        .onFailure { runCatching { launch(protectionAppInfoIntent(context)) } }
}
