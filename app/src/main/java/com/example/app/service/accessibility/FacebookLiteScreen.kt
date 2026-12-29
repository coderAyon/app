package com.example.app.service.accessibility

import kotlin.math.abs

/** A box on the screen: all that Facebook Lite tells other apps about its buttons and posts. */
internal data class ScreenBox(val left: Int, val top: Int, val right: Int, val bottom: Int, val clickable: Boolean) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
}

/**
 * Facebook Lite draws its own screens and gives no texts and no view ids. Its Reels player can still be
 * told from the feed: one page fills the whole list, with a column of equal buttons at its right edge.
 */
internal object FacebookLiteScreen {
    const val PACKAGE = "com.facebook.lite"
    const val REELS_ID = "com.facebook.lite:id/fb_reels_player"
    const val FEED_ID = "com.facebook.lite:id/news_feed"

    /** Added when a second list lies over the first one: scrolling it does not turn a page. */
    const val COMMENTS_ID = "com.facebook.lite:id/comment_list"

    private const val MIN_RAIL_BUTTONS = 3
    private const val MIN_FEED_ROWS = 3

    /**
     * [list] is the biggest list on the screen, [rows] its visible rows and [boxes] everything inside them.
     * Null while a page is turning, when it cannot be told.
     */
    fun viewIdFor(list: ScreenBox, rows: List<ScreenBox>, boxes: List<ScreenBox>): String? {
        if (list.width <= 0 || list.height < list.width) return null
        val seen = rows.filter { it.height > 1 && it.width > 1 }
        val page = seen.singleOrNull()
        if (page != null) {
            val fills = page.height >= list.height * 0.95f && page.width >= list.width * 0.95f
            return if (fills && hasButtonRail(list, boxes)) REELS_ID else FEED_ID
        }
        return if (seen.size >= MIN_FEED_ROWS) FEED_ID else null
    }

    fun isListOnTop(list: ScreenBox, other: ScreenBox): Boolean =
        other.top > list.top && other.width >= list.width * 0.9f && other.height >= list.height / 4

    private fun hasButtonRail(list: ScreenBox, boxes: List<ScreenBox>): Boolean {
        val buttons = boxes.filter {
            it.clickable && it.left >= list.left + list.width * 0.8f &&
                it.width in (list.width / 20)..(list.width / 5) && it.height in 1..(list.height / 5) &&
                it.top >= list.top + list.height / 3
        }
        return buttons.any { one ->
            buttons.filter { abs(it.centerX - one.centerX) <= list.width / 100 && abs(it.width - one.width) <= list.width / 100 }
                .distinctBy { it.top }.size >= MIN_RAIL_BUTTONS
        }
    }
}
