package com.example.ui.pcmode

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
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
 * Native-Grade Trusted Mouse & Keyboard Input Engine for VEYRA PC Mode:
 * - Synthesizes true `InputDevice.SOURCE_MOUSE` / `MotionEvent.TOOL_TYPE_MOUSE` events
 *   with exact `buttonState` (`BUTTON_PRIMARY`, `BUTTON_SECONDARY`, `BUTTON_TERTIARY`) and
 *   live keyboard `metaState` (`META_CTRL_ON`, `META_SHIFT_ON`, `META_ALT_ON`) so heavy desktop
 *   web apps like Photopea receive authentic `isTrusted = true` pointer, drag, hover, click,
 *   middle-click, right-click, `Shift+Click`, `Alt+Drag`, and `Ctrl/Alt+Wheel` zoom events.
 * - Synthesizes real native Android `KeyEvent`s (`InputDevice.SOURCE_KEYBOARD`) with exact
 *   `metaState`, `keyCode`, and `repeatCount` for full hold/repeat and complex desktop shortcuts.
 */
object PcModeInputEngine {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var isHoveringGeckoView = false

    // Active drag session state (click-and-drag, Drag-Lock painting, text selection, sliders)
    private var activeDragDownTime: Long = -1L
    private var activeDragTarget: View? = null
    private var activeDragIsGeckoMouse: Boolean = false
    private var activeDragMetaState: Int = 0

    // Active continuous synthetic scroll session (for Compose LazyColumn / Scrollable containers)
    private var activeScrollDownTime: Long = -1L
    private var activeScrollTarget: View? = null
    private var activeScrollCurrentPos: Offset = Offset.Zero

    // Full-Screen Virtual Touchpad normalized-to-GeckoView mapping state
    @Volatile
    private var directGeckoNormalizedMapping: Boolean = false

    @Volatile
    private var touchpadSurfaceWidthPx: Float = 1280f

    @Volatile
    private var touchpadSurfaceHeightPx: Float = 720f

    fun configureFullScreenTouchpadMapping(
        enabled: Boolean,
        surfaceWidthPx: Float,
        surfaceHeightPx: Float
    ) {
        directGeckoNormalizedMapping = enabled
        touchpadSurfaceWidthPx = surfaceWidthPx.coerceAtLeast(1f)
        touchpadSurfaceHeightPx = surfaceHeightPx.coerceAtLeast(1f)
    }

    /**
     * Maps a Full-Screen Virtual Touchpad cursor coordinate `(cursorPx.x, cursorPx.y)` within
     * `[0..touchpadWidthPx, 0..touchpadHeightPx]` proportionally into the target webpage viewport
     * `[0..targetWidthPx, 0..targetHeightPx]` so both portrait and landscape touchpad orientations
     * reach 100% of actual webpage elements cleanly without dead zones.
     */
    fun mapNormalizedTouchpadCoords(
        cursorPx: Offset,
        touchpadWidthPx: Float,
        touchpadHeightPx: Float,
        targetWidthPx: Float,
        targetHeightPx: Float
    ): Offset {
        val safePadW = touchpadWidthPx.coerceAtLeast(1f)
        val safePadH = touchpadHeightPx.coerceAtLeast(1f)
        val safeTargetW = targetWidthPx.coerceAtLeast(1f)
        val safeTargetH = targetHeightPx.coerceAtLeast(1f)
        val normX = (cursorPx.x / safePadW).coerceIn(0f, 1f)
        val normY = (cursorPx.y / safePadH).coerceIn(0f, 1f)
        return Offset(
            x = (normX * safeTargetW).coerceIn(0f, (safeTargetW - 1f).coerceAtLeast(0f)),
            y = (normY * safeTargetH).coerceIn(0f, (safeTargetH - 1f).coerceAtLeast(0f))
        )
    }

