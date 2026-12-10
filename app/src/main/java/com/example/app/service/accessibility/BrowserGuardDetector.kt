package com.example.app.service.accessibility

import com.example.app.domain.model.BlockedDomainsCatalog
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.service.vpn.DnsPacketFilter
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class BrowserBlockDecision(
    val blocked: Boolean,
    val matchedTarget: String = "",
    val isAdultContent: Boolean = false,
    val isIncognitoDetected: Boolean = false
)

/**
 * Inspects foreground browser windows (both normal tabs and Incognito / Private windows)
 * for blocked domains, adult web hosts, adult search queries, and social web bypasses.
 */
object BrowserGuardDetector {

    private val MONITORED_BROWSER_PACKAGES = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "org.mozilla.focus",
        "org.mozilla.klar",
        "org.cromite.cromite",
        "org.bromite.bromite",
        "mark.via.gp",
        "com.ecosia.android",
        "com.sec.android.app.sbrowser",
        "com.sec.android.app.sbrowser.beta",
        "com.microsoft.emmx",
        "com.microsoft.emmx.beta",
        "com.microsoft.emmx.dev",
        "com.microsoft.emmx.canary",
        "com.microsoft.bing",
        "com.brave.browser",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.opera.mini.native.beta",
        "com.opera.gx",
        "com.opera.touch",
        "com.duckduckgo.mobile.android",
        "com.UCMobile",
        "com.UCMobile.intl",
        "com.uc.browser.en",
        "com.mi.globalbrowser",
        "com.android.browser",
        "com.kiwibrowser.browser",
        "com.vivaldi.browser",
        "org.mozilla.fenix.nightly",
        "com.cloudmosa.puffinFree",
        "com.yandex.searchapp",
        "com.naver.whale",
        "com.yahoo.mobile.client.android.search",
        "com.google.android.apps.searchlite",
        "com.transsion.phoenix",
        "com.heytap.browser",
        "com.vivo.browser",
        "com.huawei.browser"
    )

    private const val GOOGLE_SEARCH_APP = "com.google.android.googlequicksearchbox"
    private val EXTRA_SEARCH_APPS = setOf(
        GOOGLE_SEARCH_APP,
        "com.google.android.apps.searchlite",
        "com.microsoft.bing",
        "com.yandex.searchapp",
        "com.yahoo.mobile.client.android.search"
    )

    private val INCOGNITO_MARKERS = listOf(
        "you've gone incognito",
        "youve gone incognito",
        "incognito tab",
        "incognito mode",
        "private browsing",
        "secret mode",
        "inprivate",
        "private tab"
    )

    private val EXPLICIT_HARDCORE_REGEX = Regex(
        pattern = "\\b(" +
            "porn\\w*|xxx\\w*|xnxx\\w*|xvideo\\w*|xhamster\\w*|redtube|youporn|" +
            "spankbang|eporner|youjizz|chaturbate|stripchat|bongacams|livejasmin|" +
            "myfreecams|camsoda|brazzers|bangbros|onlyfans|fansly|hentai\\w*|" +
            "rule34|nhentai|nsfw|erotica|ecchi|ahegao|blowjob|handjob|" +
            "footjob|rimjob|deepthroat|creampie|squirting|orgasm|masturbat\\w*|" +
            "cumshot|dildo|vibrator|bdsm|bondage|fetish|" +
            "boobs?|tits|titties|titty|penis|vagina|clitoris|" +
            "doggystyle|doggy\\s+style|gangbang|orgy|milf|incest|voyeur|upskirt|" +
            "fapello|javhd|missav|hanime|motherless|erome|" +
            "hardcore\\s+sex|anal\\s+sex|oral\\s+sex|free\\s+sex|watch\\s+sex" +
            ")\\b",
        option = RegexOption.IGNORE_CASE
    )

    private val ADULT_SEARCH_REGEX = Regex(
        pattern = "(?:\\b(" +
            "porn\\w*|xxx\\w*|xnxx\\w*|xvideo\\w*|xhamster\\w*|redtube|youporn|" +
            "spankbang|eporner|youjizz|chaturbate|stripchat|bongacams|livejasmin|" +
            "myfreecams|camsoda|brazzers|bangbros|onlyfans|fansly|hentai\\w*|" +
            "rule34|nhentai|nsfw|erotica|erotic|ecchi|ahegao|blowjob|handjob|" +
            "footjob|rimjob|deepthroat|creampie|squirting|squirt|orgasm|masturbat\\w*|" +
            "cumshot|cum|dildo|vibrator|bdsm|bondage|fetish|" +
            "boobs?|tits|titties|titty|nipples?|cleavage|topless|braless|" +
            "breasts?|penis|dick|cock|pussy|vagina|clit|clitoris|asshole|booty|" +
            "cowgirl|doggystyle|doggy\\s+style|missionary\\s+position|threesome|foursome|gangbang|orgy|" +
            "nude|nudes|naked|uncensored|milf|cougar|stepmom|stepsis|stepbro|" +
            "casting\\s+couch|incest|voyeur|upskirt|cameltoe|camgirl\\w*|stripper|striptease|" +
            "escort|call\\s+girl|hookup|playboy|penthouse|fapello|javhd|missav|hanime|motherless|erome|" +
            "x-rated|xrated|hot\\s+girls?|sexy\\s+girls?|sexy\\s+videos?|" +
            "sex\\s+videos?|hot\\s+sex|hardcore\\s+sex|anal\\s+sex|oral\\s+sex|" +
            "free\\s+sex|watch\\s+sex|naked\\s+girls?|naked\\s+wom[ae]n|adult\\s+videos?|adult\\s+sites?" +
            ")\\b|(?<![\\$\\d.#])69(?![\\d.%])|\\b18\\+(?!\\d))",
        option = RegexOption.IGNORE_CASE
    )

    private val QUERY_PARAM_REGEX = Regex(
        pattern = "(?:[?&](?:q|p|query|wd|text|search|search_query|k|keyword|u|url)=)([^&#\\s]+)",
        option = RegexOption.IGNORE_CASE
    )
    private val BARE_QUERY_PLUS_REGEX = Regex("""(?<=[A-Za-z0-9])\+(?=[A-Za-z0-9])""")
    private val URL_HOST_PREFIX_REGEX =
        Regex("""(?:^|\s)(?:www|m|web|mobile)\.[a-z0-9-]{2,}\.[a-z]{2,}(?:[/?#\s]|$)""")
    private val SEARCH_TAB_TITLE_REGEX =
        Regex("""(?i)\s[-–—|]\s*(?:google search|bing|duckduckgo|yahoo search|brave search|yandex)\b|at duckduckgo$""")

    fun isBrowserOrSearchPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName in MONITORED_BROWSER_PACKAGES ||
            packageName in EXTRA_SEARCH_APPS ||
            packageName.lowercase().contains("browser")
    }

    fun isIncognitoContext(uiContext: ScreenUiContext): Boolean {
        val textMatch = uiContext.textsAndDescriptions.any { text ->
            val lower = text.lowercase()
            INCOGNITO_MARKERS.any { lower.contains(it) }
        }
        if (textMatch) return true
        return uiContext.viewIds.any { id ->
            val lower = id.lowercase()
            lower.contains("incognito") || lower.contains("private_tab")
        }
    }

    fun evaluate(
        packageName: String?,
        uiContext: ScreenUiContext,
        policy: ChildDevicePolicy,
        dailyReelsCount: Int,
        nowMs: Long = System.currentTimeMillis(),
        perAppReelsCount: Map<String, Int> = emptyMap()
    ): BrowserBlockDecision {
        if (!isBrowserOrSearchPackage(packageName)) {
            return BrowserBlockDecision(blocked = false)
        }

        val incognito = isIncognitoContext(uiContext)
        val isSearchAppOnly = packageName in EXTRA_SEARCH_APPS

        // Google Search app home Discover feed can show normal articles; inspect focused inputs, URLs, & search queries.
        val candidateTexts = if (isSearchAppOnly) {
            (uiContext.inputOrUrlTexts +
                extractUrlsFromTexts(uiContext.textsAndDescriptions) +
                extractSearchHeaderTexts(uiContext.textsAndDescriptions)).distinct()
        } else {
            (uiContext.inputOrUrlTexts + uiContext.textsAndDescriptions).distinct()
        }

        if (candidateTexts.isEmpty()) {
            return BrowserBlockDecision(blocked = false, isIncognitoDetected = incognito)
        }

        val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, nowMs)
        val studyActive = policy.studyModeEnabled || scheduleState.isStudyModeActive
        val webShieldActive = policy.dnsFilterEnabled
        val cutAllSocialInternet = webShieldActive && policy.cutAllSocialInternet
        val forceSocialShutdown = (studyActive && policy.studyModeBlockedPackages.isEmpty()) ||
            cutAllSocialInternet ||
            policy.isGlobalReelsLimitExceeded(dailyReelsCount)
        val adultFilteringActive = webShieldActive && policy.blockAdultDomains
        val blockSocialWeb = (webShieldActive && policy.blockSocialWeb) || forceSocialShutdown

        val customDomains = if (webShieldActive) {
            policy.blockedDomains
                .map { BlockedDomainsCatalog.normalizeDomain(it) }
                .filter { it.isNotBlank() }
                .toSet()
        } else {
            emptySet()
        }

        val packageSocialDomains = policy.effectiveInternetBlockedPackages()
            .plus(policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, nowMs))
            .plus(
                policy.perAppReelsLimits.keys
                    .map { SocialAppCatalog.canonicalPackageFor(it) }
                    .filter { policy.isReelsLimitExceededForApp(it, dailyReelsCount, perAppReelsCount) }
                    .let { SocialAppCatalog.expandWithAliases(it.toSet()) }
            )
            .flatMap { BlockedDomainsCatalog.domainsForPackage(it) }
            .toSet()

        val tempUnlockedDomains = if (
            studyActive &&
            policy.studyModeBlockedPackages.isEmpty() &&
            !(webShieldActive && policy.blockSocialWeb) &&
            !cutAllSocialInternet &&
            !policy.isGlobalReelsLimitExceeded(dailyReelsCount)
        ) {
            policy.activeTempUnlockedPackages(nowMs)
                .filter { pkg ->
                    pkg !in policy.effectiveInternetBlockedPackages() &&
                        !policy.isReelsLimitExceededForApp(pkg, dailyReelsCount, perAppReelsCount)
                }
                .flatMap { BlockedDomainsCatalog.domainsForPackage(it) }
                .toSet()
        } else {
            emptySet()
        }

        val blockedSocialDomains = if (blockSocialWeb) {
            BlockedDomainsCatalog.ALL_SOCIAL_WEB_DOMAINS - tempUnlockedDomains
        } else {
            packageSocialDomains
        }

        val blockedAdultDomains = if (adultFilteringActive) {
            BlockedDomainsCatalog.ADULT_AND_GAMBLING_DOMAINS
        } else {
            emptySet()
        }

        if (!adultFilteringActive && customDomains.isEmpty() && blockedSocialDomains.isEmpty()) {
            return BrowserBlockDecision(blocked = false, isIncognitoDetected = incognito)
        }

        val pageSafeAcademicContext = candidateTexts.any {
            looksLikeSafeAcademicContext(it.lowercase(java.util.Locale.ROOT))
        }
        val inputSet = uiContext.inputOrUrlTexts.toSet()

        for (rawText in candidateTexts) {
            if (rawText.isBlank()) continue
            val isBreadcrumb = rawText.contains(" › ")
            val isInputOrUrl = rawText in inputSet || (!isBreadcrumb && looksLikeUrlString(rawText))
            val isCompactHeader = rawText.length <= 140
            val isQueryOrTitle = rawText in inputSet ||
                SEARCH_TAB_TITLE_REGEX.containsMatchIn(rawText) ||
                QUERY_PARAM_REGEX.containsMatchIn(rawText)

            // 1. Check hostnames inside URL bars, search suggestions, or explicit URLs (avoid long paragraph false positives)
            if (isInputOrUrl || isCompactHeader) {
                val hosts = extractNormalizedHosts(rawText)
                for (host in hosts) {
                    if (adultFilteringActive &&
                        (BlockedDomainsCatalog.isAdultDomainHost(host) ||
                            DnsPacketFilter.matchesBlockedDomain(host, blockedAdultDomains, blockAdultHeuristics = true))
                    ) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = host,
                            isAdultContent = true,
                            isIncognitoDetected = incognito
                        )
                    }
                    if (customDomains.isNotEmpty() && DnsPacketFilter.matchesBlockedDomain(host, customDomains)) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = host,
                            isAdultContent = false,
                            isIncognitoDetected = incognito
                        )
                    }
                    // Restrict social web blocking to omnibox/direct URL strings so article mentions and SERP breadcrumbs aren't blocked
                    if (isInputOrUrl && blockedSocialDomains.isNotEmpty() && DnsPacketFilter.matchesBlockedDomain(host, blockedSocialDomains)) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = host,
                            isAdultContent = false,
                            isIncognitoDetected = incognito
                        )
                    }
                }
            }

            // 2. Check decoded search query parameters (?q=...) and omnibox/compact search bar inputs
            val decodedQueries = extractDecodedQueries(rawText)
            for (q in decodedQueries) {
                for (host in extractNormalizedHosts(q)) {
                    if (adultFilteringActive &&
                        (BlockedDomainsCatalog.isAdultDomainHost(host) ||
                            DnsPacketFilter.matchesBlockedDomain(host, blockedAdultDomains, blockAdultHeuristics = true))
                    ) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = host,
                            isAdultContent = true,
                            isIncognitoDetected = incognito
                        )
                    }
                    if (customDomains.isNotEmpty() && DnsPacketFilter.matchesBlockedDomain(host, customDomains)) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = host,
                            isAdultContent = false,
                            isIncognitoDetected = incognito
                        )
                    }
                    if (blockedSocialDomains.isNotEmpty() && DnsPacketFilter.matchesBlockedDomain(host, blockedSocialDomains)) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = host,
                            isAdultContent = false,
                            isIncognitoDetected = incognito
                        )
                    }
                }
                if (adultFilteringActive) {
                    val matchedTerm = findBlockedAdultQueryTerm(
                        text = q,
                        allowContextualNsfw = true,
                        pageSafeAcademicContext = pageSafeAcademicContext
                    )
                    if (matchedTerm != null) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = "search: $matchedTerm",
                            isAdultContent = true,
                            isIncognitoDetected = incognito
                        )
                    }
                }
            }

            if (adultFilteringActive && (rawText in inputSet || isQueryOrTitle || isCompactHeader)) {
                val hasSearchQuery = QUERY_PARAM_REGEX.containsMatchIn(rawText) ||
                    rawText.contains("search?", ignoreCase = true)
                val isDirectArticleUrl = isInputOrUrl && !hasSearchQuery && !rawText.trim().contains(' ')
                val isSearchTitleOrQuery = SEARCH_TAB_TITLE_REGEX.containsMatchIn(rawText) ||
                    QUERY_PARAM_REGEX.containsMatchIn(rawText)
                val directTerm = findBlockedAdultQueryTerm(
                    text = rawText,
                    allowContextualNsfw = (rawText in inputSet && !isDirectArticleUrl) || isSearchTitleOrQuery,
                    pageSafeAcademicContext = pageSafeAcademicContext
                )
                if (directTerm != null) {
                    return BrowserBlockDecision(
                        blocked = true,
                        matchedTarget = "search: $directTerm",
                        isAdultContent = true,
                        isIncognitoDetected = incognito
                    )
                }
            }
        }

        return BrowserBlockDecision(blocked = false, isIncognitoDetected = incognito)
    }

    private fun findBlockedAdultQueryTerm(
        text: String,
        allowContextualNsfw: Boolean = true,
        pageSafeAcademicContext: Boolean = false
    ): String? {
        val spacedPlus = BARE_QUERY_PLUS_REGEX.replace(text, " ")
        val normalized = if (spacedPlus.contains("%") || spacedPlus.contains("_")) {
            runCatching {
                URLDecoder.decode(spacedPlus.replace("+", "%2B"), StandardCharsets.UTF_8.name())
            }.getOrDefault(spacedPlus).replace('_', ' ')
        } else {
            spacedPlus
        }
        val lower = normalized.lowercase(java.util.Locale.ROOT)
        val isAntiPornography = lower.contains("anti-pornography")
        if (!isAntiPornography) {
            EXPLICIT_HARDCORE_REGEX.find(normalized)?.let { return it.value.trim() }
        }
        if (!allowContextualNsfw) return null
        val contextualMatch = ADULT_SEARCH_REGEX.find(normalized) ?: return null
        return if (!pageSafeAcademicContext && !looksLikeSafeAcademicContext(lower)) {
            contextualMatch.value.trim()
        } else {
            null
        }
    }

    private fun looksLikeUrlString(text: String): Boolean {
        val lower = text.lowercase(java.util.Locale.ROOT).trim()
        if (lower.length > 500) return false
        return lower.contains("http://") ||
            lower.contains("https://") ||
            lower.contains("search?") ||
            URL_HOST_PREFIX_REGEX.containsMatchIn(lower)
    }

    private fun looksLikeSafeAcademicContext(lowerText: String): Boolean {
        return lowerText.contains("anti-pornography") ||
            lowerText.contains("en.wikipedia.org/wiki/") ||
            lowerText.contains("en.m.wikipedia.org/wiki/") ||
            lowerText.contains("wikipedia.org/wiki/") ||
            lowerText.contains("breast cancer") ||
            lowerText.contains("breast pain") ||
            lowerText.contains("breast exam") ||
            lowerText.contains("breastfeeding") ||
            lowerText.contains("healthline.com") ||
            lowerText.contains("mayoclinic.org") ||
            lowerText.contains("webmd.com") ||
            lowerText.contains("magna cum laude") ||
            lowerText.contains("route #69") ||
            lowerText.contains("route 69") ||
            lowerText.contains("highway 69") ||
            lowerText.contains("interstate 69") ||
            lowerText.contains("chicken breast") ||
            lowerText.contains("turkey breast") ||
            lowerText.contains("duck breast") ||
            lowerText.contains("cowgirl boot") ||
            lowerText.contains("cowgirl hat") ||
            lowerText.contains("cowgirl costume")
    }

    private fun extractSearchHeaderTexts(texts: List<String>): List<String> {
        return texts.filter { t ->
            val trimmed = t.trim()
            trimmed.length in 2..90 &&
                (trimmed.contains("Google Search", ignoreCase = true) ||
                    trimmed.none { it == '.' && trimmed.length > 35 })
        }.take(8)
    }

    private fun extractUrlsFromTexts(texts: List<String>): List<String> {
        return texts.filter { t ->
            val lower = t.lowercase(java.util.Locale.ROOT)
            lower.contains("http://") ||
                lower.contains("https://") ||
                lower.contains("search?") ||
                lower.contains(".xxx") ||
                BARE_DOMAIN_SNIPPET_REGEX.containsMatchIn(lower)
        }
    }

    private val BARE_DOMAIN_SNIPPET_REGEX = Regex("""\b[a-z0-9-]{2,}\.(?:com|net|org|xxx|porn|sex|tv|io|cc|me)\b""")

    private fun extractNormalizedHosts(text: String): List<String> {
        val tokens = text.split(' ', '\n', '\t', ',', ';', '"', '\'', '(', ')')
        val result = ArrayList<String>(4)
        for (token in tokens) {
            if (!token.contains('.')) continue
            val host = BlockedDomainsCatalog.normalizeDomain(token)
            if (host.isNotBlank() && !host.endsWith(".")) {
                result.add(host)
            }
        }
        return result
    }

    private fun extractDecodedQueries(rawText: String): List<String> {
        val queries = ArrayList<String>(2)
        for (match in QUERY_PARAM_REGEX.findAll(rawText)) {
            val encoded = match.groupValues.getOrNull(1) ?: continue
            val decoded = runCatching {
                URLDecoder.decode(encoded.replace("+", " "), StandardCharsets.UTF_8.name())
            }.getOrDefault(encoded.replace("+", " "))
            if (decoded.isNotBlank()) queries.add(decoded)
        }
        return queries
    }
}
