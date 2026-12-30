package com.example.app.service.accessibility

object AntiTamperDetector {

    const val STICKY_CONTEXT_WINDOW_MS = 20_000L

    /** What this phone itself named, on top of the known lists below. */
    @Volatile
    internal var deviceApps = DeviceSystemApps.Found(emptySet(), emptySet())

    private val MONITORED_SETTINGS_PACKAGES = setOf(
        "com.android.settings",
        "com.android.settings.intelligence",
        // Samsung shows the Accessibility pages in an app of its own, and Dual Messenger removal in daagent.
        "com.samsung.accessibility",
        "com.samsung.android.da.daagent",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.miui.global.packageinstaller",
        "com.miui.appmanager",
        "com.xiaomi.misettings",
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
        "com.huawei.systemmanager",
        "com.oplus.appdetail",
        "com.coloros.appmanager"
    )

    private val POWER_MENU_PACKAGES = setOf(
        "com.android.systemui",
        "com.samsung.android.globalactions",
        "com.miui.powerkeeper",
        "com.oplus.powermenu",
        "com.coloros.powermenu",
        "android"
    )

    private val APP_IDENTIFIERS = listOf(
        "shieldguard",
        "shield guard",
        "com.example.app"
    )
    private val STEALTH_CALCULATOR_REGEX = Regex("""\bcalculator\b""")

    private fun mentionsOurApp(
        normalizedTexts: List<String>,
        includeStealthAlias: Boolean = false
    ): Boolean = normalizedTexts.any { text ->
        APP_IDENTIFIERS.any { id -> text.contains(id) } ||
            (includeStealthAlias && STEALTH_CALCULATOR_REGEX.containsMatchIn(text))
    }

    private val PROTECTED_SCREEN_MARKERS = listOf(
        "app info",
        "uninstall",
        "force stop",
        "clear data",
        "clear storage",
        "clear all data",
        "clear user data",
        "clear app data",
        "clear cache & storage",
        "delete app data",
        "delete data",
        "erase all data",
        "storage & cache",
        "storage and cache",
        "manage space",
        "uninstall shieldguard",
        "remove shieldguard",
        "device admin",
        "deactivate",
        "remove active admin",
        "use service",
        "use shieldguard",
        "stop shieldguard",
        "turn off shieldguard",
        "accessibility shortcut",
        // Samsung's page of our own service: no "Use service" text, only our name and description.
        "app protection shortcut",
        "uses screen content in supported apps",
        "forget vpn",
        "forget",
        "always-on vpn",
        "disconnect",
        "usage access",
        "usage data access",
        "display over other apps",
        "draw over other apps",
        "appear on top",
        "allow restricted settings",
        "restricted settings",
        "battery usage",
        "app battery usage",
        "background usage"
    )

    private val DATE_TIME_SCREEN_TITLES = listOf(
        "date & time",
        "date and time"
    )

    private val DATE_TIME_CONTROL_MARKERS = listOf(
        "set time",
        "set date",
        "set time automatically",
        "use network-provided time",
        "automatic date",
        "select time zone",
        "time zone"
    )

    private val CONFIRMATION_DIALOG_MARKERS = listOf(
        "do you want to uninstall",
        "want to uninstall",
        "uninstall this app",
        "uninstall app",
        "uninstall shieldguard",
        "remove shieldguard",
        "delete app data",
        "delete all data",
        "clear all data",
        "clear app data",
        "clear user data",
        "clear storage",
        "clear data",
        "delete data",
        "erase all data",
        "force stop?",
        "if you force stop",
        "turn off shieldguard",
        "turn off service",
        "turn off accessibility",
        "stop service",
        "deactivate admin",
        "disconnect vpn",
        "forget vpn"
    )

