package com.example.app.domain.model

/**
 * How long the personal dashboard stays unlocked after the app leaves the screen.
 * Times are elapsed-realtime, so changing the phone's clock cannot extend a session.
 */
object PersonalSessionPolicy {
    const val AWAY_GRACE_MS = 40_000L

    /** Longer, because the app itself sent the user to a system permission screen. */
    const val PERMISSION_GRACE_MS = 10 * 60_000L

    fun signOutAt(leftAtElapsedMs: Long, sentToPermissionScreen: Boolean): Long =
        leftAtElapsedMs + if (sentToPermissionScreen) PERMISSION_GRACE_MS else AWAY_GRACE_MS

    /** [signOutAtElapsedMs] is 0 while the app is in front. A deadline too far ahead is from before a restart. */
    fun isExpired(signOutAtElapsedMs: Long, nowElapsedMs: Long): Boolean =
        signOutAtElapsedMs > 0L &&
            (nowElapsedMs >= signOutAtElapsedMs || signOutAtElapsedMs - nowElapsedMs > PERMISSION_GRACE_MS)
}
