package com.example.app.ui.parent

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomBarScrollVisibilityStateTest {

    @Test
    fun startsVisible() {
        val state = BottomBarScrollVisibilityState(hideThresholdPx = 30f, showThresholdPx = 15f)
        assertTrue(state.isVisible)
    }

    @Test
    fun scrollingUpFingerToReadDownHidesAfterThresholdAndScrollingDownReveals() {
        val state = BottomBarScrollVisibilityState(hideThresholdPx = 30f, showThresholdPx = 15f)

        // Small drag under threshold stays visible
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(0f, -18f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput
        )
        assertTrue(state.isVisible)

        // Crossing threshold hides bottom bar
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(0f, -14f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput
        )
        assertFalse(state.isVisible)

        // Reverse drag reveals bottom bar after show threshold
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(0f, 10f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput
        )
        assertFalse(state.isVisible)

        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(0f, 8f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput
        )
        assertTrue(state.isVisible)
    }

    @Test
    fun horizontalPagerSwipeAndUnscrollablePageNeverHideBottomBar() {
        val state = BottomBarScrollVisibilityState(hideThresholdPx = 30f, showThresholdPx = 15f)

        // Horizontal swipe (e.g., HorizontalPager changing tabs)
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(-120f, -12f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput
        )
        assertTrue(state.isVisible)

        // Unscrollable tab where list consumes 0 vertically despite upward drag
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, -120f),
            source = NestedScrollSource.UserInput
        )
        assertTrue(state.isVisible)
    }

    @Test
    fun pullingDownAtTopOrSwitchingTabRestoresHiddenBottomBar() = runBlocking {
        val state = BottomBarScrollVisibilityState(hideThresholdPx = 24f, showThresholdPx = 12f)
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(0f, -30f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput
        )
        assertFalse(state.isVisible)
        state.nestedScrollConnection.onPostFling(Velocity.Zero, Velocity.Zero)

        // Pull down at top (consumed=0, available.y > 0) brings bar back
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, 16f),
            source = NestedScrollSource.UserInput
        )
        assertTrue(state.isVisible)

        // Hide again, then explicit show() (tab change) restores immediately
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(0f, -30f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput
        )
        assertFalse(state.isVisible)
        state.show()
        assertTrue(state.isVisible)
    }

    @Test
    fun reversingDirectionBeforeThresholdResetsAccumulation() {
        val state = BottomBarScrollVisibilityState(hideThresholdPx = 30f, showThresholdPx = 15f)

        // Partial downward scroll (-20px)
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(0f, -20f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput
        )
        assertTrue(state.isVisible)

        // Slight upward scroll resets negative accumulator
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(0f, 5f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput
        )
        assertTrue(state.isVisible)

        // Another -20px should not cross 30px yet because accumulator reset
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(0f, -20f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput
        )
        assertTrue(state.isVisible)
    }
}
