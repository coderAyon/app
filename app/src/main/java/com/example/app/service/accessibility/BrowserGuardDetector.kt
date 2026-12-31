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
    val isStudyFiltered: Boolean = false,
    val isIncognitoDetected: Boolean = false
)

/**
 * Inspects foreground browser windows (both normal tabs and Incognito / Private windows)
 * for blocked domains, adult web hosts, adult search queries, and social web bypasses.
 */
object BrowserGuardDetector {

    const val OFFLINE_BLOCK_HOST = "no-internet.invalid"
    const val OFFLINE_BLOCK_URL = "https://no-internet.invalid/"

    /** Where a blocked page is swapped to, so the user can keep browsing instead of losing the app. */
    const val SAFE_START_URL = "https://www.google.com/"

    /** The tab overview only shows titles; blocking there would stop the user from closing a bad tab. */
    fun isTabOverview(uiContext: ScreenUiContext): Boolean =
        uiContext.inputOrUrlTexts.isEmpty() &&
            uiContext.viewIds.any { it.contains("tab_list") || it.contains("tab_grid") } &&
            uiContext.viewIds.none { it.endsWith("url_bar") || it.endsWith("location_bar") }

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
        Regex("""(?i)\s[-–—|]\s*(?:google search|bing|duckduckgo|yahoo search|brave search|yandex)\b|\s[-–—|]\s*google (?:সার্চ|অনুসন্ধান)|at duckduckgo$""")
    private val NO_PAGE_IDS = listOf("omnibox_suggestions", "omnibox_results", "id/search_box_text", "id/ntp_")
    private val RESULT_TABS = setOf(
        "all", "images", "videos", "news", "shopping", "books", "maps",
        "সমস্ত কিছু", "সব", "ছবি", "ভিডিও", "ছোট ভিডিও", "সংবাদ", "খবর", "ম্যাপ", "ওয়েব"
    )
    private val SEARCH_HOME_LABELS = setOf(
        "google", "i'm feeling lucky", "recent searches", "trending searches", "bing", "duckduckgo"
    )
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
        val youtubeStudyFilterActive = policy.isYoutubeStudyFilterActive()
        val browserStudyFilterActive = policy.isBrowserStudyFilterActive()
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

        if (!adultFilteringActive &&
            !youtubeStudyFilterActive &&
            !browserStudyFilterActive &&
            customDomains.isEmpty() &&
            blockedSocialDomains.isEmpty()
        ) {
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

        // On a search page only the query says what the user looked for. Recent searches, suggestions
        // and result snippets are not theirs, and judging them would block every following search.
        val searchPage = readSearchPage(uiContext, activeInputHosts, isSearchAppOnly)
        val judgedTexts = searchPage?.texts ?: candidateTexts

        for (rawText in judgedTexts) {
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

        if (adultFilteringActive && searchPage?.showsResults != false) {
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

        if (youtubeStudyFilterActive || browserStudyFilterActive) {
            for (rawText in judgedTexts) {
                val lower = rawText.lowercase(java.util.Locale.ROOT)
                if (lower.contains("youtube.com/shorts") || lower.contains("youtu.be/shorts") || lower.contains("m.youtube.com/shorts")) {
                    return BrowserBlockDecision(
                        blocked = true,
                        matchedTarget = "YouTube Shorts (Study Mode)",
                        isAdultContent = false,
                        isStudyFiltered = true,
                        isIncognitoDetected = incognito
                    )
                }
            }
            if (isSearchSurface && !isActivelyTyping) {
                val queryTexts = candidateTexts.filter { it in inputSet || QUERY_PARAM_REGEX.containsMatchIn(it) }
                    .flatMap { extractDecodedQueries(it) + listOf(it) }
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
                            matchedTarget = "search: ${q.take(52)}",
                            isAdultContent = false,
                            isStudyFiltered = true,
                            isIncognitoDetected = incognito
                        )
                    }
                }
            }
        }

        if (browserStudyFilterActive) {
            val browserDecision = evaluateBrowserStudyFilter(
                candidateTexts = candidateTexts,
                inputSet = inputSet,
                activeInputHosts = activeInputHosts,
                activeUrlIsTrustedReference = activeUrlIsTrustedReference,
                isSearchSurface = isSearchSurface,
                isSearchAppOnly = isSearchAppOnly,
                isActivelyTyping = isActivelyTyping,
                incognito = incognito
            )
            if (browserDecision != null) return browserDecision
        }

