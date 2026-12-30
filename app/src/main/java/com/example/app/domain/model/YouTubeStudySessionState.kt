package com.example.app.domain.model

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

sealed class StudySessionOutcome {
    data object AllowStudyAndReleaseFocus : StudySessionOutcome()
    data object KeepExistingState : StudySessionOutcome()
    data class ScheduleConfirmationScan(val videoKey: String, val delayMs: Long = YouTubeStudySessionState.CLEAR_VERDICT_SETTLE_MS) : StudySessionOutcome()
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

    // The screen and the media session can name one video differently. Names seen right after
    // "Close" belong to the video that was just closed.
    private val dismissedAliases = ConcurrentHashMap<String, Long>()

    @Volatile
    private var dismissSettling: Boolean = false

    // The last tap on the player while its video was closed and silent.
    @Volatile
    private var playTapMs: Long = 0L

    // When the page moved to another Short after "Close"; 0 while the closed one is still on screen.
    @Volatile
    private var movedOnSinceMs: Long = 0L

    @Volatile
    var pendingNonStudyVideoKey: String = ""
        private set
    private var pendingSinceMs = 0L
    // The readable title can alternate between scans of one video. Each change restarts the
    // settle timer, so an overall limit stops a non-study video from playing on indefinitely.
    private var pendingStreakSinceMs = 0L
    private var lastPendingMs = 0L
    private var untitledSilentSinceMs = 0L

    @Volatile
    var lastPausedVideoKey: String = ""
        private set

    @Volatile
    var lastPauseActionElapsedMs: Long = 0L
        private set

    @Volatile
    var holdStudyAudioFocus: Boolean = false
        private set

    // The video YouTube named in its media session when the popup opened.
    @Volatile
    private var mediaTitleAtPause: String = ""

    private val allowedVideoKeys = ConcurrentHashMap<String, Long>()
    private val latestScan = AtomicLong()

    // Classification runs off the UI thread. Older snapshots can finish after a
    // swipe or a newer snapshot, and must not pause or unlock the new video.
    fun beginScan(): Long = latestScan.incrementAndGet()
    fun isCurrentScan(id: Long): Boolean = latestScan.get() == id
    fun cancelInFlightScan() { latestScan.incrementAndGet() }

    // An unreadable caption has no persistent identity. Its PIN and dismissal
    // apply only until the next confirmed page change.
    fun onShortAdvanced(nowElapsedMs: Long = 0L) {
        latestScan.incrementAndGet()
        dismissSettling = false
        if (nowElapsedMs > 0L && dismissedVideoKey.isNotBlank()) {
            if (movedOnSinceMs == 0L) movedOnSinceMs = nowElapsedMs
            // The next Short's title can be read just before the page move is noticed.
            dismissedAliases.values.removeAll { nowElapsedMs - it < NEW_SHORT_TITLE_MS }
        }
        val key = StudyContentClassifier.UNTITLED_SHORT_KEY
        allowedVideoKeys.remove(key)
        if (dismissedVideoKey == key) forgetDismissal()
        pendingNonStudyVideoKey = ""
    }

    fun clearTransientState() {
        latestScan.incrementAndGet()
        allowedVideoKeys.remove(StudyContentClassifier.UNTITLED_SHORT_KEY)
        forgetDismissal()
        lastDismissedElapsedMs = 0L
        pendingNonStudyVideoKey = ""
        lastPausedVideoKey = ""
        lastPauseActionElapsedMs = 0L
        holdStudyAudioFocus = false
    }

    fun resetAll() {
        allowedVideoKeys.clear()
        clearTransientState()
    }

    fun markPauseDispatched(videoKey: String, nowElapsedMs: Long, mediaTitle: String = "") {
        mediaTitleAtPause = mediaTitle
        lastPausedVideoKey = videoKey
        lastPauseActionElapsedMs = nowElapsedMs
        holdStudyAudioFocus = true
    }

