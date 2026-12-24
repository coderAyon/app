package com.example.app.domain.model

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

sealed class StudySessionOutcome {
    data object AllowStudyAndReleaseFocus : StudySessionOutcome()
    data object KeepExistingState : StudySessionOutcome()
    data class ScheduleConfirmationScan(val videoKey: String, val delayMs: Long = 340L) : StudySessionOutcome()
    data object SilentRePauseOnly : StudySessionOutcome()
    data object NoOp : StudySessionOutcome()
    data class PauseAndShowLock(
        val videoKey: String,
        val decision: StudyContentDecision
    ) : StudySessionOutcome()
}

sealed class StudyAudioStealOutcome {
    data object Ignore : StudyAudioStealOutcome()
    data object SilentRePauseAndHold : StudyAudioStealOutcome()
    data class RePauseAndShowLock(val videoKey: String) : StudyAudioStealOutcome()
}

/**
 * Pure state machine managing YouTube Study Mode pause, dismiss-to-scroll,
 * play-attempt PIN re-lock, and per-video PIN unlocks.
 */
class YouTubeStudySessionState {

    @Volatile
    var dismissedVideoKey: String = ""
        private set

    @Volatile
    var lastDismissedElapsedMs: Long = 0L
        private set

    @Volatile
    private var sawPausedAfterDismiss: Boolean = false

    @Volatile
    var pendingNonStudyVideoKey: String = ""
        private set
    private var pendingSinceMs = 0L
    // The readable title can alternate between scans of one video. Each change restarts the
    // settle timer, so an overall limit stops a non-study video from playing on indefinitely.
    private var pendingStreakSinceMs = 0L
    private var lastPendingMs = 0L

    @Volatile
    var lastPausedVideoKey: String = ""
        private set

    @Volatile
    var lastPauseActionElapsedMs: Long = 0L
        private set

    @Volatile
    var holdStudyAudioFocus: Boolean = false
        private set

    private val allowedVideoKeys = ConcurrentHashMap<String, Long>()
    private val latestScan = AtomicLong()

    // Classification runs off the UI thread. Older snapshots can finish after a
    // swipe or a newer snapshot, and must not pause or unlock the new video.
    fun beginScan(): Long = latestScan.incrementAndGet()
    fun isCurrentScan(id: Long): Boolean = latestScan.get() == id

    // An unreadable caption has no persistent identity. Its PIN and dismissal
    // apply only until the next confirmed page change.
    fun onShortAdvanced() {
        latestScan.incrementAndGet()
        val key = StudyContentClassifier.UNTITLED_SHORT_KEY
        allowedVideoKeys.remove(key)
        if (dismissedVideoKey == key) {
            dismissedVideoKey = ""
            sawPausedAfterDismiss = false
        }
        pendingNonStudyVideoKey = ""
    }

    fun clearTransientState() {
        latestScan.incrementAndGet()
        allowedVideoKeys.remove(StudyContentClassifier.UNTITLED_SHORT_KEY)
        dismissedVideoKey = ""
        lastDismissedElapsedMs = 0L
        sawPausedAfterDismiss = false
        pendingNonStudyVideoKey = ""
        lastPausedVideoKey = ""
        lastPauseActionElapsedMs = 0L
        holdStudyAudioFocus = false
    }

    fun resetAll() {
        allowedVideoKeys.clear()
        clearTransientState()
    }

    fun markPauseDispatched(videoKey: String, nowElapsedMs: Long) {
        lastPausedVideoKey = videoKey
        lastPauseActionElapsedMs = nowElapsedMs
        holdStudyAudioFocus = true
    }

    fun shouldThrottlePause(videoKey: String, nowElapsedMs: Long, force: Boolean): Boolean {
        if (force) return false
        return lastPausedVideoKey == videoKey && (nowElapsedMs - lastPauseActionElapsedMs) < PAUSE_THROTTLE_MS
    }

    fun onDismissToScroll(videoKey: String, nowElapsedMs: Long) {
        dismissedVideoKey = videoKey
        lastDismissedElapsedMs = nowElapsedMs
        sawPausedAfterDismiss = false
        pendingNonStudyVideoKey = ""
        holdStudyAudioFocus = true
    }

    fun onAllowVideoWithPin(videoKey: String, nowElapsedMs: Long) {
        if (videoKey.isNotBlank()) {
            allowedVideoKeys[videoKey] = nowElapsedMs + PIN_UNLOCK_VIDEO_MS
        }
        if (dismissedVideoKey == videoKey) {
            dismissedVideoKey = ""
            sawPausedAfterDismiss = false
        }
        lastPausedVideoKey = ""
        pendingNonStudyVideoKey = ""
        holdStudyAudioFocus = false
    }

