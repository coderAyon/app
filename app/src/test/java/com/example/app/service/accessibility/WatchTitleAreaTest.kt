package com.example.app.service.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTitleAreaTest {
    private val screen = 2340

    @Test
    fun wideVideoHasItsTitleInTheMiddle() {
        assertTrue(isInWatchTitleArea(720, 790, screen, 690))
        assertFalse("a recommended video", isInWatchTitleArea(1_900, 1_960, screen, 690))
    }

    @Test
    fun uprightVideoPushesItsTitleDown() {
        // Measured on a Galaxy A50: the player ends at 1594 and the title starts at 1632.
        assertTrue(isInWatchTitleArea(1_632, 1_690, screen, 1_594))
        assertFalse("text drawn on the video", isInWatchTitleArea(900, 960, screen, 1_594))
        assertFalse("a comment", isInWatchTitleArea(2_000, 2_050, screen, 1_594))
    }

    @Test
    fun actionRowIsFoundByItsShape() {
        // Pixel 9 with YouTube in Bangla: like, dislike, share, download and more in one row.
        assertEquals(1_937, actionRowTop(listOf(1_900, 1_937, 1_937, 1_937, 1_937, 1_937), 2_424, 1_734))
        assertEquals(633, actionRowTop(listOf(633, 633, 633, 633, 633, 759), 1_129, 488))
        // Scrolled down to the recommended videos: one menu button each.
        assertNull(actionRowTop(listOf(700, 830), 2_143, 691))
        assertNull(actionRowTop(listOf(10, 10, 10), 2_143, 0))
    }
}
