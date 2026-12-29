package com.example.app.domain.model

/**
 * A video in a mini window (picture-in-picture) is paused for Android, although it plays on: its screen
 * reports PAUSED when it shrinks and STOPPED only when the window is closed. The time between counts.
 */
class MiniWindowTime(
    /** Whether this screen of the app can shrink into a mini window. */
    private val canShrink: (pkg: String, screen: String) -> Boolean
) {
    private class Paused(val screen: String, val atMs: Long)

    private val paused = HashMap<String, Paused>()

    fun onPaused(pkg: String, screen: String, timeMs: Long) {
        if (canShrink(pkg, screen)) paused[pkg] = Paused(screen, timeMs)
    }

    /** The app is back in full, so its mini window is over. Returns the time it was open, if it was. */
    fun onResumed(pkg: String, timeMs: Long): LongRange? = paused.remove(pkg)?.let { spanOf(it, timeMs) }

    fun onStopped(pkg: String, screen: String, timeMs: Long): LongRange? =
        if (paused[pkg]?.screen == screen) onResumed(pkg, timeMs) else null

    /** The screen went dark, or there are no more events. */
    fun finish(timeMs: Long): Map<String, LongRange> {
        val open = paused.mapNotNull { (pkg, it) -> spanOf(it, timeMs)?.let { span -> pkg to span } }.toMap()
        paused.clear()
        return open
    }

    /** Any screen that is left takes a few seconds to stop. */
    private fun spanOf(from: Paused, untilMs: Long): LongRange? =
        (from.atMs..untilMs).takeIf { untilMs - from.atMs >= MIN_OPEN_MS }

    companion object {
        const val MIN_OPEN_MS = 15_000L
    }
}
