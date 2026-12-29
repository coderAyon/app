package com.example.app.domain.model

object PairingPayloadParser {
    private const val SCHEME_PREFIX = "guardian://pair"
    private const val INVITE_URL_PREFIX = "https://coderayon.github.io/app/pair"
    private val SIX_DIGITS_REGEX = Regex("""\b(\d{6})\b""")
    private val CODE_PARAM_REGEX = Regex("""[?&]code=(\d{6})(?=[&#\s]|$)""", RegexOption.IGNORE_CASE)
    private val PID_PARAM_REGEX = Regex("""[?&]pid=([^&#\s]+)""", RegexOption.IGNORE_CASE)
    // The long key of a shared link. Unlike the 6 digits it cannot be guessed, so it may live longer.
    private val LINK_KEY_REGEX = Regex("""[?&]k=([A-Za-z0-9_-]{20,64})(?=[&#\s]|$)""")
    private val TRUSTED_INVITE_REGEX = Regex(
        """(?<!\S)(?:guardian://pair|https://coderayon\.github\.io/app/pair|https://shieldguard\.app/pair)/?\?\S+""",
        RegexOption.IGNORE_CASE
    )
    private val URL_PREFIX_REGEX = Regex("""^(https?://|guardian://)""", RegexOption.IGNORE_CASE)

    fun buildQrPayload(code: String, parentId: String): String {
        val cleanCode = code.filter { it in '0'..'9' }.take(6)
        return "$SCHEME_PREFIX?code=$cleanCode&pid=$parentId"
    }

    fun buildInviteUrl(code: String, parentId: String, linkKey: String = ""): String {
        val cleanCode = code.filter { it in '0'..'9' }.take(6)
        val key = if (linkKey.isBlank()) "" else "&k=$linkKey"
        return "$INVITE_URL_PREFIX?code=$cleanCode&pid=$parentId$key"
    }

    fun extractLinkKey(rawText: String?): String? =
        rawText?.let { LINK_KEY_REGEX.find(it.trim())?.groupValues?.getOrNull(1) }

    fun extractPairingCode(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val trimmed = rawText.trim()
        val compactDigits = trimmed.filter { it in '0'..'9' || it.isWhitespace() }
            .filter { !it.isWhitespace() }
        if (compactDigits.length == 6 && trimmed.all { it in '0'..'9' || it.isWhitespace() || it == '-' }) {
            return compactDigits
        }
        CODE_PARAM_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        if (URL_PREFIX_REGEX.containsMatchIn(trimmed) ||
            trimmed.contains("coderayon.github.io/app", ignoreCase = true) ||
            trimmed.contains("shieldguard.app/pair", ignoreCase = true)
        ) {
            return null
        }
        return SIX_DIGITS_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    }

    fun extractParentId(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        return PID_PARAM_REGEX.find(rawText.trim())?.groupValues?.getOrNull(1)
    }

    fun extractVerifiedInviteUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        // People copy the whole chat message as often as the link alone.
        val link = TRUSTED_INVITE_REGEX.find(rawText)?.value ?: return null
        return link.takeIf { extractPairingCode(it) != null }
    }
}
