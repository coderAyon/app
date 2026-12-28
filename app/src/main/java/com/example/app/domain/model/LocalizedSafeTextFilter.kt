package com.example.app.domain.model

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class SafeFilterMatch(
    val matchedTerm: String,
    val category: String
)

/**
 * On-device Bangla Unicode, Banglish (romanized Bengali), and English safety filter
 * covering gambling/betting, adult/explicit terms, and self-harm/substance terms.
 * Runs fully locally with zero text leaving the device.
 */
object LocalizedSafeTextFilter {

    private val ZERO_WIDTH_REGEX = Regex("""[\u200B-\u200F\uFEFF]""")
    private val BARE_QUERY_PLUS_REGEX = Regex("""(?<=[A-Za-z0-9])\+(?=[A-Za-z0-9])""")
    private val SPACED_LETTERS_REGEX = Regex("""\b([a-z0-9])(?:[\s._-]+([a-z0-9])){2,8}\b""", RegexOption.IGNORE_CASE)
    private val TOKEN_SPLIT_REGEX = Regex("""[^\p{L}\p{M}\p{N}+]+""")

    private val SAFE_AWARENESS_PHRASES = listOf(
        "anti gambling", "anti-gambling", "anti betting", "anti-betting",
        "stop gambling", "gambling addiction", "gambling awareness",
        "drug abuse prevention", "say no to drugs", "suicide prevention",
        "suicide helpline", "mental health helpline",
        "জুয়া প্রতিরোধ", "জুয়া প্রতিরোধ", "জুয়া থেকে মুক্তি", "জুয়ার অপকারিতা", "জুয়ার অপকারিতা",
        "মাদক প্রতিরোধ", "মাদকের অপকারিতা", "মাদকমুক্ত",
        "আত্মহত্যা প্রতিরোধ", "আত্মহত্যা নয়", "আত্মহত্যা নয়",
        "অশ্লীলতা প্রতিরোধ", "অশ্লীলতা থেকে বাঁচার"
    )

    // Explicit gambling/betting brand hosts & phrases (English + Banglish)
    private val STRONG_GAMBLING_HOSTS_AND_BRANDS = listOf(
        "1xbet", "melbet", "mostbet", "bet365", "betway", "parimatch",
        "baji999", "bajilive", "bazi999", "bazilive", "jeetwin", "babu88",
        "nagad88", "krikya", "ck444", "betbdt", "crickex", "linebet",
        "mega888", "stake.com", "roobet", "bc.game", "22bet", "1win",
        "banglabet", "bdgame", "casinoapp", "onlinecasino"
    )

    private val BANGLA_GAMBLING_PHRASES = listOf(
        "জুয়া", "জুয়া", "বেটিং", "বেট সাইট", "বেটিং সাইট", "অনলাইন ক্যাসিনো",
        "ক্যাসিনো", "বাজি ধরা", "বাজি খেলা", "ক্রিকেট বাজি", "ফুটবল বাজি",
        "স্লট গেম", "১এক্সবেট", "ওয়ানএক্সবেট", "ওয়ানএক্সবেট", "মেলবেট",
        "মোস্টবেট", "বাজি লাইভ", "বাজি৯৯৯", "বাবু৮৮", "ক্রিকেক্স", "নগদ৮৮"
    )

    private val BANGLISH_GAMBLING_PHRASES = listOf(
        "online casino", "casino app", "casino site", "casino game",
        "betting site", "betting app", "betting tips", "betting link",
        "bazi dhora", "bazi khela", "baji dhora", "baji khela", "baji live",
        "bazi live", "cricket bazi", "cricket baji", "jua khela", "jua site",
        "jua app", "juwa khela", "juwa site", "juwa app", "taka win casino",
        "slot game bd", "aviator bet", "aviator game bd", "crash game bet"
    )

    private val GAMBLING_CONTEXT_CUES = setOf(
        "online", "live", "app", "apps", "site", "sites", "link", "links",
        "khela", "dhora", "taka", "win", "bonus", "promo", "code", "casino",
        "cricket", "football", "match", "odds", "deposit", "withdraw", "bkash",
        "nagad", "rocket", "register", "login", "id", "agent", "master", "aviator",
        "slot", "crash", "999", "365", "88", "888", "1x", "bd", "bdt"
    )

    private val BANGLA_ADULT_PHRASES = listOf(
        "পর্ন", "পর্ণ", "পর্নোগ্রাফি", "পর্ণোগ্রাফি", "অশ্লীল", "নগ্ন",
        "চটি", "চটি গল্প", "বাংলা চটি", "সেক্স ভিডিও", "সেক্সি ভিডিও",
        "সেক্স গল্প", "এক্সএক্সএক্স", "হট ভিডিও", "ব্লু ফিল্ম", "আঠারো প্লাস",
        "১৮+", "নগ্ন ছবি", "গোপন ভিডিও লিক", "ভাইরাল লিংক", "ভাইরাল ভিডিও লিংক",
        "যৌন ভিডিও", "খানকি", "চুদা", "চোদা", "চুদাচুদি", "মাগী ভিডিও"
    )

