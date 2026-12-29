package com.example.app.service.accessibility

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Quick flicks recorded on a Galaxy A50: time since the last event, class (F = FrameLayout, R = RecyclerView),
 * from index, to index, offset, delta and the captions on the screen (c1, c2...).
 */
class FastSwipeCountTest {
    private val youtubeNineFlicks = """
        0 F -1 -1 0 0 c0+c1+c2 | 970 F -1 -1 -1235 -1235 - | 131 F -1 -1 -27 1208 c3+c4+c5 | 109 F -1 -1 0 27 c3+c4+c5 |
        830 F -1 -1 -1099 -1099 - | 111 F -1 -1 -28 1071 c6+c7+c8+c9+c10+c11+c12+c13 | 122 F -1 -1 0 28 c6+c7+c8+c9+c10+c11+c12+c13 | 872 F -1 -1 -1127 -1127 - |
        127 F -1 -1 -35 1092 c0+c14+c15 | 117 F -1 -1 0 35 c0+c14+c15 | 880 F -1 -1 -1147 -1147 - | 131 F -1 -1 -47 1100 c16+c17+c18 |
        107 F -1 -1 0 47 c16+c17+c18 | 931 F -1 -1 1089 1089 - | 146 R -1 -1 0 1009 c19+c20+c21 | 114 F -1 -1 0 12 c19+c20+c21 |
        852 F -1 -1 -1119 -1119 - | 137 F -1 -1 -5 1114 c22+c23+c24+c25+c26+c27 | 103 F -1 -1 0 5 c22+c23+c24+c25+c26+c27 | 858 F -1 -1 1079 1079 - |
        151 R -1 -1 0 1021 c28+c29+c30 | 116 F -1 -1 0 10 c28+c29+c30 | 839 F -1 -1 1083 1083 - | 144 R -1 -1 0 1015 c31+c32+c33 |
        105 R -1 -1 0 12 c31+c32+c33 | 842 F -1 -1 1091 1091 - | 138 R -1 -1 0 1007 c34+c35+c36 | 111 R -1 -1 0 12 c34+c35+c36
    """

    private val facebookTenFlicks = """
        0 R 11 12 0 1154 c0+c1+c2+c3+c4+c5+c6+c7+c8+c9+c10 | 129 R 11 12 0 840 c0+c1+c2+c3+c4+c5+c6+c7+c8+c9+c10 | 117 R 12 12 0 14 c0+c1+c2+c3+c4+c5+c6+c7+c8+c9+c10 | 908 R 12 13 0 1044 - |
        120 R 12 13 0 917 - | 118 R 13 13 0 47 - | 856 R 13 14 0 977 c11 | 125 R 13 14 0 1018 c11 |
        118 R 14 14 0 13 c11 | 866 R 14 15 0 1030 c11+c12+c13 | 112 R 14 15 0 927 c11+c12+c13 | 115 R 15 15 0 51 c12+c13 |
        994 R 15 16 0 1097 c12+c13+c14 | 129 R 15 16 0 866 c12+c13+c14 | 114 R 16 16 0 45 c14 | 1090 R 16 17 0 1216 c15 |
        146 R 17 17 0 792 c15 | 1075 R 17 18 0 982 c15+c16+c17+c18+c19 | 120 R 17 18 0 976 c15+c16+c17+c18+c19 | 106 R 18 18 0 50 c16+c17+c18+c19 |
        974 R 18 19 0 1222 c20+c21 | 119 R 18 19 0 773 c20+c21 | 118 R 19 19 0 13 c20+c21 | 1063 R 19 20 0 1132 c20+c21+c22+c23+c24+c25 |
        130 R 19 20 0 861 c20+c21+c22+c23+c24+c25 | 112 R 20 20 0 15 c22+c23+c24+c25 | 911 R 20 21 0 1104 c22+c23+c24+c25 | 128 R 20 21 0 860 - |
        112 R 21 21 0 44 -
    """

