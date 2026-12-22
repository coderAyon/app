package com.example.app.service.accessibility

import com.example.app.domain.model.AdultContentClassifier
import com.example.app.domain.model.BlockedDomainsCatalog
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ContentVerdict
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.StudyContentClassifier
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

    const val OFFLINE_BLOCK_HOST = "no-internet.invalid"
    const val OFFLINE_BLOCK_URL = "https://no-internet.invalid/"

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

    private val QUERY_PARAM_REGEX = Regex(
        pattern = "(?:[?&](?:q|p|query|wd|text|search|search_query|k|keyword|u|url)=)([^&#\\s]+)",
        option = RegexOption.IGNORE_CASE
    )
    private val URL_HOST_PREFIX_REGEX =
        Regex("""(?:^|\s)(?:www|m|web|mobile)\.[a-z0-9-]{2,}\.[a-z]{2,}(?:[/?#\s]|$)""")
    private val SEARCH_TAB_TITLE_REGEX =
        Regex("""(?i)\s[-–—|]\s*(?:google search|bing|duckduckgo|yahoo search|brave search|yandex)\b|at duckduckgo$""")
    private val SEARCH_APP_UI_NOISE = setOf(
        "all", "images", "videos", "news", "shopping", "books", "flights",
        "finance", "maps", "more", "filters", "safesearch", "sign in", "tools"
    )

    fun isBrowserOrSearchPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName in MONITORED_BROWSER_PACKAGES ||
            packageName in EXTRA_SEARCH_APPS ||
            packageName.lowercase().contains("browser")
    }

    fun isSearchOnlyPackage(packageName: String?): Boolean = packageName in EXTRA_SEARCH_APPS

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
        perAppReelsCount: Map<String, Int> = emptyMap(),
        isActivelyTyping: Boolean = false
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
        if (uiContext.inputOrUrlTexts.any { it.contains(OFFLINE_BLOCK_HOST, ignoreCase = true) } ||
            candidateTexts.any { it.trim().equals(OFFLINE_BLOCK_HOST, ignoreCase = true) }
        ) {
            return BrowserBlockDecision(blocked = false, isIncognitoDetected = incognito)
        }

        val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, nowMs)
        val studyActive = policy.studyModeEnabled || scheduleState.isStudyModeActive
        val youtubeStudyFilterActive = policy.isYoutubeStudyFilterActive(nowMs)
        val webShieldActive = policy.dnsFilterEnabled
        val cutAllSocialInternet = webShieldActive &&
            policy.cutAllSocialInternet &&
            policy.cutSocialInternetPackages.isEmpty()
        val forceSocialShutdown = (studyActive && policy.studyModeBlockedPackages.isEmpty()) || cutAllSocialInternet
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
            .flatMap { BlockedDomainsCatalog.domainsForPackage(it) }
            .toSet() + policy.reelsBlockedWebDomains(dailyReelsCount, perAppReelsCount)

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

        val allowedYoutubeDomains = if (youtubeStudyFilterActive &&
            !cutAllSocialInternet &&
            !(webShieldActive && policy.blockSocialWeb) &&
            ChildDevicePolicy.YOUTUBE_PACKAGE !in policy.effectiveInternetBlockedPackages() &&
            ChildDevicePolicy.YOUTUBE_PACKAGE !in SocialAppCatalog.expandWithAliases(policy.blockedPackages)
        ) {
            BlockedDomainsCatalog.domainsForPackage(ChildDevicePolicy.YOUTUBE_PACKAGE)
        } else {
            emptySet()
        }

        val blockedSocialDomains = if (blockSocialWeb) {
            BlockedDomainsCatalog.ALL_SOCIAL_WEB_DOMAINS - tempUnlockedDomains - allowedYoutubeDomains
        } else {
            packageSocialDomains
        }

        val blockedAdultDomains = if (adultFilteringActive) {
            BlockedDomainsCatalog.ADULT_AND_GAMBLING_DOMAINS
        } else {
            emptySet()
        }

        if (!adultFilteringActive && !youtubeStudyFilterActive && customDomains.isEmpty() && blockedSocialDomains.isEmpty()) {
            return BrowserBlockDecision(blocked = false, isIncognitoDetected = incognito)
        }

        val inputSet = uiContext.inputOrUrlTexts.toSet()
        val activeInputHosts = uiContext.inputOrUrlTexts.flatMap(::extractNormalizedHosts)
        val activeUrlHasQuery = uiContext.inputOrUrlTexts.any {
            QUERY_PARAM_REGEX.containsMatchIn(it) || it.contains("search?", ignoreCase = true)
        }
        val activeUrlIsTrustedReference = !activeUrlHasQuery &&
            activeInputHosts.any { AdultContentClassifier.isTrustedReferenceHost(it) } &&
            activeInputHosts.none { AdultContentClassifier.isSearchEngineHost(it) }
        val isSearchSurface = isSearchAppOnly || candidateTexts.any { text ->
            val lower = text.lowercase(java.util.Locale.ROOT)
            SEARCH_TAB_TITLE_REGEX.containsMatchIn(lower) ||
                QUERY_PARAM_REGEX.containsMatchIn(lower) ||
                extractNormalizedHosts(lower).any { AdultContentClassifier.isSearchEngineHost(it) }
        }

        for (rawText in candidateTexts) {
            if (rawText.isBlank()) continue
            val isBreadcrumb = rawText.contains(" › ")
            val isInputOrUrl = rawText in inputSet || (!isBreadcrumb && looksLikeUrlString(rawText))
            val isCompactHeader = rawText.length <= 160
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
                    val matchedTerm = AdultContentClassifier.findBlockedTerm(
                        text = q,
                        allowContextualNsfw = true,
                        hostIsTrustedReference = activeUrlIsTrustedReference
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
                val looksLikeWebUrl = (!isBreadcrumb && looksLikeUrlString(rawText)) || rawText.trim().contains('.')
                val isDirectArticleUrl = looksLikeWebUrl && !hasSearchQuery && !rawText.trim().contains(' ')
                val isSearchTitleOrQuery = SEARCH_TAB_TITLE_REGEX.containsMatchIn(rawText) ||
                    QUERY_PARAM_REGEX.containsMatchIn(rawText)
                val lineHosts = if (isInputOrUrl || isBreadcrumb) extractNormalizedHosts(rawText) else emptyList()
                val lineTrustedHost = lineHosts.any { AdultContentClassifier.isTrustedReferenceHost(it) }
                val allowContextual = if (isActivelyTyping) {
                    false
                } else {
                    (rawText in inputSet && !isDirectArticleUrl) ||
                        isSearchTitleOrQuery ||
                        (isSearchSurface && !isDirectArticleUrl && !isBreadcrumb && !lineTrustedHost)
                }
                val directTerm = AdultContentClassifier.findBlockedTerm(
                    text = rawText,
                    allowContextualNsfw = allowContextual,
                    hostIsTrustedReference = activeUrlIsTrustedReference || (isDirectArticleUrl && lineTrustedHost)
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

        if (adultFilteringActive) {
            val aggregateHit = AdultContentClassifier.findAggregateAdultContent(
                candidateTexts = candidateTexts,
                activeUrlIsTrustedReference = activeUrlIsTrustedReference
            )
            if (aggregateHit != null) {
                return BrowserBlockDecision(
                    blocked = true,
                    matchedTarget = "search: $aggregateHit",
                    isAdultContent = true,
                    isIncognitoDetected = incognito
                )
            }
        }

        if (youtubeStudyFilterActive) {
            for (rawText in candidateTexts) {
                val lower = rawText.lowercase(java.util.Locale.ROOT)
                if (lower.contains("youtube.com/shorts") || lower.contains("youtu.be/shorts") || lower.contains("m.youtube.com/shorts")) {
                    return BrowserBlockDecision(
                        blocked = true,
                        matchedTarget = "YouTube Shorts (Study Mode)",
                        isAdultContent = false,
                        isIncognitoDetected = incognito
                    )
                }
            }
            if (isSearchSurface && !isActivelyTyping) {
                val queryTexts = candidateTexts.filter { it in inputSet || QUERY_PARAM_REGEX.containsMatchIn(it) }
                    .flatMap { listOf(it) + extractDecodedQueries(it) }
                for (q in queryTexts) {
                    val topic = StudyContentClassifier.classifyTopicText(
                        titleForDisplay = q,
                        fullText = q,
                        strictDefaultNonStudy = false
                    )
                    if (topic.verdict == ContentVerdict.DISTRACTION &&
                        activeInputHosts.any { it.contains("youtube") || it.contains("youtu.be") }
                    ) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = "study-filter: ${topic.categoryLabel}",
                            isAdultContent = false,
                            isIncognitoDetected = incognito
                        )
                    }
                }
            }
        }

        return BrowserBlockDecision(blocked = false, isIncognitoDetected = incognito)
    }

    private fun looksLikeUrlString(text: String): Boolean {
        val lower = text.lowercase(java.util.Locale.ROOT).trim()
        if (lower.length > 500) return false
        return lower.contains("http://") ||
            lower.contains("https://") ||
            lower.contains("search?") ||
            URL_HOST_PREFIX_REGEX.containsMatchIn(lower)
    }

    private fun extractSearchHeaderTexts(texts: List<String>): List<String> {
        return texts.filter { t ->
            val trimmed = t.trim()
            val lower = trimmed.lowercase(java.util.Locale.ROOT)
            trimmed.length in 2..140 &&
                lower !in SEARCH_APP_UI_NOISE &&
                (trimmed.contains("Google Search", ignoreCase = true) ||
                    trimmed.none { it == '.' && trimmed.length > 35 })
        }.take(40)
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
