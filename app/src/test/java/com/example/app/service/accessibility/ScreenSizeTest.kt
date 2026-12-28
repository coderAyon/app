package com.example.app.service.accessibility

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenSizeTest {
    @Test
    fun reducedScaleIsUndone() {
        assertEquals(ScreenSize(1080, 2143), ScreenSize.resolve(810, 1607, 1080, listOf(83, 1080)))
        assertEquals(ScreenSize(2143, 1080), ScreenSize.resolve(1607, 810, 1080, listOf(83, 1080, 1440)))
    }

    @Test
    fun ordinaryPhonesAreUnchanged() {
        assertEquals(ScreenSize(1080, 2142), ScreenSize.resolve(1080, 2142, 1080, listOf(83, 1080)))
        // A 1440 pixel display that the user set to 1080.
        assertEquals(ScreenSize(1080, 2142), ScreenSize.resolve(1080, 2142, 1440, listOf(83, 1080)))
        assertEquals(ScreenSize(1280, 752), ScreenSize.resolve(1280, 752, 800, listOf(800)))
        assertEquals(ScreenSize(1080, 2142), ScreenSize.resolve(1080, 2142, 0, emptyList()))
    }

    @Test
    fun lowerResolutionTogetherWithReducedScale() {
        // Measured on a Galaxy A50 set to 720x1280: the service sees 405x635.
        val size = ScreenSize.resolve(405, 635, 1080, listOf(55, 96, 83, 720))
        assertEquals(720, size.width)
        assertEquals(1129, size.height)
    }
}
