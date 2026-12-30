package com.example.app.service.accessibility

import java.util.Locale

data class LockedAppTarget(
    val packageName: String,
    val displayName: String,
    val matchIdentifiers: Set<String>
)

data class LockedAppTamperHit(
    val target: LockedAppTarget,
    val actionLabel: String
)

enum class LockedAppContextAction {
    KEEP,
    ARM,
    CLEAR
}

/**
 * Stops uninstalling or clearing data of apps that are currently locked by the parent
 * (Instant App Lock or active Study Mode App Lock), without interfering with unlocked apps.
 */
object LockedAppTamperDetector {

    private const val STICKY_CONTEXT_WINDOW_MS = AntiTamperDetector.STICKY_CONTEXT_WINDOW_MS

    private val GENERIC_LABELS = setOf(
        "app", "apps", "settings", "system", "android", "home", "search", "google",
        "play", "store", "info", "storage", "data", "battery", "update", "updates",
        "help", "more", "open", "close", "back", "ok", "cancel", "delete", "remove",
        "uninstall", "clear", "stop", "off", "on", "yes", "no", "menu", "select"
    )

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

    private val DETAIL_SCREEN_MARKERS = listOf(
        "app info",
        "force stop",
        "uninstall",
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
        "manage space"
    )

    private val UNINSTALL_DIALOG_MARKERS = listOf(
        "do you want to uninstall",
        "want to uninstall",
        "uninstall this app",
        "uninstall app",
        "uninstall?"
    )

    private val UNINSTALL_NAMED_REGEX = Regex("""^(?:do you want to |want to )?uninstall\s+(.+?)\??$""")

    private val DISABLE_DIALOG_MARKERS = listOf(
        "will be disabled",
        "all the functions related to it will be disabled",
        "disable this app",
        "do you want to disable",
        "want to disable",
        "turn off this app"
    )

    private val DISABLE_NAMED_REGEX = Regex("""^(?:do you want to |want to )?disable\s+(.+?)\??$""")

    private val CLEAR_DATA_MARKERS = listOf(
        "delete app data",
        "delete all data",
        "all of this app's data",
        "app data will be deleted",
        "clear all data",
        "clear app data",
        "clear user data",
        "clear storage",
        "clear data",
        "erase all data"
    )

    private val FORCE_STOP_CONFIRM_MARKERS = listOf(
        "force stop?",
        "if you force stop"
    )

    private val SETTINGS_SEARCH_MARKERS = listOf(
        "recent searches",
        "delete search",
        "looking for something else?",
        "search results for"
    )

    private val BOUNDARY_PREFIX = """(?:^|[\s,.:;!?()"'/\-])"""
    private val BOUNDARY_SUFFIX = """(?:$|[\s,.:;!?()"'/\-])"""

    fun buildTarget(packageName: String, rawLabels: Iterable<String>): LockedAppTarget? {
        val cleanPkg = packageName.trim().lowercase(Locale.ROOT)
        if (cleanPkg.isBlank()) return null
        val cleanedLabels = rawLabels
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinctBy { it.lowercase(Locale.ROOT) }
        val displayName = cleanedLabels.firstOrNull() ?: packageName.substringAfterLast('.')
        val ids = LinkedHashSet<String>()
        ids.add(cleanPkg)
        for (label in cleanedLabels) {
            val lower = label.lowercase(Locale.ROOT)
            if (lower !in GENERIC_LABELS && lower.length >= 2) {
                ids.add(lower)
            }
        }
        if (ids.isEmpty()) return null
        return LockedAppTarget(
            packageName = cleanPkg,
            displayName = displayName,
            matchIdentifiers = ids
        )
    }

    fun findMatchingTarget(
        texts: List<String>,
        targets: List<LockedAppTarget>
    ): LockedAppTarget? {
        if (texts.isEmpty() || targets.isEmpty()) return null
        val normalized = normalize(texts)
        if (normalized.isEmpty()) return null
        // Prefer the longest matching identifier so "Facebook Lite" wins over "Facebook".
        var bestTarget: LockedAppTarget? = null
        var bestLen = -1
        for (target in targets) {
            for (id in target.matchIdentifiers) {
                if (id.length > bestLen && matchesAny(normalized, id)) {
                    bestTarget = target
                    bestLen = id.length
                }
            }
        }
        return bestTarget
    }

