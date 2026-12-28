package com.example.app.domain.model

import android.os.Process
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * The arithmetic of [StudyLanguageModel] with the vector instructions of the phone's processor
 * (src/main/cpp/study_math.cpp). Where the library is missing or gives another answer than Kotlin,
 * [available] is false and the model runs in Kotlin.
 */
internal object StudyMath {
    val available: Boolean by lazy {
        runCatching {
            System.loadLibrary("studymath")
            agreesWithKotlin()
        }.getOrDefault(false)
    }

    external fun multiply(
        weights: ByteBuffer, scales: FloatArray, bias: FloatArray, x: FloatArray, out: FloatArray,
        from: Int, to: Int, first: Int, words: Int
    ): Boolean

    external fun attend(
        q: FloatArray, k: FloatArray, v: FloatArray, out: FloatArray, count: Int, size: Int, heads: Int
    ): Boolean

    external fun norm(x: FloatArray, scale: FloatArray, shift: FloatArray, size: Int): Boolean

    external fun curve(x: FloatArray, table: FloatArray, limit: Float, steps: Int): Boolean

    /** Runs [work] as urgently as drawing the screen, so that a fast core takes it. It is short. */
    inline fun <T> urgently(work: () -> T): T {
        val before = runCatching {
            Process.getThreadPriority(0).also { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY) }
        }.getOrNull()
        try {
            return work()
        } finally {
            if (before != null) runCatching { Process.setThreadPriority(before) }
        }
    }

    /** Small sums with a known answer: every input is a whole number of steps, so nothing is rounded. */
    private fun agreesWithKotlin(): Boolean {
        val from = 32
        val to = 3
        val words = 7
        val weights = ByteBuffer.allocateDirect(from * to)
        for (i in 0 until from * to) weights.put(i, (i * 37 % 256 - 128).toByte())
        val x = FloatArray(words * from) { if (it % from == 0) 127f else (it * 53 % 255 - 127).toFloat() }
        val bias = FloatArray(to) { it.toFloat() }
        val out = FloatArray(words * to)
        if (!multiply(weights, FloatArray(from) { 1f }, bias, x, out, from, to, 0, words)) return false
        for (w in 0 until words) for (j in 0 until to) {
            var sum = 0
            for (i in 0 until from) sum += weights.get(j * from + i) * x[w * from + i].toInt()
            // Dividing by a rounded number may cost the last digit.
            if (abs(out[w * to + j] - (bias[j] + sum)) > 0.5f + abs(sum) * 1e-4f) return false
        }
        return true
    }
}