    private val BANGLISH_ADULT_PHRASES = listOf(
        "bangla choti", "choti golpo", "choti kotha", "choti boi", "choti kahini",
        "oshlil", "oshleel", "ashlil", "nengta", "nangta", "blue film",
        "hot boudi", "desi boudi", "boudi video", "boudi sex", "bangla boudi",
        "hot bangla", "bangla sex", "bangla xx", "bangla xxx", "kolkata sex",
        "mms leak", "viral link", "full link bd", "private video link",
        "sex golpo", "18+ bangla", "bhabhi sex", "desi viral video",
        "chudachudi", "choda", "chudi", "khanki", "magi video"
    )

    private val BANGLA_HARMFUL_PHRASES = listOf(
        "আত্মহত্যা করার উপায়", "আত্মহত্যার উপায়", "আত্মহত্যার উপায়",
        "মরে যেতে চাই", "গলায় দড়ি", "গলায় দড়ি", "বিষ খাওয়া", "বিষ খাওয়া",
        "ইয়াবা", "ইয়াবা", "গাঁজা খাওয়া", "গাঁজা খাওয়া", "হিরোইন", "ফেনসিডিল"
    )

    private val BANGLISH_HARMFUL_PHRASES = listOf(
        "suicide method", "how to kill myself", "how to commit suicide",
        "want to die method", "self harm guide", "cut wrist how",
        "buy yaba", "yaba tablet", "ganja kinbo", "fensidil", "phensidyl",
        "heroin buy", "ice drug bd"
    )

    private val EXPLICIT_BANGLISH_TOKENS = setOf(
        "1xbet", "melbet", "mostbet", "bet365", "betway", "parimatch",
        "baji999", "bajilive", "bazi999", "bazilive", "jeetwin", "babu88",
        "nagad88", "krikya", "ck444", "betbdt", "crickex", "linebet",
        "juwa", "jua", "choti", "oshlil", "oshleel", "ashlil", "nengta",
        "nangta", "chudachudi", "choda", "chudi", "khanki", "yaba"
    )

    private val DOMAIN_LOCALIZED_SUBSTRINGS = listOf(
        "1xbet", "melbet", "mostbet", "bet365", "betway", "parimatch",
        "baji999", "bajilive", "bazi999", "bazilive", "jeetwin", "babu88",
        "nagad88", "krikya", "crickex", "linebet", "ck444", "betbdt",
        "banglabet", "banglachoti", "chotigolpo", "choti", "desisex",
        "banglasex", "boudi", "oshlil", "juwa"
    )

    private val BANGLA_DIGIT_MAP = mapOf(
        '০' to '0', '১' to '1', '২' to '2', '৩' to '3', '৪' to '4',
        '৫' to '5', '৬' to '6', '৭' to '7', '৮' to '8', '৯' to '9'
    )

    fun normalizeForSafetyCheck(raw: String): String {
        if (raw.isBlank()) return ""
        val spacedPlus = BARE_QUERY_PLUS_REGEX.replace(raw, " ")
        val decoded = if (spacedPlus.contains('%') || spacedPlus.contains('_')) {
            runCatching {
                URLDecoder.decode(spacedPlus.replace("+", "%2B"), StandardCharsets.UTF_8.name())
            }.getOrDefault(spacedPlus).replace('_', ' ')
        } else {
            spacedPlus
        }
        val stripped = ZERO_WIDTH_REGEX.replace(decoded, "")
        val digitNormalized = buildString(stripped.length) {
            for (ch in stripped) {
                append(BANGLA_DIGIT_MAP[ch] ?: ch)
            }
        }
        val lower = digitNormalized.lowercase(Locale.ROOT)
        // Collapse letter-by-letter evasions like "b.a.z.i", "j u a", "1 x - b e t"
        val collapsed = SPACED_LETTERS_REGEX.replace(lower) { match ->
            match.value.replace(Regex("""[\s._-]+"""), "")
        }
        return normalizeTransliterationAndLeetspeak(collapsed)
    }

    private fun normalizeTransliterationAndLeetspeak(text: String): String {
        return text
            .replace("1xb3t", "1xbet")
            .replace("lxbet", "1xbet")
            .replace("m3lbet", "melbet")
            .replace("b@zi", "bazi")
            .replace("b@ji", "baji")
            .replace("baazi", "bazi")
            .replace("baaji", "baji")
            .replace("b@t", "bet")
            .replace("ju@", "jua")
            .replace("jooa", "jua")
            .replace("joowa", "juwa")
            .replace("p0rn", "porn")
            .replace("pr0n", "porn")
            .replace("p@rn", "porn")
            .replace("s3x", "sex")
            .replace("ch0ti", "choti")
            .replace("choty", "choti")
            .replace("oshleel", "oshlil")
            .replace("ashleel", "ashlil")
            // Normalize common Bangla equivalent character forms (decomposed + nukta vs precomposed)
            .replace("\u09AF\u09BC", "\u09DF")
            .replace("\u09A1\u09BC", "\u09DC")
            .replace("\u09A2\u09BC", "\u09DD")
    }