    fun isLauncherLongPress(
        packageName: String?,
        clickedTexts: List<String>,
        targets: List<LockedAppTarget>,
        isGuardActive: Boolean
    ): LockedAppTarget? {
        if (!isGuardActive || targets.isEmpty() || !AntiTamperDetector.isLauncherPackage(packageName)) return null
        return findMatchingTarget(clickedTexts, targets)
    }

    fun detectLauncherActionClick(
        packageName: String?,
        clickedTexts: List<String>,
        targets: List<LockedAppTarget>,
        isGuardActive: Boolean,
        stickyTarget: LockedAppTarget?,
        stickyElapsedMs: Long,
        nowElapsedMs: Long
    ): LockedAppTamperHit? {
        if (!isGuardActive || targets.isEmpty() || !AntiTamperDetector.isLauncherPackage(packageName)) return null
        val normalizedClicked = normalize(clickedTexts)
        if (normalizedClicked.isEmpty()) return null
        val isUninstallAction = normalizedClicked.any {
            it == "uninstall" || it == "uninstall app" || it.startsWith("uninstall ")
        }
        val isAppInfoAction = normalizedClicked.any { it == "app info" }
        if (!isUninstallAction && !isAppInfoAction) return null

        val directMatch = findMatchingTarget(clickedTexts, targets)
        val activeSticky = stickyTarget?.takeIf {
            isStickyValid(stickyElapsedMs, nowElapsedMs) &&
                targets.any { t -> t.packageName == it.packageName }
        }
        val target = directMatch ?: activeSticky ?: return null
        val actionLabel = if (isUninstallAction) {
            "uninstalling ${target.displayName}"
        } else {
            "locked app ${target.displayName} settings"
        }
        return LockedAppTamperHit(target, actionLabel)
    }

    fun detectProtectedRowClick(
        packageName: String?,
        clickedTexts: List<String>,
        screenTexts: List<String>,
        targets: List<LockedAppTarget>,
        isGuardActive: Boolean
    ): LockedAppTamperHit? {
        if (!isGuardActive || targets.isEmpty()) return null
        if (!AntiTamperDetector.isSettingsOrInstallerPackage(packageName) &&
            !AntiTamperDetector.isPlayStorePackage(packageName)
        ) {
            return null
        }
        val normalizedClicked = normalize(clickedTexts)
        val normalizedScreen = normalize(screenTexts)
        if (normalizedClicked.isEmpty()) return null

        if (AntiTamperDetector.isPlayStorePackage(packageName)) {
            if (isOverviewScreen(normalizedScreen)) return null
            val clickedUninstall = normalizedClicked.any {
                it == "uninstall" || it.startsWith("uninstall ")
            }
            if (!clickedUninstall) return null
            val targetTexts = effectiveTextsForSurface(packageName, screenTexts)
            val target = findMatchingTarget(targetTexts, targets) ?: return null
            return LockedAppTamperHit(target, "uninstalling ${target.displayName}")
        }

        if (isOverviewScreen(normalizedScreen) || isSearchSurface(packageName, normalizedScreen)) {
            val target = findMatchingTarget(clickedTexts, targets) ?: return null
            return LockedAppTamperHit(target, "locked app ${target.displayName} settings")
        }
        return null
    }

    fun detectSystemUninstallConfirmation(
        packageName: String?,
        screenTexts: List<String>,
        targets: List<LockedAppTarget>,
        isGuardActive: Boolean
    ): LockedAppTamperHit? {
        if (!isGuardActive || targets.isEmpty() || !AntiTamperDetector.isPowerMenuPackage(packageName)) return null
        val normalized = normalize(screenTexts)
        if (!hasUninstallDialog(normalized)) return null
        val target = findMatchingTarget(screenTexts, targets) ?: return null
        return LockedAppTamperHit(target, "uninstalling ${target.displayName}")
    }

