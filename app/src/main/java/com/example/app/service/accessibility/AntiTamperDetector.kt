package com.example.app.service.accessibility

object AntiTamperDetector {

    const val STICKY_CONTEXT_WINDOW_MS = 20_000L

    private val MONITORED_SETTINGS_PACKAGES = setOf(
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.miui.global.packageinstaller",
        "com.oplus.packageinstaller",
        "com.coloros.packageinstaller",
        "com.vivo.packageinstaller",
        "com.huawei.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.miui.securitycenter",
        "com.samsung.android.lool",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.oneplus.security",
        "com.vivo.permissionmanager",
        "com.iqoo.secure",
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
        "clear all data",
        "clear user data",
        "delete app data",
        "erase all data",
        "storage & cache",
        "storage and cache",
        "manage space",
        "device admin",
        "deactivate",
        "remove active admin",
        "use service",
        "use shieldguard",
        "stop shieldguard",
        "turn off shieldguard",
        "accessibility shortcut",
        "forget vpn",
        "disconnect",
        "usage access",
        "display over other apps",
        "draw over other apps",
        "allow restricted settings",
        "restricted settings"
    )

    private val CONFIRMATION_DIALOG_MARKERS = listOf(
        "do you want to uninstall",
        "uninstall this app",
        "delete app data",
        "clear all data",
        "clear user data",
        "clear storage",
        "clear data",
        "erase all data",
        "force stop?",
        "if you force stop"
    )

    fun isSettingsOrInstallerPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName in MONITORED_SETTINGS_PACKAGES ||
            packageName.contains("packageinstaller") ||
            packageName.contains("permissioncontroller")
    }

    fun isPlayStorePackage(packageName: String?): Boolean =
        packageName == "com.android.vending"

    fun mentionsProtectedApp(screenTexts: List<String>): Boolean {
        if (screenTexts.isEmpty()) return false
        return screenTexts.any { raw ->
            val lower = raw.lowercase()
            APP_IDENTIFIERS.any { id -> lower.contains(id) }
        }
    }

    fun isLauncherUninstallContext(packageName: String?, screenTexts: List<String>): Boolean {
        if (packageName.isNullOrBlank()) return false
        val isLauncher = packageName.contains("launcher") || packageName == "com.miui.home"
        if (!isLauncher) return false
        val normalized = screenTexts.map { it.lowercase() }
        val mentionsApp = normalized.any { text -> APP_IDENTIFIERS.any { text.contains(it) } }
        val hasUninstallOrInfo = normalized.any { text ->
            text.contains("uninstall") || text.contains("app info")
        }
        return mentionsApp && hasUninstallOrInfo
    }

    fun describeTamperAction(screenTexts: List<String>): String {
        val joined = screenTexts.joinToString(" ").lowercase()
        return when {
            joined.contains("uninstall") -> "app uninstall"
            joined.contains("clear all data") ||
                joined.contains("clear user data") ||
                joined.contains("clear data") ||
                joined.contains("clear storage") ||
                joined.contains("delete app data") ||
                joined.contains("erase all data") ||
                joined.contains("storage") -> "clearing app data"
            joined.contains("force stop") -> "force stopping protection"
            joined.contains("device admin") ||
                joined.contains("deactivate") ||
                joined.contains("remove active admin") -> "device admin settings"
            joined.contains("accessibility") || joined.contains("use service") ->
                "accessibility protection"
            joined.contains("vpn") || joined.contains("disconnect") -> "VPN protection"
            else -> "ShieldGuard protection settings"
        }
    }

    fun isTamperAttempt(
        packageName: String?,
        screenTexts: List<String>,
        isSetupComplete: Boolean,
        isTamperBypassActive: Boolean,
        lastShieldGuardContextElapsedMs: Long = 0L,
        nowElapsedMs: Long = 0L
    ): Boolean {
        if (!isSetupComplete || isTamperBypassActive) return false
        val normalized = screenTexts.map { it.lowercase() }
        val mentionsOurApp = normalized.any { text ->
            APP_IDENTIFIERS.any { id -> text.contains(id) }
        }

        if (isPlayStorePackage(packageName)) {
            return mentionsOurApp && normalized.any { it.contains("uninstall") }
        }

        if (!isSettingsOrInstallerPackage(packageName)) return false

        if (mentionsOurApp) {
            return normalized.any { text ->
                PROTECTED_SCREEN_MARKERS.any { marker -> text.contains(marker) }
            }
        }

        val hasStickyContext = lastShieldGuardContextElapsedMs > 0L &&
            nowElapsedMs >= lastShieldGuardContextElapsedMs &&
            (nowElapsedMs - lastShieldGuardContextElapsedMs) <= STICKY_CONTEXT_WINDOW_MS
        if (!hasStickyContext) return false

        return normalized.any { text ->
            CONFIRMATION_DIALOG_MARKERS.any { marker -> text.contains(marker) }
        }
    }
}