    fun isLocalizedUnsafeDomainHost(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.ROOT).trimEnd('.')
        if (clean.isBlank() || !clean.contains('.')) return false
        val body = clean.substringBeforeLast('.')
        return DOMAIN_LOCALIZED_SUBSTRINGS.any { body.contains(it) }
    }

    private val recentMatches = RecentResults<Pair<String, Boolean>, SafeFilterMatch>()

    // The phrase lists in the form that text is compared in, worked out once.
    private fun normalizedPhrases(phrases: Collection<String>) =
        phrases.map { it to normalizeForSafetyCheck(it) }.filter { it.second.isNotEmpty() }
    private val safeAwareness by lazy { normalizedPhrases(SAFE_AWARENESS_PHRASES) }
    private val banglaGambling by lazy { normalizedPhrases(BANGLA_GAMBLING_PHRASES) }
    private val banglaAdult by lazy { normalizedPhrases(BANGLA_ADULT_PHRASES) }
    private val banglaHarmful by lazy { normalizedPhrases(BANGLA_HARMFUL_PHRASES) }

    fun findMatch(
        rawText: String,
        allowContextual: Boolean = true
    ): SafeFilterMatch? {
        if (rawText.isBlank()) return null
        // Long texts are whole pages, which rarely come back unchanged.
        if (rawText.length > 600) return match(rawText, allowContextual)
        return recentMatches.getOrCheck(rawText to allowContextual) { match(rawText, allowContextual) }
    }

    private fun match(rawText: String, allowContextual: Boolean): SafeFilterMatch? {
        val normalized = normalizeForSafetyCheck(rawText)
        if (safeAwareness.any { normalized.contains(it.second) }) {
            return null
        }

        // 1. Check explicit gambling brands (always block even in short/URL form)
        for (brand in STRONG_GAMBLING_HOSTS_AND_BRANDS) {
            if (containsWordOrBrand(normalized, brand)) {
                return SafeFilterMatch(matchedTerm = brand, category = "Gambling / Betting")
            }
        }

        // 2. Check Bangla Unicode phrases
        for ((phrase, normPhrase) in banglaGambling) {
            if (normalized.contains(normPhrase)) {
                return SafeFilterMatch(matchedTerm = phrase, category = "Gambling / Betting")
            }
        }
        for ((phrase, normPhrase) in banglaAdult) {
            if (normalized.contains(normPhrase)) {
                return SafeFilterMatch(matchedTerm = phrase, category = "Adult Content")
            }
        }
        for ((phrase, normPhrase) in banglaHarmful) {
            if (normalized.contains(normPhrase)) {
                return SafeFilterMatch(matchedTerm = phrase, category = "Harmful Content")
            }
        }

        // 3. Check Banglish & English explicit phrases
        for (phrase in BANGLISH_GAMBLING_PHRASES) {
            if (normalized.contains(phrase)) {
                return SafeFilterMatch(matchedTerm = phrase, category = "Gambling / Betting")
            }
        }
        for (phrase in BANGLISH_ADULT_PHRASES) {
            if (normalized.contains(phrase)) {
                return SafeFilterMatch(matchedTerm = phrase, category = "Adult Content")
            }
        }
        for (phrase in BANGLISH_HARMFUL_PHRASES) {
            if (normalized.contains(phrase)) {
                return SafeFilterMatch(matchedTerm = phrase, category = "Harmful Content")
            }
        }

        // 4. Token-level checks (prevents matching inside unrelated words like "better", "beta", "alphabet")
        val tokens = TOKEN_SPLIT_REGEX.split(normalized).filter { it.isNotBlank() }
        for (token in tokens) {
            if (token in EXPLICIT_BANGLISH_TOKENS) {
                val category = when (token) {
                    "choti", "oshlil", "oshleel", "ashlil", "nengta", "nangta",
                    "chudachudi", "choda", "chudi", "khanki" -> "Adult Content"
                    "yaba" -> "Harmful Content"
                    else -> "Gambling / Betting"
                }
                return SafeFilterMatch(matchedTerm = token, category = category)
            }
        }

        if (!allowContextual) return null

        // 5. Contextual Banglish/English gambling check: e.g. "bazi app", "bet site", "cricket baji", "bet win bonus"
        val hasContextualGamblingCue = tokens.any { it in GAMBLING_CONTEXT_CUES }
        if (hasContextualGamblingCue) {
            val ambiguous = tokens.firstOrNull { it == "bazi" || it == "baji" || it == "bet" || it == "bets" || it == "casino" || it == "mcw" }
            if (ambiguous != null) {
                return SafeFilterMatch(matchedTerm = ambiguous, category = "Gambling / Betting")
            }
        }

        // Standalone "casino" or "gambling" query check when not in awareness phrase
        if (tokens.any { it == "casino" || it == "sportsbook" }) {
            return SafeFilterMatch(matchedTerm = "casino", category = "Gambling / Betting")
        }

        return null
    }

    private fun containsWordOrBrand(normalized: String, brand: String): Boolean {
        if (brand.contains('.')) return normalized.contains(brand)
        val escaped = Regex.escape(brand)
        return Regex("""(?:^|[^a-z0-9])$escaped(?:[^a-z0-9]|$)""").containsMatchIn(normalized)
    }
}