    fun evaluateContextUpdate(
        packageName: String?,
        screenTexts: List<String>,
        targets: List<LockedAppTarget>,
        viewIds: List<String> = emptyList(),
        classNames: List<String> = emptyList()
    ): Pair<LockedAppContextAction, LockedAppTarget?> {
        if (AntiTamperDetector.isLauncherPackage(packageName)) return LockedAppContextAction.KEEP to null
        if (!AntiTamperDetector.isSettingsOrInstallerPackage(packageName) &&
            !AntiTamperDetector.isPlayStorePackage(packageName)
        ) {
            return LockedAppContextAction.KEEP to null
        }
        val normalized = normalize(screenTexts)
        if (normalized.isEmpty()) return LockedAppContextAction.KEEP to null
        if (isSearchSurface(packageName, normalized)) return LockedAppContextAction.CLEAR to null
        if (isOverviewScreen(normalized)) return LockedAppContextAction.CLEAR to null

        val surfaceTexts = effectiveTextsForSurface(packageName, screenTexts)
        val matched = findMatchingTarget(surfaceTexts, targets)
        val isDetailOrDialog = isDetailSurface(packageName, normalized, viewIds, classNames) ||
            hasUninstallDialog(normalized) ||
            hasDisableDialog(normalized) ||
            hasClearDataMarker(normalized)
        if (matched != null && isDetailOrDialog) {
            return LockedAppContextAction.ARM to matched
        }
        if (matched == null && isDetailSurface(packageName, normalized, viewIds, classNames) &&
            !hasUninstallDialog(normalized) &&
            !hasDisableDialog(normalized) &&
            !hasClearDataMarker(normalized) && !hasForceStopConfirm(normalized)
        ) {
            // An unlocked app's detail page is open: clear any previous locked-app context.
            return LockedAppContextAction.CLEAR to null
        }
        return LockedAppContextAction.KEEP to null
    }

    fun detectTamperAttempt(
        packageName: String?,
        screenTexts: List<String>,
        targets: List<LockedAppTarget>,
        isGuardActive: Boolean,
        stickyTarget: LockedAppTarget? = null,
        stickyElapsedMs: Long = 0L,
        nowElapsedMs: Long = 0L,
        viewIds: List<String> = emptyList(),
        classNames: List<String> = emptyList()
    ): LockedAppTamperHit? {
        if (!isGuardActive || targets.isEmpty()) return null
        val normalized = normalize(screenTexts)
        if (normalized.isEmpty()) return null

        val activeSticky = stickyTarget?.takeIf {
            isStickyValid(stickyElapsedMs, nowElapsedMs) &&
                targets.any { t -> t.packageName == it.packageName }
        }

        if (AntiTamperDetector.isPlayStorePackage(packageName)) {
            if (isOverviewScreen(normalized)) return null
            if (!hasUninstallDialog(normalized)) return null
            val surfaceTexts = effectiveTextsForSurface(packageName, screenTexts)
            val direct = findMatchingTarget(surfaceTexts, targets)
            val target = direct ?: activeSticky?.takeUnless { namesExplicitDifferentApp(normalized, targets) } ?: return null
            return LockedAppTamperHit(target, "uninstalling ${target.displayName}")
        }

        if (AntiTamperDetector.isLauncherPackage(packageName)) {
            if (!hasUninstallDialog(normalized)) return null
            val direct = findMatchingTarget(screenTexts, targets)
            val target = direct ?: activeSticky?.takeUnless { namesExplicitDifferentApp(normalized, targets) } ?: return null
            return LockedAppTamperHit(target, "uninstalling ${target.displayName}")
        }

        if (!AntiTamperDetector.isSettingsOrInstallerPackage(packageName)) return null
        if (isSearchSurface(packageName, normalized)) return null
        if (isOverviewScreen(normalized)) return null

        val directMatch = findMatchingTarget(screenTexts, targets)
        val hasUninstall = hasUninstallDialog(normalized) ||
            (packageName.orEmpty().contains("packageinstaller") &&
                classNames.any { it.contains("uninstall", ignoreCase = true) })
        val hasDisable = hasDisableDialog(normalized)
        val hasClearData = hasClearDataMarker(normalized)
        val hasForceStop = hasForceStopConfirm(normalized)

        if (directMatch != null) {
            if (hasUninstall) {
                return LockedAppTamperHit(directMatch, "uninstalling ${directMatch.displayName}")
            }
            if (hasDisable) {
                return LockedAppTamperHit(directMatch, "disabling ${directMatch.displayName}")
            }
            if (hasClearData) {
                return LockedAppTamperHit(directMatch, "clearing data of ${directMatch.displayName}")
            }
            if (isDetailSurface(packageName, normalized, viewIds, classNames)) {
                return LockedAppTamperHit(directMatch, "locked app ${directMatch.displayName} settings")
            }
        }

        if (activeSticky != null && (hasUninstall || hasDisable || hasClearData || hasForceStop)) {
            // Do not hijack an explicit modal that names a different (unlocked) app.
            if (directMatch == null && namesExplicitDifferentApp(normalized, targets)) {
                return null
            }
            val label = when {
                hasUninstall -> "uninstalling ${activeSticky.displayName}"
                hasDisable -> "disabling ${activeSticky.displayName}"
                hasClearData -> "clearing data of ${activeSticky.displayName}"
                else -> "locked app ${activeSticky.displayName} settings"
            }
            return LockedAppTamperHit(activeSticky, label)
        }

        return null
    }

