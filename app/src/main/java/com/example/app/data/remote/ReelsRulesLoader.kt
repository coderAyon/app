package com.example.app.data.remote

import android.os.SystemClock
import com.example.app.service.accessibility.ReelsRules
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** Keeps [ReelsRules.current] up to date: the saved copy at once, then the server a few times a day. */
class ReelsRulesLoader {
    private var savedCopyRead = false
    private var nextTryElapsedMs = 0L

    suspend fun refreshIfDue(isOnline: Boolean) {
        if (!savedCopyRead) {
            savedCopyRead = true
            load(Source.CACHE)
        }
        val now = SystemClock.elapsedRealtime()
        if (!isOnline || now < nextTryElapsedMs) return
        nextTryElapsedMs = now + RETRY_MS
        if (load(Source.SERVER)) nextTryElapsedMs = now + REFRESH_MS
    }

    private suspend fun load(source: Source): Boolean = try {
        val document = withTimeout(TIMEOUT_MS) {
            FirebaseFirestore.getInstance().collection(COLLECTION).document(DOCUMENT).get(source).await()
        }
        // A document that was removed on the server also takes its rules away here.
        ReelsRules.current = ReelsRules.parse(document.data.orEmpty())
        true
    } catch (e: CancellationException) {
        // A timeout is an ordinary failure; a real cancellation has to stop the caller.
        if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
        false
    } catch (_: Exception) {
        // Offline, not saved yet, or not allowed: the rules in use stay.
        false
    }

    private companion object {
        const val COLLECTION = "app_config"
        const val DOCUMENT = "reels_rules"
        const val TIMEOUT_MS = 8_000L
        const val RETRY_MS = 30 * 60_000L
        const val REFRESH_MS = 6 * 3_600_000L
    }
}
