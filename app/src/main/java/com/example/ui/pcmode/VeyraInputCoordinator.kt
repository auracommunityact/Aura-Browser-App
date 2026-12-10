package com.example.ui.pcmode

import android.view.MotionEvent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.settings.BrowserInputMode
import com.example.settings.PcPointerMode
import com.example.settings.TouchpadSettings

/**
 * Origin tag used by [VeyraInputCoordinator] to prevent duplicate clicks and resolve conflicts
 * between real physical mice, touchscreen events, and the simulated full-screen virtual touchpad.
 */
enum class InputClickSource {
    PHYSICAL_MOUSE,
    VIRTUAL_TOUCHPAD,
    DIRECT_TOUCH
}

/**
 * Snapshot of active routing rules derived deterministically from the user's selected
 * [BrowserInputMode] and Full-Screen Virtual Touchpad activation state.
 *
 * NOTE: VEYRA intentionally implements ZERO floating touchpad panels. Virtual touchpad input
 * operates exclusively through the Full-Screen Virtual Touchpad interface.
 */
data class InputRoutingPolicy(
    val inputMode: BrowserInputMode,
    val usesDesktopRendering: Boolean,
    val showFullScreenVirtualTouchpad: Boolean,
    val hideBrowserChromeForTouchpad: Boolean,
    val showSimulatedVirtualCursor: Boolean,
    val useDirectGeckoNormalizedMapping: Boolean,
    val allowDirectTouchOnWebpage: Boolean,
    val allowNativePinchZoomOnWebpage: Boolean,
    val passPhysicalMouseNatively: Boolean,
    val suppressSystemIme: Boolean
)

/**
 * Unified Four-Mode Input Coordination Controller for VEYRA Browser.
 *
 * Responsibilities:
 * 1. Arbitrates all four modes cleanly without ever auto-switching the user's mode
 *    when a Bluetooth/USB mouse connects or disconnects.
 * 2. Manages **PC Mode – Full-Screen Virtual Touchpad** activation and exit cleanly:
 *    - Activating temporarily hides the browser UI and webpage behind an opaque full-screen
 *      laptop-style touchpad surface without closing, refreshing, or unloading GeckoView.
 *    - Exiting restores the exact previous browser interface and webpage state immediately.
 *    - Zero floating or small touchpad panels exist anywhere in VEYRA.
 * 3. Guarantees that the **simulated browser virtual cursor** is ONLY shown while the Full-Screen
 *    Virtual Touchpad is active — NEVER alongside Android's **native OS mouse pointer** in
 *    [BrowserInputMode.EXTERNAL_MOUSE], nor in [BrowserInputMode.PC_TOUCHSCREEN] or
 *    [BrowserInputMode.TOUCH_MOBILE].
 * 4. Prevents duplicate clicks across physical mouse and virtual touchpad paths (`60ms` cross-source
 *    dedup + `120ms` physical mouse priority window) and cleanly handles `ACTION_CANCEL`.
 */