    private fun isStickyValid(stickyElapsedMs: Long, nowElapsedMs: Long): Boolean =
        stickyElapsedMs > 0L &&
            nowElapsedMs >= stickyElapsedMs &&
            (nowElapsedMs - stickyElapsedMs) <= STICKY_CONTEXT_WINDOW_MS

    private fun normalize(texts: List<String>): List<String> =
        texts.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }

    /**
     * On a Play Store details page, ignore recommendation carousels ("More apps to try", "Similar apps")
     * below the main app header so viewing an unlocked app never picks up a locked app shown in ads/carousels.
     */
    private fun effectiveTextsForSurface(packageName: String?, screenTexts: List<String>): List<String> {
        if (!AntiTamperDetector.isPlayStorePackage(packageName) || screenTexts.isEmpty()) return screenTexts
        val cutIndex = screenTexts.indexOfFirst { raw ->
            val lower = raw.trim().lowercase(Locale.ROOT)
            lower == "more apps to try" ||
                lower == "similar apps" ||
                lower == "you might also like" ||
                lower == "related to your search" ||
                lower.startsWith("based on your recent") ||
                lower == "about this app" ||
                lower == "about this game"
        }
        return if (cutIndex > 0) screenTexts.subList(0, cutIndex) else screenTexts
    }

    private fun matchesAny(normalized: List<String>, id: String): Boolean {
        if (id.contains('.')) {
            return normalized.any { it.contains(id) }
        }
        val pattern = Regex("$BOUNDARY_PREFIX${Regex.escape(id)}$BOUNDARY_SUFFIX")
        return normalized.any { text -> text == id || pattern.containsMatchIn(text) }
    }

    private fun isOverviewScreen(normalized: List<String>): Boolean {
        if (hasUninstallDialog(normalized) || hasDisableDialog(normalized)) return false
        if (normalized.any { it.contains("delete app data") || it.contains("clear all data") }) return false
        return normalized.any { text -> APP_LIST_OVERVIEW_MARKERS.any { marker -> text.contains(marker) } }
    }

    private fun isSearchSurface(packageName: String?, normalized: List<String>): Boolean {
        val pkgLower = packageName.orEmpty().lowercase(Locale.ROOT)
        if (hasUninstallDialog(normalized) || hasDisableDialog(normalized) || hasClearDataMarker(normalized)) return false
        if (pkgLower == "com.android.settings.intelligence" ||
            pkgLower == "com.google.android.settings.intelligence"
        ) return true
        return normalized.any { text -> SETTINGS_SEARCH_MARKERS.any { marker -> text.contains(marker) } }
    }

    private fun isDetailSurface(
        packageName: String?,
        normalized: List<String>,
        viewIds: List<String>,
        classNames: List<String>
    ): Boolean {
        if (viewIds.any { it.contains("entity_header", ignoreCase = true) }) return true
        if (packageName.orEmpty().contains("packageinstaller") &&
            classNames.any { it.contains("uninstall", ignoreCase = true) }
        ) return true
        return normalized.any { text -> DETAIL_SCREEN_MARKERS.any { marker -> text.contains(marker) } }
    }

    private fun hasUninstallDialog(normalized: List<String>): Boolean =
        normalized.any { text ->
            UNINSTALL_DIALOG_MARKERS.any { marker -> text.contains(marker) } ||
                UNINSTALL_NAMED_REGEX.matches(text.lines().firstOrNull()?.trim().orEmpty())
        }

    private fun hasDisableDialog(normalized: List<String>): Boolean =
        normalized.any { text ->
            DISABLE_DIALOG_MARKERS.any { marker -> text.contains(marker) } ||
                DISABLE_NAMED_REGEX.matches(text.lines().firstOrNull()?.trim().orEmpty())
        }

    private fun hasClearDataMarker(normalized: List<String>): Boolean =
        normalized.any { text -> CLEAR_DATA_MARKERS.any { marker -> text.contains(marker) } }

    private fun hasForceStopConfirm(normalized: List<String>): Boolean =
        normalized.any { text -> FORCE_STOP_CONFIRM_MARKERS.any { marker -> text.contains(marker) } }

    private val UNINSTALL_BOILERPLATE = setOf(
        "cancel", "ok", "uninstall", "uninstall?", "uninstall app", "uninstall this app",
        "uninstall this app?", "uninstall updates", "uninstall updates?", "delete", "remove",
        "disable", "disable app", "disable this app", "disabled", "turn off",
        "keep", "keep data", "keep app data", "keep this app's data",
        "do you want to uninstall this app?", "want to uninstall this app?",
        "do you want to uninstall this app", "want to uninstall this app",
        "do you want to disable this app?", "want to disable this app?",
        "this app", "app info", "package installer", "confirmation", "warning", "alert",
        "notice", "settings", "security", "system", "learn more", "yes", "no", "not now",
        "close", "dismiss", "deactivate", "deactivate and uninstall", "report", "send",
        "ok, got it", "got it", "are you sure?"
    )

    private fun namesExplicitDifferentApp(
        normalized: List<String>,
        targets: List<LockedAppTarget>
    ): Boolean {
        for (raw in normalized) {
            val firstLine = raw.lines().firstOrNull()?.trim().orEmpty()
            val match = UNINSTALL_NAMED_REGEX.matchEntire(firstLine)
                ?: DISABLE_NAMED_REGEX.matchEntire(firstLine)
                ?: continue
            val candidate = match.groupValues.getOrNull(1)?.trim()?.trimEnd('?', '.', '!').orEmpty()
            if (candidate.isNotEmpty() &&
                candidate !in setOf("this app", "app", "the app", "this", "it", "updates") &&
                targets.none { t -> candidate in t.matchIdentifiers || t.matchIdentifiers.any { id -> matchesAny(listOf(candidate), id) } }
            ) {
                return true
            }
        }
        if (!hasUninstallDialog(normalized) && !hasDisableDialog(normalized)) return false
        return normalized.any { raw ->
            val t = raw.trim()
            t.length in 2..40 &&
                t !in UNINSTALL_BOILERPLATE &&
                !t.contains('?') &&
                t.any(Char::isLetterOrDigit) &&
                !t.contains("this app") &&
                !t.contains("want to uninstall") &&
                !t.contains("want to disable") &&
                !t.contains("do you want") &&
                !t.contains("uninstall ") &&
                !t.contains("disable ") &&
                !t.contains("will be") &&
                !t.contains("functions related") &&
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
                !Regex("""\b\d+(?:\.\d+)?\s*(?:kb|mb|gb|bytes?)\b""").containsMatchIn(t) &&
                targets.none { target -> target.matchIdentifiers.any { id -> matchesAny(listOf(t), id) } }
        }
    }
}