    fun isSettingsOrInstallerPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName in MONITORED_SETTINGS_PACKAGES ||
            packageName in deviceApps.settings ||
            packageName.endsWith(".settings") ||
            packageName.contains("appdetail") ||
            packageName.contains("appmanager") ||
            packageName.contains("packageinstaller") ||
            packageName.contains("permissioncontroller")
    }

    fun isPlayStorePackage(packageName: String?): Boolean =
        packageName == "com.android.vending"

    fun isLauncherPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val lower = packageName.lowercase(java.util.Locale.ROOT)
        return packageName in deviceApps.launchers ||
            lower.contains("launcher") ||
            lower == "com.miui.home" ||
            lower.contains("trebuchet") ||
            lower.contains("quickstep")
    }

    fun isTamperSurfacePackage(packageName: String?): Boolean =
        isSettingsOrInstallerPackage(packageName) ||
            isPlayStorePackage(packageName) ||
            isLauncherPackage(packageName)

    fun isPowerMenuPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName in POWER_MENU_PACKAGES
    }

    fun isSystemUninstallConfirmation(packageName: String?, screenTexts: List<String>): Boolean {
        if (!isPowerMenuPackage(packageName) || !mentionsProtectedApp(screenTexts)) return false
        return screenTexts.any { text ->
            val label = text.trim().lowercase(java.util.Locale.ROOT)
            label == "uninstall?" || label == "uninstall app" ||
                label.contains("uninstall this app") || label.contains("uninstall shieldguard") ||
                label.contains("deactivate and uninstall")
        }
    }

    fun mentionsProtectedApp(screenTexts: List<String>, includeStealthAlias: Boolean = false): Boolean {
        if (screenTexts.isEmpty()) return false
        return mentionsOurApp(
            screenTexts.map { it.lowercase(java.util.Locale.ROOT) },
            includeStealthAlias = includeStealthAlias
        )
    }

    fun isLauncherUninstallContext(
        packageName: String?,
        screenTexts: List<String>,
        includeStealthAlias: Boolean = false
    ): Boolean {
        if (!isLauncherPackage(packageName)) return false
        val normalized = screenTexts.map { it.lowercase(java.util.Locale.ROOT) }
        val mentionsApp = mentionsOurApp(normalized, includeStealthAlias)
        val hasUninstallOrInfo = normalized.any { text ->
            text.contains("uninstall") || text.contains("app info")
        }
        return mentionsApp && hasUninstallOrInfo
    }

    fun isLauncherProtectedIconLongPress(
        packageName: String?,
        clickedTexts: List<String>,
        isSetupComplete: Boolean,
        isTamperBypassActive: Boolean,
        includeStealthAlias: Boolean = false
    ): Boolean {
        if (!isSetupComplete || isTamperBypassActive || !isLauncherPackage(packageName)) return false
        return mentionsProtectedApp(clickedTexts, includeStealthAlias = includeStealthAlias)
    }

    fun isLauncherTamperActionClick(
        packageName: String?,
        clickedTexts: List<String>,
        isSetupComplete: Boolean,
        isTamperBypassActive: Boolean,
        lastShieldGuardContextElapsedMs: Long = 0L,
        nowElapsedMs: Long = 0L,
        includeStealthAlias: Boolean = false
    ): Boolean {
        if (!isSetupComplete || isTamperBypassActive || !isLauncherPackage(packageName)) return false
        val normalized = clickedTexts.map { it.trim().lowercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }
        if (normalized.isEmpty()) return false
        val mentionsApp = mentionsOurApp(normalized, includeStealthAlias)
        val hasStickyContext = lastShieldGuardContextElapsedMs > 0L &&
            nowElapsedMs >= lastShieldGuardContextElapsedMs &&
            (nowElapsedMs - lastShieldGuardContextElapsedMs) <= STICKY_CONTEXT_WINDOW_MS
        if (!mentionsApp && !hasStickyContext) return false
        return normalized.any { text ->
            text == "uninstall" ||
                text.contains("uninstall shieldguard") ||
                text.contains("uninstall app") ||
                text.contains("remove shieldguard")
        }
    }

    fun describeTamperAction(screenTexts: List<String>): String {
        val joined = screenTexts.joinToString(" ").lowercase(java.util.Locale.ROOT)
        return when {
            joined.contains("uninstall") -> "app uninstall"
            joined.contains("will be disabled") ||
                joined.contains("disable this app") ||
                joined.contains("want to disable") ||
                joined.contains("do you want to disable") -> "app disable"
            joined.contains("clear all data") ||
                joined.contains("clear user data") ||
                joined.contains("clear data") ||
                joined.contains("clear storage") ||
                joined.contains("delete app data") ||
                joined.contains("erase all data") ||
                joined.contains("storage") -> "clearing app data"
            joined.contains("force stop") -> "force stopping protection"
            joined.contains("power off") ||
                joined.contains("shut down") ||
                joined.contains("restart") ||
                joined.contains("reboot") ||
                joined.contains("safe mode") -> "power off / restart menu"
            joined.contains("date & time") ||
                joined.contains("date and time") ||
                joined.contains("set time") ||
                joined.contains("set date") ||
                isDateTimeByDeviceWords(screenTexts.map { it.trim().lowercase(java.util.Locale.ROOT) }) ->
                "date & time settings"
            joined.contains("device admin") ||
                joined.contains("deactivate") ||
                joined.contains("remove active admin") -> "device admin settings"
            joined.contains("accessibility") || joined.contains("use service") ||
                joined.contains("uses screen content in supported apps") ->
                "accessibility protection"
            joined.contains("vpn") || joined.contains("disconnect") || joined.contains("private dns") ->
                "VPN protection"
            joined.contains("battery") -> "battery restriction settings"
            else -> "ShieldGuard protection settings"
        }
    }

    enum class ProtectedContextUpdate {
        KEEP,
        ARM,
        CLEAR
    }

    private val APP_LIST_OVERVIEW_MARKERS = listOf(
        "see all ",
        "recently opened apps",
        "all apps",
        "manage apps",
        "installed apps",
        "app management",
        "app list",
        "default apps",
        "special app access",
        "update all",
        "available updates",
        "sort by",
        "show system"
    )

    private val SINGLE_APP_DETAIL_MARKERS = listOf(
        "app info",
        "force stop",
        "clear data",
        "clear storage",
        "clear all data",
        "clear user data",
        "clear app data",
        "delete app data",
        "delete data",
        "erase all data",
        "storage & cache",
        "storage and cache",
        "storage usage",
        "manage space",
        "device admin",
        "deactivate",
        "remove active admin",
        "use service",
        "use shieldguard",
        "stop shieldguard",
        "turn off shieldguard",
        "forget vpn",
        "always-on vpn",
        "usage access",
        "usage data access",
        "display over other apps",
        "draw over other apps",
        "appear on top",
        "allow restricted settings",
        "restricted settings",
        "app battery usage",
        "background usage"
    )

    private val UNINSTALL_NAMED_APP_REGEX =
        Regex("""^(?:do you want to |want to )?uninstall\s+(.+?)\??$""")

    private val GENERIC_UNINSTALL_TARGETS = setOf(
        "this app",
        "app",
        "the app",
        "this",
        "it",
        "updates",
        "all updates",
        "now",
        "app data",
        "this update"
    )

    private val GENERIC_UNINSTALL_BOILERPLATE = setOf(
        "cancel",
        "ok",
        "uninstall",
        "uninstall?",
        "uninstall app",
        "uninstall this app",
        "uninstall this app?",
        "uninstall updates",
        "uninstall updates?",
        "delete",
        "remove",
        "keep",
        "keep data",
        "keep app data",
        "keep this app's data",
        "do you want to uninstall this app?",
        "want to uninstall this app?",
        "do you want to uninstall this app",
        "want to uninstall this app",
        "this app",
        "app info",
        "package installer",
        "confirmation",
        "warning",
        "alert",
        "notice",
        "settings",
        "security",
        "system",
        "learn more",
        "yes",
        "no",
        "not now",
        "close",
        "dismiss",
        "deactivate",
        "deactivate and uninstall",
        "report",
        "send",
        "ok, got it",
        "got it",
        "are you sure?"
    )

    private fun isGenericUninstallPrompt(normalized: List<String>): Boolean =
        normalized.any { text ->
            text.contains("do you want to uninstall") ||
                text.contains("want to uninstall") ||
                text.contains("uninstall this app") ||
                text == "uninstall?" ||
                text == "uninstall app?"
        }

    private val SETTINGS_SEARCH_PACKAGES = setOf(
        "com.android.settings.intelligence",
        "com.google.android.settings.intelligence"
    )

    private val SETTINGS_SEARCH_MARKERS = listOf(
        "recent searches",
        "delete search",
        "looking for something else?",
        "search results for"
    )

    private fun isSettingsSearchSurface(
        packageName: String?,
        normalized: List<String>
    ): Boolean {
        val pkgLower = packageName.orEmpty().lowercase(java.util.Locale.ROOT)
        val hasExplicitModal = normalized.any { text ->
            CONFIRMATION_DIALOG_MARKERS.any { marker -> text.contains(marker) }
        }
        if (hasExplicitModal) return false
        if (pkgLower in SETTINGS_SEARCH_PACKAGES) return true
        if (!isSettingsOrInstallerPackage(packageName)) return false
        return normalized.any { text ->
            SETTINGS_SEARCH_MARKERS.any { marker -> text.contains(marker) }
        }
    }

    private fun isAppListOverviewScreen(normalized: List<String>): Boolean {
        if (isGenericUninstallPrompt(normalized)) return false
        val hasExplicitModal = normalized.any { text ->
            text.contains("delete app data") ||
                text.contains("clear all data") ||
                text.contains("uninstall shieldguard") ||
                text.contains("uninstall shield guard") ||
                text.contains("remove shieldguard")
        }
        if (hasExplicitModal) return false
        return normalized.any { text ->
            APP_LIST_OVERVIEW_MARKERS.any { marker -> text.contains(marker) }
        }
    }

    private fun isExplicitOtherAppUninstallModal(
        normalized: List<String>,
        includeStealthAlias: Boolean
    ): Boolean {
        if (mentionsOurApp(normalized, includeStealthAlias)) return false

        for (raw in normalized) {
            val firstLine = raw.trim().lines().firstOrNull()?.trim().orEmpty()
            val match = UNINSTALL_NAMED_APP_REGEX.matchEntire(firstLine) ?: continue
            val target = match.groupValues.getOrNull(1)?.trim()?.trimEnd('?', '.', '!').orEmpty()
            if (target.isNotEmpty() &&
                target !in GENERIC_UNINSTALL_TARGETS &&
                !target.contains("update")
            ) {
                return true
            }
        }

        if (!isGenericUninstallPrompt(normalized)) return false

        return normalized.any { raw ->
            val t = raw.trim()
            t.length in 2..40 &&
                t !in GENERIC_UNINSTALL_BOILERPLATE &&
                !t.contains('?') &&
                t.any(Char::isLetterOrDigit) &&
                !t.contains("this app") &&
                !t.contains("want to uninstall") &&
                !t.contains("do you want") &&
                !t.contains("uninstall ") &&
                !t.contains("will be") &&
                !t.contains("app will") &&
                !t.contains("app data") &&
                !t.contains("all data") &&
                !t.contains("data will") &&
                !t.contains("permanently") &&
                !t.contains("reinstall") &&
                !t.contains("from this device") &&
                !t.contains("you can") &&
                !t.startsWith("keep ") &&
                !t.contains("package installer") &&
                !t.contains("play store") &&
                !t.contains("google play") &&
                !Regex("""\b\d+(?:\.\d+)?\s*(?:kb|mb|gb|bytes?)\b""").containsMatchIn(t)
        }
    }

    private fun isOtherAppInfoScreen(
        packageName: String?,
        normalized: List<String>,
        includeStealthAlias: Boolean
    ): Boolean {
        if (mentionsOurApp(normalized, includeStealthAlias)) return false
        if (isAppListOverviewScreen(normalized)) return false

        if (isPlayStorePackage(packageName)) {
            val hasStoreDetailMarker = normalized.any { text ->
                text == "open" ||
                    text == "update" ||
                    text.contains("about this app") ||
                    text.contains("rate this app") ||
                    text.contains("what's new") ||
                    text.contains("play protect")
            }
            return hasStoreDetailMarker && normalized.any { it.contains("uninstall") }
        }

        if (!isSettingsOrInstallerPackage(packageName)) return false
        val hasAppInfoHeader = normalized.any { it == "app info" || it.startsWith("app info") }
        val hasAppAction = normalized.any { text ->
            text == "uninstall" ||
                text.contains("force stop") ||
                text.contains("storage & cache") ||
                text.contains("storage and cache") ||
                text.contains("storage usage") ||
                text.contains("clear data") ||
                text.contains("clear storage") ||
                text == "permissions" ||
                text == "notifications"
        }
        val hasAppDetailPair = normalized.any { it.contains("force stop") } &&
            normalized.any { it == "uninstall" || it.contains("storage") }
        return (hasAppInfoHeader && hasAppAction) || hasAppDetailPair
    }

    fun evaluateProtectedContextUpdate(
        packageName: String?,
        screenTexts: List<String>,
        includeStealthAlias: Boolean = false
    ): ProtectedContextUpdate {
        if (isLauncherPackage(packageName)) return ProtectedContextUpdate.KEEP
        if (!isSettingsOrInstallerPackage(packageName) && !isPlayStorePackage(packageName)) {
            return ProtectedContextUpdate.KEEP
        }
        val normalized = screenTexts.map { it.trim().lowercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }
        if (normalized.isEmpty()) return ProtectedContextUpdate.KEEP

        if (isSettingsSearchSurface(packageName, normalized)) return ProtectedContextUpdate.CLEAR
        if (isAppListOverviewScreen(normalized)) return ProtectedContextUpdate.CLEAR
        if (isExplicitOtherAppUninstallModal(normalized, includeStealthAlias)) return ProtectedContextUpdate.CLEAR
        if (isOtherAppInfoScreen(packageName, normalized, includeStealthAlias)) return ProtectedContextUpdate.CLEAR

        if (mentionsOurApp(normalized, includeStealthAlias)) {
            if (isPlayStorePackage(packageName)) {
                return if (normalized.any { it.contains("uninstall") }) {
                    ProtectedContextUpdate.ARM
                } else {
                    ProtectedContextUpdate.CLEAR
                }
            }
            val isDetailScreen = normalized.any { text ->
                SINGLE_APP_DETAIL_MARKERS.any { marker -> text.contains(marker) } ||
                    text.contains("uninstall") ||
                    text.contains("clear") ||
                    text.contains("delete")
            }
            return if (isDetailScreen) ProtectedContextUpdate.ARM else ProtectedContextUpdate.KEEP
        }
        return ProtectedContextUpdate.KEEP
    }

    fun isTamperAttempt(
        packageName: String?,
        screenTexts: List<String>,
        isSetupComplete: Boolean,
        isTamperBypassActive: Boolean,
        lastShieldGuardContextElapsedMs: Long = 0L,
        nowElapsedMs: Long = 0L,
        restrictDeviceSettings: Boolean = true,
        /** A changed date starts a new day and with it every daily limit. */
        restrictDateTime: Boolean = restrictDeviceSettings,
        includeStealthAlias: Boolean = false,
        viewIds: List<String> = emptyList(),
        classNames: List<String> = emptyList(),
        isPhoneInEnglish: Boolean = true,
        namesOtherApp: () -> Boolean = { true }
    ): Boolean {
        if (!isSetupComplete || isTamperBypassActive) return false
        val normalized = screenTexts.map { it.trim().lowercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }
        val mentionsOurApp = mentionsOurApp(normalized, includeStealthAlias)
        val hasStickyContext = lastShieldGuardContextElapsedMs > 0L &&
            nowElapsedMs >= lastShieldGuardContextElapsedMs &&
            (nowElapsedMs - lastShieldGuardContextElapsedMs) <= STICKY_CONTEXT_WINDOW_MS

        if (isPlayStorePackage(packageName)) {
            if (isAppListOverviewScreen(normalized)) return false
            return mentionsOurApp && normalized.any { it.contains("uninstall") }
        }

        if (isLauncherPackage(packageName)) {
            if (isExplicitOtherAppUninstallModal(normalized, includeStealthAlias)) return false
            if (!mentionsOurApp && !hasStickyContext) return false
            return normalized.any { text ->
                text.contains("do you want to uninstall") ||
                    text.contains("uninstall this app") ||
                    text.contains("uninstall shieldguard") ||
                    text.contains("uninstall shield guard") ||
                    text.contains("remove shieldguard") ||
                    (mentionsOurApp && text == "uninstall?")
            }
        }

        if (!isSettingsOrInstallerPackage(packageName)) return false

        if (restrictDateTime && isDateTimeTamperNormalized(normalized)) return true
        if (restrictDeviceSettings && isPrivateDnsTamperNormalized(normalized)) return true

        if (mentionsOurApp(normalized) && isOwnAppPageByLayout(packageName, viewIds, classNames)) return true
        // The words below are English. In another language a page that names only our app is about our app;
        // the permission question is left out, because it also names only the app that asks.
        if (!isPhoneInEnglish && mentionsOurApp(normalized) &&
            !packageName.orEmpty().contains("permissioncontroller") && !namesOtherApp()
        ) return true

        if (isSettingsSearchSurface(packageName, normalized)) return false
        if (isAppListOverviewScreen(normalized)) return false
        if (isExplicitOtherAppUninstallModal(normalized, includeStealthAlias)) return false
        if (isOtherAppInfoScreen(packageName, normalized, includeStealthAlias)) return false

        if (mentionsOurApp) {
            return normalized.any { text ->
                PROTECTED_SCREEN_MARKERS.any { marker -> text.contains(marker) }
            }
        }

        if (!hasStickyContext) return false

        return normalized.any { text ->
            CONFIRMATION_DIALOG_MARKERS.any { marker -> text.contains(marker) }
        }
    }

    /** Knows App info, its sub-pages and the uninstall dialog by their layout, so in every phone language. */
    private fun isOwnAppPageByLayout(
        packageName: String?,
        viewIds: List<String>,
        classNames: List<String>
    ): Boolean = viewIds.any { it.contains("entity_header", ignoreCase = true) } ||
        (packageName.orEmpty().contains("packageinstaller") &&
            classNames.any { it.contains("uninstall", ignoreCase = true) })

    /** A tap on our own row in a Settings list. It is stopped here, before App info can open. */
    fun isProtectedSettingsRowClick(
        packageName: String?,
        clickedTexts: List<String>,
        isSetupComplete: Boolean,
        isTamperBypassActive: Boolean
    ): Boolean = isSetupComplete && !isTamperBypassActive &&
        isSettingsOrInstallerPackage(packageName) &&
        mentionsProtectedApp(clickedTexts)

    /** While the phone is locked nobody has a reason to be in these apps; they can also hide the lock screen. */
    fun isEscapeFromLock(packageName: String?): Boolean =
        isSettingsOrInstallerPackage(packageName) || isPlayStorePackage(packageName)

    /**
     * Our lock screen normally has the focus. When another app has it, that app hides the lock screen, as the
     * "Open with" window does. Phone calls stay open.
     */
    fun isLockScreenCoveredBy(activePackage: String?, ownPackage: String): Boolean {
        if (activePackage.isNullOrBlank() || activePackage == ownPackage || isLauncherPackage(activePackage)) return false
        return LOCK_SCREEN_ALLOWED.none { activePackage.contains(it) }
    }

    private val LOCK_SCREEN_ALLOWED = listOf(
        "systemui", "incallui", "dialer", "telecom", "com.android.phone", "cellbroadcast", "emergency",
        "inputmethod", "honeyboard", "biometrics"
    )

    /**
     * Detects when an authenticated Parent (during an active post-PIN bypass window)
     * taps the final positive confirmation button to uninstall ShieldGuard or wipe all app data,
     * so paired child devices can be unlinked immediately before the OS removes the Parent app.
     */
    fun isPostPinRemovalConfirmation(
        packageName: String?,
        clickedTexts: List<String>,
        screenTexts: List<String>,
        isTamperBypassActive: Boolean,
        lastShieldGuardContextElapsedMs: Long = 0L,
        nowElapsedMs: Long = 0L,
        includeStealthAlias: Boolean = false
    ): Boolean {
        if (!isTamperBypassActive) return false
        if (!isTamperSurfacePackage(packageName)) return false

        val normalizedClicked = clickedTexts
            .map { it.trim().lowercase(java.util.Locale.ROOT) }
            .filter { it.isNotEmpty() }
        if (normalizedClicked.isEmpty()) return false

        val isCancelAction = normalizedClicked.any { text ->
            text == "cancel" ||
                text == "no" ||
                text == "keep" ||
                text == "dismiss" ||
                text == "close" ||
                text == "not now"
        }
        if (isCancelAction) return false

        val normalizedScreen = screenTexts
            .map { it.trim().lowercase(java.util.Locale.ROOT) }
            .filter { it.isNotEmpty() }
        if (isExplicitOtherAppUninstallModal(normalizedScreen, includeStealthAlias)) return false
        val mentionsOurApp = mentionsOurApp(normalizedScreen, includeStealthAlias)
        val hasStickyContext = lastShieldGuardContextElapsedMs > 0L &&
            nowElapsedMs >= lastShieldGuardContextElapsedMs &&
            (nowElapsedMs - lastShieldGuardContextElapsedMs) <= STICKY_CONTEXT_WINDOW_MS
        if (!mentionsOurApp && !hasStickyContext) return false

        val pkgLower = packageName.orEmpty().lowercase(java.util.Locale.ROOT)
        val clickedConfirmButton = normalizedClicked.any { text ->
            text == "ok" ||
                text == "uninstall" ||
                text == "uninstall app" ||
                text == "delete" ||
                text == "confirm" ||
                text == "yes" ||
                text == "clear" ||
                text == "clear data" ||
                text == "clear all data" ||
                text == "delete app data" ||
                text == "clear user data" ||
                text == "erase all data" ||
                text == "erase" ||
                text.startsWith("uninstall ")
        }
        if (!clickedConfirmButton) return false

        if (pkgLower.contains("packageinstaller") ||
            pkgLower.contains("package.installer") ||
            pkgLower.endsWith(".uninstall")
        ) {
            return mentionsOurApp
        }

        if (isPlayStorePackage(pkgLower)) {
            val hasPlayUninstallDialog = normalizedScreen.any { text ->
                text.contains("uninstall this app") ||
                    text.contains("do you want to uninstall") ||
                    text == "uninstall?"
            }
            return mentionsOurApp &&
                hasPlayUninstallDialog &&
                normalizedClicked.any { it == "uninstall" || it == "ok" }
        }

        if (isLauncherPackage(pkgLower)) {
            val hasLauncherConfirm = normalizedScreen.any { text ->
                text.contains("uninstall shieldguard") ||
                    text.contains("remove shieldguard") ||
                    (mentionsOurApp && (text.contains("do you want to uninstall") ||
                        text.contains("uninstall this app") ||
                        text == "uninstall?"))
            }
            return hasLauncherConfirm && normalizedClicked.any {
                it == "uninstall" || it == "ok" || it == "delete" || it == "remove"
            }
        }

        val hasRemovalPrompt = normalizedScreen.any { text ->
            text.contains("do you want to uninstall") ||
                text.contains("uninstall this app") ||
                text.contains("uninstall app") ||
                text.contains("want to uninstall") ||
                text.contains("uninstall shieldguard") ||
                text.contains("remove shieldguard") ||
                text.contains("delete app data") ||
                text.contains("delete all data") ||
                text.contains("all of this app's data") ||
                text.contains("app data will be deleted") ||
                text.contains("permanently deleted") ||
                text.contains("clear all data") ||
                text.contains("clear app data") ||
                text.contains("clear user data") ||
                text.contains("erase all data")
        }
        return hasRemovalPrompt
    }

    private fun isDateTimeTamperNormalized(normalized: List<String>): Boolean {
        val hasTitle = normalized.any { text -> DATE_TIME_SCREEN_TITLES.any { title -> text == title || text.startsWith(title) } }
        val hasControl = normalized.any { text -> DATE_TIME_CONTROL_MARKERS.any { marker -> text.contains(marker) } }
        if (hasTitle && hasControl) return true
        return isDateTimeByDeviceWords(normalized)
    }

    // The same page in the phone's own language. Its title alone is also a row in the list before it.
    private fun isDateTimeByDeviceWords(normalized: List<String>): Boolean =
        normalized.any { it in deviceApps.datePageTitles } &&
            normalized.any { it in deviceApps.datePageControls && it !in deviceApps.datePageTitles }

    private fun isPrivateDnsTamperNormalized(normalized: List<String>): Boolean {
        val hasTitle = normalized.any { it == "private dns" || it.startsWith("private dns") }
        val hasModeControls = normalized.any {
            it.contains("private dns provider hostname") ||
                it.contains("select private dns mode") ||
                it.contains("private dns mode") ||
                it == "automatic"
        }
        return hasTitle && hasModeControls
    }

    /** The power menu, not the notification panel. Known by its layout, so in every phone language. */
    fun isPowerMenuLayout(viewIds: List<String>, classNames: List<String>): Boolean =
        (viewIds + classNames).any {
            it.contains("global_actions", ignoreCase = true) || it.contains("globalactions", ignoreCase = true)
        }

    fun isPowerMenuTamperAttempt(
        packageName: String?,
        screenTexts: List<String>,
        viewIds: List<String> = emptyList(),
        classNames: List<String> = emptyList(),
        isSetupComplete: Boolean,
        isTamperBypassActive: Boolean,
        blockPowerMenuEnabled: Boolean
    ): Boolean {
        if (!blockPowerMenuEnabled || !isSetupComplete || isTamperBypassActive) return false
        if (!isPowerMenuPackage(packageName)) return false

        val normalizedTexts = screenTexts.map { it.trim().lowercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }
        if (normalizedTexts.isEmpty()) return false

        val normalizedMeta = (viewIds + classNames).map { it.trim().lowercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }
        val hasGlobalActionsMeta = normalizedMeta.any { meta ->
            meta.contains("global_actions") || meta.contains("globalactions")
        }

        // Legacy AOSP "android" package only hosts Power Menu under GlobalActions metadata.
        if (packageName == "android" && !hasGlobalActionsMeta) return false

        val shortLabels = normalizedTexts.filter { it.length <= 40 }
        val looksLikeNotificationShade = shortLabels.any { text ->
            text == "internet" ||
                text.startsWith("internet,") ||
                text.startsWith("wi-fi") ||
                text == "bluetooth" ||
                text.startsWith("bluetooth,") ||
                text == "flashlight" ||
                text.startsWith("flashlight,") ||
                text == "mobile data" ||
                text.startsWith("mobile data,") ||
                text == "do not disturb" ||
                text.startsWith("do not disturb,") ||
                text == "airplane mode" ||
                text.startsWith("airplane mode,") ||
                text == "clear all" ||
                text == "no notifications" ||
                text.contains("quick settings")
        }

        val hasPowerOffLabel = shortLabels.any { text ->
            text == "power off" ||
                text == "shut down" ||
                text == "shutdown" ||
                text == "turn off" ||
                text.startsWith("power off") ||
                text.startsWith("shut down")
        }
        val hasRestartLabel = shortLabels.any { text ->
            text == "restart" ||
                text == "reboot" ||
                text.startsWith("restart") ||
                text.startsWith("reboot")
        }
        val hasEmergencyOrLockdownLabel = shortLabels.any { text ->
            text == "emergency" ||
                text == "emergency call" ||
                text == "emergency mode" ||
                text == "lockdown" ||
                text == "lock down"
        }
        val hasExplicitConfirmation = normalizedTexts.any { text ->
            text.contains("tap to power off") ||
                text.contains("tap again to power off") ||
                text.contains("slide to power off") ||
                text.contains("tap to reboot") ||
                text.contains("tap to restart") ||
                text.contains("tap again to restart") ||
                text.contains("power off your phone") ||
                text.contains("restart your phone") ||
                text.contains("reboot device") ||
                text.contains("reboot to safe mode") ||
                text.contains("restart in safe mode")
        }

        if (looksLikeNotificationShade && !hasGlobalActionsMeta) return false
        if (hasExplicitConfirmation) return true
        if (hasGlobalActionsMeta && (hasPowerOffLabel || hasRestartLabel || hasEmergencyOrLockdownLabel)) {
            return true
        }
        if (hasPowerOffLabel && hasRestartLabel) return true
        if ((hasPowerOffLabel || hasRestartLabel) && hasEmergencyOrLockdownLabel) return true
        return false
    }
}
