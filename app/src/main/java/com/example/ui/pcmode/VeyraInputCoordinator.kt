package com.example.ui.pcmode

import android.view.MotionEvent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.example.settings.BrowserInputMode
import com.example.settings.PcPointerMode
import com.example.settings.TouchpadSettings

/**
 * Origin tag used by [VeyraInputCoordinator] to prevent duplicate clicks and resolve conflicts
 * between real physical mice, touchscreen events, and the simulated virtual touchpad cursor.
 */
enum class InputClickSource {
    PHYSICAL_MOUSE,
    VIRTUAL_TOUCHPAD,
    DIRECT_TOUCH
}

/**
 * Snapshot of active routing rules derived deterministically from the user's selected
 * [BrowserInputMode], optional legacy [PcPointerMode], and floating touchpad panel state.
 */
data class InputRoutingPolicy(
    val inputMode: BrowserInputMode,
    val usesDesktopRendering: Boolean,
    val showSimulatedVirtualCursor: Boolean,
    val showFloatingTouchpadPanel: Boolean,
    val interceptFullscreenTouchAsTouchpad: Boolean,
    val allowDirectTouchOnWebpage: Boolean,
    val allowNativePinchZoomOnWebpage: Boolean,
    val passPhysicalMouseNatively: Boolean,
    val suppressSystemIme: Boolean
)

/**
 * Unified Four-Mode Input Coordination Controller for VEYRA Browser.
 *
 * Responsibilities:
 * 1. Arbitrates all four modes cleanly without ever unexpectedly auto-switching the user's mode
 *    when a Bluetooth/USB mouse connects or disconnects.
 * 2. Guarantees that the **simulated browser virtual cursor** is NEVER shown alongside Android's
 *    **native OS mouse pointer** in [BrowserInputMode.EXTERNAL_MOUSE] or [BrowserInputMode.PC_TOUCHSCREEN]
 *    or [BrowserInputMode.TOUCH_MOBILE].
 * 3. Prevents duplicate click events within a tight dedup window (`60ms`) across physical mouse
 *    and virtual touchpad dispatches.
 * 4. Ensures floating virtual touchpad interactions consume touches cleanly without scrolling the
 *    webpage underneath, while direct webpage touch in [BrowserInputMode.PC_TOUCHSCREEN] and
 *    [BrowserInputMode.TOUCH_MOBILE] remains 100% native (never converted into virtual mouse events).
 * 5. Handles pointer cancellation (`ACTION_CANCEL`) and display rotation / viewport resize cleanly.
 */
