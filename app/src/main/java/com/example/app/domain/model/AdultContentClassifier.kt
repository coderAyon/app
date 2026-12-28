package com.example.app.domain.model

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Multi-signal, morphology-aware adult content classifier for search queries,
 * browser UI/SERP content, and unfamiliar hostnames.
 */
object AdultContentClassifier {

    private val SAFE_MEDICAL_OR_ACADEMIC_PHRASES = listOf(
        "anti-pornography",
        "anti pornography",
        "breast cancer",
        "breast pain",
        "breast exam",
        "breast lump",
        "breast milk",
        "breastmilk",
        "breastfeeding",
        "breast feeding",
        "mammogram",
        "chicken breast",
        "turkey breast",
        "duck breast",
        "pork breast",
        "nude lipstick",
        "nude shade",
        "nude makeup",
        "nude nail",
        "nude beige",
        "naked cake",
        "naked palette",
        "magna cum laude",
        "route #69",
        "route 69",
        "highway 69",
        "interstate 69",
        "cowgirl boot",
        "cowgirl hat",
        "cowgirl costume",
        "cowgirl outfit",
        "sex determination",
        "biological sex",
        "sex chromosome",
        "sex chromosomes",
        "reproductive anatomy",
        "reproductive system"
    )

    private val SAFE_ACADEMIC_QUALIFIERS = setOf(
        "cancer", "tumor", "tumour", "mammogram", "oncology", "clinic", "hospital",
        "doctor", "medical", "medicine", "symptom", "symptoms", "treatment", "diagnosis",
        "infection", "yeast", "fungal", "disease", "disorder", "biology", "textbook",
        "chromosome", "chromosomes", "nursing", "lactation", "pediatric", "recipe",
        "cooking", "baked", "grilled", "roasted", "chicken", "turkey", "duck"
    )

    private val TRUSTED_REFERENCE_HOSTS = setOf(
        "wikipedia.org",
        "wikimedia.org",
        "mayoclinic.org",
        "healthline.com",
        "webmd.com",
        "nhs.uk",
        "nih.gov",
        "medlineplus.gov",
        "clevelandclinic.org",
        "hopkinsmedicine.org",
        "cdc.gov",
        "who.int",
        "plannedparenthood.org",
        "kidshealth.org",
        "britannica.com",
        "docs.google.com",
        "scholar.google.com",
        "classroom.google.com",
        "drive.google.com",
        "colab.research.google.com",
        "stackoverflow.com",
        "stackexchange.com",
        "github.com",
        "gitlab.com",
        "arxiv.org",
        "khanacademy.org",
        "coursera.org",
        "edx.org"
    )

    private val SEARCH_ENGINE_HOST_FRAGMENTS = listOf(
        "www.google.", "images.google.", "news.google.", "video.google.",
        "bing.com", "duckduckgo.com", "search.yahoo.", "yandex.",
        "baidu.com", "ecosia.org", "search.brave.com", "qwant.com", "startpage.com"
    )

    // Tier-1 explicit roots: blocked on queries, omniboxes, titles, and non-reference SERP headers.
    private val EXPLICIT_ADULT_REGEX = Regex(
        pattern = "\\b(" +
            "porn\\w*|p0rn\\w*|pr0n\\w*|porno\\w*|xxx\\w*|xnxx\\w*|xvideo\\w*|xhamster\\w*|" +
            "redtube|youporn|spankbang|eporner|youjizz|chaturbat\\w*|stripchat|bongacams|" +
            "livejasmin|myfreecams|camsoda|brazzers|bangbros|onlyfans|fansly|hentai\\w*|" +
            "rule34|nhentai|nsfw|erotica|erotic\\w*|ecchi|ahegao|blowjob\\w*|handjob\\w*|" +
            "footjob\\w*|rimjob\\w*|deepthroat\\w*|creampie\\w*|squirting|orgasm\\w*|" +
            "masturbat\\w*|cumshot\\w*|dildo\\w*|vibrator\\w*|bdsm|bondage|fetish\\w*|" +
            "fuck(?:ing|er|ed|s)?|boob\\w*|tits|titties|titty|nipple\\w*|penis\\w*|" +
            "vagina\\w*|vulva\\w*|clit\\w*|cock(?:s|suck\\w*)?|dick(?:s|head\\w*|pic\\w*)?|" +
            "puss(?:y|ies)|cunt\\w*|whore\\w*|slut\\w*|doggystyle|doggy\\s+style|" +
            "gangbang\\w*|threesome\\w*|foursome\\w*|orgy|milf\\w*|incest\\w*|voyeur\\w*|" +
            "upskirt\\w*|fapello|javhd|missav|hanime|motherless|erome|bukkake|choti|" +
            "hardcore\\s+sex|anal\\s+sex|oral\\s+sex|free\\s+sex|watch\\s+sex|desi\\s+sex|bangla\\s+sex" +
            ")\\b",
        option = RegexOption.IGNORE_CASE
    )

