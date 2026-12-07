package com.example.ui.pcmode

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.geometry.Offset
import org.mozilla.geckoview.GeckoView

/**
 * Re-entrancy guard ensuring synthetic clicks, drags, hovers, and scrolls dispatched
 * through the root [View] bypass the Advance full-screen gesture capture layer and
 * [GeckoView] touch interceptor cleanly while raw finger touches are captured with zero leaks.
 */
object SyntheticPointerDispatch {
    @Volatile
    var isActive: Boolean = false
        internal set
}

/**
 * Bulletproof Synthetic Hover, Click, Double-Click, Drag, Right-Click, Scroll & Key Dispatch Engine
 * for VEYRA PC Mode:
 * - Translates virtual arrow coordinates `(pos.x, pos.y)` in desktop-root space into exact local
 *   window coordinates for ALL Compose UI (Top Bar, Left Dock, Tabs, Address Bar, Sliders, Modals,
 *   Menus) AND the embedded [GeckoView] web viewport.
 * - Respects [isViewportOccluded] so open desktop menus / modals / search overlays intercept hits
 *   cleanly without leaking through to [GeckoView].
 */
object PcModeInputEngine {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var isHoveringGeckoView = false

    // Active drag session state (click-and-drag text selection, scrollbars, sliders, windows)
    private var activeDragDownTime: Long = -1L
    private var activeDragTarget: View? = null