    /**
     * Whether YouTube went on to another video behind the popup. Shorts do not report their own
     * title: the media session keeps naming the last regular video, so only a title that changed
     * after the popup opened says something. While a Short takes over, that name can also be empty
     * for a moment and then come back.
     */
    fun hasMovedToAnotherVideo(mediaTitle: String, nowElapsedMs: Long): Boolean {
        if (mediaTitle.isBlank() || mediaTitle == mediaTitleAtPause) return false
        val nameStillSettling = lastPausedVideoKey.startsWith(SHORTS_KEY_PREFIX) &&
            (mediaTitleAtPause.isBlank() || nowElapsedMs - lastPauseActionElapsedMs < SHORT_NAME_SETTLE_MS)
        if (nameStillSettling) mediaTitleAtPause = mediaTitle
        return !nameStillSettling
    }

    fun shouldThrottlePause(videoKey: String, nowElapsedMs: Long, force: Boolean): Boolean {
        if (force) return false
        return lastPausedVideoKey == videoKey && (nowElapsedMs - lastPauseActionElapsedMs) < PAUSE_THROTTLE_MS
    }

    fun onDismissToScroll(videoKey: String, nowElapsedMs: Long) {
        dismissedVideoKey = videoKey
        lastDismissedElapsedMs = nowElapsedMs
        sawPausedAfterDismiss = false
        dismissedAliases.clear()
        movedOnSinceMs = 0L
        playTapMs = 0L
        dismissSettling = true
        pendingNonStudyVideoKey = ""
        holdStudyAudioFocus = true
    }

    private fun forgetDismissal() {
        dismissedVideoKey = ""
        sawPausedAfterDismiss = false
        dismissedAliases.clear()
        movedOnSinceMs = 0L
        playTapMs = 0L
        dismissSettling = false
    }

