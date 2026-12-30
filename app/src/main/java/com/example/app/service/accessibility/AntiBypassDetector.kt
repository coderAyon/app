package com.example.app.service.accessibility

import java.util.Locale

data class BypassAttemptDecision(
    val blocked: Boolean,
    val categoryLabel: String = "",
    val actionLabel: String = "",
    val detail: String = "",
    val toastMessage: String = ""
)

/**
 * Detects attempts to circumvent ShieldGuard controls via:
 * - Third-party VPN, Proxy, Tor, or tunneling apps
 * - App Cloner, Dual Space, Parallel Space, or Virtual Space containers
 * - Play Store searches / install screens for VPN or Cloner apps
 * - Sideloading VPN / Cloner APKs through Package Installer
 * - Android Settings VPN profile management or Multiple Users / Guest mode switching
 */
object AntiBypassDetector {

    private const val OWN_PACKAGE = "com.example.app"
    private const val RESULTS_QUERY_TEXTS = 4
    private val WORD_BOUNDARY = Regex("(?<=[a-z])(?=[A-Z])|[^\\p{L}\\p{N}]+")

    private val KNOWN_VPN_PROXY_PACKAGES = setOf(
        "ch.protonvpn.android",
        "com.protonvpn.android",
        "com.nordvpn.android",
        "com.expressvpn.vpn",
        "com.surfshark.vpnclient.android",
        "com.cloudflare.onedotonedotonedotone",
        "org.torproject.android",
        "org.torproject.torbrowser",
        "org.torproject.torbrowser_alpha",
        "com.psiphon3",
        "com.psiphon3.subscription",
        "free.vpn.unblock.proxy.turbovpn",
        "free.vpn.unblock.proxy.turbovpn.lite",
        "com.fast.free.unblock.thunder.vpn",
        "com.thunder.vpn",
        "com.superunlimited.vpn",
        "com.free.vpn.super.hotspot.open",
        "com.windscribe.vpn",
        "com.tunnelbear.android",
        "net.mullvad.mullvadvpn",
        "com.privateinternetaccess.android",
        "com.cyberghostvpn.android",
        "com.ixolit.ipvanish",
        "com.wireguard.android",
        "de.blinkt.openvpn",
        "net.openvpn.openvpn",
        "com.github.shadowsocks",
        "com.v2ray.ang",
        "com.github.kr328.clash",
        "com.github.metacubex.clash.meta",
        "com.follow.clash",
        "io.nekohasekai.sfa",
        "com.adguard.android",
        "com.hotspotshield.aff.android",
        "com.anchorfree.hotspotshield"
    )

    private val KNOWN_CLONER_PACKAGES = setOf(
        "com.lbe.parallel.intl",
        "com.lbe.parallel.intl.arm64",
        "com.parallel.space.lite",
        "com.parallel.space.pro",
        "com.ludashi.dualspace",
        "com.ludashi.dualspaceprox",
        "com.ludashi.superboost",
        "com.excelliance.multiaccounts",
        "com.excelliance.dualaid",
        "com.polestar.multiaccount",
        "com.polestar.super.clone",
        "com.applisto.appcloner",
        "com.cloneapp.parallelspace.dualspace",
        "com.multi.parallel.dualspace.cloner",
        "com.dual.dualapp",
        "com.in.parallel.accounts",
        "oasisfeng.island",
        "net.typeblog.shelter",
        "io.va.exposed",
        "com.vmos.pro",
        "com.gbox.android"
    )

    private val SYSTEM_EXEMPT_PREFIXES = listOf(
        "com.android.",
        "com.google.android.",
        "com.samsung.android.",
        "com.sec.android.",
        "com.qualcomm.",
        "com.mediatek.",
        "com.oplus.",
        "com.coloros.",
        "com.miui.",
        "com.xiaomi.",
        "com.vivo.",
        "com.huawei."
    )

