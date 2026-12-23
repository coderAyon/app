package com.example.app.domain.model

object PairingPayloadParser {
    private const val SCHEME_PREFIX = "guardian://pair"
    private const val INVITE_URL_PREFIX = "https://coderayon.github.io/app/pair"
    private val SIX_DIGITS_REGEX = Regex("""\b(\d{6})\b""")
    private val CODE_PARAM_REGEX = Regex("""[?&]code=(\d{6})(?=&|#|$)""", RegexOption.IGNORE_CASE)
    private val PID_PARAM_REGEX = Regex("""[?&]pid=([^&#\s]+)""", RegexOption.IGNORE_CASE)
    private val URL_PREFIX_REGEX = Regex("""^(https?://|guardian://)""", RegexOption.IGNORE_CASE)

    fun buildQrPayload(code: String, parentId: String): String {
        val cleanCode = code.filter { it in '0'..'9' }.take(6)
        return "$SCHEME_PREFIX?code=$cleanCode&pid=$parentId"
    }

    fun buildInviteUrl(code: String, parentId: String): String {
        val cleanCode = code.filter { it in '0'..'9' }.take(6)
        return "$INVITE_URL_PREFIX?code=$cleanCode&pid=$parentId"
    }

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
        val trimmed = rawText.trim()
        val hasTrustedPrefix = trimmed.startsWith(SCHEME_PREFIX, ignoreCase = true) ||
            trimmed.startsWith(INVITE_URL_PREFIX, ignoreCase = true) ||
            trimmed.startsWith("https://shieldguard.app/pair", ignoreCase = true)
        if (!hasTrustedPrefix) return null
        return if (extractPairingCode(trimmed) != null) trimmed else null
    }
}