@Stable
class VeyraInputCoordinator(
    initialInputMode: BrowserInputMode = BrowserInputMode.PC_TOUCHSCREEN,
    initialPointerMode: PcPointerMode = PcPointerMode.NORMAL,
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
     * True while the Full-Screen Virtual Touchpad occupies 100% of the screen, temporarily hiding
     * the browser chrome and webpage underneath while keeping GeckoView live and un-reloaded.
     */
    var isFullScreenTouchpadActive by mutableStateOf(false)
        private set

    private var lastClickTimestampMs: Long = -10_000L
    private var lastClickSource: InputClickSource? = null
    private var lastPhysicalMouseEventMs: Long = -10_000L

    /**
     * Computes the exact deterministic routing policy for the active input mode and
     * Full-Screen Virtual Touchpad activation state.
     */
    fun currentPolicy(): InputRoutingPolicy {
        val fullScreenTouchpadOn = isFullScreenTouchpadActive && inputMode != BrowserInputMode.TOUCH_MOBILE
        if (fullScreenTouchpadOn) {
            return InputRoutingPolicy(
                inputMode = inputMode,
                usesDesktopRendering = true,
                showFullScreenVirtualTouchpad = true,
                hideBrowserChromeForTouchpad = false,
                showSimulatedVirtualCursor = true,
                useDirectGeckoNormalizedMapping = false,
                allowDirectTouchOnWebpage = false,
                allowNativePinchZoomOnWebpage = false,
                passPhysicalMouseNatively = true,
                suppressSystemIme = true
            )
        }

        return when (inputMode) {
            BrowserInputMode.TOUCH_MOBILE -> InputRoutingPolicy(
                inputMode = BrowserInputMode.TOUCH_MOBILE,
                usesDesktopRendering = false,
                showFullScreenVirtualTouchpad = false,
                hideBrowserChromeForTouchpad = false,
                showSimulatedVirtualCursor = false,
                useDirectGeckoNormalizedMapping = false,
                allowDirectTouchOnWebpage = true,
                allowNativePinchZoomOnWebpage = true,
                passPhysicalMouseNatively = true,
                suppressSystemIme = false
            )

            BrowserInputMode.PC_TOUCHSCREEN -> InputRoutingPolicy(
                inputMode = BrowserInputMode.PC_TOUCHSCREEN,
                usesDesktopRendering = true,
                showFullScreenVirtualTouchpad = false,
                hideBrowserChromeForTouchpad = false,
                showSimulatedVirtualCursor = false,
                useDirectGeckoNormalizedMapping = false,
                allowDirectTouchOnWebpage = true,
                allowNativePinchZoomOnWebpage = true,
                passPhysicalMouseNatively = true,
                suppressSystemIme = true
            )

            BrowserInputMode.PC_VIRTUAL_TOUCHPAD -> InputRoutingPolicy(
                inputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
                usesDesktopRendering = true,
                showFullScreenVirtualTouchpad = false,
                hideBrowserChromeForTouchpad = false,
                showSimulatedVirtualCursor = false,
                useDirectGeckoNormalizedMapping = false,
                allowDirectTouchOnWebpage = true,
                allowNativePinchZoomOnWebpage = true,
                passPhysicalMouseNatively = true,
                suppressSystemIme = true
            )

            BrowserInputMode.EXTERNAL_MOUSE -> InputRoutingPolicy(
                inputMode = BrowserInputMode.EXTERNAL_MOUSE,
                usesDesktopRendering = true,
                showFullScreenVirtualTouchpad = false,
                hideBrowserChromeForTouchpad = false,
                showSimulatedVirtualCursor = false,
                useDirectGeckoNormalizedMapping = false,
                allowDirectTouchOnWebpage = true,
                allowNativePinchZoomOnWebpage = true,
                passPhysicalMouseNatively = true,
                suppressSystemIme = true
            )
        }
    }

    /**
     * Synchronizes persisted preferences into the coordinator.
     * Switching to a non-virtual-touchpad mode cleanly exits the Full-Screen Virtual Touchpad.
     */
    fun syncFromPreferences(
        newInputMode: BrowserInputMode,
        newPointerMode: PcPointerMode,
        newTouchpadSettings: TouchpadSettings
    ) {
        val modeChanged = newInputMode != inputMode
        if (modeChanged) {
            inputMode = newInputMode
        }
        if (legacyPointerMode != newPointerMode) {
            legacyPointerMode = newPointerMode
        }
        val sanitized = newTouchpadSettings.sanitized()
        if (touchpadSettings != sanitized) {
            touchpadSettings = sanitized
        }
        if (modeChanged && newInputMode != BrowserInputMode.PC_VIRTUAL_TOUCHPAD && isFullScreenTouchpadActive) {
            isFullScreenTouchpadActive = false
        }
    }

    /**
     * Updates detected USB/Bluetooth hardware mice.
     * STRICT RULE: NEVER auto-switches [inputMode] when a mouse connects or disconnects!
     */
    fun syncConnectedMice(devices: List<ConnectedExternalMouse>) {
        if (connectedExternalMice != devices) {
            connectedExternalMice = devices
        }
    }

    /**
     * Activates the Full-Screen Virtual Touchpad (hiding browser UI without reloading the page).
     */
    fun activateFullScreenTouchpad() {
        if (inputMode != BrowserInputMode.TOUCH_MOBILE) {
            isFullScreenTouchpadActive = true
        }
    }

    /**
     * Exits the Full-Screen Virtual Touchpad, immediately restoring the exact previous browser
     * interface, tabs, scroll position, and webpage state without reloading.
     */
    fun exitFullScreenTouchpad() {
        isFullScreenTouchpadActive = false
    }

    /**
     * Toggles the Full-Screen Virtual Touchpad from the PC Mode toolbar Touchpad icon.
     */
    fun toggleFullScreenTouchpad() {
        if (isFullScreenTouchpadActive) {
            exitFullScreenTouchpad()
        } else {
            activateFullScreenTouchpad()
        }
    }

    /**
     * Records a live physical USB/Bluetooth mouse event so the coordinator can prevent simultaneous
     * virtual cursor / accidental touch conflicts while preserving 100% native OS mouse delivery.
     */
    fun onPhysicalMouseEventObserved(nowMs: Long) {
        lastPhysicalMouseEventMs = nowMs
    }

    /**
     * Returns `true` when [event] should pass natively to GeckoView (always `true` for real
     * physical USB/Bluetooth mice and direct touch browsing; `false` only if raw touch would
     * leak while an active full-screen touchpad owns the screen).
     */
    fun shouldPassMotionEventNativelyToGecko(event: MotionEvent, nowMs: Long): Boolean {
        if (SyntheticPointerDispatch.isActive) return true
        if (ExternalMouseDetector.isPhysicalMouseMotionEvent(event)) {
            onPhysicalMouseEventObserved(nowMs)
            return true
        }
        return !currentPolicy().showFullScreenVirtualTouchpad
    }

    /**
     * Duplicate-click & cross-source conflict guard:
     * - Prevents double firing if two different click paths emit within [CLICK_DEDUP_WINDOW_MS].
     * - Suppresses accidental virtual touchpad clicks immediately while a real physical mouse is
     *   actively emitting events (`< 120ms`).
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
     * Cleanly cancels active virtual touchpad drags/scrolls on `ACTION_CANCEL` or mode exit so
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

    companion object {
        const val CLICK_DEDUP_WINDOW_MS = 60L
        const val PHYSICAL_MOUSE_PRIORITY_WINDOW_MS = 120L
    }
}
