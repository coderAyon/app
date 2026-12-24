package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeStudySessionStateTest {

    private val nonStudyDecision = StudyContentDecision(
        verdict = ContentVerdict.DISTRACTION,
        categoryLabel = "Gaming",
        reason = "Detected Gaming · \"Free Fire Gameplay\"",
        videoKey = "free_fire_gameplay"
    )

    private val studyDecision = StudyContentDecision(
        verdict = ContentVerdict.STUDY,
        categoryLabel = "Study / Educational",
        reason = "Allowed study content · \"DSA Full Course\"",
        videoKey = "dsa_full_course"
    )

    private val neutralDecision = StudyContentDecision(verdict = ContentVerdict.NEUTRAL)

    @Test
    fun oldScansCannotLockTheNextLessonOrClearANewerPinPrompt() {
        val state = YouTubeStudySessionState()
        val gaming = state.beginScan()
        state.onShortAdvanced()
        assertEquals(StudySessionOutcome.KeepExistingState, state.evaluate(nonStudyDecision, 1000, true, true, gaming))
        assertFalse(state.holdStudyAudioFocus)

        val lecture = state.beginScan()
        val next = state.beginScan()
        assertTrue(state.evaluate(nonStudyDecision, 2000, true, true, next) is StudySessionOutcome.PauseAndShowLock)
        assertEquals(StudySessionOutcome.KeepExistingState, state.evaluate(studyDecision, 2100, false, true, lecture))
        assertTrue(state.holdStudyAudioFocus)
        state.clearTransientState()
        assertEquals(StudySessionOutcome.KeepExistingState, state.evaluate(nonStudyDecision, 2200, true, true, next))
    }

    @Test
    fun requiresConfirmationThenLocksThenDismissToScrollStaysSilentUntilPlayOrAudio() {
        val state = YouTubeStudySessionState()

        // Scan 1 schedules quick confirmation without prematurely blocking.
        val first = state.evaluate(nonStudyDecision, nowElapsedMs = 1_000L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
        assertEquals(StudySessionOutcome.ScheduleConfirmationScan("free_fire_gameplay"), first)

        // Scan 2 pauses playback and shows lock overlay.
        val second = state.evaluate(nonStudyDecision, nowElapsedMs = 1_350L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
        assertTrue(second is StudySessionOutcome.PauseAndShowLock)
        state.markPauseDispatched("free_fire_gameplay", 1_350L)
        assertTrue(state.holdStudyAudioFocus)

        // User taps "Close & Scroll": popup closes, stays silent while scrolling.
        state.onDismissToScroll("free_fire_gameplay", nowElapsedMs = 2_000L)
        assertTrue(state.holdStudyAudioFocus)

        // Scrolling down past video metadata yields NEUTRAL; must NEVER clear dismissedVideoKey!
        assertEquals(
            StudySessionOutcome.KeepExistingState,
            state.evaluate(neutralDecision, nowElapsedMs = 2_300L, fromPlayOrTap = false, audioCurrentlyPlaying = false)
        )
        assertEquals("free_fire_gameplay", state.dismissedVideoKey)

        // Passive content change while video stays paused -> NoOp.
        assertEquals(
            StudySessionOutcome.NoOp,
            state.evaluate(nonStudyDecision, nowElapsedMs = 2_600L, fromPlayOrTap = false, audioCurrentlyPlaying = false)
        )

        // Auto-resume within grace period (0..900ms) -> silent re-pause without flashing popup!
        assertEquals(
            StudySessionOutcome.SilentRePauseOnly,
            state.evaluate(nonStudyDecision, nowElapsedMs = 2_700L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
        )

        // Resuming playback >= 900ms after dismiss OR tapping Play -> immediately re-locks with PIN popup!
        val relock = state.evaluate(nonStudyDecision, nowElapsedMs = 3_100L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
        assertTrue(relock is StudySessionOutcome.PauseAndShowLock)

        val tapRelock = state.evaluate(nonStudyDecision, nowElapsedMs = 2_600L, fromPlayOrTap = true, audioCurrentlyPlaying = false)
        assertTrue(tapRelock is StudySessionOutcome.PauseAndShowLock)
    }

    @Test
    fun studyVideoAndPinUnlockReleaseAudioFocusAndAllowPlayback() {
        val state = YouTubeStudySessionState()
        state.evaluate(nonStudyDecision, nowElapsedMs = 1_000L, fromPlayOrTap = true, audioCurrentlyPlaying = true)
        state.markPauseDispatched("free_fire_gameplay", 1_000L)
        state.onDismissToScroll("free_fire_gameplay", nowElapsedMs = 1_500L)

        // Audio focus stolen >= 900ms after dismiss triggers RePauseAndShowLock!
        assertEquals(
            StudyAudioStealOutcome.RePauseAndShowLock("free_fire_gameplay"),
            state.onAudioFocusStolen(nowElapsedMs = 2_600L, isOverlayShowing = false)
        )

        // User scrolls to a Study video -> clears dismiss & releases audio focus cleanly!
        assertEquals(
            StudySessionOutcome.AllowStudyAndReleaseFocus,
            state.evaluate(studyDecision, nowElapsedMs = 3_000L, fromPlayOrTap = false, audioCurrentlyPlaying = false)
        )
        assertEquals("", state.dismissedVideoKey)
        assertFalse(state.holdStudyAudioFocus)

        // Now user unlocks a specific non-study video with PIN -> allowed for 15 minutes!
        state.onAllowVideoWithPin("free_fire_gameplay", nowElapsedMs = 4_000L)
        assertEquals(
            StudySessionOutcome.AllowStudyAndReleaseFocus,
            state.evaluate(nonStudyDecision, nowElapsedMs = 10_000L, fromPlayOrTap = true, audioCurrentlyPlaying = true)
        )

        // Switching to a DIFFERENT non-study video still pauses and locks it!
        val otherNonStudy = nonStudyDecision.copy(videoKey = "funny_natok")
        assertTrue(
            state.evaluate(otherNonStudy, nowElapsedMs = 12_000L, fromPlayOrTap = true, audioCurrentlyPlaying = true)
                is StudySessionOutcome.PauseAndShowLock
        )
    }

    @Test
    fun transientNeutralFrameDoesNotResetPendingConfirmationTimer() {
        val state = YouTubeStudySessionState()
        val first = state.evaluate(nonStudyDecision, nowElapsedMs = 1_000L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
        assertTrue(first is StudySessionOutcome.ScheduleConfirmationScan)

        // Buffering / fade frame yields NEUTRAL in between; pending confirmation must survive
        assertEquals(
            StudySessionOutcome.KeepExistingState,
            state.evaluate(neutralDecision, nowElapsedMs = 1_150L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
        )

        val lockAfterSettle = state.evaluate(nonStudyDecision, nowElapsedMs = 1_360L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
        assertTrue(lockAfterSettle is StudySessionOutcome.PauseAndShowLock)
    }

    @Test
    fun dismissToScrollDoesNotRepopFromLingeringAudioWithoutObservedPause() {
        val state = YouTubeStudySessionState()
        assertTrue(
            state.evaluate(nonStudyDecision, nowElapsedMs = 1_000L, fromPlayOrTap = true, audioCurrentlyPlaying = true)
                is StudySessionOutcome.PauseAndShowLock
        )
        state.markPauseDispatched("free_fire_gameplay", 1_000L)
        state.onDismissToScroll("free_fire_gameplay", nowElapsedMs = 2_000L)

        // Even after DISMISS_PLAY_GRACE_MS, lingering audio without an observed paused frame
        // must only silently re-pause instead of re-popping the popup immediately.
        assertEquals(
            StudySessionOutcome.SilentRePauseOnly,
            state.evaluate(nonStudyDecision, nowElapsedMs = 3_500L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
        )

        // Once audio actually pauses, subsequent resume >= grace re-pops the lock popup.
        assertEquals(
            StudySessionOutcome.NoOp,
            state.evaluate(nonStudyDecision, nowElapsedMs = 3_900L, fromPlayOrTap = false, audioCurrentlyPlaying = false)
        )
        assertTrue(
            state.evaluate(nonStudyDecision, nowElapsedMs = 4_200L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
                is StudySessionOutcome.PauseAndShowLock
        )
    }

    @Test
    fun alternatingTitlesCannotPostponeThePauseForever() {
        val state = YouTubeStudySessionState()
        val unclear = nonStudyDecision.copy(needsMetadataConfirmation = true)
        var lockedAt = -1L
        for (step in 0..10) {
            val now = 1_000L + step * 400L
            val outcome = state.evaluate(unclear.copy(videoKey = "title_${step % 2}"), now, false, true)
            if (outcome is StudySessionOutcome.PauseAndShowLock) { lockedAt = now; break }
        }
        assertTrue("locked at $lockedAt", lockedAt in 3_000L..4_000L)

        // A video opened much later still gets its full settle time.
        val later = state.evaluate(unclear.copy(videoKey = "new"), 60_000L, false, true)
        assertEquals(StudySessionOutcome.ScheduleConfirmationScan("new", 1_200L), later)
    }
}