    private fun toViewLocalCoords(
        targetView: View,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ): Offset? {
        if (targetView.width <= 0 || targetView.height <= 0) return null
        if (directGeckoNormalizedMapping && targetView is GeckoView) {
            return mapNormalizedTouchpadCoords(
                cursorPx = cursorRootPx,
                touchpadWidthPx = touchpadSurfaceWidthPx,
                touchpadHeightPx = touchpadSurfaceHeightPx,
                targetWidthPx = targetView.width.toFloat(),
                targetHeightPx = targetView.height.toFloat()
            )
        }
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
     * Dispatches continuous synthetic mouse hover (`ACTION_HOVER_ENTER` / `ACTION_HOVER_MOVE` /
     * `ACTION_HOVER_EXIT`) using `InputDevice.SOURCE_MOUSE` + `TOOL_TYPE_MOUSE` + live [metaState]
     * so CSS `:hover`, desktop tooltips, dropdown menus, and Photopea brush previews react smoothly.
     */
    fun dispatchHoverAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        metaState: Int = 0
    ) {
        val now = SystemClock.uptimeMillis()
        if (!directGeckoNormalizedMapping && rootView != null) {
            val local = toViewLocalCoords(rootView, rootWindowPos, cursorRootPx)
            if (local != null) {
                dispatchMouseHoverEvent(rootView, MotionEvent.ACTION_HOVER_MOVE, local, now, metaState)
            }
        }

        val gv = if (isViewportOccluded && !directGeckoNormalizedMapping) null else geckoView
        val gvLocal = gv?.let { toViewLocalCoords(it, rootWindowPos, cursorRootPx) }
        if (gv != null && gvLocal != null) {
            if (!isHoveringGeckoView) {
                dispatchMouseHoverEvent(gv, MotionEvent.ACTION_HOVER_ENTER, gvLocal, now, metaState)
                isHoveringGeckoView = true
            }
            dispatchMouseHoverEvent(gv, MotionEvent.ACTION_HOVER_MOVE, gvLocal, now, metaState)
            if (gv.width > 0 && gv.height > 0) {
                GeckoPcModeBridge.probeWebCursorAt(
                    normX = (gvLocal.x / gv.width.toFloat()).coerceIn(0f, 1f),
                    normY = (gvLocal.y / gv.height.toFloat()).coerceIn(0f, 1f)
                )
            }
        } else if (isHoveringGeckoView) {
            if (geckoView != null) {
                val exitCoords = Offset(
                    x = cursorRootPx.x.coerceIn(0f, geckoView.width.toFloat().coerceAtLeast(1f)),
                    y = cursorRootPx.y.coerceIn(0f, geckoView.height.toFloat().coerceAtLeast(1f))
                )
                dispatchMouseHoverEvent(geckoView, MotionEvent.ACTION_HOVER_EXIT, exitCoords, now, metaState)
            }
            GeckoPcModeBridge.resetWebCursor()
            isHoveringGeckoView = false
        }
    }

    private fun dispatchMouseHoverEvent(
        view: View,
        action: Int,
        local: Offset,
        eventTime: Long,
        metaState: Int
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
            metaState,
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

    private data class ResolvedClickTarget(
        val view: View,
        val local: Offset,
        val isGeckoMouseTarget: Boolean
    )

    /**
     * Routes clicks/drags directly to [geckoView] using real `SOURCE_MOUSE` / `TOOL_TYPE_MOUSE`
     * whenever the cursor is over the unoccluded web canvas (critical for Photopea's `pointerType: "mouse"`,
     * `Shift+Click`, `Alt+Drag`, and `Space+Drag`), and routes to [rootView] for Compose chrome/modals.
     */
    private fun resolveClickTarget(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        bypassFloatingBallToGecko: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ): ResolvedClickTarget? {
        if (directGeckoNormalizedMapping) {
            val gv = geckoView ?: return null
            val gvLocal = toViewLocalCoords(gv, rootWindowPos, cursorRootPx) ?: return null
            return ResolvedClickTarget(
                view = gv,
                local = gvLocal,
                isGeckoMouseTarget = true
            )
        }
        if (!isViewportOccluded && geckoView != null) {
            val gvLocal = toViewLocalCoords(geckoView, rootWindowPos, cursorRootPx)
            if (gvLocal != null) {
                return ResolvedClickTarget(
                    view = geckoView,
                    local = gvLocal,
                    isGeckoMouseTarget = true
                )
            }
        }
        if (bypassFloatingBallToGecko) return null
        val target = rootView ?: geckoView ?: return null
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx) ?: return null
        return ResolvedClickTarget(
            view = target,
            local = local,
            isGeckoMouseTarget = target is GeckoView
        )
    }

