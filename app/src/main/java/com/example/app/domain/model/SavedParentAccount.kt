package com.example.app.domain.model

data class SavedParentAccount(
    val uid: String,
    val email: String,
    val nickname: String,
    val avatarBase64: String = "",
    val encryptedPassword: String = "",
    val lastUsedAt: Long = 0L
) {
    val displayName: String
        get() = nickname.trim()
            .ifBlank { email.trim().substringBefore('@') }
            .ifBlank { "Parent" }

    val hasSavedCredential: Boolean
        get() = encryptedPassword.isNotBlank()
}

object SavedParentAccountCodec {
    private const val LINE_PREFIX = "v1|"
    private const val MAX_SAVED_ACCOUNTS = 8

    fun encode(accounts: List<SavedParentAccount>): String {
        if (accounts.isEmpty()) return ""
        return accounts
            .filter { it.uid.isNotBlank() || it.email.isNotBlank() }
            .sortedByDescending { it.lastUsedAt }
            .take(MAX_SAVED_ACCOUNTS)
            .joinToString(separator = "\n") { account ->
                listOf(
                    "v1",
                    escapeField(account.uid.trim()),
                    escapeField(account.email.trim()),
                    escapeField(account.nickname.trim()),
                    escapeField(account.avatarBase64.trim()),
                    escapeField(account.encryptedPassword.trim()),
                    account.lastUsedAt.toString()
                ).joinToString(separator = "|")
            }
    }

    fun decode(raw: String): List<SavedParentAccount> {
        if (raw.isBlank()) return emptyList()
        val parsed = raw.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith(LINE_PREFIX) }
            .mapNotNull { line ->
                val parts = line.split('|')
                if (parts.size < 7) return@mapNotNull null
                val uid = unescapeField(parts[1])
                val email = unescapeField(parts[2])
                if (uid.isBlank() && email.isBlank()) return@mapNotNull null
                SavedParentAccount(
                    uid = uid,
                    email = email,
                    nickname = unescapeField(parts[3]),
                    avatarBase64 = unescapeField(parts[4]),
                    encryptedPassword = unescapeField(parts[5]),
                    lastUsedAt = parts[6].toLongOrNull() ?: 0L
                )
            }
            .toList()
        return parsed
            .distinctBy { it.uid.ifBlank { it.email.lowercase() } }
            .sortedByDescending { it.lastUsedAt }
            .take(MAX_SAVED_ACCOUNTS)
    }

    fun upsertFromSession(
        existing: List<SavedParentAccount>,
        uid: String,
        email: String,
        nickname: String,
        avatarBase64: String,
        encryptedPassword: String = "",
        lastUsedAt: Long = System.currentTimeMillis()
    ): List<SavedParentAccount> {
        val cleanUid = uid.trim()
        val cleanEmail = email.trim()
        if (cleanUid.isBlank() && cleanEmail.isBlank()) return existing

        val previous = existing.firstOrNull { matchesAccount(it, cleanUid, cleanEmail) }
        val resolvedUid = cleanUid.ifBlank { previous?.uid.orEmpty() }
        val resolvedEmail = cleanEmail.ifBlank { previous?.email.orEmpty() }
        val resolvedNickname = nickname.trim()
            .ifBlank { previous?.nickname.orEmpty() }
            .ifBlank { resolvedEmail.substringBefore('@') }
        val resolvedAvatar = avatarBase64.trim().ifBlank { previous?.avatarBase64.orEmpty() }
        val resolvedSecret = encryptedPassword.trim().ifBlank { previous?.encryptedPassword.orEmpty() }
        val resolvedTimestamp = maxOf(lastUsedAt, previous?.lastUsedAt ?: 0L)

        val updated = SavedParentAccount(
            uid = resolvedUid,
            email = resolvedEmail,
            nickname = resolvedNickname,
            avatarBase64 = resolvedAvatar,
            encryptedPassword = resolvedSecret,
            lastUsedAt = resolvedTimestamp
        )

        return (listOf(updated) + existing.filterNot { matchesAccount(it, cleanUid, cleanEmail) })
            .sortedByDescending { it.lastUsedAt }
            .take(MAX_SAVED_ACCOUNTS)
    }

    fun updateProfile(
        existing: List<SavedParentAccount>,
        uid: String,
        email: String,
        nickname: String,
        avatarBase64: String
    ): List<SavedParentAccount> {
        val cleanUid = uid.trim()
        val cleanEmail = email.trim()
        val idx = existing.indexOfFirst { matchesAccount(it, cleanUid, cleanEmail) }
        if (idx < 0) {
            return upsertFromSession(
                existing = existing,
                uid = cleanUid,
                email = cleanEmail,
                nickname = nickname,
                avatarBase64 = avatarBase64
            )
        }
        val previous = existing[idx]
        val resolvedNickname = nickname.trim()
            .ifBlank { previous.nickname }
            .ifBlank { previous.email.substringBefore('@') }
        val updated = previous.copy(
            uid = cleanUid.ifBlank { previous.uid },
            email = cleanEmail.ifBlank { previous.email },
            nickname = resolvedNickname,
            avatarBase64 = avatarBase64.trim()
        )
        return existing.toMutableList().apply { set(idx, updated) }
    }

    fun removeAccount(
        existing: List<SavedParentAccount>,
        uidOrEmail: String
    ): List<SavedParentAccount> {
        val needle = uidOrEmail.trim()
        if (needle.isBlank()) return existing
        return existing.filterNot {
            it.uid == needle || it.email.equals(needle, ignoreCase = true)
        }
    }

    private fun matchesAccount(
        account: SavedParentAccount,
        uid: String,
        email: String
    ): Boolean {
        if (uid.isNotBlank() && account.uid == uid) return true
        if (email.isNotBlank() && account.email.equals(email, ignoreCase = true)) return true
        return false
    }

    private fun escapeField(value: String): String {
        if (value.isEmpty()) return ""
        val sb = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '%' -> sb.append("%25")
                '|' -> sb.append("%7C")
                '\n' -> sb.append("%0A")
                '\r' -> sb.append("%0D")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun unescapeField(value: String): String {
        if (!value.contains('%')) return value
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            if (value[i] == '%' && i + 2 < value.length) {
                when (value.substring(i + 1, i + 3).uppercase()) {
                    "25" -> { sb.append('%'); i += 3; continue }
                    "7C" -> { sb.append('|'); i += 3; continue }
                    "0A" -> { sb.append('\n'); i += 3; continue }
                    "0D" -> { sb.append('\r'); i += 3; continue }
                }
            }
            sb.append(value[i])
            i++
        }
        return sb.toString()
    }
}
