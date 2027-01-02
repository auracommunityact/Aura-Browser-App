package com.example.ui.navigation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicChromeStateTest {

    @Test
    fun `initial state shows both top chrome and bottom navigation`() {
        val state = DynamicChromeState(hideThresholdPx = 56f, showThresholdPx = 36f)
        assertTrue(state.isScrollChromeVisible)
        assertTrue(state.isTopChromeVisible)
        assertTrue(state.isBottomBarVisible)
        assertFalse(state.isImeVisible)
    }

    @Test
    fun `small scrolls and zero consumed scroll do not hide chrome`() {
        val state = DynamicChromeState(hideThresholdPx = 60f, showThresholdPx = 36f)
        state.nestedScrollConnection.onPostScroll(Offset(0f, 0f), Offset(0f, -200f), NestedScrollSource.UserInput)
        assertTrue(state.isTopChromeVisible)
        assertTrue(state.isBottomBarVisible)

        state.onVerticalScrollConsumed(-20f)
        state.onVerticalScrollConsumed(-20f)
        assertTrue(state.isTopChromeVisible)
        assertTrue(state.isBottomBarVisible)
    }

    @Test
    fun `scroll down past hide threshold hides top and bottom chrome and scroll up restores them`() {
        val state = DynamicChromeState(hideThresholdPx = 50f, showThresholdPx = 30f)

        state.onVerticalScrollConsumed(-30f)
        state.onVerticalScrollConsumed(-25f) // total 55 >= 50
        assertFalse(state.isTopChromeVisible)
        assertFalse(state.isBottomBarVisible)

        // Small upward jitter stays hidden
        state.onVerticalScrollConsumed(15f)
        assertFalse(state.isTopChromeVisible)
        assertFalse(state.isBottomBarVisible)

        // Continued upward scroll past showThreshold restores both
        state.onVerticalScrollConsumed(20f) // total 35 >= 30
        assertTrue(state.isTopChromeVisible)
        assertTrue(state.isBottomBarVisible)
    }

    @Test
    fun `direction reversal resets accumulated delta to prevent flickering`() {
        val state = DynamicChromeState(hideThresholdPx = 50f, showThresholdPx = 30f)

        state.onVerticalScrollConsumed(-40f)
        state.onVerticalScrollConsumed(5f) // reverses direction -> resets accumulator
        state.onVerticalScrollConsumed(-30f) // only 30 accumulated (< 50)
        assertTrue(state.isTopChromeVisible)
        assertTrue(state.isBottomBarVisible)
    }

    @Test
    fun `canHideChrome false prevents hiding at top of feed`() {
        var canHide = false
        val state = DynamicChromeState(
            hideThresholdPx = 40f,
            showThresholdPx = 24f,
            canHideChrome = { canHide }
        )

        state.onVerticalScrollConsumed(-120f)
        assertTrue(state.isTopChromeVisible)
        assertTrue(state.isBottomBarVisible)

        canHide = true
        state.onVerticalScrollConsumed(-50f)
        assertFalse(state.isTopChromeVisible)
        assertFalse(state.isBottomBarVisible)
    }

    @Test
    fun `keyboard visibility overrides bottom navigation and closing restores prior visible state`() {
        val state = DynamicChromeState(hideThresholdPx = 50f, showThresholdPx = 30f)
        assertTrue(state.isBottomBarVisible)

        state.updateImeVisibility(true)
        assertFalse(state.isBottomBarVisible)
        assertTrue(state.isScrollChromeVisible)

        // Scroll deltas emitted while keyboard is open must not corrupt prior scroll state
        state.onVerticalScrollConsumed(-200f)
        assertTrue(state.isScrollChromeVisible)
        assertFalse(state.isBottomBarVisible)

        state.updateImeVisibility(false)
        assertTrue(state.isBottomBarVisible)
        assertTrue(state.isTopChromeVisible)
    }

    @Test
    fun `closing keyboard does not force bottom navigation visible if user had scrolled down`() {
        val state = DynamicChromeState(hideThresholdPx = 50f, showThresholdPx = 30f)
        state.onVerticalScrollConsumed(-80f)
        assertFalse(state.isScrollChromeVisible)
        assertFalse(state.isBottomBarVisible)

        state.updateImeVisibility(true)
        assertFalse(state.isBottomBarVisible)

        state.updateImeVisibility(false)
        assertFalse(state.isScrollChromeVisible)
        assertFalse(state.isBottomBarVisible)
    }

    @Test
    fun `showChrome restores scroll state on tab switch while still respecting open keyboard`() {
        val state = DynamicChromeState(hideThresholdPx = 50f, showThresholdPx = 30f)
        state.onVerticalScrollConsumed(-80f)
        state.updateImeVisibility(true)

        state.showChrome()
        assertTrue(state.isScrollChromeVisible)
        assertFalse(state.isBottomBarVisible)

        state.updateImeVisibility(false)
        assertTrue(state.isBottomBarVisible)
    }
}