    /**
     * Dispatches a complete trusted Left-Click (`ACTION_DOWN` -> `ACTION_UP`) with live [metaState]
     * (`Shift+Click`, `Ctrl+Click`, `Alt+Click`) at the exact cursor tip.
     */
    fun dispatchLeftClickAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        bypassFloatingBallToGecko: Boolean = false,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        metaState: Int = 0
    ): Boolean {
        endContinuousScroll()
        val resolved = resolveClickTarget(
            rootView = rootView,
            geckoView = geckoView,
            isViewportOccluded = isViewportOccluded,
            bypassFloatingBallToGecko = bypassFloatingBallToGecko,
            rootWindowPos = rootWindowPos,
            cursorRootPx = cursorRootPx
        ) ?: return false

        val downTime = SystemClock.uptimeMillis()
        val dispatched = if (resolved.isGeckoMouseTarget) {
            dispatchMouseButtonEvent(
                view = resolved.view,
                downTime = downTime,
                eventTime = downTime,
                action = MotionEvent.ACTION_DOWN,
                buttonState = MotionEvent.BUTTON_PRIMARY,
                metaState = metaState,
                local = resolved.local
            )
        } else {
            dispatchSyntheticTouch(resolved.view, downTime, downTime, MotionEvent.ACTION_DOWN, resolved.local, metaState)
        }

        mainHandler.postDelayed({
            val upTime = SystemClock.uptimeMillis()
            if (resolved.isGeckoMouseTarget) {
                dispatchMouseButtonEvent(
                    view = resolved.view,
                    downTime = downTime,
                    eventTime = upTime,
                    action = MotionEvent.ACTION_UP,
                    buttonState = 0,
                    metaState = metaState,
                    local = resolved.local
                )
                runCatching { resolved.view.requestFocus() }
            } else {
                dispatchSyntheticTouch(resolved.view, downTime, upTime, MotionEvent.ACTION_UP, resolved.local, metaState)
            }
        }, 20L)

        return dispatched
    }

    /**
     * Dispatches a trusted Double-Click (two rapid mouse primary cycles at `(pos.x, pos.y)`).
     */
    fun dispatchDoubleClickAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        bypassFloatingBallToGecko: Boolean = false,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        metaState: Int = 0
    ): Boolean {
        endContinuousScroll()
        val resolved = resolveClickTarget(
            rootView = rootView,
            geckoView = geckoView,
            isViewportOccluded = isViewportOccluded,
            bypassFloatingBallToGecko = bypassFloatingBallToGecko,
            rootWindowPos = rootWindowPos,
            cursorRootPx = cursorRootPx
        ) ?: return false

        fun fireDown(downTime: Long): Boolean = if (resolved.isGeckoMouseTarget) {
            dispatchMouseButtonEvent(resolved.view, downTime, downTime, MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_PRIMARY, metaState, resolved.local)
        } else {
            dispatchSyntheticTouch(resolved.view, downTime, downTime, MotionEvent.ACTION_DOWN, resolved.local, metaState)
        }

        fun fireUp(downTime: Long) {
            val now = SystemClock.uptimeMillis()
            if (resolved.isGeckoMouseTarget) {
                dispatchMouseButtonEvent(resolved.view, downTime, now, MotionEvent.ACTION_UP, 0, metaState, resolved.local)
            } else {
                dispatchSyntheticTouch(resolved.view, downTime, now, MotionEvent.ACTION_UP, resolved.local, metaState)
            }
        }

        val down1 = SystemClock.uptimeMillis()
        val dispatched = fireDown(down1)

        mainHandler.postDelayed({ fireUp(down1) }, 18L)
        mainHandler.postDelayed({
            val down2 = SystemClock.uptimeMillis()
            fireDown(down2)
            mainHandler.postDelayed({
                fireUp(down2)
                if (resolved.isGeckoMouseTarget) {
                    runCatching { resolved.view.requestFocus() }
                }
            }, 20L)
        }, 68L)

        return dispatched
    }

    /**
     * Dispatches a trusted secondary-button Right-Click (`BUTTON_SECONDARY` / `SOURCE_MOUSE`)
     * to [geckoView] when over the web viewport (triggering desktop web `contextmenu` in Photopea,
     * Docs, Figma, etc.).
     */
    fun dispatchRightClickAt(
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        metaState: Int = 0
    ): Boolean {
        if ((isViewportOccluded && !directGeckoNormalizedMapping) || geckoView == null) return false
        val gvLocal = toViewLocalCoords(geckoView, rootWindowPos, cursorRootPx) ?: return false

        val downTime = SystemClock.uptimeMillis()
        val ok = dispatchMouseButtonEvent(
            view = geckoView,
            downTime = downTime,
            eventTime = downTime,
            action = MotionEvent.ACTION_DOWN,
            buttonState = MotionEvent.BUTTON_SECONDARY,
            metaState = metaState,
            local = gvLocal
        )
        mainHandler.postDelayed({
            dispatchMouseButtonEvent(
                view = geckoView,
                downTime = downTime,
                eventTime = SystemClock.uptimeMillis(),
                action = MotionEvent.ACTION_UP,
                buttonState = 0,
                metaState = metaState,
                local = gvLocal
            )
        }, 20L)
        return ok
    }

    /**
     * Dispatches a real native touch long-press (`SOURCE_TOUCHSCREEN` / `TOOL_TYPE_FINGER`) at
     * the exact cursor tip so Mozilla GeckoView activates native text selection handles, native
     * Copy / Cut / Paste / Select All ActionMode menus, or native link/image context menus without
     * requiring custom on-screen clipboard buttons.
     */
    fun dispatchNativeLongPressAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        metaState: Int = 0
    ): Boolean {
        endContinuousScroll()
        val resolved = resolveClickTarget(
            rootView = rootView,
            geckoView = geckoView,
            isViewportOccluded = isViewportOccluded,
            bypassFloatingBallToGecko = false,
            rootWindowPos = rootWindowPos,
            cursorRootPx = cursorRootPx
        ) ?: return false

        val holdDurationMs = (android.view.ViewConfiguration.getLongPressTimeout().toLong() + 55L)
            .coerceIn(520L, 750L)
        val downTime = SystemClock.uptimeMillis()
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = resolved.local.x
                y = resolved.local.y
                pressure = 1f
                size = 0.25f
            }
        )
        val downEvent = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            1,
            props,
            coords,
            metaState,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0
        )
        val dispatched = try {
            SyntheticPointerDispatch.isActive = true
            runCatching { resolved.view.dispatchTouchEvent(downEvent) }.getOrDefault(false)
        } finally {
            SyntheticPointerDispatch.isActive = false
            downEvent.recycle()
        }

        mainHandler.postDelayed({
            val upTime = SystemClock.uptimeMillis()
            val upProps = arrayOf(
                MotionEvent.PointerProperties().apply {
                    id = 0
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                }
            )
            val upCoords = arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = resolved.local.x
                    y = resolved.local.y
                    pressure = 0f
                    size = 0.25f
                }
            )
            val upEvent = MotionEvent.obtain(
                downTime,
                upTime,
                MotionEvent.ACTION_UP,
                1,
                upProps,
                upCoords,
                metaState,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                0
            )
            try {
                SyntheticPointerDispatch.isActive = true
                runCatching { resolved.view.dispatchTouchEvent(upEvent) }
            } finally {
                SyntheticPointerDispatch.isActive = false
                upEvent.recycle()
            }
        }, holdDurationMs)

        return dispatched
    }

    /**
     * Dispatches a trusted Middle-Click (`BUTTON_TERTIARY` / `SOURCE_MOUSE`) to [geckoView]
     * for background tab opening and middle-button canvas navigation in desktop apps.
     */
    fun dispatchMiddleClickAt(
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        metaState: Int = 0
    ): Boolean {
        if ((isViewportOccluded && !directGeckoNormalizedMapping) || geckoView == null) return false
        val gvLocal = toViewLocalCoords(geckoView, rootWindowPos, cursorRootPx) ?: return false

        val downTime = SystemClock.uptimeMillis()
        val ok = dispatchMouseButtonEvent(
            view = geckoView,
            downTime = downTime,
            eventTime = downTime,
            action = MotionEvent.ACTION_DOWN,
            buttonState = MotionEvent.BUTTON_TERTIARY,
            metaState = metaState,
            local = gvLocal
        )
        mainHandler.postDelayed({
            dispatchMouseButtonEvent(
                view = geckoView,
                downTime = downTime,
                eventTime = SystemClock.uptimeMillis(),
                action = MotionEvent.ACTION_UP,
                buttonState = 0,
                metaState = metaState,
                local = gvLocal
            )
        }, 22L)
        return ok
    }

    private fun dispatchMouseButtonEvent(
        view: View,
        downTime: Long,
        eventTime: Long,
        action: Int,
        buttonState: Int,
        metaState: Int,
        local: Offset
    ): Boolean {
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
                pressure = if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) 0f else 1f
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
            metaState,
            buttonState,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        return try {
            SyntheticPointerDispatch.isActive = true
            runCatching { view.dispatchTouchEvent(ev) }.getOrDefault(false)
        } finally {
            SyntheticPointerDispatch.isActive = false
            ev.recycle()
        }
    }

    /**
     * Enters persistent Drag Mode or Drag-Lock (`ACTION_DOWN` -> continuous `ACTION_MOVE` -> `ACTION_UP`)
     * using real `SOURCE_MOUSE` + `BUTTON_PRIMARY` + live [metaState] (`Alt+Drag`, `Shift+Drag`,
     * `Space+Drag` canvas pan, brush strokes, layer dragging, marquee selection, sliders).
     */
    fun startDragAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean = false,
        bypassFloatingBallToGecko: Boolean = false,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        metaState: Int = 0
    ): Boolean {
        endContinuousScroll()
        if (activeDragTarget != null) {
            cancelDragAt(rootWindowPos, cursorRootPx)
        }
        val resolved = resolveClickTarget(
            rootView = rootView,
            geckoView = geckoView,
            isViewportOccluded = isViewportOccluded,
            bypassFloatingBallToGecko = bypassFloatingBallToGecko,
            rootWindowPos = rootWindowPos,
            cursorRootPx = cursorRootPx
        ) ?: return false

        val now = SystemClock.uptimeMillis()
        activeDragDownTime = now
        activeDragTarget = resolved.view
        activeDragIsGeckoMouse = resolved.isGeckoMouseTarget
        activeDragMetaState = metaState
        return if (resolved.isGeckoMouseTarget) {
            dispatchMouseButtonEvent(
                view = resolved.view,
                downTime = now,
                eventTime = now,
                action = MotionEvent.ACTION_DOWN,
                buttonState = MotionEvent.BUTTON_PRIMARY,
                metaState = metaState,
                local = resolved.local
            )
        } else {
            dispatchSyntheticTouch(resolved.view, now, now, MotionEvent.ACTION_DOWN, resolved.local, metaState)
        }
    }

    fun moveDragTo(
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        metaState: Int = activeDragMetaState
    ) {
        val target = activeDragTarget ?: return
        val downTime = activeDragDownTime
        if (downTime < 0L) return
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx) ?: return
        activeDragMetaState = metaState
        if (activeDragIsGeckoMouse) {
            dispatchMouseButtonEvent(
                view = target,
                downTime = downTime,
                eventTime = SystemClock.uptimeMillis(),
                action = MotionEvent.ACTION_MOVE,
                buttonState = MotionEvent.BUTTON_PRIMARY,
                metaState = metaState,
                local = local
            )
        } else {
            dispatchSyntheticTouch(target, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, local, metaState)
        }
    }

    fun endDragAt(
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        metaState: Int = activeDragMetaState
    ) {
        val target = activeDragTarget ?: return
        val downTime = activeDragDownTime
        val isGeckoMouse = activeDragIsGeckoMouse
        activeDragTarget = null
        activeDragDownTime = -1L
        activeDragIsGeckoMouse = false
        activeDragMetaState = 0
        if (downTime < 0L) return
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx)
            ?: Offset(target.width / 2f, target.height / 2f)
        if (isGeckoMouse) {
            dispatchMouseButtonEvent(
                view = target,
                downTime = downTime,
                eventTime = SystemClock.uptimeMillis(),
                action = MotionEvent.ACTION_UP,
                buttonState = 0,
                metaState = metaState,
                local = local
            )
        } else {
            dispatchSyntheticTouch(target, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, local, metaState)
        }
    }

    fun cancelDragAt(
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ) {
        val target = activeDragTarget ?: return
        val downTime = activeDragDownTime
        val isGeckoMouse = activeDragIsGeckoMouse
        val meta = activeDragMetaState
        activeDragTarget = null
        activeDragDownTime = -1L
        activeDragIsGeckoMouse = false
        activeDragMetaState = 0
        if (downTime < 0L) return
        val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx)
            ?: Offset(target.width / 2f, target.height / 2f)
        if (isGeckoMouse) {
            dispatchMouseButtonEvent(
                view = target,
                downTime = downTime,
                eventTime = SystemClock.uptimeMillis(),
                action = MotionEvent.ACTION_CANCEL,
                buttonState = 0,
                metaState = meta,
                local = local
            )
        } else {
            dispatchSyntheticTouch(target, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, local, meta)
        }
    }

    /**
     * Dispatches true Mouse Wheel Scroll (`ACTION_SCROLL` / `SOURCE_MOUSE`) carrying live
     * [metaState] so sticky `Ctrl+Wheel` and `Alt+Wheel` smoothly zoom canvases in Photopea & Figma!
     */
    fun dispatchWheelScrollAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        verticalScrollUnits: Float,
        horizontalScrollUnits: Float = 0f,
        metaState: Int = 0
    ): Boolean {
        val gv = if (isViewportOccluded && !directGeckoNormalizedMapping) null else geckoView
        val gvLocal = gv?.let { toViewLocalCoords(it, rootWindowPos, cursorRootPx) }
        if (gv != null && gvLocal != null) {
            if (dispatchMouseWheelToView(gv, gvLocal, verticalScrollUnits, horizontalScrollUnits, metaState)) {
                return true
            }
        }
        if (directGeckoNormalizedMapping) return false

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
     * Dispatches continuous 60–120fps 2-finger / scroll-strip wheel scrolling at `(pos.x, pos.y)`
     * with live [metaState] (`Ctrl`/`Alt` canvas zoom support).
     */
    fun dispatchContinuousScrollAt(
        rootView: View?,
        geckoView: GeckoView?,
        isViewportOccluded: Boolean,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        deltaX: Float,
        deltaY: Float,
        metaState: Int = 0
    ) {
        val gv = if (isViewportOccluded && !directGeckoNormalizedMapping) null else geckoView
        val gvLocal = gv?.let { toViewLocalCoords(it, rootWindowPos, cursorRootPx) }
        if (gv != null && gvLocal != null) {
            endContinuousScroll()
            val vScrollUnits = (deltaY * 1.5f / 36f).coerceIn(-8f, 8f)
            val hScrollUnits = (-deltaX * 1.5f / 36f).coerceIn(-8f, 8f)
            if (dispatchMouseWheelToView(gv, gvLocal, vScrollUnits, hScrollUnits, metaState)) {
                return
            }
        }
        if (directGeckoNormalizedMapping) return

        val target = rootView ?: gv ?: return
        val now = SystemClock.uptimeMillis()
        if (activeScrollTarget !== target || activeScrollDownTime < 0L) {
            endContinuousScroll()
            val local = toViewLocalCoords(target, rootWindowPos, cursorRootPx)
                ?: Offset(target.width / 2f, target.height / 2f)
            activeScrollDownTime = now
            activeScrollTarget = target
            activeScrollCurrentPos = local
            dispatchSyntheticTouch(target, now, now, MotionEvent.ACTION_DOWN, local, metaState)
        }

        val nextPos = Offset(
            x = (activeScrollCurrentPos.x + deltaX * 1.5f).coerceIn(4f, (target.width - 4f).coerceAtLeast(4f)),
            y = (activeScrollCurrentPos.y + deltaY * 1.5f).coerceIn(4f, (target.height - 4f).coerceAtLeast(4f))
        )
        activeScrollCurrentPos = nextPos
        dispatchSyntheticTouch(target, activeScrollDownTime, now, MotionEvent.ACTION_MOVE, nextPos, metaState)
    }

    fun endContinuousScroll() {
        val target = activeScrollTarget ?: return
        val downTime = activeScrollDownTime
        val pos = activeScrollCurrentPos
        activeScrollTarget = null
        activeScrollDownTime = -1L
        if (downTime >= 0L) {
            dispatchSyntheticTouch(target, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, pos, 0)
        }
    }

    // =========================================================================
    // NATIVE TRUSTED HARDWARE KEYBOARD DISPATCH (SOURCE_KEYBOARD + metaState)
    // =========================================================================

    // Active key press downTimes so repeat ACTION_DOWN and ACTION_UP share exact Android downTime
    private val activeKeyDownTimes = HashMap<Int, Long>()

    /**
     * Dispatches a single real native Android [KeyEvent] (`ACTION_DOWN` or `ACTION_UP`) with exact
     * [keyCode], [metaState], and [repeatCount] directly into [geckoView] using
     * `InputDevice.SOURCE_KEYBOARD` so complex desktop shortcuts (`Ctrl+Z`, `Ctrl+Shift+Z`,
     * `Ctrl+Alt+S`, `[`, `]`, `Space+Drag`, Arrow 1px nudging) are 100% trusted (`isTrusted = true`).
     */
    fun dispatchNativeKeyEvent(
        geckoView: GeckoView?,
        action: Int,
        keyCode: Int,
        metaState: Int = 0,
        repeatCount: Int = 0,
        downTime: Long? = null,
        eventTime: Long = SystemClock.uptimeMillis()
    ): Boolean {
        val gv = geckoView ?: return false
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN) return false
        val resolvedDownTime = when {
            downTime != null -> downTime
            action == KeyEvent.ACTION_DOWN && repeatCount == 0 -> {
                activeKeyDownTimes[keyCode] = eventTime
                eventTime
            }
            action == KeyEvent.ACTION_DOWN -> {
                activeKeyDownTimes[keyCode] ?: eventTime.also { activeKeyDownTimes[keyCode] = it }
            }
            action == KeyEvent.ACTION_UP -> {
                activeKeyDownTimes.remove(keyCode) ?: eventTime
            }
            else -> eventTime
        }
        val normalizedMeta = KeyEvent.normalizeMetaState(metaState)
        val ev = KeyEvent(
            resolvedDownTime,
            eventTime,
            action,
            keyCode,
            repeatCount,
            normalizedMeta,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            KeyEvent.FLAG_FROM_SYSTEM or KeyEvent.FLAG_KEEP_TOUCH_MODE,
            InputDevice.SOURCE_KEYBOARD
        )
        return runCatching {
            if (gv is PcModeGeckoView) {
                gv.dispatchPcNativeKeyEvent(ev)
            } else {
                if (!gv.hasFocus()) gv.requestFocus()
                gv.dispatchKeyEvent(ev)
            }
        }.getOrDefault(false)
    }

    fun clearActiveKeyDownTimes() {
        activeKeyDownTimes.clear()
    }

    /**
     * Dispatches a complete trusted native key tap (`ACTION_DOWN` followed immediately by `ACTION_UP`)
     * directly into [geckoView] with full [metaState].
     */
    fun dispatchNativeKeyTap(
        geckoView: GeckoView?,
        keyCode: Int,
        metaState: Int = 0
    ): Boolean {
        val now = SystemClock.uptimeMillis()
        val downOk = dispatchNativeKeyEvent(
            geckoView = geckoView,
            action = KeyEvent.ACTION_DOWN,
            keyCode = keyCode,
            metaState = metaState,
            repeatCount = 0,
            downTime = now,
            eventTime = now
        )
        val upOk = dispatchNativeKeyEvent(
            geckoView = geckoView,
            action = KeyEvent.ACTION_UP,
            keyCode = keyCode,
            metaState = metaState,
            repeatCount = 0,
            downTime = now,
            eventTime = now + 8L
        )
        return downOk || upOk
    }

    /**
     * Dispatches Ctrl+C / Ctrl+V keyboard shortcuts natively into [geckoView].
     */
    fun dispatchCtrlShortcutToGecko(geckoView: GeckoView?, keyCode: Int): Boolean {
        return dispatchNativeKeyTap(
            geckoView = geckoView,
            keyCode = keyCode,
            metaState = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        )
    }

    private fun dispatchMouseWheelToView(
        view: View,
        local: Offset,
        verticalScrollUnits: Float,
        horizontalScrollUnits: Float,
        metaState: Int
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
            metaState,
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
        dispatchSyntheticTouch(targetView, downTime, downTime, MotionEvent.ACTION_DOWN, clampedStart, 0)

        val steps = 3
        for (i in 1..steps) {
            val fraction = i / steps.toFloat()
            mainHandler.postDelayed({
                val action = if (i == steps) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
                val pt = Offset(
                    x = (clampedStart.x + deltaX * fraction).coerceIn(4f, (targetView.width - 4f).coerceAtLeast(4f)),
                    y = (clampedStart.y + deltaY * fraction).coerceIn(4f, (targetView.height - 4f).coerceAtLeast(4f))
                )
                dispatchSyntheticTouch(targetView, downTime, SystemClock.uptimeMillis(), action, pt, 0)
            }, i * 12L)
        }
    }

    private fun dispatchSyntheticTouch(
        targetView: View,
        downTime: Long,
        eventTime: Long,
        action: Int,
        local: Offset,
        metaState: Int
    ): Boolean {
        val ev = MotionEvent.obtain(downTime, eventTime, action, local.x, local.y, metaState)
        return try {
            SyntheticPointerDispatch.isActive = true
            runCatching { targetView.dispatchTouchEvent(ev) }.getOrDefault(false)
        } finally {
            SyntheticPointerDispatch.isActive = false
            ev.recycle()
        }
    }
}
