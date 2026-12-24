package com.example.app.service.accessibility

internal enum class StudyPauseStep { NONE, COMMAND, PAUSE_BUTTON, PLAYER_TAP }

/**
 * Keeps a blocked video paused while its popup is open. Commands are asynchronous and the on-screen
 * control is a toggle, so tapping it right after a command would start the video again. A tap is
 * only allowed once a later check shows that the command had no effect.
 */
internal class StudyPauseRetry {
    private var failedChecks = 0
    private var checks = 0

    fun reset() {
        failedChecks = 0
        checks = 0
    }

    fun next(playing: Boolean): StudyPauseStep {
        checks++
        if (!playing) {
            failedChecks = 0
            return StudyPauseStep.NONE
        }
        failedChecks++
        return when {
            failedChecks == 1 -> StudyPauseStep.COMMAND
            failedChecks % 2 == 0 -> StudyPauseStep.PAUSE_BUTTON
            else -> StudyPauseStep.PLAYER_TAP
        }
    }

    // Autoplay normally resumes in the first seconds. Later checks only need to catch headset keys.
    val nextDelayMs: Long get() = if (checks < 8 || failedChecks > 0) 450L else 1_200L

    companion object {
        /** Whether YouTube itself is playing. Another app's sound must not cause a tap in YouTube. */
        fun isPlaying(youtubeSessionPlaying: Boolean, otherSessionPlaying: Boolean, audioActive: Boolean) =
            youtubeSessionPlaying || (audioActive && !otherSessionPlaying)
    }
}