    // Active continuous synthetic scroll session (for Compose LazyColumn / Scrollable containers)
    private var activeScrollDownTime: Long = -1L
    private var activeScrollTarget: View? = null
    private var activeScrollCurrentPos: Offset = Offset.Zero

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
     * Dispatches synthetic mouse hover (`ACTION_HOVER_ENTER` / `ACTION_HOVER_MOVE` / `ACTION_HOVER_EXIT`)
     * using `InputDevice.SOURCE_MOUSE` so CSS `:hover` states in [GeckoView] and Compose hover
     * feedback react smoothly at 60fps.
     */
    fun dispatchHoverAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ) {
        val now = SystemClock.uptimeMillis()
        if (rootView != null) {
            val local = toViewLocalCoords(rootView, rootWindowPos, cursorRootPx)
            if (local != null) {
                dispatchMouseHoverEvent(rootView, MotionEvent.ACTION_HOVER_MOVE, local, now)
            }
        }

        val gv = if (isViewportOccluded) null else geckoView
        val gvLocal = gv?.let { toViewLocalCoords(it, rootWindowPos, cursorRootPx) }
        if (gv != null && gvLocal != null) {
            if (!isHoveringGeckoView) {
                dispatchMouseHoverEvent(gv, MotionEvent.ACTION_HOVER_ENTER, gvLocal, now)
                isHoveringGeckoView = true
            }
            dispatchMouseHoverEvent(gv, MotionEvent.ACTION_HOVER_MOVE, gvLocal, now)
            // Directly probe DOM elementFromPoint at exact normalized GeckoView coordinates
            // so dynamic cursor icon switching stays 100% immediate even if Gecko coalesces hover events.
            if (gv.width > 0 && gv.height > 0) {
                GeckoPcModeBridge.probeWebCursorAt(
                    normX = (gvLocal.x / gv.width.toFloat()).coerceIn(0f, 1f),
                    normY = (gvLocal.y / gv.height.toFloat()).coerceIn(0f, 1f)
                )
            }
        } else if (isHoveringGeckoView) {
            if (geckoView != null) {
                val exitCoords = Offset(
                    x = (cursorRootPx.x).coerceIn(0f, geckoView.width.toFloat().coerceAtLeast(1f)),
                    y = (cursorRootPx.y).coerceIn(0f, geckoView.height.toFloat().coerceAtLeast(1f))
                )
                dispatchMouseHoverEvent(geckoView, MotionEvent.ACTION_HOVER_EXIT, exitCoords, now)
            }
            GeckoPcModeBridge.resetWebCursor()
            isHoveringGeckoView = false
        }
    }

    private fun dispatchMouseHoverEvent(
        view: View,
        action: Int,
        local: Offset,
        eventTime: Long
    ) {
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
            action,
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
        try {
            SyntheticPointerDispatch.isActive = true
            runCatching { view.dispatchGenericMotionEvent(hover) }
        } finally {
            SyntheticPointerDispatch.isActive = false
            hover.recycle()
        }
    }

    private fun resolveClickTarget(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        bypassFloatingBallToGecko: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ): Pair<View, Offset>? {
        if (bypassFloatingBallToGecko && !isViewportOccluded && geckoView != null) {
            val gvLocal = toViewLocalCoords(geckoView, rootWindowPos, cursorRootPx)
            if (gvLocal != null) {
                return geckoView to gvLocal
            }
        }
        val target = rootView ?: geckoView ?: return null
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx) ?: return null
        return target to local
    }

    /**
     * Dispatches a complete synthetic Left-Click (`ACTION_DOWN` -> `ACTION_UP` + focus)
     * at the exact arrow tip `(pos.x, pos.y)` through the root hierarchy (or directly to
     * [geckoView] when bypassing the direct-touch Floating Ball).
     */
    fun dispatchLeftClickAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        bypassFloatingBallToGecko: Boolean = false,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ): Boolean {
        endContinuousScroll()
        val (target, local) = resolveClickTarget(
            rootView = rootView,
            geckoView = geckoView,
            isViewportOccluded = isViewportOccluded,
            bypassFloatingBallToGecko = bypassFloatingBallToGecko,
            rootWindowPos = rootWindowPos,
            cursorRootPx = cursorRootPx
        ) ?: return false

        val downTime = SystemClock.uptimeMillis()
        val dispatched = dispatchSyntheticTouch(target, downTime, downTime, MotionEvent.ACTION_DOWN, local)

        mainHandler.postDelayed({
            val upTime = SystemClock.uptimeMillis()
            dispatchSyntheticTouch(target, downTime, upTime, MotionEvent.ACTION_UP, local)
            if (!isViewportOccluded && geckoView != null && toViewLocalCoords(geckoView, rootWindowPos, cursorRootPx) != null) {
                runCatching { geckoView.requestFocus() }
            }
        }, 22L)

        return dispatched
    }

    /**
     * Dispatches a realistic synthetic Double-Click (two rapid click cycles at `(pos.x, pos.y)`)
     * to fire `dblclick` and trigger word/element selection in webpages and input fields.
     */
    fun dispatchDoubleClickAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        bypassFloatingBallToGecko: Boolean = false,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ): Boolean {
        endContinuousScroll()
        val (target, local) = resolveClickTarget(
            rootView = rootView,
            geckoView = geckoView,
            isViewportOccluded = isViewportOccluded,
            bypassFloatingBallToGecko = bypassFloatingBallToGecko,
            rootWindowPos = rootWindowPos,
            cursorRootPx = cursorRootPx
        ) ?: return false

        val down1 = SystemClock.uptimeMillis()
        val dispatched = dispatchSyntheticTouch(target, down1, down1, MotionEvent.ACTION_DOWN, local)

        mainHandler.postDelayed({
            dispatchSyntheticTouch(target, down1, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, local)
        }, 20L)

        mainHandler.postDelayed({
            val down2 = SystemClock.uptimeMillis()
            dispatchSyntheticTouch(target, down2, down2, MotionEvent.ACTION_DOWN, local)
            mainHandler.postDelayed({
                dispatchSyntheticTouch(target, down2, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, local)
                if (!isViewportOccluded && geckoView != null && toViewLocalCoords(geckoView, rootWindowPos, cursorRootPx) != null) {
                    runCatching { geckoView.requestFocus() }
                }
            }, 22L)
        }, 72L)

        return dispatched
    }

    /**
     * Dispatches a synthetic secondary-button Right-Click (`BUTTON_SECONDARY` / `SOURCE_MOUSE`)
     * to [geckoView] when over the web viewport (triggering web `contextmenu`), while letting
     * the caller open the custom Ubuntu Desktop Context Menu at `(pos.x, pos.y)`.
     */
    fun dispatchRightClickAt(
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ) {
        if (isViewportOccluded || geckoView == null) return
        val gvLocal = toViewLocalCoords(geckoView, rootWindowPos, cursorRootPx) ?: return

        val downTime = SystemClock.uptimeMillis()
        dispatchMouseSecondaryButton(geckoView, downTime, downTime, MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_SECONDARY, gvLocal)
        mainHandler.postDelayed({
            dispatchMouseSecondaryButton(geckoView, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, 0, gvLocal)
        }, 20L)
    }

    private fun dispatchMouseSecondaryButton(
        view: View,
        downTime: Long,
        eventTime: Long,
        action: Int,
        buttonState: Int,
        local: Offset
    ) {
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
                pressure = if (action == MotionEvent.ACTION_DOWN) 1f else 0f
                size = 1f
            }
        )
        val ev = MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            props,
            coords,
            0,
            buttonState,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        try {
            SyntheticPointerDispatch.isActive = true
            runCatching { view.dispatchTouchEvent(ev) }
        } finally {
            SyntheticPointerDispatch.isActive = false
            ev.recycle()
        }
    }

    /**
     * Enters persistent Drag Mode (`ACTION_DOWN` -> continuous `ACTION_MOVE` -> `ACTION_UP`)
     * for text selection, range sliders, scrollbars, and draggable UI handles.
     */
    fun startDragAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean = false,
        bypassFloatingBallToGecko: Boolean = false,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ): Boolean {
        endContinuousScroll()
        if (activeDragTarget != null) {
            cancelDragAt(rootWindowPos, cursorRootPx)
        }
        val (target, local) = resolveClickTarget(
            rootView = rootView,
            geckoView = geckoView,
            isViewportOccluded = isViewportOccluded,
            bypassFloatingBallToGecko = bypassFloatingBallToGecko,
            rootWindowPos = rootWindowPos,
            cursorRootPx = cursorRootPx
        ) ?: return false

        val now = SystemClock.uptimeMillis()
        activeDragDownTime = now
        activeDragTarget = target
        return dispatchSyntheticTouch(target, now, now, MotionEvent.ACTION_DOWN, local)
    }

    fun moveDragTo(
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ) {
        val target = activeDragTarget ?: return
        val downTime = activeDragDownTime
        if (downTime < 0L) return
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx) ?: return
        dispatchSyntheticTouch(target, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, local)
    }

    fun endDragAt(
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ) {
        val target = activeDragTarget ?: return
        val downTime = activeDragDownTime
        activeDragTarget = null
        activeDragDownTime = -1L
        if (downTime < 0L) return
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx)
            ?: Offset(target.width / 2f, target.height / 2f)
        dispatchSyntheticTouch(target, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, local)
    }

    fun cancelDragAt(
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ) {
        val target = activeDragTarget ?: return
        val downTime = activeDragDownTime
        activeDragTarget = null
        activeDragDownTime = -1L
        if (downTime < 0L) return
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx)
            ?: Offset(target.width / 2f, target.height / 2f)
        dispatchSyntheticTouch(target, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, local)
    }

    /**
     * Dispatches smooth wheel scroll (`ACTION_SCROLL`) for the Classic Trackpad vertical scroll strip
     * or scroll buttons, falling back to a touch scroll gesture on Compose containers.
     */
    fun dispatchWheelScrollAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        verticalScrollUnits: Float,
        horizontalScrollUnits: Float = 0f
    ): Boolean {
        val gv = if (isViewportOccluded) null else geckoView
        val gvLocal = gv?.let { toViewLocalCoords(it, rootWindowPos, cursorRootPx) }
        if (gv != null && gvLocal != null) {
            if (dispatchMouseWheelToView(gv, gvLocal, verticalScrollUnits, horizontalScrollUnits)) {
                return true
            }
        }

        val target = rootView ?: gv ?: return false
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx)
            ?: Offset(target.width / 2f, target.height / 2f)
        dispatchOneShotTouchScroll(
            targetView = target,
            start = local,
            deltaX = -horizontalScrollUnits * 46f,
            deltaY = verticalScrollUnits * 46f
        )
        return true
    }

    /**
     * Dispatches continuous 60fps 2-finger scroll at `(pos.x, pos.y)`:
     * - When over [GeckoView] (and not occluded), uses `ACTION_SCROLL` (`AXIS_VSCROLL` / `AXIS_HSCROLL`)
     *   for silky-smooth native Gecko scrolling.
     * - When over Compose scrollable panels (Split Workspace, Terminal, Home Grid), maintains a
     *   single continuous synthetic `ACTION_DOWN` -> `ACTION_MOVE` stream until [endContinuousScroll].
     */
    fun dispatchContinuousScrollAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        deltaX: Float,
        deltaY: Float
    ) {
        val gv = if (isViewportOccluded) null else geckoView
        val gvLocal = gv?.let { toViewLocalCoords(it, rootWindowPos, cursorRootPx) }
        if (gv != null && gvLocal != null) {
            endContinuousScroll()
            val vScrollUnits = (deltaY * 1.5f / 36f).coerceIn(-8f, 8f)
            val hScrollUnits = (-deltaX * 1.5f / 36f).coerceIn(-8f, 8f)
            if (dispatchMouseWheelToView(gv, gvLocal, vScrollUnits, hScrollUnits)) {
                return
            }
        }

        val target = rootView ?: gv ?: return
        val now = SystemClock.uptimeMillis()
        if (activeScrollTarget !== target || activeScrollDownTime < 0L) {
            endContinuousScroll()
            val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx)
                ?: Offset(target.width / 2f, target.height / 2f)
            activeScrollDownTime = now
            activeScrollTarget = target
            activeScrollCurrentPos = local
            dispatchSyntheticTouch(target, now, now, MotionEvent.ACTION_DOWN, local)
        }

        val nextPos = Offset(
            x = (activeScrollCurrentPos.x + deltaX * 1.5f).coerceIn(4f, (target.width - 4f).coerceAtLeast(4f)),
            y = (activeScrollCurrentPos.y + deltaY * 1.5f).coerceIn(4f, (target.height - 4f).coerceAtLeast(4f))
        )
        activeScrollCurrentPos = nextPos
        dispatchSyntheticTouch(target, activeScrollDownTime, now, MotionEvent.ACTION_MOVE, nextPos)
    }

    fun endContinuousScroll() {
        val target = activeScrollTarget ?: return
        val downTime = activeScrollDownTime
        val pos = activeScrollCurrentPos
        activeScrollTarget = null
        activeScrollDownTime = -1L
        if (downTime >= 0L) {
            dispatchSyntheticTouch(target, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, pos)
        }
    }

    /**
     * Dispatches Ctrl+C / Ctrl+V keyboard shortcuts into the active [GeckoView] for Copy & Paste.
     */
    fun dispatchCtrlShortcutToGecko(geckoView: GeckoView?, keyCode: Int): Boolean {
        val gv = geckoView ?: return false
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        val up = KeyEvent(now, now + 10L, KeyEvent.ACTION_UP, keyCode, 0, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        return runCatching {
            gv.requestFocus()
            gv.dispatchKeyEvent(down)
            gv.dispatchKeyEvent(up)
        }.getOrDefault(false)
    }

    private fun dispatchMouseWheelToView(
        view: View,
        local: Offset,
        verticalScrollUnits: Float,
        horizontalScrollUnits: Float
    ): Boolean {
        val now = SystemClock.uptimeMillis()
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
                setAxisValue(MotionEvent.AXIS_VSCROLL, verticalScrollUnits)
                setAxisValue(MotionEvent.AXIS_HSCROLL, horizontalScrollUnits)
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
        return try {
            SyntheticPointerDispatch.isActive = true
            runCatching { view.dispatchGenericMotionEvent(scrollEvent) }.getOrDefault(false)
        } finally {
            SyntheticPointerDispatch.isActive = false
            scrollEvent.recycle()
        }
    }

    private fun dispatchOneShotTouchScroll(
        targetView: View,
        start: Offset,
        deltaX: Float,
        deltaY: Float
    ) {
        val clampedStart = Offset(
            x = start.x.coerceIn(16f, (targetView.width - 16f).coerceAtLeast(16f)),
            y = start.y.coerceIn(36f, (targetView.height - 36f).coerceAtLeast(36f))
        )
        val downTime = SystemClock.uptimeMillis()
        dispatchSyntheticTouch(targetView, downTime, downTime, MotionEvent.ACTION_DOWN, clampedStart)

        val steps = 3
        for (i in 1..steps) {
            val fraction = i / steps.toFloat()
            mainHandler.postDelayed({
                val action = if (i == steps) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
                val pt = Offset(
                    x = (clampedStart.x + deltaX * fraction).coerceIn(4f, (targetView.width - 4f).coerceAtLeast(4f)),
                    y = (clampedStart.y + deltaY * fraction).coerceIn(4f, (targetView.height - 4f).coerceAtLeast(4f))
                )
                dispatchSyntheticTouch(targetView, downTime, SystemClock.uptimeMillis(), action, pt)
            }, i * 12L)
        }
    }

    private fun dispatchSyntheticTouch(
        targetView: View,
        downTime: Long,
        eventTime: Long,
        action: Int,
        local: Offset
    ): Boolean {
        val ev = MotionEvent.obtain(downTime, eventTime, action, local.x, local.y, 0)
        return try {
            SyntheticPointerDispatch.isActive = true
            runCatching { targetView.dispatchTouchEvent(ev) }.getOrDefault(false)
        } finally {
            SyntheticPointerDispatch.isActive = false
            ev.recycle()
        }
    }
}
