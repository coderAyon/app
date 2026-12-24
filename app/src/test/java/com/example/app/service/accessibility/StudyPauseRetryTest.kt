package com.example.app.service.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyPauseRetryTest {
    @Test fun neverTapsAToggleWhileTheVideoIsPaused() {
        val retry = StudyPauseRetry()
        repeat(20) { assertEquals(StudyPauseStep.NONE, retry.next(playing = false)) }
        assertEquals(StudyPauseStep.COMMAND, retry.next(playing = true))
    }

    @Test fun escalatesOnlyWhileCommandsFail() {
        val retry = StudyPauseRetry()
        assertEquals(
            listOf(StudyPauseStep.COMMAND, StudyPauseStep.PAUSE_BUTTON, StudyPauseStep.PLAYER_TAP, StudyPauseStep.PAUSE_BUTTON),
            List(4) { retry.next(playing = true) }
        )
        assertEquals(StudyPauseStep.NONE, retry.next(playing = false))
        // Resumed later, for example from a headset button.
        assertEquals(StudyPauseStep.COMMAND, retry.next(playing = true))
    }

    @Test fun anotherAppsSoundIsNotYouTube() {
        assertFalse(StudyPauseRetry.isPlaying(youtubeSessionPlaying = false, otherSessionPlaying = true, audioActive = true))
        assertTrue(StudyPauseRetry.isPlaying(youtubeSessionPlaying = false, otherSessionPlaying = false, audioActive = true))
        assertTrue(StudyPauseRetry.isPlaying(youtubeSessionPlaying = true, otherSessionPlaying = false, audioActive = false))
    }
}
