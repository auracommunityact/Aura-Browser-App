package com.example.ui.pcmode

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.geometry.Offset
import org.mozilla.geckoview.GeckoView

/**
 * Re-entrancy guard ensuring synthetic clicks/scrolls dispatched through the root [View]
 * bypass the full-screen Advance touchpad / Classic touch interceptors cleanly while real
 * user finger touches are intercepted.
 */
object SyntheticPointerDispatch {
    @Volatile
    var isActive: Boolean = false
        internal set
}

/**
 * Global Hover, Click, and Scroll Engine for VEYRA PC Mode:
 * - Translates virtual arrow coordinates `(cursorX, cursorY)` in desktop-root space to window/view
 *   coordinates across ALL Compose UI (Top System Panel, Left Dock, Browser Tabs, Address Bar,
 *   Menus, Context Menu) AND the live [GeckoView] web rendering frame.
 * - Dispatches `ACTION_HOVER_MOVE` (`InputDevice.SOURCE_MOUSE`) on cursor motion for hover states.
 * - Dispatches full `ACTION_DOWN` -> `ACTION_UP` click events + focus handling via the root [View]
 *   (Android equivalent of `elementFromPoint(cursorX, cursorY)` -> `mousedown/mouseup/click/focus`).
 */
object PcModeInputEngine {

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun toViewLocalCoords(
        targetView: View,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ): Offset? {
        if (targetView.width <= 0 || targetView.height <= 0) return null
        val viewLoc = IntArray(2)
        targetView.getLocationInWindow(viewLoc)
        val localX = (rootWindowPos.x + cursorRootPx.x) - viewLoc[0]
        val localY = (rootWindowPos.y + cursorRootPx.y) - viewLoc[1]
        if (localX < 0f || localY < 0f || localX > targetView.width || localY > targetView.height) {
            return null
        }
        return Offset(localX, localY)
    }

    /**
     * Dispatches synthetic mouse hover (`ACTION_HOVER_MOVE`) globally to the root window
     * and to [geckoView] when the pointer tip is over the web frame.
     */
    fun dispatchHoverAt(
        rootView: View?,
        geckoView: GeckoView?,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ) {
        val now = SystemClock.uptimeMillis()
        if (rootView != null) {
            val local = toViewLocalCoords(rootView, rootWindowPos, cursorRootPx)
            if (local != null) {
                dispatchMouseHoverToView(rootView, local, now)
            }
        }
        if (geckoView != null) {
            val gvLocal = toViewLocalCoords(geckoView, rootWindowPos, cursorRootPx)
            if (gvLocal != null) {
                dispatchMouseHoverToView(geckoView, gvLocal, now)
            }
        }
    }

