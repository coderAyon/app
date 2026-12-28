package com.example.app.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

/** Screen size in the same pixels as the node bounds of other apps. */
internal data class ScreenSize(val width: Int, val height: Int) {
    companion object {
        /**
         * Samsung can run an app at a reduced scale (810 instead of 1080 pixels wide on an A50).
         * Every size the app asks for is then smaller than the positions reported for other apps,
         * and captions near the bottom look as if they were off the screen.
         */
        fun of(service: AccessibilityService): ScreenSize {
            val metrics = service.resources.displayMetrics
            val panel = runCatching {
                val mode = (service.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager)
                    .getDisplay(Display.DEFAULT_DISPLAY).mode
                minOf(mode.physicalWidth, mode.physicalHeight)
            }.getOrDefault(0)
            val short = minOf(metrics.widthPixels, metrics.heightPixels)
            // The usual case: nothing to correct, and no need to look at the windows.
            val windows = if (panel < short * MIN_SCALE) emptyList() else runCatching {
                val bounds = Rect()
                service.windows.map { window ->
                    window.getBoundsInScreen(bounds)
                    minOf(bounds.width(), bounds.height())
                }
            }.getOrDefault(emptyList())
            return resolve(metrics.widthPixels, metrics.heightPixels, panel, windows)
        }

        /**
         * [panel] is the shorter side of the display itself. It alone proves nothing, as the user can
         * choose a lower resolution, so a window of another app must really be that large.
         */
        fun resolve(width: Int, height: Int, panel: Int, windowShortSides: List<Int>): ScreenSize {
            val w = width.coerceAtLeast(1)
            val h = height.coerceAtLeast(1)
            val short = minOf(w, h)
            // With a lower resolution chosen, the other apps' windows are smaller than the display too.
            val largest = windowShortSides.filter { it < panel || near(it, panel) }.maxOrNull() ?: 0
            val scale = largest.toFloat() / short
            val reduced = scale in MIN_SCALE..4f && windowShortSides.none { near(it, short) }
            return if (reduced) ScreenSize((w * scale).roundToInt(), (h * scale).roundToInt()) else ScreenSize(w, h)
        }

        private const val MIN_SCALE = 1.12f
        private fun near(a: Int, b: Int) = abs(a - b) <= b * 0.02f
    }
}
