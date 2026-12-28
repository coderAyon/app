package com.example.app.service.accessibility

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LatestOnlyTest {
    @Test
    fun aSlowCheckLeavesOnlyOneWaiting() = runBlocking {
        val checks = LatestOnly()
        val slow = CompletableDeferred<Unit>()
        val runs = mutableListOf<Boolean>()
        fun request(tap: Boolean) = launch(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) {
            checks.run(tap) { tapped -> runs += tapped; if (runs.size == 1) slow.await() }
        }
        val jobs = listOf(request(false)) + (1..50).map { request(tap = it == 20) }
        slow.complete(Unit)
        jobs.forEach { it.join() }
        // The tap among the fifty is not lost.
        assertEquals(listOf(false, true), runs)
        request(false).join()
        assertEquals(listOf(false, true, false), runs)
    }

    @Test
    fun aCancelledOrFailedCheckDoesNotBlockTheNext() = runBlocking {
        val checks = LatestOnly()
        val slow = CompletableDeferred<Unit>()
        var runs = 0
        val first = launch(Dispatchers.Unconfined) { checks.run(false) { slow.await() } }
        val waiting = launch(Dispatchers.Unconfined) { checks.run(false) { runs++ } }
        waiting.cancelAndJoin()
        first.cancelAndJoin()
        runCatching { checks.run(false) { error("unreadable screen") } }
        checks.run(false) { runs++ }
        assertEquals(1, runs)
    }
}