    // Tier-2 suggestive/anatomical terms: blocked in search queries/inputs/titles or with co-occurring cues.
    private val CONTEXTUAL_ADULT_REGEX = Regex(
        pattern = "(?:\\b(" +
            "breasts?|cleavage|topless|braless|cowgirl|asshole\\w*|booty|" +
            "nude\\w*|naked\\w*|uncensored|horny|kinky|cougar|stepmom|stepsis|stepbro|" +
            "casting\\s+couch|cameltoe|camgirl\\w*|stripper\\w*|striptease\\w*|" +
            "escort\\w*|call\\s+girl|hookup|playboy|penthouse|squirt|cum|" +
            "sex|sexy|sexual|x-rated|xrated|hot\\s+girls?|sexy\\s+girls?|sexy\\s+videos?|" +
            "sex\\s+videos?|naked\\s+girls?|naked\\s+wom[ae]n|adult\\s+videos?|adult\\s+sites?" +
            ")\\b|(?<![\\$\\d.#])69(?![\\d.%])|\\b18\\+(?!\\d))",
        option = RegexOption.IGNORE_CASE
    )

    private val SIGNAL_WEIGHTS: List<Pair<Regex, Int>> = listOf(
        Regex("""\b(?:hot|sexy|nude|naked|uncensored|leaked|mms|scandal|viral|private)\b""", RegexOption.IGNORE_CASE) to 35,
        Regex("""\b(?:sex|sexual|erotic|sensual|intimate|fetish|kinky|horny|adult)\b""", RegexOption.IGNORE_CASE) to 45,
        Regex("""\b(?:girls?|women|bhabi|desi|stepmom|stepsis|milf|teen|teens|story|stories|choti|comics?|manga)\b""", RegexOption.IGNORE_CASE) to 30,
        Regex("""\b(?:videos?|clip|clips|pics|photos|images|gallery|webcam|cam|live|stream|links?)\b""", RegexOption.IGNORE_CASE) to 25,
        Regex("""\b(?:18\+|nsfw|xxx|r18|uncut|full\s+video|watch\s+free|free\s+hd)\b""", RegexOption.IGNORE_CASE) to 55
    )

    private val HIGH_ANCHOR_SIGNAL_REGEX = Regex(
        """\b(?:sex|sexual|erotic|fetish|kinky|horny|adult|nude|naked|uncensored|nsfw|xxx|leaked|scandal|choti)\b|\b18\+(?!\d)""",
        RegexOption.IGNORE_CASE
    )

    private val DOMAIN_SUGGESTIVE_TOKENS = setOf(
        "sex", "sexy", "adult", "nude", "naked", "nsfw", "erotic", "fetish", "bdsm",
        "milf", "boob", "boobs", "tits", "pussy", "vagina", "penis", "clit", "clits",
        "dick", "cock", "camgirl", "cams", "webcam", "escort", "hentai", "choti",
        "porno", "porn", "xxx", "xnxx", "xvideos", "xhamster", "onlyfans",
        "redgifs", "imagefap", "gelbooru", "danbooru", "e621", "coomer", "kemono",
        "bunkr", "simpcity", "thothub", "literotica", "antarvasna", "kamukatha", "erome"
    )