    private fun replay(pkg: String, trace: String, childMode: Boolean, readMs: Long = 0): Int {
        val detector = ReelsDetector()
        fun screen(captions: List<String>) = ScreenUiContext(
            viewIds = listOf(when {
                pkg.contains("youtube") -> "$pkg:id/reel_recycler"
                pkg.contains("instagram") -> "$pkg:id/clips_viewer_view_pager"
                else -> "$pkg:id/fb_reels_player"
            }),
            textsAndDescriptions = captions.map { "caption $it" }, classNames = emptyList()
        )
        val events = trace.trim().split("|").map { it.trim().split(Regex("\\s+")) }
        fun captions(event: List<String>) = event[6].split("+").filter { it != "-" }
        var eventTime = 100_000L
        var now = eventTime
        var shown = captions(events.first())
        var counted = 0
        detector.checkContentAdvanceAndShouldCount(pkg, screen(shown), now)
        eventTime += 3_000
        fun settleUntil(end: Long) {
            while (now + 200 < end) {
                now += 200
                if (detector.hasUnsettledScroll() &&
                    detector.settleScroll(screen(shown), now) == ReelsDetector.Settle.COUNT
                ) counted++
            }
        }
        for (event in events) {
            eventTime += event[0].toLong()
            if (event[1] == "C") {
                settleUntil(eventTime)
                now = maxOf(now, eventTime)
                shown = captions(event)
                if (detector.checkContentAdvanceAndShouldCount(pkg, screen(shown), now)) counted++
                continue
            }
            settleUntil(eventTime + readMs)
            now = maxOf(now, eventTime + readMs)
            shown = captions(event)
            val hit = detector.shouldCountReelScroll(
                pkg, screen(shown), if (event[1] == "F") "android.widget.FrameLayout" else "androidx.recyclerview.widget.RecyclerView",
                event[2].toInt(), event[3].toInt(), 0, event[4].toInt(), now,
                scrollDeltaY = event[5].toInt(), requireVerticalMovement = !childMode, eventTimeMs = eventTime
            )
            if (detector.takeOvertakenScroll()) counted++
        }
        settleUntil(now + 6_000)
        return counted
    }

    @Test
    fun everyQuickFlickInShortsIsCounted() {
        for (child in listOf(true, false)) for (read in listOf(0L, 90L, 300L)) {
            assertEquals("child=$child read=$read", 9, replay("com.google.android.youtube", youtubeNineFlicks, child, read))
        }
    }

    @Test
    fun everyQuickFlickInFacebookReelsIsCounted() {
        for (child in listOf(true, false)) for (read in listOf(0L, 90L, 300L)) {
            assertEquals("child=$child read=$read", 10, replay("com.facebook.katana", facebookTenFlicks, child, read))
        }
    }

    private val forward = { from: String, to: String -> "900 F -1 -1 -1000 -1000 - | 110 F -1 -1 -40 960 $to | 110 F -1 -1 0 40 $to" }
    private val back = { from: String, to: String -> "900 F -1 -1 1000 1000 $from | 110 F -1 -1 40 -960 $to | 110 F -1 -1 0 -40 $to" }

    @Test
    fun quickFlicksBackAreNotCountedAndTheWayForwardOnlyOnce() {
        val start = "0 F -1 -1 0 0 a"
        val ahead = listOf(forward("a", "b"), forward("b", "c"), forward("c", "d"))
        val behind = listOf(back("d", "c"), back("c", "b"), back("b", "a"))
        val all = listOf(start) + ahead + behind + ahead + forward("d", "e") + forward("e", "f")
        for (child in listOf(true, false)) {
            assertEquals(3, replay("com.google.android.youtube", (listOf(start) + ahead).joinToString("|"), child))
            assertEquals(5, replay("com.google.android.youtube", all.joinToString("|"), child))
            val unnamed = all.joinToString("|").replace(Regex(" [a-f](?= |\\||$)"), " -")
            assertEquals("without captions", 5, replay("com.google.android.youtube", unnamed, child))
        }
    }

