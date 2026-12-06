package com.example.app.service.accessibility

object AntiTamperDetector {

    private val MONITORED_SETTINGS_PACKAGES = setOf(
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.miui.securitycenter",
        "com.samsung.android.lool",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.vivo.permissionmanager",
        "com.huawei.systemmanager"
    )

    private val APP_IDENTIFIERS = listOf(
        "shieldguard",
        "com.example.app"
    )

    private val PROTECTED_SCREEN_MARKERS = listOf(
        "app info",
        "uninstall",
        "force stop",
        "clear data",
        "clear storage",
        "device admin",
        "deactivate",
        "remove active admin",
        "accessibility",
        "use service",
        "stop shieldguard",
        "forget vpn",
        "disconnect",
        "usage access",
        "display over other apps",
        "draw over other apps",
        "allow restricted settings"
    )

    fun isSettingsOrInstallerPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName in MONITORED_SETTINGS_PACKAGES ||
            packageName.contains("packageinstaller")
    }

    fun isTamperAttempt(
        packageName: String?,
        screenTexts: List<String>,
        isSetupComplete: Boolean,
        isTamperBypassActive: Boolean
    ): Boolean {
        if (!isSetupComplete || isTamperBypassActive) return false
        if (!isSettingsOrInstallerPackage(packageName)) return false

        val normalized = screenTexts.map { it.lowercase() }
        val mentionsOurApp = normalized.any { text ->
            APP_IDENTIFIERS.any { id -> text.contains(id) }
        }
        if (!mentionsOurApp) return false

        return normalized.any { text ->
            PROTECTED_SCREEN_MARKERS.any { marker -> text.contains(marker) }
        }
    }
}
