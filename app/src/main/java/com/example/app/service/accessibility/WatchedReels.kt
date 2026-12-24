package com.example.app.service.accessibility

/**
 * Remembers the Reels already watched in the full-screen player, so scrolling back up to one (and
 * down again to where the user was) is not counted a second time. Not thread safe.
 */
internal class WatchedReels {
    private enum class Caption { SAME_PAGE, WATCHED, NEW }

    private val watched = ArrayDeque<Set<String>>()
    private var current: Set<String> = emptySet()
    private var currentSinceMs = 0L
    private var packageName = ""

    // Where the player is, and the furthest point reached. Not every app reports an index or an offset.
    private var offset = 0L
    private var furthestOffset = 0L
    private var lastIndex = -1
    private var furthestIndex = -1
    private var wentBack = false
    private var sameMoveUntilMs = 0L

    fun reset() {
        watched.clear()
        current = emptySet()
        currentSinceMs = 0L
        packageName = ""
        restartPosition()
    }

    /** The position starts over in the next player session, but watched Reels stay watched. */
    fun leavePlayer(nowMs: Long) {
        remember(nowMs)
        current = emptySet()
        restartPosition()
    }

    private fun remember(nowMs: Long) {
        if (current.isEmpty() || nowMs - currentSinceMs < WATCHED_AFTER_MS || current in watched) return
        watched.addLast(current)
        if (watched.size > MAX_REMEMBERED) watched.removeFirst()
    }

    private fun restartPosition() {
        offset = 0L
        furthestOffset = 0L
        lastIndex = -1
        furthestIndex = -1
        wentBack = false
        sameMoveUntilMs = 0L
    }

    /** Call for every scroll event of the player, also those that will not be counted. */
    fun onScroll(pkg: String, tokens: Set<String>, toIndex: Int, deltaY: Int, nowMs: Long): Boolean {
        val caption = look(pkg, tokens, nowMs)
        if (toIndex == 0 && furthestIndex >= 2 && lastIndex != 1 && caption == Caption.NEW) restartPosition()
        val indexBack = toIndex >= 0 && toIndex < lastIndex
        val back = if (deltaY != 0) deltaY < 0 else indexBack
        offset += deltaY
        if (toIndex >= 0) lastIndex = toIndex
        if (back && (deltaY <= -MIN_MOVE_PX || indexBack || offset <= furthestOffset - MIN_MOVE_PX)) wentBack = true

        val again = when {
            back -> true
            caption == Caption.WATCHED -> true
            caption == Caption.NEW -> false
            toIndex >= 0 && toIndex < furthestIndex -> true
            toIndex >= 0 && toIndex > furthestIndex && furthestIndex >= 0 -> false
            else -> wentBack && (offset < furthestOffset + MIN_MOVE_PX || nowMs <= sameMoveUntilMs)
        }
        if (again) {
            sameMoveUntilMs = nowMs + SAME_MOVE_MS
        } else {
            // Events can be lost, so a Reel that is certainly new also corrects the position.
            wentBack = false
            furthestOffset = maxOf(offset, furthestOffset)
            offset = furthestOffset
            furthestIndex = maxOf(furthestIndex, toIndex)
        }
        return again
    }

    /** The caption changed without a usable scroll event. */
    fun onContent(pkg: String, tokens: Set<String>, nowMs: Long): Boolean {
        val caption = look(pkg, tokens, nowMs)
        val again = caption == Caption.WATCHED ||
            (caption == Caption.NEW && wentBack && offset < furthestOffset && nowMs <= sameMoveUntilMs)
        if (again) sameMoveUntilMs = nowMs + SAME_MOVE_MS
        if (caption == Caption.WATCHED) wentBack = true
        if (caption == Caption.NEW && !again) wentBack = false
        return again
    }

    private fun look(pkg: String, tokens: Set<String>, nowMs: Long): Caption {
        if (pkg != packageName) {
            reset()
            packageName = pkg
        }
        if (tokens.isEmpty() || tokens == current) return Caption.SAME_PAGE
        // Whatever was already on the previous page is a button or a tab, not this Reel's caption.
        val own = tokens - current
        val result = when {
            own.isEmpty() || current.isEmpty() -> Caption.SAME_PAGE
            watched.any { seen -> own.count { it in seen } * 5 >= own.size * 3 } -> Caption.WATCHED
            else -> Caption.NEW
        }
        remember(nowMs)
        current = tokens
        currentSinceMs = nowMs
        return result
    }

    private companion object {
        const val WATCHED_AFTER_MS = 500L
        const val SAME_MOVE_MS = 1_200L
        const val MIN_MOVE_PX = 24
        const val MAX_REMEMBERED = 120
    }
}