    /** The caption (C) can change before the first scroll event, between the first two, or after them. */
    @Test
    fun aCaptionThatChangesAtAnyMomentCountsTheReelOnce() {
        fun flick(n: Int, captionAt: Int, gap: Int): String {
            val c = "0 C 0 0 0 0 r$n+s$n"
            val steps = mutableListOf("$gap F -1 -1 -1150 -1150 -", "110 F -1 -1 -45 1105 r$n+s$n", "110 F -1 -1 0 45 r$n+s$n")
            if (captionAt == 0) steps[0] = "0 F -1 -1 -1150 -1150 -"
            steps.add(captionAt, if (captionAt == 0) "$gap C 0 0 0 0 r$n+s$n" else c)
            return steps.joinToString("|")
        }
        for (child in listOf(true, false)) for (gap in listOf(700, 1_100, 1_700, 2_600)) for (order in 0..4) {
            val trace = "0 F -1 -1 0 0 r0+s0 |" + (1..8).joinToString("|") { flick(it, if (order == 4) it % 4 else order, gap) }
            assertEquals("child=$child gap=$gap order=$order", 8, replay("com.google.android.youtube", trace, child))
        }
    }

    /** Recorded in Facebook: counted from the first part of its caption, just before the scroll event with the rest. */
    @Test
    fun aCaptionThatLoadsInTwoPartsIsOneReel() {
        for (child in listOf(true, false)) for (gap in listOf(800, 1_500, 2_200)) for (lead in listOf(40, 90, 250)) {
            val trace = "0 R 0 0 0 0 r0+s0 |" + (1..8).joinToString("|") { n ->
                "$gap C 0 0 0 0 p$n+q$n | $lead R ${n - 1} $n 0 1410 r$n+s$n | 170 R $n $n 0 598 r$n+s$n"
            }
            assertEquals("child=$child gap=$gap lead=$lead", 8, replay("com.facebook.katana", trace, child))
        }
    }

    /** Recorded with Shorts in the upper half of a split screen: short pages, and flicks whose turn is never reported. */
    @Test
    fun flicksInSplitScreenAreCounted() {
        val offsets = listOf(416, 453, 423, -336, -141, 376, -47, 436, -158, -150)
        fun trace(captionFirst: Boolean) = "0 F -1 -1 0 0 r0+s0 |" + offsets.withIndex().joinToString("|") { (i, y) ->
            val caption = "r${i + 1}+s${i + 1}"
            (if (captionFirst) "1200 C 0 0 0 0 $caption | 300" else "1500") +
                " F -1 -1 $y $y $caption | 120 F -1 -1 0 ${-y} $caption"
        }
        for (child in listOf(true, false)) for (first in listOf(true, false)) {
            assertEquals("child=$child first=$first", 10, replay("com.google.android.youtube", trace(first), child))
        }
    }

    @Test
    fun twoShortsOfOneChannelAreTwoShorts() {
        fun short(title: String) = ReelsDetector.contentTokens(
            listOf("Go to channel @one", "@one", "Subscribe to @one.", title, "Like this video along with 2 thousand other people")
        )
        assertEquals(setOf("@one", "first title"), short("First title"))
        val watched = WatchedReels()
        watched.onContent("yt", short("First title"), 0L)
        watched.onContent("yt", short("Second title"), 5_000L)
        assertEquals(false, watched.isWatched(short("Third title")))
        assertEquals(true, watched.isWatched(short("First title")))
    }

    @Test
    fun aQuickHalfFlickThatSpringsBackIsNotCounted() {
        val trace = "0 F -1 -1 0 0 a | 900 F -1 -1 -420 -420 a | 110 F -1 -1 -30 390 a | 110 F -1 -1 0 30 a |" +
            "900 F -1 -1 420 420 a | 110 F -1 -1 30 -390 a | 110 F -1 -1 0 -30 a"
        for (child in listOf(true, false)) {
            assertEquals(0, replay("com.google.android.youtube", trace, child))
            assertEquals(1, replay("com.google.android.youtube", trace + "|" + forward("a", "b"), child))
        }
    }

    /** Instagram and TikTok turn pages in a pager that reports the page number, sometimes only once per page. */
    @Test
    fun quickFlicksInAPagerAreCounted() {
        val single = (1..8).joinToString("|") { "700 R $it $it 0 2100 r$it" }
        val three = (1..8).joinToString("|") { "700 R ${it - 1} $it 0 1100 - | 110 R ${it - 1} $it 0 900 r$it | 110 R $it $it 0 100 r$it" }
        for (child in listOf(true, false)) {
            assertEquals(8, replay("com.instagram.android", "0 R 0 0 0 0 r0 | $single", child))
            assertEquals(8, replay("com.instagram.android", "0 R 0 0 0 0 r0 | $three", child))
        }
    }
}
