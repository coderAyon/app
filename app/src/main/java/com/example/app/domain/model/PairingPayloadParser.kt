package com.example.app.domain.model

object PairingPayloadParser {
    private const val SCHEME_PREFIX = "guardian://pair"
    private val SIX_DIGITS_REGEX = Regex("""\b(\d{6})\b""")
    private val CODE_PARAM_REGEX = Regex("""[?&]code=(\d{6})(?=&|$)""")
    private val PID_PARAM_REGEX = Regex("""[?&]pid=([^&\s]+)""")

    fun buildQrPayload(code: String, parentId: String): String {
        val cleanCode = code.filter { it in '0'..'9' }.take(6)
        return "$SCHEME_PREFIX?code=$cleanCode&pid=$parentId"
    }

    fun extractPairingCode(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val trimmed = rawText.trim()
        if (trimmed.length == 6 && trimmed.all { it in '0'..'9' }) {
            return trimmed
        }
        CODE_PARAM_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        if (trimmed.startsWith(SCHEME_PREFIX, ignoreCase = true)) {
            return null
        }
        return SIX_DIGITS_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    }

    fun extractParentId(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        return PID_PARAM_REGEX.find(rawText.trim())?.groupValues?.getOrNull(1)
    }
}
