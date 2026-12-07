package com.example.app.domain.model

object WellbeingScorer {

    fun computeScore(
        dailyReelsCount: Int,
        reelsLimit: Int,
        totalScreenTimeMs: Long,
        doomscrollBurstsToday: Int = 0
    ): Int {
        var score = 100f
        val safeLimit = reelsLimit.coerceAtLeast(1)
        val reelsRatio = dailyReelsCount.coerceAtLeast(0).toFloat() / safeLimit.toFloat()

        // Up to -45 points as child consumes/exceeds daily Reels allowance
        val reelsPenalty = (reelsRatio * 40f).coerceAtMost(45f)
        score -= reelsPenalty

        // Screen time above 90 minutes incurs gradual penalty up to -30 points
        val screenMinutes = (totalScreenTimeMs.coerceAtLeast(0L) / 60_000f)
        if (screenMinutes > 90f) {
            val excessHours = (screenMinutes - 90f) / 60f
            val timePenalty = (excessHours * 8f).coerceAtMost(30f)
            score -= timePenalty
        }

        // Each binge/doomscrolling burst deducts 10 points (up to -20)
        val burstPenalty = (doomscrollBurstsToday.coerceAtLeast(0) * 10f).coerceAtMost(20f)
        score -= burstPenalty

        return score.toInt().coerceIn(0, 100)
    }

    fun statusLabel(score: Int): String {
        return when {
            score >= 85 -> "Great"
            score >= 65 -> "Balanced"
            score >= 45 -> "Caution"
            else -> "High Risk"
        }
    }
}
