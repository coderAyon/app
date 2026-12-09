package com.example.app.domain.model

import java.util.Locale

data class PinLockoutState(
    val wrongAttemptsInStage: Int = 0,
    val lockoutStage: Int = 0,
    val lockedUntilEpochMs: Long = 0L,
    val requiresBiometric: Boolean = false
)

sealed class PinPreCheck {
    data object Allowed : PinPreCheck()
    data class Locked(val remainingSeconds: Int, val stage: Int, val message: String) : PinPreCheck()
    data class BiometricRequired(val message: String) : PinPreCheck()
}

data class PinFailureResult(
    val nextState: PinLockoutState,
    val triggeredLockStage: Int,
    val lockedSeconds: Int,
    val requiresBiometric: Boolean,
    val message: String
)

/**
 * Escalating Parent PIN lockout policy:
 * - Stage 0: exceeding 3 wrong attempts (4th failure) locks PIN entry for 1 minute (60s).
 * - Stage 1: failing again after the 1-minute lockout locks PIN entry for 5 minutes (300s).
 * - Stage 2+: failing a 3rd time (after the 5-minute lockout) requires device fingerprint verification.
 */
object PinLockoutPolicy {

    const val MAX_INITIAL_WRONG_ATTEMPTS = 3
    const val FIRST_LOCKOUT_MS = 60_000L
    const val SECOND_LOCKOUT_MS = 300_000L

    fun normalizeLoadedState(state: PinLockoutState, nowEpochMs: Long): PinLockoutState {
        val maxDurationMs = if (state.lockoutStage >= 2) SECOND_LOCKOUT_MS else FIRST_LOCKOUT_MS
        val clampedUntil = if (state.lockedUntilEpochMs > nowEpochMs + maxDurationMs) {
            nowEpochMs + maxDurationMs
        } else {
            state.lockedUntilEpochMs
        }
        return state.copy(lockedUntilEpochMs = clampedUntil)
    }

    fun remainingLockSeconds(state: PinLockoutState, nowEpochMs: Long): Int {
        if (state.requiresBiometric || state.lockedUntilEpochMs <= nowEpochMs) return 0
        return ((state.lockedUntilEpochMs - nowEpochMs + 999L) / 1000L).toInt().coerceAtLeast(1)
    }

    fun checkPreAttempt(state: PinLockoutState, nowEpochMs: Long): PinPreCheck {
        if (state.requiresBiometric) {
            return PinPreCheck.BiometricRequired(
                "Too many failed attempts. Verify your device fingerprint to continue."
            )
        }
        val rem = remainingLockSeconds(state, nowEpochMs)
        if (rem > 0) {
            return PinPreCheck.Locked(
                remainingSeconds = rem,
                stage = state.lockoutStage,
                message = formatLockedMessage(state.lockoutStage, rem)
            )
        }
        return PinPreCheck.Allowed
    }

    fun recordWrongPin(state: PinLockoutState, nowEpochMs: Long): PinFailureResult {
        if (state.requiresBiometric) {
            return PinFailureResult(
                nextState = state,
                triggeredLockStage = 3,
                lockedSeconds = 0,
                requiresBiometric = true,
                message = "Too many failed attempts. Verify your device fingerprint to continue."
            )
        }
        val activeRem = remainingLockSeconds(state, nowEpochMs)
        if (activeRem > 0) {
            return PinFailureResult(
                nextState = state,
                triggeredLockStage = state.lockoutStage,
                lockedSeconds = activeRem,
                requiresBiometric = false,
                message = formatLockedMessage(state.lockoutStage, activeRem)
            )
        }

        return when (state.lockoutStage) {
            0 -> {
                val nextWrong = state.wrongAttemptsInStage + 1
                if (nextWrong > MAX_INITIAL_WRONG_ATTEMPTS) {
                    val lockedSecs = (FIRST_LOCKOUT_MS / 1000L).toInt()
                    val nextState = PinLockoutState(
                        wrongAttemptsInStage = 0,
                        lockoutStage = 1,
                        lockedUntilEpochMs = nowEpochMs + FIRST_LOCKOUT_MS,
                        requiresBiometric = false
                    )
                    PinFailureResult(
                        nextState = nextState,
                        triggeredLockStage = 1,
                        lockedSeconds = lockedSecs,
                        requiresBiometric = false,
                        message = formatLockedMessage(1, lockedSecs)
                    )
                } else {
                    val msg = if (nextWrong == MAX_INITIAL_WRONG_ATTEMPTS) {
                        "Incorrect PIN (Final try before 1 min lock)"
                    } else {
                        "Incorrect 4-digit PIN ($nextWrong/$MAX_INITIAL_WRONG_ATTEMPTS)"
                    }
                    PinFailureResult(
                        nextState = state.copy(wrongAttemptsInStage = nextWrong),
                        triggeredLockStage = 0,
                        lockedSeconds = 0,
                        requiresBiometric = false,
                        message = msg
                    )
                }
            }
            1 -> {
                val lockedSecs = (SECOND_LOCKOUT_MS / 1000L).toInt()
                val nextState = PinLockoutState(
                    wrongAttemptsInStage = 0,
                    lockoutStage = 2,
                    lockedUntilEpochMs = nowEpochMs + SECOND_LOCKOUT_MS,
                    requiresBiometric = false
                )
                PinFailureResult(
                    nextState = nextState,
                    triggeredLockStage = 2,
                    lockedSeconds = lockedSecs,
                    requiresBiometric = false,
                    message = formatLockedMessage(2, lockedSecs)
                )
            }
            else -> {
                val nextState = PinLockoutState(
                    wrongAttemptsInStage = 0,
                    lockoutStage = 3,
                    lockedUntilEpochMs = 0L,
                    requiresBiometric = true
                )
                PinFailureResult(
                    nextState = nextState,
                    triggeredLockStage = 3,
                    lockedSeconds = 0,
                    requiresBiometric = true,
                    message = "3rd lockout reached. Verify device fingerprint to unlock."
                )
            }
        }
    }

    fun reset(): PinLockoutState = PinLockoutState()

    fun formatDurationMmSs(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val mins = safe / 60
        val secs = safe % 60
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }

    fun formatLockedMessage(stage: Int, remainingSeconds: Int): String {
        val clock = formatDurationMmSs(remainingSeconds)
        return if (stage >= 2) {
            "Too many wrong attempts. Locked for 5 min ($clock)"
        } else {
            "Too many wrong attempts. Locked for 1 min ($clock)"
        }
    }
}