        return BrowserBlockDecision(blocked = false, isIncognitoDetected = incognito)
    }

    private class SearchPage(val texts: List<String>, val showsResults: Boolean)

    /** Null when this is not a search page, or when its query cannot be told apart from the results. */
    private fun readSearchPage(
        uiContext: ScreenUiContext,
        activeInputHosts: List<String>,
        isSearchAppOnly: Boolean
    ): SearchPage? {
        val inputs = uiContext.inputOrUrlTexts
        val texts = uiContext.textsAndDescriptions
        // A list of suggestions or the new tab page: nothing has been searched yet.
        val nothingOpened = uiContext.viewIds.any { id -> NO_PAGE_IDS.any { id.contains(it) } }
        if (nothingOpened) return SearchPage(inputs, showsResults = false)

        val titles = texts.filter { SEARCH_TAB_TITLE_REGEX.containsMatchIn(it) }
        val onSearchHost = activeInputHosts.any { AdultContentClassifier.isSearchEngineHost(it) }
        val hiddenUrlBar = activeInputHosts.isEmpty() && titles.isNotEmpty()
        if (!onSearchHost && !hiddenUrlBar && !isSearchAppOnly) return null

        val typedQuery = inputs.any { extractDecodedQueries(it).isNotEmpty() || extractNormalizedHosts(it).isEmpty() }
        val labels = texts.map { it.trim().lowercase(java.util.Locale.ROOT) }
        val hasResultTabs = labels.count { it in RESULT_TABS } >= 2
        if (typedQuery || titles.isNotEmpty()) {
            // Without result tabs a search app is still listing suggestions and earlier searches.
            return SearchPage(inputs + titles, showsResults = !isSearchAppOnly || hasResultTabs)
        }

        val isHome = if (isSearchAppOnly) {
            !hasResultTabs
        } else {
            labels.any { it in SEARCH_HOME_LABELS }
        }
        return if (isHome) SearchPage(inputs, showsResults = false) else null
    }

    private fun evaluateBrowserStudyFilter(
        candidateTexts: List<String>,
        inputSet: Set<String>,
        activeInputHosts: List<String>,
        activeUrlIsTrustedReference: Boolean,
        isSearchSurface: Boolean,
        isSearchAppOnly: Boolean,
        isActivelyTyping: Boolean,
        incognito: Boolean
    ): BrowserBlockDecision? {
        // Explicit educational/study sites stay accessible unless blocked by adult or custom rules.
        val activeNonSearchHosts = activeInputHosts.filterNot { AdultContentClassifier.isSearchEngineHost(it) }
        val activeStudySafe = activeUrlIsTrustedReference ||
            (activeNonSearchHosts.isNotEmpty() && activeNonSearchHosts.all { isStudySafeHost(it) })
        if (activeStudySafe) return null

        // 1. Direct distraction hosts entered in omnibox / navigated URLs (ignore SERP breadcrumbs).
        val directHosts = (activeInputHosts + candidateTexts.flatMap { raw ->
            val trimmed = raw.trim()
            if (raw !in inputSet && (trimmed.contains(" › ") || !looksLikeUrlString(trimmed))) {
                emptyList()
            } else {
                extractNormalizedHosts(trimmed)
            }
        }).distinct()

        for (host in directHosts) {
            if (isStudySafeHost(host) ||
                AdultContentClassifier.isTrustedReferenceHost(host) ||
                AdultContentClassifier.isSearchEngineHost(host) ||
                isYouTubeHost(host)
            ) {
                continue
            }
            if (isDistractionWebHost(host)) {
                return BrowserBlockDecision(
                    blocked = true,
                    matchedTarget = host,
                    isAdultContent = false,
                    isStudyFiltered = true,
                    isIncognitoDetected = incognito
                )
            }
        }

        if (isActivelyTyping) return null

        // 2. YouTube web watch titles inside browser (when watching mixed non-study videos).
        val hasYouTubeWatchUrl = candidateTexts.any { t ->
            val l = t.lowercase(java.util.Locale.ROOT)
            l.contains("youtube.com/watch") || l.contains("m.youtube.com/watch") ||
                Regex("""\byoutu\.be/[a-zA-Z0-9_-]{5,}""").containsMatchIn(t)
        }
        val tabTitles = candidateTexts.mapNotNull { raw ->
            val trimmed = raw.trim()
            if (!trimmed.endsWith(" - YouTube", ignoreCase = true) &&
                !trimmed.endsWith(" - YouTube Music", ignoreCase = true)
            ) {
                return@mapNotNull null
            }
            trimmed
                .removeSuffix(" - YouTube Music")
                .removeSuffix(" - youtube music")
                .removeSuffix(" - YouTube")
                .removeSuffix(" - youtube")
                .trim()
                .takeIf { it.length >= 3 && it.lowercase(java.util.Locale.ROOT) !in STUDY_WEB_CHROME_NOISE }
        }
        val domWatchMeta = if (hasYouTubeWatchUrl && tabTitles.isEmpty()) {
            extractChromeYouTubeWatchTitleAndChannel(candidateTexts)
        } else {
            null
        }
        val watchTitleAndChannel = tabTitles.map { it to "" } + listOfNotNull(domWatchMeta)
        for ((title, channel) in watchTitleAndChannel) {
            val decision = StudyContentClassifier.classifyTopicText(
                titleForDisplay = title,
                fullText = title,
                channelHint = channel,
                strictDefaultNonStudy = true
            )
            if (decision.verdict != ContentVerdict.STUDY) {
                return BrowserBlockDecision(
                    blocked = true,
                    matchedTarget = "YouTube: ${title.take(48)}",
                    isAdultContent = false,
                    isStudyFiltered = true,
                    isIncognitoDetected = incognito
                )
            }
        }

        // 3. Committed search queries & search tab titles (never while mid-typing).
        if (!isSearchSurface) return null
        val hasSearchResultTabs = isSearchAppOnly && candidateTexts.any {
            it.trim().lowercase(java.util.Locale.ROOT) in SEARCH_APP_UI_NOISE
        }
        val queryCandidates = buildSet {
            for (raw in candidateTexts) {
                if (QUERY_PARAM_REGEX.containsMatchIn(raw)) {
                    for (decoded in extractDecodedQueries(raw)) {
                        cleanStudySearchQuery(decoded)?.let(::add)
                    }
                }
                if (SEARCH_TAB_TITLE_REGEX.containsMatchIn(raw)) {
                    val stripped = raw.replace(SEARCH_TAB_TITLE_REGEX, "").trim()
                    cleanStudySearchQuery(stripped)?.let(::add)
                }
                if (hasSearchResultTabs && raw in inputSet && !looksLikeUrlString(raw)) {
                    cleanStudySearchQuery(raw)?.let(::add)
                }
            }
        }

        for (query in queryCandidates) {
            val decision = StudyContentClassifier.classifyTopicText(
                titleForDisplay = query,
                fullText = query,
                strictDefaultNonStudy = false
            )
            if (decision.verdict == ContentVerdict.STUDY) continue
            if (decision.verdict == ContentVerdict.DISTRACTION || isDistractionSearchQuery(query)) {
                return BrowserBlockDecision(
                    blocked = true,
                    matchedTarget = "search: ${query.take(52)}",
                    isAdultContent = false,
                    isStudyFiltered = true,
                    isIncognitoDetected = incognito
                )
            }
        }
        return null
    }

    private fun isYouTubeHost(host: String): Boolean {
        val clean = host.lowercase(java.util.Locale.ROOT)
        return clean == "youtube.com" || clean.endsWith(".youtube.com") || clean == "youtu.be"
    }

    private fun isStudySafeHost(host: String): Boolean {
        val clean = host.lowercase(java.util.Locale.ROOT).trimEnd('.')
        if (clean.isBlank()) return false
        if (STUDY_SAFE_HOSTS.any { safe -> clean == safe || clean.endsWith(".$safe") }) return true
        return clean.endsWith(".edu") || clean.contains(".edu.") ||
            clean.endsWith(".ac.uk") || clean.endsWith(".ac.in") || clean.endsWith(".ac.bd") ||
            clean.endsWith(".gov") || clean.contains(".gov.")
    }

    private fun isDistractionWebHost(host: String): Boolean {
        val clean = host.lowercase(java.util.Locale.ROOT).trimEnd('.')
        if (clean.isBlank()) return false
        if (BlockedDomainsCatalog.isAdultDomainHost(clean)) return true
        val socialNonYoutube = BlockedDomainsCatalog.ALL_SOCIAL_WEB_DOMAINS - BlockedDomainsCatalog.YOUTUBE_DOMAINS
        if (socialNonYoutube.any { dom -> clean == dom || clean.endsWith(".$dom") }) return true
        if (DISTRACTION_WEB_HOSTS.any { dom -> clean == dom || clean.endsWith(".$dom") }) return true
        return DISTRACTION_HOST_FRAGMENTS.any { frag -> clean.contains(frag) }
    }

    private fun cleanStudySearchQuery(raw: String): String? {
        val trimmed = raw.trim().replace(Regex("\\s+"), " ")
        if (trimmed.length < 3 || trimmed.length > 140) return null
        val lower = trimmed.lowercase(java.util.Locale.ROOT)
        if (lower in SEARCH_APP_UI_NOISE || lower in STUDY_WEB_CHROME_NOISE) return null
        if (lower.startsWith("http://") || lower.startsWith("https://")) return null
        return trimmed
    }

    private fun isDistractionSearchQuery(query: String): Boolean {
        val lower = query.lowercase(java.util.Locale.ROOT)
        return BROWSER_DISTRACTION_QUERY_TOKENS.any { token ->
            val escaped = Regex.escape(token)
            Regex("""(?<![\p{L}\p{N}])$escaped(?![\p{L}\p{N}])""").containsMatchIn(lower)
        }
    }

    private fun extractChromeYouTubeWatchTitleAndChannel(candidateTexts: List<String>): Pair<String, String>? {
        val headerIdx = candidateTexts.indexOfFirst { text ->
            val low = text.trim().lowercase(java.util.Locale.ROOT)
            low == "youtube home" || low == "search youtube"
        }
        if (headerIdx < 0) return null
        val slice = candidateTexts.drop(headerIdx + 1)
        val hasWatchEngagement = slice.any { text ->
            val low = text.trim().lowercase(java.util.Locale.ROOT)
            low == "share" || low == "comments" || low == "related" || low == "all" ||
                low.startsWith("subscribe to ") || low.contains(" subscribers") ||
                YT_WEB_STATS_SUFFIX_REGEX.containsMatchIn(text)
        }
        if (!hasWatchEngagement) return null
        var title = ""
        var channel = ""
        for (raw in slice.take(18)) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) continue
            val lower = trimmed.lowercase(java.util.Locale.ROOT)
            if (lower == "comments" || lower == "all" || lower == "related" ||
                lower == "for you" || lower == "up next" || lower.startsWith("from ")
            ) {
                break
            }
            if (lower.startsWith("subscribe to ")) {
                if (channel.isBlank()) {
                    channel = trimmed.removePrefix("Subscribe to ").removePrefix("subscribe to ").trimEnd('.').trim()
                }
                break
            }
            if (lower.endsWith(" subscribers") || lower.contains(" subscribers")) {
                if (channel.isBlank()) {
                    channel = trimmed.replace(SUBSCRIBER_SUFFIX_REGEX, "").trim()
                }
                continue
            }
            if (lower in STUDY_WEB_CHROME_NOISE ||
                lower in SEARCH_APP_UI_NOISE ||
                lower in CHROME_YT_WATCH_CHROME ||
                looksLikeUrlString(trimmed) ||
                DURATION_ONLY_REGEX.matches(trimmed)
            ) {
                continue
            }
            val cleanedTitle = trimmed
                .replace(YT_WEB_STATS_SUFFIX_REGEX, "")
                .removeSuffix(" more")
                .removeSuffix("…more")
                .trim()
            if (title.isBlank() && cleanedTitle.length >= 4 && StudyContentClassifier.isMeaningfulVideoText(cleanedTitle)) {
                title = cleanedTitle
            }
        }
        return title.takeIf { it.isNotBlank() }?.let { it to channel }
    }

    private val YT_WEB_STATS_SUFFIX_REGEX =
        Regex("""\s+(?:@[a-zA-Z0-9_.-]+\s+)?[\d.,]+\s*(?:million|billion|thousand|[kmb])?\s*(?:likes?|views?|watching).*$""", RegexOption.IGNORE_CASE)
    private val SUBSCRIBER_SUFFIX_REGEX =
        Regex("""\s+[\d.,]+\s*(?:million|billion|thousand|[kmb])?\s*subscribers?\.?$""", RegexOption.IGNORE_CASE)
    private val DURATION_ONLY_REGEX = Regex("""^\d{1,2}:\d{2}(?::\d{2})?$""")
    private val CHROME_YT_WATCH_CHROME = setOf(
        "tap to unmute", "youtube home", "search youtube", "more options",
        "more actions", "share", "ask", "download", "save", "clip",
        "remix", "thanks", "skip ad", "pause video", "play video", "live",
        "web view", "webview", "loading", "loading..."
    )

    private val STUDY_WEB_CHROME_NOISE = setOf(
        "home", "youtube", "chrome", "search", "new tab", "search or type url",
        "search google or type url", "type a web address", "google", "bing", "duckduckgo",
        "web view", "webview", "loading", "loading..."
    )

    private val STUDY_SAFE_HOSTS = setOf(
        "coderayon.github.io",
        "khanacademy.org",
        "coursera.org",
        "edx.org",
        "udemy.com",
        "udacity.com",
        "brilliant.org",
        "duolingo.com",
        "quizlet.com",
        "ankiweb.net",
        "stackoverflow.com",
        "stackexchange.com",
        "superuser.com",
        "serverfault.com",
        "askubuntu.com",
        "github.com",
        "gitlab.com",
        "bitbucket.org",
        "w3schools.com",
        "geeksforgeeks.org",
        "tutorialspoint.com",
        "programiz.com",
        "freecodecamp.org",
        "codecademy.com",
        "leetcode.com",
        "hackerrank.com",
        "codeforces.com",
        "atcoder.jp",
        "codechef.com",
        "developer.android.com",
        "kotlinlang.org",
        "python.org",
        "developer.mozilla.org",
        "learn.microsoft.com",
        "react.dev",
        "kaggle.com",
        "huggingface.co",
        "arxiv.org",
        "sciencedirect.com",
        "springer.com",
        "ieee.org",
        "acm.org",
        "nature.com",
        "science.org",
        "wolframalpha.com",
        "desmos.com",
        "geogebra.org",
        "overleaf.com",
        "notion.so",
        "zoom.us",
        "teams.microsoft.com",
        "meet.google.com",
        "slides.google.com",
        "sheets.google.com",
        "forms.google.com",
        "translate.google.com",
        "books.google.com",
        "10minuteschool.com",
        "shikho.com",
        "chorcha.net",
        "byjus.com",
        "vedantu.com",
        "pw.live",
        "physicswallah.live",
        "cambridge.org",
        "oxfordlearnersdictionaries.com",
        "merriam-webster.com",
        "ted.com",
        "nationalgeographic.com",
        "code.org",
        "wiktionary.org",
        "wikibooks.org",
        "wikiversity.org"
    )

    private val DISTRACTION_WEB_HOSTS = setOf(
        "poki.com",
        "crazygames.com",
        "y8.com",
        "miniclip.com",
        "friv.com",
        "kizi.com",
        "armorgames.com",
        "kongregate.com",
        "addictinggames.com",
        "silvergames.com",
        "krunker.io",
        "agar.io",
        "slither.io",
        "skribbl.io",
        "itch.io",
        "roblox.com",
        "minecraft.net",
        "fortnite.com",
        "epicgames.com",
        "steampowered.com",
        "garena.com",
        "freefiremobile.com",
        "pubgmobile.com",
        "supercell.com",
        "ign.com",
        "gamespot.com",
        "kotaku.com",
        "nexusmods.com",
        "curseforge.com",
        "apkmody.io",
        "netflix.com",
        "primevideo.com",
        "hotstar.com",
        "jiohotstar.com",
        "disneyplus.com",
        "hulu.com",
        "max.com",
        "hbomax.com",
        "peacocktv.com",
        "crunchyroll.com",
        "hianime.to",
        "aniwatchtv.to",
        "9anime.to",
        "chorki.com",
        "hoichoi.tv",
        "bongobd.com",
        "bongo.bd",
        "bioscopelive.com",
        "toffeelive.com",
        "deeptoplay.com",
        "zee5.com",
        "sonyliv.com",
        "dailymotion.com",
        "kick.com",
        "rumble.com",
        "webtoons.com",
        "mangadex.org",
        "wattpad.com",
        "9gag.com",
        "imgur.com",
        "giphy.com",
        "tenor.com",
        "buzzfeed.com",
        "knowyourmeme.com",
        "imdb.com",
        "cricbuzz.com",
        "espncricinfo.com",
        "goal.com",
        "livescore.com",
        "spotify.com",
        "soundcloud.com"
    )

    private val DISTRACTION_HOST_FRAGMENTS = listOf(
        "unblockedgames",
        "9anime",
        "hianime",
        "gogoanime",
        "crunchyroll",
        "crazygames",
        "roblox",
        "fmovies",
        "soap2day",
        "123movies",
        "mlwbd",
        "filmyzilla",
        "vegamovies",
        "hdhub4u",
        "katmoviehd",
        "bollyflix"
    )

    private val BROWSER_DISTRACTION_QUERY_TOKENS = listOf(
        "unblocked games", "online games", "play online", "play free games",
        "free fire", "pubg", "bgmi", "gta 5", "gta v", "gta sa", "roblox", "minecraft",
        "fortnite", "valorant", "mod apk", "cheat code",
        "watch movie", "full movie", "movie download", "web series", "natok", "bangla natok",
        "anime online", "watch anime", "hindi dubbed movie", "south movie", "k-drama",
        "ipl live", "bpl live", "live cricket", "cricket score", "football live",
        "funny meme", "memes", "funny video", "prank video", "tiktok video", "reels"
    )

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
