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

        // A tap on the paused player is only checked again; the popup waits for real playback.
        assertEquals(
            StudySessionOutcome.ScheduleConfirmationScan("free_fire_gameplay", YouTubeStudySessionState.PLAY_TAP_RECHECK_MS),
            state.evaluate(nonStudyDecision, nowElapsedMs = 4_600L, fromPlayOrTap = true, audioCurrentlyPlaying = false)
        )
        val relock = state.evaluate(nonStudyDecision, nowElapsedMs = 5_000L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
        assertTrue(relock is StudySessionOutcome.PauseAndShowLock)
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
            state.evaluate(nonStudyDecision, nowElapsedMs = 4_800L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
        )

        // Once audio actually pauses, subsequent resume >= grace re-pops the lock popup.
        assertEquals(
            StudySessionOutcome.NoOp,
            state.evaluate(nonStudyDecision, nowElapsedMs = 5_200L, fromPlayOrTap = false, audioCurrentlyPlaying = false)
        )
        assertTrue(
            state.evaluate(nonStudyDecision, nowElapsedMs = 5_600L, fromPlayOrTap = false, audioCurrentlyPlaying = true)
                is StudySessionOutcome.PauseAndShowLock
        )
    }

    @Test
    fun closingThePopupIsNotUndoneByAnotherNameForTheSameVideo() {
        val state = YouTubeStudySessionState()
        state.evaluate(nonStudyDecision, 1_000L, true, true)
        state.onDismissToScroll("free_fire_gameplay", 2_000L)
        val sameVideo = nonStudyDecision.copy(videoKey = "free_fire_gameplay_ep_12")

        // Still stopping: silence it, whichever path reports it and even if it looks like a tap.
        assertEquals(StudySessionOutcome.SilentRePauseOnly, state.evaluate(sameVideo, 2_600L, true, true))
        assertEquals(StudySessionOutcome.NoOp, state.evaluate(nonStudyDecision, 3_400L, false, false))
        assertEquals(StudySessionOutcome.NoOp, state.evaluate(sameVideo, 9_000L, false, false))
        // Another title scrolled into view while everything is paused.
        val elsewhere = nonStudyDecision.copy(videoKey = "funny_natok")
        assertEquals(StudySessionOutcome.NoOp, state.evaluate(elsewhere, 10_000L, false, false))
        assertEquals("free_fire_gameplay", state.dismissedVideoKey)

        // Playing it again, or really opening another one, locks as before.
        assertTrue(state.evaluate(sameVideo, 12_000L, false, true) is StudySessionOutcome.PauseAndShowLock)
        assertTrue(state.evaluate(elsewhere, 13_000L, true, true) is StudySessionOutcome.PauseAndShowLock)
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
        assertEquals(StudySessionOutcome.ScheduleConfirmationScan("new", YouTubeStudySessionState.MISSING_METADATA_SETTLE_MS), later)
    }

    @Test
    fun aShortThatIsStillLoadingGetsTimeToShowItsTitle() {
        val loading = nonStudyDecision.copy(
            videoKey = StudyContentClassifier.UNTITLED_SHORT_KEY, verdict = ContentVerdict.SHORTS, needsMetadataConfirmation = true
        )
        val slow = YouTubeStudySessionState()
        for (now in 1_000L..5_500L step 450L) {
            assertTrue(slow.evaluate(loading, now, false, false) is StudySessionOutcome.ScheduleConfirmationScan)
        }
        // It plays without ever naming itself: paused after the usual wait.
        assertTrue(slow.evaluate(loading, 5_700L, false, true) is StudySessionOutcome.ScheduleConfirmationScan)
        assertTrue(slow.evaluate(loading, 6_900L, false, true) is StudySessionOutcome.PauseAndShowLock)

        // Silent playback is not a way around the pause.
        val silent = YouTubeStudySessionState()
        val lockedAt = (1_000L..12_000L step 450L).first {
            silent.evaluate(loading, it, false, false) is StudySessionOutcome.PauseAndShowLock
        }
        assertTrue("locked at $lockedAt", lockedAt in 6_000L..9_000L)
    }

    @Test
    fun staleTitleOfTheLastRegularVideoDoesNotCloseThePopup() {
        val state = YouTubeStudySessionState()
        state.markPauseDispatched("shorts_wedding_dance", 1_000L, "Krebs cycle step by step")
        assertFalse(state.hasMovedToAnotherVideo("Krebs cycle step by step", 9_000L))
        assertFalse(state.hasMovedToAnotherVideo("", 9_000L))
        assertTrue(state.hasMovedToAnotherVideo("Ohm's law", 9_000L))

        state.markPauseDispatched("shorts_wedding_dance", 1_000L, "")
        assertFalse(state.hasMovedToAnotherVideo("Krebs cycle step by step", 9_000L))
        assertFalse(state.hasMovedToAnotherVideo("Krebs cycle step by step", 9_500L))

        state.markPauseDispatched("wedding_dance", 1_000L, "Wedding dance")
        assertTrue(state.hasMovedToAnotherVideo("Ohm's law", 1_200L))
    }

    private fun shortDecision(name: String) = StudyContentDecision(
        verdict = ContentVerdict.SHORTS, categoryLabel = "YouTube Shorts", videoKey = "shorts_$name"
    )

    private fun closedShort() = YouTubeStudySessionState().apply {
        evaluate(shortDecision("a"), 1_000L, false, true)
        assertTrue(evaluate(shortDecision("a"), 1_300L, false, true) is StudySessionOutcome.PauseAndShowLock)
        markPauseDispatched("shorts_a", 1_300L)
        onDismissToScroll("shorts_a", 2_000L)
    }

    @Test
    fun quickSwipeAfterCloseNeverPausesTheNextShortUnderTheOldTitle() {
        val state = closedShort()
        state.onShortAdvanced(2_400L)
        // The next Short already sounds, but the closed one's title is still on screen.
        assertTrue(state.evaluate(shortDecision("a"), 2_600L, false, true) is StudySessionOutcome.ScheduleConfirmationScan)
        assertTrue(state.evaluate(shortDecision("b"), 2_900L, false, true) is StudySessionOutcome.ScheduleConfirmationScan)
        assertTrue(state.evaluate(shortDecision("b"), 3_100L, false, true) is StudySessionOutcome.PauseAndShowLock)
    }

    @Test
    fun aSilentNextShortStillGetsItsPopup() {
        val state = closedShort()
        // Its title was read just before the page move was noticed.
        assertEquals(StudySessionOutcome.NoOp, state.evaluate(shortDecision("b"), 2_360L, false, false))
        state.onShortAdvanced(2_400L)
        assertTrue(state.evaluate(shortDecision("b"), 2_700L, false, false) is StudySessionOutcome.ScheduleConfirmationScan)
        assertTrue(state.evaluate(shortDecision("b"), 2_950L, false, false) is StudySessionOutcome.PauseAndShowLock)
    }

    @Test
    fun pressingPlayRightAfterCloseLocksAgain() {
        val state = closedShort()
        assertTrue(state.evaluate(shortDecision("a"), 2_800L, true, false) is StudySessionOutcome.ScheduleConfirmationScan)
        assertTrue(state.evaluate(shortDecision("a"), 3_250L, false, true) is StudySessionOutcome.PauseAndShowLock)
    }

    @Test
    fun aShortWithTheSameTitleGetsAPopupAndTheClosedOneStaysQuiet() {
        val state = closedShort()
        assertEquals(StudySessionOutcome.SilentRePauseOnly, state.evaluate(shortDecision("a"), 2_500L, false, true))
        assertEquals(StudySessionOutcome.NoOp, state.evaluate(shortDecision("a"), 3_000L, false, false))
        state.onShortAdvanced(3_100L)
        assertEquals(StudySessionOutcome.NoOp, state.evaluate(shortDecision("a"), 3_300L, false, false))
        assertTrue(state.evaluate(shortDecision("a"), 4_400L, false, true) is StudySessionOutcome.PauseAndShowLock)
    }

    @Test
    fun cancelInFlightScanDiscardsOldScanWithoutClearingDismissalOrUntitledPinUnlock() {
        val state = closedShort()
        val oldScan = state.beginScan()
        state.cancelInFlightScan()
        assertEquals(StudySessionOutcome.KeepExistingState, state.evaluate(shortDecision("b"), 2_500L, false, true, scanId = oldScan))
        assertEquals("shorts_a", state.dismissedVideoKey)

        state.onAllowVideoWithPin(StudyContentClassifier.UNTITLED_SHORT_KEY, 3_000L)
        val untitled = StudyContentDecision(
            verdict = ContentVerdict.SHORTS,
            categoryLabel = "YouTube Shorts",
            videoKey = StudyContentClassifier.UNTITLED_SHORT_KEY
        )
        val scanBeforeSpringBack = state.beginScan()
        state.cancelInFlightScan()
        assertEquals(StudySessionOutcome.KeepExistingState, state.evaluate(untitled, 3_200L, false, true, scanId = scanBeforeSpringBack))
        assertEquals(StudySessionOutcome.AllowStudyAndReleaseFocus, state.evaluate(untitled, 3_400L, false, true))
    }
}