@Stable
class VeyraInputCoordinator(
    initialInputMode: BrowserInputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
    initialPointerMode: PcPointerMode = PcPointerMode.CLASSIC,
    initialTouchpadSettings: TouchpadSettings = TouchpadSettings()
) {
    var inputMode by mutableStateOf(initialInputMode)
        private set

    var legacyPointerMode by mutableStateOf(initialPointerMode)
        private set

    var touchpadSettings by mutableStateOf(initialTouchpadSettings.sanitized())
        private set

    var connectedExternalMice by mutableStateOf<List<ConnectedExternalMouse>>(emptyList())
        private set

    val hasConnectedExternalMouse: Boolean
        get() = connectedExternalMice.isNotEmpty()

    /**
     * Floating Virtual Touchpad panel visibility & minimized pill state (Mode 3).
     * When minimized, the user can restore the touchpad in 1 tap from the mini pill or toolbar icon.
     */
    var isTouchpadPanelOpen by mutableStateOf(initialInputMode == BrowserInputMode.PC_VIRTUAL_TOUCHPAD)
        private set

    var isTouchpadPanelMinimized by mutableStateOf(false)
        private set

    private var lastClickTimestampMs: Long = -10_000L
    private var lastClickSource: InputClickSource? = null
    private var lastPhysicalMouseEventMs: Long = -10_000L

    /**
     * Computes the exact deterministic routing policy for the active input mode.
     */
    fun currentPolicy(): InputRoutingPolicy {
        val isAdvanceFullscreen = inputMode == BrowserInputMode.PC_VIRTUAL_TOUCHPAD &&
            legacyPointerMode == PcPointerMode.ADVANCE &&
            !isTouchpadPanelOpen
        return when (inputMode) {
            BrowserInputMode.TOUCH_MOBILE -> InputRoutingPolicy(
                inputMode = BrowserInputMode.TOUCH_MOBILE,
                usesDesktopRendering = false,
                showSimulatedVirtualCursor = false,
                showFloatingTouchpadPanel = false,
                interceptFullscreenTouchAsTouchpad = false,
                allowDirectTouchOnWebpage = true,
                allowNativePinchZoomOnWebpage = true,
                passPhysicalMouseNatively = true,
                suppressSystemIme = false
            )

            BrowserInputMode.PC_TOUCHSCREEN -> InputRoutingPolicy(
                inputMode = BrowserInputMode.PC_TOUCHSCREEN,
                usesDesktopRendering = true,
                showSimulatedVirtualCursor = false,
                showFloatingTouchpadPanel = false,
                interceptFullscreenTouchAsTouchpad = false,
                allowDirectTouchOnWebpage = true,
                allowNativePinchZoomOnWebpage = true,
                passPhysicalMouseNatively = true,
                suppressSystemIme = true
            )

            BrowserInputMode.PC_VIRTUAL_TOUCHPAD -> InputRoutingPolicy(
                inputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
                usesDesktopRendering = true,
                showSimulatedVirtualCursor = isTouchpadPanelOpen || isAdvanceFullscreen || isTouchpadPanelMinimized,
                showFloatingTouchpadPanel = isTouchpadPanelOpen,
                interceptFullscreenTouchAsTouchpad = isAdvanceFullscreen,
                allowDirectTouchOnWebpage = !isAdvanceFullscreen,
                allowNativePinchZoomOnWebpage = !isAdvanceFullscreen,
                passPhysicalMouseNatively = true,
                suppressSystemIme = true
            )

            BrowserInputMode.EXTERNAL_MOUSE -> InputRoutingPolicy(
                inputMode = BrowserInputMode.EXTERNAL_MOUSE,
                usesDesktopRendering = true,
                showSimulatedVirtualCursor = false,
                showFloatingTouchpadPanel = false,
                interceptFullscreenTouchAsTouchpad = false,
                allowDirectTouchOnWebpage = true,
                allowNativePinchZoomOnWebpage = true,
                passPhysicalMouseNatively = true,
                suppressSystemIme = true
            )
        }
    }

    /**
     * Synchronizes persisted preferences into the coordinator without losing user-chosen minimize state
     * unless the input mode actually changed.
     */
    fun syncFromPreferences(
        newInputMode: BrowserInputMode,
        newPointerMode: PcPointerMode,
        newTouchpadSettings: TouchpadSettings
    ) {
        val modeChanged = newInputMode != inputMode
        inputMode = newInputMode
        legacyPointerMode = newPointerMode
        touchpadSettings = newTouchpadSettings.sanitized()
        if (modeChanged) {
            when (newInputMode) {
                BrowserInputMode.PC_VIRTUAL_TOUCHPAD -> {
                    isTouchpadPanelOpen = (newPointerMode != PcPointerMode.ADVANCE)
                    isTouchpadPanelMinimized = false
                }
                else -> {
                    isTouchpadPanelOpen = false
                    isTouchpadPanelMinimized = false
                }
            }
        } else if (newInputMode == BrowserInputMode.PC_VIRTUAL_TOUCHPAD &&
            newPointerMode == PcPointerMode.CLASSIC &&
            !isTouchpadPanelOpen &&
            !isTouchpadPanelMinimized
        ) {
            isTouchpadPanelOpen = true
        }
    }

    /**
     * Updates detected USB/Bluetooth hardware mice.
     * STRICT RULE: NEVER auto-switches [inputMode] when a mouse connects or disconnects!
     */
    fun syncConnectedMice(devices: List<ConnectedExternalMouse>) {
        connectedExternalMice = devices
    }

    /**
     * Toggles the floating Virtual Touchpad panel from the PC Mode toolbar icon:
     * - If currently minimized -> restores full panel immediately.
     * - If currently visible -> minimizes to compact restore pill so user keeps cursor & fast toggle.
     * - If hidden -> opens full floating touchpad panel.
     */
    fun toggleTouchpadPanelFromToolbar() {
        when {
            isTouchpadPanelMinimized -> {
                isTouchpadPanelOpen = true
                isTouchpadPanelMinimized = false
            }
            isTouchpadPanelOpen -> {
                isTouchpadPanelOpen = false
                isTouchpadPanelMinimized = true
            }
            else -> {
                isTouchpadPanelOpen = true
                isTouchpadPanelMinimized = false
            }
        }
    }

    fun minimizeTouchpadPanel() {
        isTouchpadPanelOpen = false
        isTouchpadPanelMinimized = true
    }

    fun restoreTouchpadPanel() {
        isTouchpadPanelOpen = true
        isTouchpadPanelMinimized = false
    }

    fun closeTouchpadPanel() {
        isTouchpadPanelOpen = false
        isTouchpadPanelMinimized = false
    }

    /**
     * Records a live physical USB/Bluetooth mouse event so the coordinator can prevent simultaneous
     * virtual cursor / accidental touch conflicts while preserving 100% native OS mouse delivery.
     */
    fun onPhysicalMouseEventObserved(nowMs: Long) {
        lastPhysicalMouseEventMs = nowMs
    }

    /**
     * Returns `true` when [event] is a real physical hardware mouse event that MUST pass directly
     * to Android & GeckoView natively without interception or synthetic cursor conversion.
     */
    fun shouldPassMotionEventNativelyToGecko(event: MotionEvent, nowMs: Long): Boolean {
        if (SyntheticPointerDispatch.isActive) return true
        if (ExternalMouseDetector.isPhysicalMouseMotionEvent(event)) {
            onPhysicalMouseEventObserved(nowMs)
            return true
        }
        val policy = currentPolicy()
        return !policy.interceptFullscreenTouchAsTouchpad
    }

    /**
     * Duplicate-click & cross-source conflict guard:
     * - Prevents double firing if two different click paths emit within [CLICK_DEDUP_WINDOW_MS].
     * - Suppresses accidental virtual touchpad clicks immediately while a real physical mouse is
     *   actively clicking (`< 120ms`).
     */
    fun shouldAcceptClick(source: InputClickSource, nowMs: Long): Boolean {
        if (source == InputClickSource.VIRTUAL_TOUCHPAD &&
            (nowMs - lastPhysicalMouseEventMs) in 0L..PHYSICAL_MOUSE_PRIORITY_WINDOW_MS
        ) {
            return false
        }
        val elapsed = nowMs - lastClickTimestampMs
        if (lastClickSource != null && lastClickSource != source && elapsed in 0L..CLICK_DEDUP_WINDOW_MS) {
            return false
        }
        lastClickTimestampMs = nowMs
        lastClickSource = source
        return true
    }

    /**
     * Cleanly cancels active virtual touchpad drags/scrolls on `ACTION_CANCEL` or mode change so
     * buttons never remain stuck down.
     */
    fun handlePointerCancel(
        cursorEngine: CursorEngineController,
        recognizers: List<TouchpadGestureRecognizer> = emptyList()
    ) {
        recognizers.forEach { it.reset() }
        cursorEngine.cancelDrag()
        cursorEngine.endContinuousScroll()
    }

    /**
     * Re-clamps cursor position and returns a safely clamped floating touchpad panel offset on
     * screen rotation or multi-window display size changes.
     */
    fun clampPanelOffsetForViewport(
        currentOffset: Offset,
        panelWidthPx: Float,
        panelHeightPx: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        marginPx: Float
    ): Offset {
        val maxLeft = -(viewportWidthPx - panelWidthPx - marginPx * 2f).coerceAtLeast(0f)
        val maxUp = -(viewportHeightPx - panelHeightPx - marginPx * 2f).coerceAtLeast(0f)
        return Offset(
            x = currentOffset.x.coerceIn(maxLeft, 0f),
            y = currentOffset.y.coerceIn(maxUp, 0f)
        )
    }

    companion object {
        const val CLICK_DEDUP_WINDOW_MS = 60L
        const val PHYSICAL_MOUSE_PRIORITY_WINDOW_MS = 120L
    }
}
