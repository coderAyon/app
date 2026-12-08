package com.example.app.service.accessibility

import com.example.app.domain.model.BlockedDomainsCatalog
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ScheduleEvaluator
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
        "com.brave.browser",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.opera.gx",
        "com.opera.touch",
        "com.duckduckgo.mobile.android",
        "com.UCMobile.intl",
        "com.uc.browser.en",
        "com.mi.globalbrowser",
        "com.android.browser",
        "com.kiwibrowser.browser",
        "com.vivaldi.browser",
        "com.transsion.phoenix",
        "com.heytap.browser",
        "com.vivo.browser",
        "com.huawei.browser"
    )

    private const val GOOGLE_SEARCH_APP = "com.google.android.googlequicksearchbox"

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
            ")\\b|(?<![\\$\\d.])69(?![\\d.%])|\\b18\\+(?!\\d))",
        option = RegexOption.IGNORE_CASE
    )

    private val QUERY_PARAM_REGEX = Regex(
        pattern = "(?:[?&](?:q|p|query|wd|text|search|k|keyword)=)([^&#\\s]+)",
        option = RegexOption.IGNORE_CASE
    )

    fun isBrowserOrSearchPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName in MONITORED_BROWSER_PACKAGES ||
            packageName == GOOGLE_SEARCH_APP ||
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
        nowMs: Long = System.currentTimeMillis()
    ): BrowserBlockDecision {
        if (!isBrowserOrSearchPackage(packageName)) {
            return BrowserBlockDecision(blocked = false)
        }

        val incognito = isIncognitoContext(uiContext)
        val isSearchAppOnly = packageName == GOOGLE_SEARCH_APP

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
        val blockSocialWeb = policy.blockSocialWeb ||
            policy.studyModeEnabled ||
            scheduleState.isStudyModeActive ||
            policy.cutAllSocialInternet ||
            dailyReelsCount >= policy.reelsLimit

        val customDomains = policy.blockedDomains
            .map { BlockedDomainsCatalog.normalizeDomain(it) }
            .filter { it.isNotBlank() }
            .toSet()

        val packageSocialDomains = policy.effectiveInternetBlockedPackages()
            .plus(policy.effectiveBlockedPackages(scheduleState.isStudyModeActive))
            .flatMap { BlockedDomainsCatalog.domainsForPackage(it) }
            .toSet()

        val blockedSocialDomains = if (blockSocialWeb) {
            BlockedDomainsCatalog.ALL_SOCIAL_WEB_DOMAINS
        } else {
            packageSocialDomains
        }

        val blockedAdultDomains = if (policy.blockAdultDomains) {
            BlockedDomainsCatalog.ADULT_AND_GAMBLING_DOMAINS
        } else {
            emptySet()
        }

        val inputSet = uiContext.inputOrUrlTexts.toSet()

        for (rawText in candidateTexts) {
            if (rawText.isBlank()) continue
            val isInputOrUrl = rawText in inputSet || looksLikeUrlString(rawText)
            val isCompactHeader = rawText.length <= 140

            // 1. Check hostnames inside URL bars, search suggestions, or explicit URLs (avoid long paragraph false positives)
            if (isInputOrUrl || isCompactHeader) {
                val hosts = extractNormalizedHosts(rawText)
                for (host in hosts) {
                    if (policy.blockAdultDomains &&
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
                    if (DnsPacketFilter.matchesBlockedDomain(host, customDomains)) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = host,
                            isAdultContent = false,
                            isIncognitoDetected = incognito
                        )
                    }
                    // Restrict social web blocking to omnibox/URL/navigation strings so article mentions aren't blocked
                    if (isInputOrUrl && DnsPacketFilter.matchesBlockedDomain(host, blockedSocialDomains)) {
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
            if (policy.blockAdultDomains) {
                val decodedQueries = extractDecodedQueries(rawText)
                for (q in decodedQueries) {
                    val match = ADULT_SEARCH_REGEX.find(q)
                    if (match != null) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = "search: ${match.value.trim()}",
                            isAdultContent = true,
                            isIncognitoDetected = incognito
                        )
                    }
                }

                if ((rawText in inputSet || isCompactHeader) && !looksLikeSafeAcademicContext(rawText)) {
                    val directMatch = ADULT_SEARCH_REGEX.find(rawText)
                    if (directMatch != null) {
                        return BrowserBlockDecision(
                            blocked = true,
                            matchedTarget = "search: ${directMatch.value.trim()}",
                            isAdultContent = true,
                            isIncognitoDetected = incognito
                        )
                    }
                }
            }
        }

        return BrowserBlockDecision(blocked = false, isIncognitoDetected = incognito)
    }

    private fun looksLikeUrlString(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("http://") ||
            lower.contains("https://") ||
            lower.contains("www.") ||
            lower.contains("m.") ||
            lower.contains("/") ||
            lower.contains("search?")
    }

    private fun looksLikeSafeAcademicContext(text: String): Boolean {
        val lower = text.lowercase(java.util.Locale.ROOT)
        return lower.contains("anti-pornography") ||
            lower.contains("en.wikipedia.org/wiki/") ||
            lower.contains("breast cancer") ||
            lower.contains("breastfeeding") ||
            lower.contains("chicken breast") ||
            lower.contains("turkey breast") ||
            lower.contains("duck breast") ||
            lower.contains("cowgirl boot") ||
            lower.contains("cowgirl hat") ||
            lower.contains("cowgirl costume")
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
