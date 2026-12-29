package com.example.app.domain.model

/**
 * Apps opened with the PIN for a short while. Only the app whose popup was unlocked is let through;
 * the limits and blocks of every other app stay on.
 */
object AppPinUnlocks {

    fun add(stored: String, packageName: String, untilElapsedMs: Long, nowElapsedMs: Long): String {
        val pkg = SocialAppCatalog.canonicalPackageFor(packageName)
        val kept = parse(stored).filter { (name, until) -> name != pkg && until > nowElapsedMs }
        val all = if (pkg.isBlank()) kept else kept + (pkg to untilElapsedMs)
        return all.entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    /** Takes the unlock back from every app that was locked after it: a new lock counts right away. */
    fun removeNewlyLocked(stored: String, lockedBefore: Set<String>, lockedNow: Set<String>): String {
        val new = lockedNow.mapTo(mutableSetOf(), SocialAppCatalog::canonicalPackageFor) -
            lockedBefore.mapTo(mutableSetOf(), SocialAppCatalog::canonicalPackageFor)
        return parse(stored).filterKeys { it !in new }.entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    /** [maxMs] rejects a time from before a restart, when the phone's running time was longer. */
    fun isUnlocked(stored: String, packageName: String, nowElapsedMs: Long, maxMs: Long): Boolean {
        if (stored.isBlank() || packageName.isBlank()) return false
        val until = parse(stored)[SocialAppCatalog.canonicalPackageFor(packageName)] ?: return false
        return until - nowElapsedMs in 1L..maxMs
    }

    private fun parse(stored: String): Map<String, Long> = stored.split(';').mapNotNull { entry ->
        val until = entry.substringAfter('=', "").toLongOrNull() ?: return@mapNotNull null
        entry.substringBefore('=').takeIf { it.isNotBlank() }?.to(until)
    }.toMap()
}