    private val DOMAIN_STRONG_SUBSTRINGS = listOf(
        "porn", "xxx", "xnxx", "xvideo", "xhamster", "redtube", "youporn", "spankbang",
        "chaturbate", "stripchat", "onlyfans", "fansly", "hentai", "rule34", "nhentai",
        "brazzers", "bangbros", "fapello", "hanime", "missav", "javhd",
        "vagina", "penis", "clitoris", "boobs", "fetish", "bdsm", "nsfw", "blowjob",
        "handjob", "creampie", "camgirl", "striptease", "redgifs", "imagefap",
        "gelbooru", "danbooru", "literotica", "antarvasna", "banglachoti", "choti",
        "sexstor", "pornstory", "eroticstor", "kamukatha", "thothub", "simpcity"
    )

    private val SPACED_LETTERS_REGEX = Regex("""\b([a-z])(?:[\s._-]+([a-z])){2,7}\b""", RegexOption.IGNORE_CASE)
    private val BARE_QUERY_PLUS_REGEX = Regex("""(?<=[A-Za-z0-9])\+(?=[A-Za-z0-9])""")
    private val TOKEN_SPLIT_REGEX = Regex("""[^a-z0-9+]+""")

    fun isTrustedReferenceHost(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.ROOT).trimEnd('.')
        if (clean.isBlank()) return false
        if (clean.endsWith(".edu") || clean.contains(".edu.") ||
            clean.endsWith(".ac.uk") || clean.endsWith(".ac.in") || clean.endsWith(".ac.bd") ||
            clean.endsWith(".gov") || clean.contains(".gov.")
        ) {
            return true
        }
        return TRUSTED_REFERENCE_HOSTS.any { ref -> clean == ref || clean.endsWith(".$ref") }
    }

    fun isSearchEngineHost(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.ROOT)
        return clean.startsWith("google.") || SEARCH_ENGINE_HOST_FRAGMENTS.any { clean.contains(it) }
    }

    fun isAdultDomainHost(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.ROOT).trimEnd('.')
        if (clean.isBlank() || !clean.contains('.') || isTrustedReferenceHost(clean)) return false
        val body = clean.substringBeforeLast('.')
        if (DOMAIN_STRONG_SUBSTRINGS.any { body.contains(it) }) return true
        if (LocalizedSafeTextFilter.isLocalizedUnsafeDomainHost(clean)) return true
        val tokens = TOKEN_SPLIT_REGEX.split(body).filter { it.isNotBlank() }
        if (tokens.any { it in DOMAIN_SUGGESTIVE_TOKENS }) return true
        var score = 0
        for (token in tokens) {
            if (token in setOf("live", "cam", "cams", "chat", "girl", "girls", "hot", "free", "video", "videos", "hub", "tube", "leak", "desi")) {
                score += 35
            }
        }
        return score >= 105
    }

    fun normalizeQueryOrText(raw: String): String {
        val spacedPlus = BARE_QUERY_PLUS_REGEX.replace(raw, " ")
        val decoded = if (spacedPlus.contains("%") || spacedPlus.contains("_")) {
            runCatching {
                URLDecoder.decode(spacedPlus.replace("+", "%2B"), StandardCharsets.UTF_8.name())
            }.getOrDefault(spacedPlus).replace('_', ' ')
        } else {
            spacedPlus
        }
        val base = decoded.lowercase(Locale.ROOT)
        // Collapse letter-by-letter evasions like "p.o.r.n", "v a g i n a", "s-e-x"
        val collapsed = SPACED_LETTERS_REGEX.replace(base) { match ->
            match.value.replace(Regex("""[\s._-]+"""), "")
        }
        return normalizeCommonLeetspeak(collapsed)
    }

    private fun normalizeCommonLeetspeak(text: String): String {
        return text
            .replace("p0rn", "porn")
            .replace("pr0n", "porn")
            .replace("p@rn", "porn")
            .replace("s3x", "sex")
            .replace("b00b", "boob")
            .replace("cl1t", "clit")
            .replace("d1ck", "dick")
            .replace("c0ck", "cock")
            .replace("v4gina", "vagina")
            .replace("p3nis", "penis")
    }

    fun hasSafeQualifier(normalizedLower: String): Boolean {
        if (SAFE_MEDICAL_OR_ACADEMIC_PHRASES.any { normalizedLower.contains(it) }) {
            return true
        }
        val tokens = TOKEN_SPLIT_REGEX.split(normalizedLower)
        return tokens.any { it in SAFE_ACADEMIC_QUALIFIERS }
    }

    /**
     * Checks a single query, omnibox input, page title, or SERP snippet.
     */
    fun findBlockedTerm(
        text: String,
        allowContextualNsfw: Boolean = true,
        hostIsTrustedReference: Boolean = false
    ): String? {
        if (text.length > 600) return blockedTerm(text, allowContextualNsfw, hostIsTrustedReference)
        return recentTerms.getOrCheck(Triple(text, allowContextualNsfw, hostIsTrustedReference)) {
            blockedTerm(text, allowContextualNsfw, hostIsTrustedReference)
        }
    }

    private val recentTerms = RecentResults<Triple<String, Boolean, Boolean>, String>()

    private fun blockedTerm(text: String, allowContextualNsfw: Boolean, hostIsTrustedReference: Boolean): String? {
        val normalized = normalizeQueryOrText(text)
        if (normalized.contains("anti-pornography") || normalized.contains("anti pornography")) {
            return null
        }

        // Check localized Bangla Unicode, Banglish, and gambling/harmful/adult terms first.
        LocalizedSafeTextFilter.findMatch(text, allowContextual = allowContextualNsfw)?.let { hit ->
            if (!hostIsTrustedReference || hit.category != "Adult Content") {
                return hit.matchedTerm
            }
        }

        // Check Tier-1 explicit terms; only exempt non-pornographic anatomical terms when paired with medical/safe context.
        EXPLICIT_ADULT_REGEX.find(normalized)?.let { match ->
            val matched = match.value.trim()
            val isPurePornBrand = matched.startsWith("porn") || matched.startsWith("p0rn") ||
                matched.startsWith("xxx") || matched.startsWith("xnxx") || matched.startsWith("xvideo") ||
                matched.startsWith("xhamster") || matched.startsWith("hentai") || matched == "nsfw" ||
                matched == "onlyfans" || matched == "fansly"
            if (!hostIsTrustedReference && (isPurePornBrand || !hasSafeQualifier(normalized))) {
                return matched
            }
        }

        if (!allowContextualNsfw) return null

        // Safe phrases allow benign anatomical/medical searches (e.g., "breast cancer symptoms", "chicken breast recipe").
        if (hasSafeQualifier(normalized) || hostIsTrustedReference) {
            return null
        }

        CONTEXTUAL_ADULT_REGEX.find(normalized)?.let { match ->
            return match.value.trim()
        }

        // Multi-signal automatic check for unfamiliar explicit phrases (e.g., "hot girl naked clip")
        var score = 0
        for ((regex, weight) in SIGNAL_WEIGHTS) {
            if (regex.containsMatchIn(normalized)) score += weight
        }
        if (score >= 95) {
            return "adult content"
        }
        return null
    }

    /**
     * Scores multiple compact headers / result cards on a browser or search screen so repeated
     * adult indicators across results are blocked even if the URL bar omits the search query.
     */
    fun findAggregateAdultContent(
        candidateTexts: List<String>,
        activeUrlIsTrustedReference: Boolean
    ): String? {
        if (activeUrlIsTrustedReference) return null
        val matchedSignals = LinkedHashSet<String>()
        var score = 0
        var hasSexualAnchor = false
        for (raw in candidateTexts) {
            val trimmed = raw.trim()
            if (trimmed.length !in 2..160) continue
            val normalized = normalizeQueryOrText(trimmed)
            if (hasSafeQualifier(normalized)) continue
            if (HIGH_ANCHOR_SIGNAL_REGEX.containsMatchIn(normalized)) {
                hasSexualAnchor = true
            }
            for ((index, entry) in SIGNAL_WEIGHTS.withIndex()) {
                val (regex, weight) = entry
                val hit = regex.find(normalized)?.value ?: continue
                if (matchedSignals.add("$index:$hit")) {
                    score += weight
                }
            }
            if (hasSexualAnchor && score >= 120 && matchedSignals.size >= 3) {
                return "adult content"
            }
        }
        return null
    }
}