    fun onAudioFocusStolen(
        nowElapsedMs: Long,
        isOverlayShowing: Boolean
    ): StudyAudioStealOutcome {
        if (!holdStudyAudioFocus) return StudyAudioStealOutcome.Ignore
        if (isOverlayShowing) return StudyAudioStealOutcome.SilentRePauseAndHold
        val key = dismissedVideoKey
        if (key.isBlank()) return StudyAudioStealOutcome.SilentRePauseAndHold
        val msSinceDismiss = nowElapsedMs - lastDismissedElapsedMs
        return if (msSinceDismiss < DISMISS_PLAY_GRACE_MS) {
            StudyAudioStealOutcome.SilentRePauseAndHold
        } else {
            StudyAudioStealOutcome.RePauseAndShowLock(key)
        }
    }

    fun evaluate(
        decision: StudyContentDecision,
        nowElapsedMs: Long,
        fromPlayOrTap: Boolean,
        audioCurrentlyPlaying: Boolean,
        scanId: Long = latestScan.get()
    ): StudySessionOutcome {
        if (scanId != latestScan.get()) return StudySessionOutcome.KeepExistingState
        if (decision.videoKey != StudyContentClassifier.UNTITLED_SHORT_KEY) {
            allowedVideoKeys.remove(StudyContentClassifier.UNTITLED_SHORT_KEY)
        }
        when (decision.verdict) {
            ContentVerdict.STUDY -> {
                dismissedVideoKey = ""
                sawPausedAfterDismiss = false
                lastPausedVideoKey = ""
                pendingNonStudyVideoKey = ""
                holdStudyAudioFocus = false
                return StudySessionOutcome.AllowStudyAndReleaseFocus
            }
            ContentVerdict.NEUTRAL -> {
                // Keep dismissedVideoKey and pendingNonStudyVideoKey intact so transient
                // loading/buffering frames or scrolling into comments/Up Next never reset state.
                return StudySessionOutcome.KeepExistingState
            }
            ContentVerdict.DISTRACTION,
            ContentVerdict.SHORTS,
            ContentVerdict.HARMFUL -> {
                val key = decision.videoKey
                val allowedUntil = allowedVideoKeys[key] ?: 0L
                if (allowedUntil > nowElapsedMs) {
                    pendingNonStudyVideoKey = ""
                    holdStudyAudioFocus = false
                    return StudySessionOutcome.AllowStudyAndReleaseFocus
                }
                if (allowedUntil != 0L) {
                    allowedVideoKeys.remove(key)
                }

                val wasDismissed = dismissedVideoKey.isNotBlank() && dismissedVideoKey == key
                if (wasDismissed) {
                    val msSinceDismiss = nowElapsedMs - lastDismissedElapsedMs
                    if (msSinceDismiss < CLICK_BLEED_GUARD_MS) {
                        return StudySessionOutcome.NoOp
                    }
                    // After "Close & Scroll", ignore lingering YouTube "Pause video" accessibility
                    // labels; only real OS audio resuming after an observed pause, an explicit
                    // Play tap, or audio focus theft (handled via onAudioFocusStolen) should re-pop.
                    if (!audioCurrentlyPlaying) {
                        sawPausedAfterDismiss = true
                        if (!fromPlayOrTap) return StudySessionOutcome.NoOp
                    } else if (!fromPlayOrTap) {
                        if (msSinceDismiss < DISMISS_PLAY_GRACE_MS || !sawPausedAfterDismiss) {
                            return StudySessionOutcome.SilentRePauseOnly
                        }
                    }
                } else if (dismissedVideoKey.isNotBlank() && dismissedVideoKey != key) {
                    dismissedVideoKey = ""
                    sawPausedAfterDismiss = false
                }

                // A generic title can arrive before its channel or description. Give it
                // a longer window than a clear distraction, even on a tap from search.
                if (!wasDismissed && (decision.needsMetadataConfirmation ||
                        decision.verdict == ContentVerdict.SHORTS ||
                        (decision.verdict == ContentVerdict.DISTRACTION && !fromPlayOrTap))
                ) {
                    val settleMs = if (decision.needsMetadataConfirmation) 1_200L else 340L
                    if (pendingNonStudyVideoKey.isBlank() || nowElapsedMs - lastPendingMs > PENDING_GAP_MS) {
                        pendingStreakSinceMs = nowElapsedMs
                    }
                    lastPendingMs = nowElapsedMs
                    if (pendingNonStudyVideoKey != key) {
                        pendingNonStudyVideoKey = key
                        pendingSinceMs = nowElapsedMs
                    }
                    val remaining = minOf(
                        settleMs - (nowElapsedMs - pendingSinceMs),
                        MAX_PENDING_MS - (nowElapsedMs - pendingStreakSinceMs)
                    )
                    if (remaining > 0L) return StudySessionOutcome.ScheduleConfirmationScan(key, remaining)
                }
                pendingNonStudyVideoKey = ""
                holdStudyAudioFocus = true
                return StudySessionOutcome.PauseAndShowLock(videoKey = key, decision = decision)
            }
        }
    }

    companion object {
        const val PIN_UNLOCK_VIDEO_MS = 15 * 60_000L
        const val CLICK_BLEED_GUARD_MS = 350L
        const val DISMISS_PLAY_GRACE_MS = 900L
        const val PAUSE_THROTTLE_MS = 2_000L
        const val MAX_PENDING_MS = 2_600L
        private const val PENDING_GAP_MS = 1_800L
    }
}
