package com.example.app.service.accessibility

/** Below this share of the screen the player is a square or upright video. */
private const val TALL_PLAYER = 0.60f

/**
 * Whether a line at [top]..[bottom] sits where the watch page shows the title of the playing video.
 * A square or upright video pushes the title far down, so there the player's lower edge decides.
 */
internal fun isInWatchTitleArea(top: Int, bottom: Int, screenHeight: Int, playerBottom: Int): Boolean {
    if (playerBottom > screenHeight * TALL_PLAYER) {
        return top >= playerBottom - screenHeight * 0.02f &&
            top <= playerBottom + screenHeight * 0.12f &&
            bottom <= screenHeight * 0.96f
    }
    return top >= (screenHeight * 0.20f).toInt() && top <= (screenHeight * 0.68f).toInt() &&
        bottom <= (screenHeight * 0.76f).toInt()
}

/**
 * Top of the row with like, dislike, share and so on, or null. Recognised by its shape, three or more
 * small labels side by side under the player, because the labels differ in every language of YouTube.
 * Recommended videos have a single button each. [smallLabels] holds the top edge of every small label.
 */
internal fun actionRowTop(smallLabels: List<Int>, screenHeight: Int, playerBottom: Int): Int? {
    if (playerBottom <= 0) return null
    val reach = playerBottom + (screenHeight * 0.02f).toInt()..playerBottom + (screenHeight * 0.20f).toInt()
    return smallLabels.filter { it in reach }.groupingBy { it }.eachCount().filterValues { it >= 3 }.keys.minOrNull()
}