    private fun dispatchMouseHoverToView(view: View, local: Offset, eventTime: Long) {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_MOUSE
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = local.x
                y = local.y
                pressure = 0f
                size = 1f
            }
        )
        val hover = MotionEvent.obtain(
            eventTime,
            eventTime,
            MotionEvent.ACTION_HOVER_MOVE,
            1,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        runCatching { view.dispatchGenericMotionEvent(hover) }
        hover.recycle()
    }

    /**
     * Performs a synthetic Left-Click (`ACTION_DOWN` -> `ACTION_UP`) at the arrow tip
     * `(cursorX, cursorY)` across the root Compose + AndroidView hierarchy.
     */
    fun dispatchLeftClickAt(
        rootView: View?,
        geckoView: GeckoView?,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ): Boolean {
        val target = rootView ?: geckoView ?: return false
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx) ?: return false

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            local.x,
            local.y,
            0
        )
        var dispatched = false
        try {
            SyntheticPointerDispatch.isActive = true
            dispatched = runCatching { target.dispatchTouchEvent(down) }.getOrDefault(false)
        } finally {
            SyntheticPointerDispatch.isActive = false
            down.recycle()
        }

        mainHandler.postDelayed({
            val upTime = SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(
                downTime,
                upTime,
                MotionEvent.ACTION_UP,
                local.x,
                local.y,
                0
            )
            try {
                SyntheticPointerDispatch.isActive = true
                runCatching { target.dispatchTouchEvent(up) }
            } finally {
                SyntheticPointerDispatch.isActive = false
                up.recycle()
            }
            if (geckoView != null && toViewLocalCoords(geckoView, rootWindowPos, cursorRootPx) != null) {
                runCatching { geckoView.requestFocus() }
            }
        }, 26L)

        return dispatched
    }

    /**
     * Dispatches mouse wheel scroll (`ACTION_SCROLL`) at `(cursorX, cursorY)` for Classic
     * Scroll Up/Down buttons, with a touch-drag scroll fallback when needed.
     */
    fun dispatchWheelScrollAt(
        rootView: View?,
        geckoView: GeckoView?,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        verticalScrollUnits: Float
    ): Boolean {
        val gv = geckoView
        val gvLocal = gv?.let { toViewLocalCoords(it, rootWindowPos, cursorRootPx) }
        if (gv != null && gvLocal != null) {
            val now = SystemClock.uptimeMillis()
            val props = arrayOf(
                MotionEvent.PointerProperties().apply {
                    id = 0
                    toolType = MotionEvent.TOOL_TYPE_MOUSE
                }
            )
            val coords = arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = gvLocal.x
                    y = gvLocal.y
                    setAxisValue(MotionEvent.AXIS_VSCROLL, verticalScrollUnits)
                }
            )
            val scrollEvent = MotionEvent.obtain(
                now,
                now,
                MotionEvent.ACTION_SCROLL,
                1,
                props,
                coords,
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_MOUSE,
                0
            )
            val handled = runCatching { gv.dispatchGenericMotionEvent(scrollEvent) }.getOrDefault(false)
            scrollEvent.recycle()
            if (handled) return true
        }

        val target = rootView ?: gv ?: return false
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx)
            ?: Offset(target.width / 2f, target.height / 2f)
        dispatchTouchScrollGesture(
            targetView = target,
            start = local,
            deltaX = 0f,
            deltaY = verticalScrollUnits * 52f
        )
        return true
    }

    /**
     * Dispatches smooth two-finger touchpad scroll directly under `(cursorX, cursorY)`.
     */
    fun dispatchDirectTouchScrollAt(
        rootView: View?,
        geckoView: GeckoView?,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        deltaX: Float,
        deltaY: Float
    ) {
        val gv = geckoView
        val gvLocal = gv?.let { toViewLocalCoords(it, rootWindowPos, cursorRootPx) }
        if (gv != null && gvLocal != null) {
            val now = SystemClock.uptimeMillis()
            val vScrollUnits = (deltaY / 38f).coerceIn(-6f, 6f)
            val hScrollUnits = (-deltaX / 38f).coerceIn(-6f, 6f)
            val props = arrayOf(
                MotionEvent.PointerProperties().apply {
                    id = 0
                    toolType = MotionEvent.TOOL_TYPE_MOUSE
                }
            )
            val coords = arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = gvLocal.x
                    y = gvLocal.y
                    setAxisValue(MotionEvent.AXIS_VSCROLL, vScrollUnits)
                    setAxisValue(MotionEvent.AXIS_HSCROLL, hScrollUnits)
                }
            )
            val scrollEvent = MotionEvent.obtain(
                now,
                now,
                MotionEvent.ACTION_SCROLL,
                1,
                props,
                coords,
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_MOUSE,
                0
            )
            val handled = runCatching { gv.dispatchGenericMotionEvent(scrollEvent) }.getOrDefault(false)
            scrollEvent.recycle()
            if (handled) return
        }

        val target = rootView ?: gv ?: return
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx)
            ?: Offset(target.width / 2f, target.height / 2f)
        dispatchTouchScrollGesture(target, local, deltaX * 2.2f, deltaY * 2.2f)
    }

    private fun dispatchTouchScrollGesture(
        targetView: View,
        start: Offset,
        deltaX: Float,
        deltaY: Float
    ) {
        val clampedStart = Offset(
            x = start.x.coerceIn(24f, (targetView.width - 24f).coerceAtLeast(24f)),
            y = start.y.coerceIn(48f, (targetView.height - 48f).coerceAtLeast(48f))
        )
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, clampedStart.x, clampedStart.y, 0)
        try {
            SyntheticPointerDispatch.isActive = true
            runCatching { targetView.dispatchTouchEvent(down) }
        } finally {
            SyntheticPointerDispatch.isActive = false
            down.recycle()
        }

        val steps = 3
        for (i in 1..steps) {
            val fraction = i / steps.toFloat()
            mainHandler.postDelayed({
                val t = SystemClock.uptimeMillis()
                val action = if (i == steps) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
                val ev = MotionEvent.obtain(
                    downTime,
                    t,
                    action,
                    clampedStart.x + deltaX * fraction,
                    clampedStart.y + deltaY * fraction,
                    0
                )
                try {
                    SyntheticPointerDispatch.isActive = true
                    runCatching { targetView.dispatchTouchEvent(ev) }
                } finally {
                    SyntheticPointerDispatch.isActive = false
                    ev.recycle()
                }
            }, i * 12L)
        }
    }
}
