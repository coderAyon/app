package com.example.app.service.accessibility

import com.example.app.domain.model.SocialApp

/** One visible accessibility node, in screen pixels. */
internal data class FeedNode(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val scrollable: Boolean = false,
    val reelView: Boolean = false
)

internal data class FeedReel(val label: String, val details: Set<String>)

/**
 * Finds a Reel that plays inside a normal feed. The full-screen player is [ReelsDetector]'s job.
 * Apps label these cards ("View reel by ..."), so an ordinary photo or video post never matches.
 */
internal object FeedReelFinder {
    private val label = Regex(
        """^(?:(?:view|watch|play|open)\s+)?(?:the\s+)?reels?\s+(?:by|from)\s+\S.*|^.{1,60}['’]s reel\b.*|^.{1,60}\s(?:shared|posted) a reel\b.*|^watch (?:the )?full reel\b.*""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    // "এপ্রিল" also contains "রিল", so the word has to stand on its own.
    private val banglaLabel = Regex("""^.{0,60}(?<![\p{L}\p{M}])রিল(?:টি)?\s*(?:দেখুন|চালান|শেয়ার করেছেন).*""", RegexOption.DOT_MATCHES_ALL)

    /** The label of a card that only says that it is a Reel, not whose. */
    const val UNNAMED = "reel"

    fun isReelLabel(text: String): Boolean {
        val clean = text.trim()
        return clean.length in 6..400 && (label.matches(clean) || banglaLabel.matches(clean))
    }

    internal val markSeparators = Regex("[,·•|\\n]")
    private val marks = setOf("reel", "reels", "facebook reels", "instagram reels", "রিল", "রিলস", "রিলস ভিডিও")

    /** Some cards only carry the word "Reels" next to the author, alone or in one long description. */
    private fun hasReelMark(node: FeedNode, app: SocialApp?): Boolean = node.reelView ||
        ReelsRules.current.isFeedMark(app, node.text) ||
        (node.text.length in 3..400 && node.text.split(markSeparators).any { it.trim().lowercase() in marks })

    /**
     * The card nearest the middle of the screen. Tray thumbnails are too narrow, and a card
     * that is only peeking in at an edge is not being watched yet.
     */
    fun find(nodes: List<FeedNode>, screenWidth: Int, screenHeight: Int, app: SocialApp? = null): FeedReel? {
        if (screenWidth <= 0 || screenHeight <= 0) return null
        fun visibleHeight(n: FeedNode) = minOf(n.bottom, screenHeight) - maxOf(n.top, 0)
        // The feed itself and the layouts around it are large as well, but they are not a card.
        val lists = nodes.filter { it.scrollable && it.bottom - it.top >= screenHeight * 0.4f }
        val cards = nodes.filter {
            lists.none { list -> it.left <= list.left && it.top <= list.top && it.right >= list.right && it.bottom >= list.bottom } &&
            it.right - it.left >= screenWidth * 0.7f && visibleHeight(it) >= screenHeight * 0.28f &&
                it.bottom - it.top <= screenHeight * 0.92f &&
                it.top < screenHeight * 0.55f && it.bottom > screenHeight * 0.45f
        }
        if (cards.isEmpty()) return null
        val named = nodes.filter { isReelLabel(it.text) }
        return pick(nodes, cards, named, screenWidth, screenHeight)
            ?: findMarkedCard(nodes, cards, lists, screenWidth, screenHeight, app)
    }

    private fun findMarkedCard(
        nodes: List<FeedNode>,
        cards: List<FeedNode>,
        lists: List<FeedNode>,
        screenWidth: Int,
        screenHeight: Int,
        app: SocialApp?
    ): FeedReel? {
        // The bottom bar and the top tabs say "Reels" as well. They are outside the list, or lie over its edge.
        val marks = nodes.filter { mark ->
            val y = (mark.top + mark.bottom) / 2
            hasReelMark(mark, app) && mark !in lists && lists.any { y in it.top..it.bottom } &&
                !isInTabBar(mark, nodes, screenWidth) &&
                (mark.reelView || isRealReelMark(mark, nodes, screenWidth, screenHeight))
        }
        if (marks.isEmpty()) return null
        val middle = screenHeight / 2
        val card = cards.filter { card ->
            marks.any { (it.top + it.bottom) / 2 in card.top..card.bottom } && !holdsTray(card, nodes, screenWidth, screenHeight)
        }.minWithOrNull(compareBy({ kotlin.math.abs((it.top + it.bottom) / 2 - middle) }, { it.bottom - it.top })) ?: return null
        return FeedReel(UNNAMED, detailsOf(card, nodes))
    }

    /**
     * Facebook writes "Reel" on every video of the feed, also on adverts and news clips. Only an upright
     * video is one; a square or wide video is an ordinary post, and so is an advert of any shape.
     */
    private fun isRealReelMark(mark: FeedNode, nodes: List<FeedNode>, screenWidth: Int, screenHeight: Int): Boolean {
        val width = mark.right - mark.left
        val height = mark.bottom - mark.top
        // A wide, low line that says nothing but "Reels" is the title of a row of previews.
        if (width < screenWidth * 0.7f) return nodes.none {
            it !== mark && it.text == mark.text && it.right - it.left >= screenWidth * 0.7f &&
                it.left <= mark.left && it.right >= mark.right && it.top <= mark.top && it.bottom >= mark.bottom
        }
        if (height < screenHeight * 0.28f) return mark.text.any { it in ",·•|\n" }
        return height >= width * 1.2f && nodes.none {
            (it.bottom in (mark.top - (screenHeight * 0.2f).toInt())..mark.top && adHeader.containsMatchIn(it.text)) ||
                (it.top in mark.bottom - 8..mark.bottom + (screenHeight * 0.06f).toInt() && adFooter.containsMatchIn(it.text))
        }
    }

    private val adHeader = Regex("^(?:ad|sponsored|hide ad|বিজ্ঞাপন|স্পনসর(?:ড|্ড)?)(?![\\p{L}\\p{M}])", RegexOption.IGNORE_CASE)
    private val adFooter = Regex("^(?:shared link:|install now$|shop now$|learn more$|sign up$|send message$)", RegexOption.IGNORE_CASE)

    /** Tabs stand in one row and are all the same size; the label of a post stands alone. */
    private fun isInTabBar(mark: FeedNode, nodes: List<FeedNode>, screenWidth: Int): Boolean {
        val width = mark.right - mark.left
        if (width > screenWidth * 0.34f) return false
        fun near(a: Int, b: Int) = kotlin.math.abs(a - b) <= 4
        return nodes.filter {
            near(it.top, mark.top) && near(it.bottom, mark.bottom) && near(it.right - it.left, width) && !near(it.left, mark.left)
        }.distinctBy { it.left }.size >= 2
    }

    private fun detailsOf(card: FeedNode, nodes: List<FeedNode>): Set<String> = ReelsDetector.contentTokens(
        nodes.filter { (it.top + it.bottom) / 2 in card.top..card.bottom && !isReelLabel(it.text) }.map { it.text }
    ).filterNotTo(linkedSetOf()) { commonLabel.matches(it) }

    /** Buttons and tabs that every post carries. With them two different Reels would look the same. */
    private val commonLabel = Regex(
        "reels?|react|(?:un)?mute sound|like button.*|comment button.*|share button.*|comment|(?:comment, |view )?[\\d.,]+[km]? comments?|" +
            "save post|hide(?: post| ad)?|unseen story|meta verified account|follow|play current reel.*|(?:.*, )?tab \\d+ of \\d+.*|" +
            "[\\d+]+(?: or more)? new|people you may know|more options for reels|see more options for this post|" +
            "(?:\\S{1,12}|ad|sponsored)?\\s?•?\\s?shared with: \\S+(?: group)?",
        RegexOption.DOT_MATCHES_ALL
    )

    /** Tall pictures side by side are a tray of previews; none of them is being watched. */
    private fun holdsTray(card: FeedNode, nodes: List<FeedNode>, screenWidth: Int, screenHeight: Int): Boolean {
        val previews = nodes.filter {
            it.top >= card.top - 8 && it.bottom <= card.bottom + 8 && it.bottom - it.top >= screenHeight * 0.12f &&
                it.right - it.left in (screenWidth * 0.2f).toInt()..(screenWidth * 0.65f).toInt()
        }
        return previews.any { a -> previews.any { b -> b.left >= a.right - 8 && b.top < a.bottom && b.bottom > a.top } }
    }

    private fun pick(
        nodes: List<FeedNode>,
        cards: List<FeedNode>,
        labels: List<FeedNode>,
        screenWidth: Int,
        screenHeight: Int
    ): FeedReel? {
        fun visibleHeight(n: FeedNode) = minOf(n.bottom, screenHeight) - maxOf(n.top, 0)
        val middle = screenHeight / 2
        val best = labels.filterNot { marker ->
            // Several labels side by side are the thumbnails of a horizontal Reels tray.
            val isThumbnail = marker.right - marker.left < screenWidth * 0.6f && visibleHeight(marker) >= screenHeight * 0.12f
            isThumbnail || labels.any { it.left >= marker.right && it.top < marker.bottom && it.bottom > marker.top } ||
                labels.any { it.right <= marker.left && it.top < marker.bottom && it.bottom > marker.top }
        }.mapNotNull { marker ->
            val markerY = (marker.top + marker.bottom) / 2
            // The label is either on the video or in the header/footer right next to it.
            val reach = (screenHeight * 0.12f).toInt()
            cards.filter { markerY in (it.top - reach)..(it.bottom + reach) }
                .minByOrNull { it.bottom - it.top }?.let { marker to it }
        }.minByOrNull { (_, card) -> kotlin.math.abs((card.top + card.bottom) / 2 - middle) } ?: return null
        val (marker, card) = best
        val name = marker.text.trim().lowercase()
        val details = detailsOf(card, nodes).filterNotTo(linkedSetOf()) { it in name }
        return FeedReel(name.take(160), details)
    }
}

/** Counts each feed Reel once, after it has stayed on screen long enough to be watched. */
internal class FeedReelTracker {
    private class Seen(val label: String, val details: MutableSet<String>)

    private val counted = ArrayDeque<Seen>()
    private var current: Seen? = null
    private var currentPackage = ""
    private var sinceMs = 0L
    private var lastSeenMs = 0L

    enum class Result { NONE, WAIT, COUNT }

    @Synchronized
    fun observe(packageName: String, reel: FeedReel?, nowMs: Long): Result {
        if (packageName != currentPackage) {
            currentPackage = packageName
            counted.clear()
            current = null
        }
        if (reel == null) {
            // Labels can drop out for a frame while the list is being laid out.
            if (nowMs - lastSeenMs > LAYOUT_GAP_MS) current = null
            return Result.NONE
        }
        lastSeenMs = nowMs
        val active = current
        if (active == null || !active.matches(reel)) counted.firstOrNull {
            it.matches(reel) && (it.label != FeedReelFinder.UNNAMED || it.details.isNotEmpty() || reel.details.isEmpty())
        }?.let {
            it.details += reel.details
            current = null
            return Result.NONE
        }
        if (active == null || !active.matches(reel)) {
            current = Seen(reel.label, reel.details.toMutableSet())
            sinceMs = nowMs
            return Result.WAIT
        }
        active.details += reel.details
        // The author and the caption can load later than the video.
        val unknown = active.label == FeedReelFinder.UNNAMED && active.details.isEmpty()
        if (nowMs - sinceMs < if (unknown) UNKNOWN_DWELL_MS else DWELL_MS) return Result.WAIT
        counted.addLast(active)
        if (counted.size > MAX_REMEMBERED) counted.removeFirst()
        current = null
        return Result.COUNT
    }

    @Synchronized
    fun reset() {
        counted.clear()
        current = null
        currentPackage = ""
    }

    // One page can post several Reels in a row, so captions separate them when both are readable.
    private fun Seen.matches(reel: FeedReel) = label == reel.label &&
        (details.isEmpty() || reel.details.isEmpty() ||
            details.count { it in reel.details } * 2 >= minOf(details.size, reel.details.size))

    companion object {
        const val DWELL_MS = 1_000L
        private const val UNKNOWN_DWELL_MS = 3_000L
        private const val LAYOUT_GAP_MS = 400L
        private const val MAX_REMEMBERED = 60
    }
}