    fun onAllowVideoWithPin(videoKey: String, nowElapsedMs: Long) {
        if (videoKey.isNotBlank()) {
            allowedVideoKeys[videoKey] = nowElapsedMs + PIN_UNLOCK_VIDEO_MS
        }
        if (dismissedVideoKey == videoKey || dismissedAliases.containsKey(videoKey)) forgetDismissal()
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
                forgetDismissal()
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

                val hasDismissal = dismissedVideoKey.isNotBlank()
                val msSinceDismiss = nowElapsedMs - lastDismissedElapsedMs
                if (msSinceDismiss >= DISMISS_SETTLE_MS) dismissSettling = false
                if (hasDismissal && dismissSettling && key != dismissedVideoKey) dismissedAliases.putIfAbsent(key, nowElapsedMs)
                val wasDismissed = hasDismissal && (dismissedVideoKey == key || dismissedAliases.containsKey(key))
                if (wasDismissed) {
                    if (msSinceDismiss < CLICK_BLEED_GUARD_MS) {
                        return StudySessionOutcome.NoOp
                    }
                    // After "Close & Scroll", ignore lingering YouTube "Pause video" accessibility
                    // labels; only audio that really starts again should bring the popup back.
                    // A tap alone may just be a scroll that began on the player.
                    if (!audioCurrentlyPlaying) {
                        sawPausedAfterDismiss = true
                        if (fromPlayOrTap) playTapMs = nowElapsedMs
                        return if (fromPlayOrTap) {
                            StudySessionOutcome.ScheduleConfirmationScan(key, PLAY_TAP_RECHECK_MS)
                        } else {
                            StudySessionOutcome.NoOp
                        }
                    }
                    val userPressedPlay = playTapMs > 0L && nowElapsedMs - playTapMs < PLAY_TAP_EFFECT_MS
                    if (movedOnSinceMs > 0L) {
                        // The sound is the next Short's while the old title is still on screen. Pausing
                        // it here would leave that Short silent without a popup, even if it is a lesson.
                        val waited = nowElapsedMs - movedOnSinceMs
                        if (waited < NEW_SHORT_TITLE_MS) {
                            return StudySessionOutcome.ScheduleConfirmationScan(key, CLEAR_VERDICT_SETTLE_MS)
                        }
                    } else if (!userPressedPlay &&
                        (msSinceDismiss < DISMISS_SETTLE_MS || (!fromPlayOrTap && !sawPausedAfterDismiss))
                    ) {
                        return StudySessionOutcome.SilentRePauseOnly
                    }
                } else if (hasDismissal) {
                    // Scrolling the page can bring up another title while the video is still paused.
                    // After a move to another Short, that Short needs its own popup even when silent.
                    if (!audioCurrentlyPlaying && !fromPlayOrTap && movedOnSinceMs == 0L) return StudySessionOutcome.NoOp
                    forgetDismissal()
                }

                // A generic title can arrive before its channel or description. Give it
                // a longer window than a clear distraction, even on a tap from search.
                if (!wasDismissed && (decision.needsMetadataConfirmation ||
                        decision.verdict == ContentVerdict.SHORTS ||
                        (decision.verdict == ContentVerdict.DISTRACTION && !fromPlayOrTap))
                ) {
                    val settleMs = when {
                        !decision.needsMetadataConfirmation -> CLEAR_VERDICT_SETTLE_MS
                        decision.metadataArrived -> UNCLEAR_VERDICT_SETTLE_MS
                        // The channel or the description may still make it clear.
                        else -> MISSING_METADATA_SETTLE_MS
                    }
                    if (pendingNonStudyVideoKey.isBlank() || nowElapsedMs - lastPendingMs > PENDING_GAP_MS) {
                        pendingStreakSinceMs = nowElapsedMs
                        untitledSilentSinceMs = nowElapsedMs
                    }
                    lastPendingMs = nowElapsedMs
                    if (pendingNonStudyVideoKey != key) {
                        pendingNonStudyVideoKey = key
                        pendingSinceMs = nowElapsedMs
                        untitledSilentSinceMs = nowElapsedMs
                    }
                    // On a slow connection a Short has neither sound nor title yet. Nothing is being
                    // watched, so the wait for its title starts once it plays.
                    if (key == StudyContentClassifier.UNTITLED_SHORT_KEY && !audioCurrentlyPlaying &&
                        nowElapsedMs - untitledSilentSinceMs < UNTITLED_SILENT_MAX_MS
                    ) {
                        pendingSinceMs = nowElapsedMs
                        pendingStreakSinceMs = nowElapsedMs
                        return StudySessionOutcome.ScheduleConfirmationScan(key, UNCLEAR_VERDICT_SETTLE_MS)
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
        private const val SHORTS_KEY_PREFIX = "shorts_"
        private const val SHORT_NAME_SETTLE_MS = 2_500L
        const val PIN_UNLOCK_VIDEO_MS = 15 * 60_000L
        const val CLICK_BLEED_GUARD_MS = 350L
        const val DISMISS_PLAY_GRACE_MS = 900L
        /** Right after "Close" YouTube may still be stopping; keep it paused without a new popup. */
        const val DISMISS_SETTLE_MS = 2_500L
        /** How long the title of the previous Short can stay readable after a swipe. */
        const val NEW_SHORT_TITLE_MS = 1_200L
        /** Sound that starts this soon after a tap on the closed video was asked for. */
        const val PLAY_TAP_EFFECT_MS = 1_500L
        const val PLAY_TAP_RECHECK_MS = 450L
        const val PAUSE_THROTTLE_MS = 2_000L
        const val MAX_PENDING_MS = 2_600L
        /** Shorts last only seconds, so every wait here is time the video is playing. */
        const val CLEAR_VERDICT_SETTLE_MS = 200L
        const val UNCLEAR_VERDICT_SETTLE_MS = 450L
        const val MISSING_METADATA_SETTLE_MS = 1_200L
        const val UNTITLED_SILENT_MAX_MS = 6_000L
        private const val PENDING_GAP_MS = 1_800L
    }
}
