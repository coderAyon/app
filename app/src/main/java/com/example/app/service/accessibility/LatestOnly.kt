package com.example.app.service.accessibility

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Runs one check at a time and keeps at most one waiting. Every check reads the screen when it
 * starts, so a waiting one already covers all requests made until then. Queueing each of them let
 * the checks fall a minute behind whenever YouTube was slow to answer.
 */
internal class LatestOnly {
    private val running = Mutex()
    private val waiting = AtomicBoolean()
    private val tapped = AtomicBoolean()

    suspend fun run(fromTap: Boolean, check: suspend (fromTap: Boolean) -> Unit) {
        if (fromTap) tapped.set(true)
        if (!waiting.compareAndSet(false, true)) return
        var started = false
        try {
            running.withLock {
                started = true
                waiting.set(false)
                check(tapped.getAndSet(false))
            }
        } finally {
            // Cancelled before its turn: the next request must be able to wait.
            if (!started) waiting.set(false)
        }
    }
}