    private val STANDARD_BROWSERS = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.focus",
        "com.microsoft.emmx",
        "com.sec.android.app.sbrowser",
        "com.brave.browser",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.duckduckgo.mobile.android"
    )

    private val VPN_PACKAGE_TOKENS = setOf(
        "vpn", "turbovpn", "supervpn", "thundervpn", "protonvpn", "nordvpn",
        "surfshark", "expressvpn", "windscribe", "mullvad", "psiphon", "orbot",
        "torbrowser", "shadowsocks", "wireguard", "openvpn", "v2ray", "nekobox",
        "hotspotshield", "onedotonedotone", "proxy"
    )

    private val CLONER_PACKAGE_TOKENS = setOf(
        "appcloner", "parallelspace", "dualspace", "multispace", "multiaccount",
        "multiaccounts", "2accounts", "vmos"
    )

    private val CLONER_PHRASES = listOf(
        "app cloner",
        "parallel space",
        "dual space",
        "multi space",
        "multi parallel",
        "2accounts",
        "multiple accounts",
        "virtual android",
        "vmos",
        "clone app",
        "super clone"
    )

    private val STORE_BYPASS_SEARCH_PHRASES = listOf(
        "free vpn", "turbo vpn", "super vpn", "supervpn", "thunder vpn",
        "proton vpn", "protonvpn", "nordvpn", "nord vpn", "expressvpn", "surfshark",
        "1.1.1.1", "warp vpn", "tor browser", "orbot", "psiphon", "wireguard",
        "openvpn", "shadowsocks", "v2ray", "proxy browser", "unblock proxy",
        "app cloner", "parallel space", "dual space", "multi space", "multi parallel",
        "2accounts", "multiple accounts", "super clone", "clone app", "vmos", "virtual android"
    )

    fun isBypassAppPackage(packageName: String?, appLabel: String = ""): Boolean {
        return classifyBypassPackage(packageName, appLabel) != null
    }

    fun evaluate(
        packageName: String?,
        uiContext: ScreenUiContext,
        antiBypassGuardEnabled: Boolean,
        isSetupComplete: Boolean,
        isTamperBypassActive: Boolean,
        appLabel: String = "",
        lockedTargets: List<LockedAppTarget> = emptyList()
    ): BypassAttemptDecision {
        if (!antiBypassGuardEnabled || !isSetupComplete || isTamperBypassActive) {
            return BypassAttemptDecision(blocked = false)
        }
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isBlank() || pkg.equals(OWN_PACKAGE, ignoreCase = true)) {
            return BypassAttemptDecision(blocked = false)
        }

        // 1. Direct third-party VPN / Proxy / Tor / App Cloner / Dual Space app launch
        val appBypassCategory = classifyBypassPackage(pkg, appLabel)
        if (appBypassCategory != null) {
            val targetName = appLabel.ifBlank { pkg }
            return BypassAttemptDecision(
                blocked = true,
                categoryLabel = appBypassCategory,
                actionLabel = "$appBypassCategory ($targetName)",
                detail = "Blocked $appBypassCategory bypass app: $targetName"
            )
        }

        val normalizedScreen = uiContext.textsAndDescriptions
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
        val normalizedInputs = uiContext.inputOrUrlTexts
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }

        // 2. Play Store search / install page for VPN, Cloner bypass tools, or locked apps/games
        if (AntiTamperDetector.isPlayStorePackage(pkg)) {
            evaluatePlayStoreBypass(normalizedInputs, normalizedScreen, lockedTargets)?.let { return it }
        }

        // 3. PackageInstaller sideloading a VPN or Cloner APK
        val pkgLower = pkg.lowercase(Locale.ROOT)
        if (pkgLower.contains("packageinstaller") || pkgLower.contains("package.installer")) {
            evaluatePackageInstallerBypass(normalizedScreen)?.let { return it }
        }

        // 4. Android Settings -> VPN or Multiple Users / Guest mode
        if (pkgLower == "com.android.settings" ||
            pkgLower == "com.xiaomi.misettings" ||
            pkgLower.contains(".settings")
        ) {
            evaluateSettingsBypass(normalizedScreen)?.let { return it }
        }

        return BypassAttemptDecision(blocked = false)
    }

    private fun classifyBypassPackage(packageName: String?, appLabel: String): String? {
        val pkgLower = packageName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (pkgLower.isBlank() || pkgLower == OWN_PACKAGE) return null
        if (pkgLower == "android" ||
            pkgLower == "com.android.vpndialogs" ||
            pkgLower == "com.android.vending" ||
            pkgLower == "com.android.proxyhandler" ||
            pkgLower in STANDARD_BROWSERS ||
            AntiTamperDetector.isLauncherPackage(pkgLower) ||
            AntiTamperDetector.isSettingsOrInstallerPackage(pkgLower)
        ) {
            return null
        }

        if (pkgLower in KNOWN_VPN_PROXY_PACKAGES) return "VPN / Proxy bypass"
        if (pkgLower in KNOWN_CLONER_PACKAGES) return "App Cloner / Virtual Space"

        // Avoid false flags on OEM platform packages unless explicitly listed above.
        if (SYSTEM_EXEMPT_PREFIXES.any { pkgLower.startsWith(it) }) return null

        val pkgTokens = tokenize(pkgLower)
        val labelTokens = tokenize(appLabel)
        val labelLower = appLabel.trim().lowercase(Locale.ROOT)

        if (pkgTokens.any { it in VPN_PACKAGE_TOKENS || it.startsWith("vpn") || it.endsWith("vpn") } ||
            labelTokens.any { it in VPN_PACKAGE_TOKENS || it.endsWith("vpn") }
        ) {
            return "VPN / Proxy bypass"
        }

        if (pkgTokens.any { it in CLONER_PACKAGE_TOKENS } ||
            CLONER_PHRASES.any { phrase -> labelLower.contains(phrase) }
        ) {
            return "App Cloner / Virtual Space"
        }
        return null
    }

    private fun evaluatePlayStoreBypass(
        normalizedInputs: List<String>,
        normalizedScreen: List<String>,
        lockedTargets: List<LockedAppTarget> = emptyList()
    ): BypassAttemptDecision? {
        val searchQueries = extractPlayStoreSearchQueries(normalizedInputs, normalizedScreen)

        // Explicit user-entered or submitted search query on Play Store
        for (query in searchQueries) {
            if (isBypassAppSearchOrTitle(query)) {
                return BypassAttemptDecision(
                    blocked = true,
                    categoryLabel = "Play Store bypass search",
                    actionLabel = "Play Store bypass app",
                    detail = "Blocked Play Store bypass query: ${query.take(48)}"
                )
            }
        }
        findLockedPlayStoreQueryMatch(searchQueries, lockedTargets)?.let { target ->
            return BypassAttemptDecision(
                blocked = true,
                categoryLabel = "Locked app in Play Store",
                actionLabel = "Play Store locked app (${target.displayName})",
                detail = "Blocked Play Store search for locked app: ${target.displayName}",
                toastMessage = "${target.displayName} is locked and cannot be searched in Play Store."
            )
        }

        // Play Store app detail or search results screen (avoid Play Store Home tab carousels).
        val hasSearchResultsBar = normalizedScreen.any { text ->
            text == "navigate up" || text == "search google play"
        }
        val hasDetailActionMarkers = normalizedScreen.any { text ->
            text == "install" ||
                text == "about this app" ||
                text == "about this game" ||
                text == "rate this app" ||
                text == "vpn security badging" ||
                text.contains("data safety") ||
                text.contains("contains ads") ||
                text.contains("uninstall") ||
                text.contains("star rating:") ||
                text.contains("downloaded ")
        }
        val isStoreHomeBrowse = !hasSearchResultsBar && !hasDetailActionMarkers && normalizedScreen.any { text ->
            text == "top charts" || text == "categories" || text == "kids" || text == "children"
        }
        val isStoreSearchOrDetail = !isStoreHomeBrowse && (hasDetailActionMarkers || hasSearchResultsBar)
        if (!isStoreSearchOrDetail) return null

        val mentionsOwn = normalizedScreen.any { it.contains("shieldguard") || it.contains(OWN_PACKAGE) }
        if (mentionsOwn) return null

        if (normalizedScreen.any { it == "vpn security badging" }) {
            return BypassAttemptDecision(
                blocked = true,
                categoryLabel = "Play Store bypass app",
                actionLabel = "Play Store VPN search",
                detail = "Blocked Play Store VPN search results"
            )
        }

        val primaryScreen = trimPlayStoreRecommendations(normalizedScreen)
        val isDetailPage = primaryScreen.any {
            it == "about this app" ||
                it == "about this game" ||
                it == "rate this app" ||
                it == "uninstall" ||
                it.contains("data safety") ||
                it.contains("contains ads")
        }
        if (isDetailPage && !hasSearchResultsBar && lockedTargets.isNotEmpty()) {
            val detailHeader = primaryScreen
                .filterNot { it in PLAY_STORE_UI_BOILERPLATE }
                .take(8)
            LockedAppTamperDetector.findMatchingTarget(detailHeader, lockedTargets)?.let { target ->
                return BypassAttemptDecision(
                    blocked = true,
                    categoryLabel = "Locked app in Play Store",
                    actionLabel = "Play Store locked app (${target.displayName})",
                    detail = "Blocked Play Store page for locked app: ${target.displayName}",
                    toastMessage = "${target.displayName} is locked and cannot be opened in Play Store."
                )
            }
        }

        val titles = primaryScreen.take(36)
            .map { it.substringBefore('\n').trim() }
            .filter { it.isNotBlank() && it.length <= 120 }
        val matches = titles.filter(::isBypassAppSearchOrTitle).distinct()
        // An ordinary search (e.g. "browser") can list one app that mentions a VPN. Only treat a
        // results list as a bypass search when the query itself or several results match.
        val matched = if (isDetailPage || titles.take(RESULTS_QUERY_TEXTS).any(::isBypassAppSearchOrTitle) || matches.size >= 3) {
            matches.firstOrNull()
        } else {
            null
        } ?: return null
        return BypassAttemptDecision(
            blocked = true,
            categoryLabel = "Play Store bypass app",
            actionLabel = "Play Store bypass app install",
            detail = "Blocked Play Store bypass app page: ${matched.take(48)}"
        )
    }

    private fun trimPlayStoreRecommendations(normalizedScreen: List<String>): List<String> {
        val cutIndex = normalizedScreen.indexOfFirst { text ->
            text == "more apps to try" ||
                text == "similar apps" ||
                text == "you might also like" ||
                text == "related to your search" ||
                text.startsWith("based on your recent")
        }
        return if (cutIndex > 0) normalizedScreen.subList(0, cutIndex) else normalizedScreen
    }

    private fun extractPlayStoreSearchQueries(
        normalizedInputs: List<String>,
        normalizedScreen: List<String>
    ): List<String> {
        val queries = LinkedHashSet<String>()
        queries.addAll(normalizedInputs)
        val navIdx = normalizedScreen.indexOf("navigate up")
        if (navIdx >= 0) {
            for (i in (navIdx + 1)..minOf(normalizedScreen.lastIndex, navIdx + 3)) {
                val item = normalizedScreen[i].trim()
                if (item == "search google play" || item == "voice search") break
                if (item.length >= 2 && item !in PLAY_STORE_UI_BOILERPLATE) {
                    queries.add(item)
                }
            }
        }
        return queries.toList()
    }

    internal fun matchesLockedPlayStoreQuery(
        rawQuery: String,
        lockedTargets: List<LockedAppTarget>
    ): Boolean {
        val q = rawQuery.trim().lowercase(Locale.ROOT)
        if (q.isBlank() || lockedTargets.isEmpty()) return false
        return findLockedPlayStoreQueryMatch(listOf(q), lockedTargets) != null
    }

    private fun findLockedPlayStoreQueryMatch(
        queries: List<String>,
        lockedTargets: List<LockedAppTarget>
    ): LockedAppTarget? {
        if (queries.isEmpty() || lockedTargets.isEmpty()) return null
        val filtered = queries.filter { it.length >= 2 && it !in PLAY_STORE_UI_BOILERPLATE }
        if (filtered.isEmpty()) return null
        LockedAppTamperDetector.findMatchingTarget(filtered, lockedTargets)?.let { return it }

        // Also catch partial multi-word searches like "bus simulator" when "Bus Simulator Indonesia" is locked.
        for (q in filtered) {
            val qTokens = tokenize(q)
            if (qTokens.size < 2 || q.length < 6) continue
            for (target in lockedTargets) {
                val nameTokens = tokenize(target.displayName).toSet()
                if (nameTokens.size >= 2 && qTokens.all { it in nameTokens }) {
                    return target
                }
            }
        }
        return null
    }

    private val PLAY_STORE_UI_BOILERPLATE = setOf(
        "close sheet", "close", "more options", "navigate up", "search google play",
        "search apps & games", "search for apps & games", "voice search",
        "games", "apps", "search", "you", "offers", "books",
        "install", "uninstall", "update", "open", "play", "view", "get email",
        "contains ads", "in-app purchases", "about this app", "about this game",
        "rate this app", "top charts", "categories", "kids", "children", "installed", "sponsored"
    )

    private fun evaluatePackageInstallerBypass(normalizedScreen: List<String>): BypassAttemptDecision? {
        if (normalizedScreen.any { it.contains("shieldguard") || it.contains(OWN_PACKAGE) }) {
            return null
        }
        val hasInstallPrompt = normalizedScreen.any { text ->
            text == "install" ||
                text == "update" ||
                text.contains("do you want to install") ||
                text.contains("install this app") ||
                text.contains("want to install this app")
        }
        if (!hasInstallPrompt) return null

        val headerSlice = normalizedScreen.take(10)
        for (text in headerSlice) {
            if (text.length > 80) continue
            if (isBypassAppSearchOrTitle(text)) {
                return BypassAttemptDecision(
                    blocked = true,
                    categoryLabel = "APK bypass sideload",
                    actionLabel = "bypass APK install",
                    detail = "Blocked APK install of bypass tool: ${text.take(48)}"
                )
            }
        }
        return null
    }

    private fun evaluateSettingsBypass(normalizedScreen: List<String>): BypassAttemptDecision? {
        val headerTexts = normalizedScreen.take(10)
        val isConnectionMenuPage = normalizedScreen.any { text ->
            text == "connections" ||
                text == "more connection settings" ||
                text == "network & internet" ||
                text == "mobile networks" ||
                text == "data usage" ||
                text == "airplane mode" ||
                text == "private dns" ||
                text == "wi-fi"
        }
        val isVpnScreen = !isConnectionMenuPage &&
            headerTexts.any { it == "vpn" || it == "vpn settings" } &&
            normalizedScreen.any { text ->
                text == "add vpn" ||
                    text == "add vpn profile" ||
                    text == "always-on vpn" ||
                    text == "none connected" ||
                    text == "no vpns" ||
                    text == "disconnect" ||
                    text == "settings" ||
                    text == "more options" ||
                    text.contains("vpn profile") ||
                    text.contains("edit vpn") ||
                    text.contains("forget vpn") ||
                    text.contains("lockdown vpn") ||
                    text.contains("shieldguard")
            }
        if (isVpnScreen) {
            return BypassAttemptDecision(
                blocked = true,
                categoryLabel = "VPN Settings tamper",
                actionLabel = "VPN settings",
                detail = "Blocked Android VPN settings to protect active web & internet rules"
            )
        }

        val isUsersScreen = (headerTexts.any { it == "multiple users" || it == "users" } ||
            normalizedScreen.any { it == "multiple users" }) &&
            normalizedScreen.any { text ->
                text == "add guest" ||
                    text == "switch to guest" ||
                    text == "add user" ||
                    text == "guest" ||
                    text == "user settings"
            }
        if (isUsersScreen) {
            return BypassAttemptDecision(
                blocked = true,
                categoryLabel = "Guest / User switch",
                actionLabel = "Multiple users / Guest mode",
                detail = "Blocked Android Multiple Users / Guest mode switching"
            )
        }
        return null
    }

    fun isBypassAppSearchOrTitle(raw: String): Boolean {
        val lower = raw.trim().lowercase(Locale.ROOT)
        if (lower.isBlank() || lower.contains("shieldguard")) return false
        if (STORE_BYPASS_SEARCH_PHRASES.any { lower.contains(it) }) return true
        if (CLONER_PHRASES.any { lower.contains(it) }) return true
        val tokens = tokenize(lower)
        if ("vpn" in tokens) return true
        if ("proxy" in tokens && ("app" in tokens || "browser" in tokens || "unblock" in tokens || "free" in tokens || "server" in tokens || tokens.size <= 3)) {
            return true
        }
        return tokens.any {
            it == "turbovpn" || it == "supervpn" || it == "thundervpn" || it == "protonvpn" ||
                it == "nordvpn" || it == "expressvpn" || it == "surfshark" || it == "orbot" ||
                it == "psiphon" || it == "torbrowser" || it == "wireguard" || it == "shadowsocks" ||
                it == "appcloner" || it == "parallelspace" || it == "dualspace" || it == "vmos"
        }
    }

    private fun tokenize(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return WORD_BOUNDARY.split(raw.trim()).mapNotNull { token ->
            token.lowercase(Locale.ROOT).takeIf { it.isNotBlank() }
        }
    }
}
