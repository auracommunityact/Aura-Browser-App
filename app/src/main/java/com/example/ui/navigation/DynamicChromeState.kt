package com.example.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Provides the bottom navigation chrome clearance (in [Dp]) so scrollable tabs can pad
 * their list content cleanly above the visible overlay bottom bar without double insets
 * or layout jumps when chrome hides on scroll / keyboard open.
 */
val LocalVeyraBottomChromePadding = compositionLocalOf<Dp> { 0.dp }

/**
 * Shared Google App-style dynamic chrome visibility controller for VEYRA.
 *
 * - Reacts to **actual consumed** vertical scroll deltas via [nestedScrollConnection]
 *   so non-scrollable screens and overscroll bounces never unexpectedly hide chrome.
 * - Uses directional hysteresis thresholds ([hideThresholdPx] vs [showThresholdPx]) to
 *   prevent flickering during jittery or small scrolls.
 * - Gives Android IME (keyboard) visibility the **highest priority**: whenever
 *   [isImeVisible] is `true`, [isBottomBarVisible] is forced `false` while preserving
 *   [isScrollChromeVisible] untouched so closing the keyboard restores the exact prior
 *   scroll-based state.
 */
@Stable
class DynamicChromeState(
    private val hideThresholdPx: Float,
    private val showThresholdPx: Float,
    private val canHideChrome: () -> Boolean = { true }
) {
    var isScrollChromeVisible: Boolean by mutableStateOf(true)
        private set

    var isImeVisible: Boolean by mutableStateOf(false)
        private set

    /** Top app UI visibility driven smoothly by scroll direction. */
    val isTopChromeVisible: Boolean
        get() = isScrollChromeVisible

    /**
     * Bottom navigation bar visibility.
     * Keyboard visibility strictly overrides scroll-based visibility so tabs never
     * appear above or overlap the Android soft keyboard.
     */
    val isBottomBarVisible: Boolean
        get() = !isImeVisible && isScrollChromeVisible

    private var accumulatedDeltaPx: Float = 0f
    private var lastDirection: Int = 0 // -1 = scrolling down (hide), +1 = scrolling up (show)

    fun updateImeVisibility(visible: Boolean) {
        if (isImeVisible != visible) {
            isImeVisible = visible
            // Reset pending scroll momentum across IME transitions to prevent sudden flicks
            accumulatedDeltaPx = 0f
            lastDirection = 0
        }
    }

    fun showChrome() {
        accumulatedDeltaPx = 0f
        lastDirection = 0
        if (!isScrollChromeVisible) {
            isScrollChromeVisible = true
        }
    }

    fun hideChrome() {
        accumulatedDeltaPx = 0f
        lastDirection = 0
        if (isScrollChromeVisible && canHideChrome()) {
            isScrollChromeVisible = false
        }
    }

    /**
     * Processes a consumed vertical scroll delta (in pixels).
     * Negative [consumedY] means content moved upward (user scrolled down).
     * Positive [consumedY] means content moved downward (user scrolled up).
     */
    fun onVerticalScrollConsumed(consumedY: Float) {
        // Do not mutate scroll-based state while the keyboard is open
        if (isImeVisible) return
        if (abs(consumedY) < 0.5f) return

        val direction = if (consumedY < 0f) -1 else 1
        if (direction != lastDirection) {
            lastDirection = direction
            accumulatedDeltaPx = 0f
        }
        accumulatedDeltaPx += abs(consumedY)

        if (direction < 0) {
            if (isScrollChromeVisible && accumulatedDeltaPx >= hideThresholdPx && canHideChrome()) {
                isScrollChromeVisible = false
                accumulatedDeltaPx = 0f
            } else if (!canHideChrome()) {
                accumulatedDeltaPx = 0f
                if (!isScrollChromeVisible) {
                    isScrollChromeVisible = true
                }
            }
        } else {
            if (!isScrollChromeVisible && accumulatedDeltaPx >= showThresholdPx) {
                isScrollChromeVisible = true
                accumulatedDeltaPx = 0f
            }
        }
    }

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            onVerticalScrollConsumed(consumed.y)
            return Offset.Zero
        }
    }
}

@Composable
fun rememberDynamicChromeState(
    hideThreshold: Dp = 28.dp,
    showThreshold: Dp = 18.dp,
    canHideChrome: () -> Boolean = { true }
): DynamicChromeState {
    val density = LocalDensity.current
    val hideThresholdPx = with(density) { hideThreshold.toPx() }
    val showThresholdPx = with(density) { showThreshold.toPx() }
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val imeVisible = imeBottomPx > 0
    val currentCanHide by rememberUpdatedState(canHideChrome)

    val state = remember(hideThresholdPx, showThresholdPx) {
        DynamicChromeState(
            hideThresholdPx = hideThresholdPx,
            showThresholdPx = showThresholdPx,
            canHideChrome = { currentCanHide() }
        )
    }
    state.updateImeVisibility(imeVisible)
    return state
}
