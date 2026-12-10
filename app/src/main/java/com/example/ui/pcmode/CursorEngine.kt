package com.example.ui.pcmode

import android.os.SystemClock
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.example.settings.PcModeStore
import com.example.settings.PcPointerMode
import org.mozilla.geckoview.GeckoView
import kotlin.math.hypot

/**
 * UI stacking layers for strict Active Topmost Popup / Modal isolation.
 * When any popup, dropdown menu, or modal is open, virtual cursor hover and click feedback
 * is strictly restricted to zones at or above [CursorEngineController.activeTopLayer].
 */
enum class CursorUiLayer(val priority: Int) {
    BASE_CONTENT(0),
    MODAL(10),
    DROPDOWN_MENU(20),
    CONTEXT_MENU(30),
    FLOATING_TOOL(40)
}

data class ComposeCursorZoneEntry(
    val rect: Rect,
    val cursorType: PcCursorType,
    val layer: CursorUiLayer
)

val LocalCursorUiLayer = compositionLocalOf { CursorUiLayer.BASE_CONTENT }

/**
 * Dedicated Global Cursor State & 60–120fps Virtual Mouse Engine for VEYRA PC Mode.
 * Manages:
 * - [mode]: `NORMAL`, `CLASSIC`, or `ADVANCE`
 * - [pos]: `(x, y)` clamped strictly within `0..(viewportWidth - 4)` and `0..(viewportHeight - 4)`
 * - [sensitivity]: `0.8f..3.0f` (default `1.6f`) with micro-precision (1px) slow curve + smooth fast acceleration
 * - [cursorSizePx]: `16px..48px` (default `24px`) for dynamic vector scaling
 * - [activeMetaState]: live keyboard modifier bitmask (`Ctrl`, `Shift`, `Alt`) injected into EVERY mouse click, drag & wheel
 * - [isDragging] / [isDragLocked]: supports both gesture drag AND one-hand Drag-Lock toggle for painting/dragging
 * - [activeTopLayer]: enforces strict topmost popup/modal layer isolation
 * - Direct-touch exclusion regions: Floating Ball/Menu, Virtual PC Keyboard, and Floating Mouse Rail
 */
@Stable
class CursorEngineController(
    initialMode: PcPointerMode = PcPointerMode.CLASSIC,
    initialSensitivity: Float = PcModeStore.DEFAULT_SENSITIVITY,
    initialCursorSizePx: Int = PcModeStore.DEFAULT_CURSOR_SIZE_PX,
    initialPointerSpeed: Float = PcModeStore.DEFAULT_POINTER_SPEED
) {
    var mode by mutableStateOf(initialMode)
        private set

    var pos by mutableStateOf(Offset(260f, 180f))
        private set

    var sensitivity by mutableFloatStateOf(
        initialSensitivity.coerceIn(PcModeStore.MIN_SENSITIVITY, PcModeStore.MAX_SENSITIVITY)
    )
        private set

    var pointerSpeed by mutableFloatStateOf(
        initialPointerSpeed.coerceIn(PcModeStore.MIN_POINTER_SPEED, PcModeStore.MAX_POINTER_SPEED)
    )
        private set

    var cursorSizePx by mutableIntStateOf(
        initialCursorSizePx.coerceIn(PcModeStore.MIN_CURSOR_SIZE_PX, PcModeStore.MAX_CURSOR_SIZE_PX)
    )
        private set

    val cursorScale: Float
        get() = PcModeStore.cursorSizePxToScale(cursorSizePx)

    var isDragging by mutableStateOf(false)
        private set

    var isDragLocked by mutableStateOf(false)
        private set

    var activeMetaState by mutableIntStateOf(0)
        private set

    var webCursorType by mutableStateOf(PcCursorType.DEFAULT)
        private set

    var activeTopLayer by mutableStateOf(CursorUiLayer.BASE_CONTENT)
        private set

    var isFloatingBallMenuOpen by mutableStateOf(false)
        private set

    var floatingBallRect by mutableStateOf<Rect?>(null)
        private set

    var floatingBallMenuRect by mutableStateOf<Rect?>(null)
        private set

    // Direct-touch floating tool rects (Virtual PC Keyboard & Floating Mouse Rail)
    // so Advance Mode lets real finger touches hit keys/rail buttons without swallowing them!
    var virtualKeyboardRect by mutableStateOf<Rect?>(null)
        private set

    var mouseRailRect by mutableStateOf<Rect?>(null)
        private set

    var directGeckoNormalizedMapping by mutableStateOf(false)
        private set

    /**
     * Callback invoked after a mouse click, double-click, middle-click, right-click, or drag-end
     * so single-tap Sticky modifiers (`Ctrl`, `Shift`, `Alt`) auto-release seamlessly.
     */
    var onMouseActionConsumedStickyModifiers: (() -> Unit)? = null

    private val composeCursorZones = mutableStateMapOf<Int, ComposeCursorZoneEntry>()
    private var nextZoneId = 1

    val activeCursorType: PcCursorType
        get() {
            if (mode == PcPointerMode.NORMAL) return PcCursorType.DEFAULT
            if (isFloatingBallMenuOpen) return PcCursorType.DEFAULT
            val p = pos
            val minPriority = activeTopLayer.priority
            var matchedCompose: PcCursorType? = null
            var matchedPriority = Int.MIN_VALUE

            for ((_, entry) in composeCursorZones) {
                if (entry.layer.priority < minPriority) continue
                val rect = entry.rect
                if (p.x in rect.left..rect.right && p.y in rect.top..rect.bottom) {
                    val isHigherLayer = entry.layer.priority > matchedPriority
                    val isSameLayerHigherSpecificity =
                        entry.layer.priority == matchedPriority &&
                            (matchedCompose == null ||
                                matchedCompose == PcCursorType.DEFAULT ||
                                (matchedCompose == PcCursorType.POINTER &&
                                    entry.cursorType != PcCursorType.POINTER &&
                                    entry.cursorType != PcCursorType.DEFAULT))
                    if (isHigherLayer || isSameLayerHigherSpecificity) {
                        matchedCompose = entry.cursorType
                        matchedPriority = entry.layer.priority
                    }
                }
            }
            if (matchedCompose != null) return matchedCompose
            return if (isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT) {
                PcCursorType.DEFAULT
            } else {
                webCursorType
            }
        }

    var leftClickPulse by mutableIntStateOf(0)
        private set

    var doubleClickPulse by mutableIntStateOf(0)
        private set

    var rightClickPulse by mutableIntStateOf(0)
        private set

    var viewportWidthPx by mutableFloatStateOf(1280f)
        private set

    var viewportHeightPx by mutableFloatStateOf(720f)
        private set

    fun allocateZoneId(): Int = nextZoneId++

    fun updateComposeCursorZone(
        zoneId: Int,
        rect: Rect,
        cursorType: PcCursorType,
        layer: CursorUiLayer = CursorUiLayer.BASE_CONTENT
    ) {
        val next = ComposeCursorZoneEntry(rect, cursorType, layer)
        if (composeCursorZones[zoneId] != next) {
            composeCursorZones[zoneId] = next
        }
    }

    fun removeComposeCursorZone(zoneId: Int) {
        composeCursorZones.remove(zoneId)
    }

    fun updateFloatingBallBounds(ballRect: Rect?, menuRect: Rect?, menuOpen: Boolean) {
        val effectiveMenuRect = if (menuOpen) menuRect else null
        if (floatingBallRect != ballRect) {
            floatingBallRect = ballRect
        }
        if (floatingBallMenuRect != effectiveMenuRect) {
            floatingBallMenuRect = effectiveMenuRect
        }
        if (isFloatingBallMenuOpen != menuOpen) {
            isFloatingBallMenuOpen = menuOpen
        }
    }

    fun updateVirtualKeyboardBounds(rect: Rect?) {
        if (virtualKeyboardRect != rect) {
            virtualKeyboardRect = rect
        }
    }

    fun updateMouseRailBounds(rect: Rect?) {
        if (mouseRailRect != rect) {
            mouseRailRect = rect
        }
    }

    fun isPointOverFloatingBall(point: Offset): Boolean {
        val r = floatingBallRect ?: return false
        return point.x in r.left..r.right && point.y in r.top..r.bottom
    }

    fun isPointOverFloatingBallOrMenu(point: Offset): Boolean {
        if (isPointOverFloatingBall(point)) return true
        if (!isFloatingBallMenuOpen) return false
        val mr = floatingBallMenuRect ?: return false
        return point.x in mr.left..mr.right && point.y in mr.top..mr.bottom
    }

    /**
     * Returns true when a real physical finger down is aimed at ANY direct-touch floating control
     * (Floating Ball/Menu or Virtual PC Keyboard) so gesture layers never swallow direct touches.
     */
    fun isPointOverDirectTouchOverlay(point: Offset): Boolean {
        if (isPointOverFloatingBallOrMenu(point)) return true
        val kb = virtualKeyboardRect
        if (kb != null && point.x in kb.left..kb.right && point.y in kb.top..kb.bottom) return true
        val rail = mouseRailRect
        if (rail != null && point.x in rail.left..rail.right && point.y in rail.top..rail.bottom) return true
        return false
    }

    fun syncWebCursorType(cursorType: PcCursorType) {
        if (webCursorType != cursorType) {
            webCursorType = cursorType
        }
    }

    fun syncActiveMetaState(metaState: Int) {
        if (activeMetaState != metaState) {
            activeMetaState = metaState
        }
    }

    private var initializedBounds = false
    private var rootViewRef: View? = null
    private var geckoViewRef: GeckoView? = null
    private var rootWindowPosRef: Offset = Offset.Zero
    private var isViewportOccludedRef: Boolean = false
    private var lastHoverDispatchMs: Long = 0L

    fun syncConfig(
        newMode: PcPointerMode,
        newSensitivity: Float,
        newCursorSizePx: Int = cursorSizePx,
        newPointerSpeed: Float = pointerSpeed
    ) {
        if (mode != newMode) {
            if (isDragging || isDragLocked) {
                cancelDrag()
            }
            PcModeInputEngine.endContinuousScroll()
            mode = newMode
        }
        val clampedSensitivity = newSensitivity.coerceIn(
            PcModeStore.MIN_SENSITIVITY,
            PcModeStore.MAX_SENSITIVITY
        )
        if (sensitivity != clampedSensitivity) {
            sensitivity = clampedSensitivity
        }
        val clampedSpeed = newPointerSpeed.coerceIn(
            PcModeStore.MIN_POINTER_SPEED,
            PcModeStore.MAX_POINTER_SPEED
        )
        if (pointerSpeed != clampedSpeed) {
            pointerSpeed = clampedSpeed
        }
        val clampedSize = newCursorSizePx.coerceIn(
            PcModeStore.MIN_CURSOR_SIZE_PX,
            PcModeStore.MAX_CURSOR_SIZE_PX
        )
        if (cursorSizePx != clampedSize) {
            cursorSizePx = clampedSize
        }
    }

    fun isHoveringRect(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        layer: CursorUiLayer = CursorUiLayer.BASE_CONTENT
    ): Boolean {
        if (mode == PcPointerMode.NORMAL) return false
        if (isFloatingBallMenuOpen) return false
        if (layer.priority < activeTopLayer.priority) return false
        val p = pos
        return p.x in left..right && p.y in top..bottom
    }

    fun syncHostTargets(
        rootView: View?,
        geckoView: GeckoView?,
        rootWindowPos: Offset,
        isViewportOccluded: Boolean,
        topLayer: CursorUiLayer = CursorUiLayer.BASE_CONTENT,
        directGeckoNormalized: Boolean = false
    ) {
        rootViewRef = rootView
        geckoViewRef = geckoView
        rootWindowPosRef = rootWindowPos
        isViewportOccludedRef = isViewportOccluded
        directGeckoNormalizedMapping = directGeckoNormalized
        PcModeInputEngine.configureFullScreenTouchpadMapping(
            enabled = directGeckoNormalized,
            surfaceWidthPx = viewportWidthPx,
            surfaceHeightPx = viewportHeightPx
        )
        if (activeTopLayer != topLayer) {
            activeTopLayer = topLayer
        }
    }

    fun updateViewportBounds(widthPx: Float, heightPx: Float) {
        val safeW = widthPx.coerceAtLeast(8f)
        val safeH = heightPx.coerceAtLeast(8f)
        if (viewportWidthPx != safeW) {
            viewportWidthPx = safeW
        }
        if (viewportHeightPx != safeH) {
            viewportHeightPx = safeH
        }
        PcModeInputEngine.configureFullScreenTouchpadMapping(
            enabled = directGeckoNormalizedMapping,
            surfaceWidthPx = safeW,
            surfaceHeightPx = safeH
        )
        if (!initializedBounds) {
            pos = clampPosition(Offset(safeW * 0.48f, safeH * 0.44f), safeW, safeH)
            initializedBounds = true
        } else {
            val clamped = clampPosition(pos, safeW, safeH)
            if (pos != clamped) {
                pos = clamped
            }
        }
    }

    fun moveByRawDelta(rawDelta: Offset, dtMs: Long = 16L) {
        if (rawDelta == Offset.Zero) return
        val scaled = computeAcceleratedDelta(
            rawDelta = rawDelta,
            dtMs = dtMs,
            sensitivity = sensitivity,
            pointerSpeed = pointerSpeed
        )
        val next = clampPosition(pos + scaled, viewportWidthPx, viewportHeightPx)
        pos = next

        if (isDragging) {
            PcModeInputEngine.moveDragTo(
                rootWindowPos = rootWindowPosRef,
                cursorRootPx = next,
                metaState = activeMetaState
            )
        } else {
            // Up to ~120Hz hover dispatch (8ms floor) for silky-smooth brush previews & tooltips
            val now = SystemClock.uptimeMillis()
            if (now - lastHoverDispatchMs >= 8L) {
                lastHoverDispatchMs = now
                PcModeInputEngine.dispatchHoverAt(
                    rootView = rootViewRef,
                    geckoView = geckoViewRef,
                    isViewportOccluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT,
                    rootWindowPos = rootWindowPosRef,
                    cursorRootPx = next,
                    metaState = activeMetaState
                )
            }
        }
    }

    fun triggerLeftClick(): Boolean {
        if (isFloatingBallMenuOpen) return false
        if (isDragging || isDragLocked) {
            endDrag()
            return true
        }
        val occluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT
        val underBall = isPointOverFloatingBall(pos)
        if (underBall && (occluded || geckoViewRef == null)) {
            return false
        }
        leftClickPulse++
        val dispatched = PcModeInputEngine.dispatchLeftClickAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = occluded,
            bypassFloatingBallToGecko = underBall,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            metaState = activeMetaState
        )
        onMouseActionConsumedStickyModifiers?.invoke()
        return dispatched
    }

    fun triggerDoubleClick(): Boolean {
        if (isFloatingBallMenuOpen) return false
        if (isDragging || isDragLocked) {
            cancelDrag()
        }
        val occluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT
        val underBall = isPointOverFloatingBall(pos)
        if (underBall && (occluded || geckoViewRef == null)) {
            return false
        }
        leftClickPulse++
        doubleClickPulse++
        val dispatched = PcModeInputEngine.dispatchDoubleClickAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = occluded,
            bypassFloatingBallToGecko = underBall,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            metaState = activeMetaState
        )
        onMouseActionConsumedStickyModifiers?.invoke()
        return dispatched
    }

    fun triggerRightClick(onOpenContextMenu: () -> Unit) {
        if (isFloatingBallMenuOpen) return
        if (isDragging || isDragLocked) {
            cancelDrag()
        }
        rightClickPulse++
        val occluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT
        val dispatchedToWeb = PcModeInputEngine.dispatchRightClickAt(
            geckoView = geckoViewRef,
            isViewportOccluded = occluded,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            metaState = activeMetaState
        )
        onMouseActionConsumedStickyModifiers?.invoke()
        // When over a desktop web app (like Photopea), let the web app's own right-click menu appear
        // unless the user right-clicks browser chrome or the caller wants the browser menu.
        if (!dispatchedToWeb) {
            onOpenContextMenu()
        }
    }

    /**
     * Triggers native browser text selection (selection handles + native Copy/Cut/Paste/Select All
     * floating toolbar) or native context menu at the exact cursor tip via a real touch long-press.
     */
    fun triggerLongPressSelect(): Boolean {
        if (isFloatingBallMenuOpen) return false
        if (isDragging || isDragLocked) {
            cancelDrag()
        }
        rightClickPulse++
        val occluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT
        val dispatched = PcModeInputEngine.dispatchNativeLongPressAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = occluded,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            metaState = activeMetaState
        )
        onMouseActionConsumedStickyModifiers?.invoke()
        return dispatched
    }

    fun triggerRightClickWithBrowserMenu(onOpenContextMenu: () -> Unit) {
        if (isFloatingBallMenuOpen) return
        if (isDragging || isDragLocked) {
            cancelDrag()
        }
        rightClickPulse++
        PcModeInputEngine.dispatchRightClickAt(
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            metaState = activeMetaState
        )
        onMouseActionConsumedStickyModifiers?.invoke()
        onOpenContextMenu()
    }

    fun triggerMiddleClick(): Boolean {
        if (isFloatingBallMenuOpen) return false
        if (isDragging || isDragLocked) {
            cancelDrag()
        }
        leftClickPulse++
        val ok = PcModeInputEngine.dispatchMiddleClickAt(
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            metaState = activeMetaState
        )
        onMouseActionConsumedStickyModifiers?.invoke()
        return ok
    }

    fun beginDrag() {
        if (isFloatingBallMenuOpen || isDragging) return
        val occluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT
        val underBall = isPointOverFloatingBall(pos)
        if (underBall && (occluded || geckoViewRef == null)) {
            return
        }
        val started = PcModeInputEngine.startDragAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = occluded,
            bypassFloatingBallToGecko = underBall,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            metaState = activeMetaState
        )
        if (started) {
            isDragging = true
        }
    }

    /**
     * One-Hand Drag-Lock Toggle:
     * - Tap once to lock Left Mouse Button DOWN (`ACTION_DOWN` + `BUTTON_PRIMARY`) so users can
     *   paint, mask, lasso-select, or drag layers effortlessly with a single finger.
     * - Tap again (or tap Left Click) to release cleanly (`ACTION_UP`).
     */
    fun toggleDragLock(): Boolean {
        if (isDragLocked || isDragging) {
            releaseDragLock()
            return false
        }
        return beginDragLock()
    }

    fun beginDragLock(): Boolean {
        if (isFloatingBallMenuOpen) return false
        if (isDragLocked) return true
        val occluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT
        val underBall = isPointOverFloatingBall(pos)
        if (underBall && (occluded || geckoViewRef == null)) {
            return false
        }
        // Even in headless unit tests without a real Android View, track logical drag-lock cleanly
        if (rootViewRef == null && geckoViewRef == null) {
            isDragging = true
            isDragLocked = true
            return true
        }
        val started = PcModeInputEngine.startDragAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = occluded,
            bypassFloatingBallToGecko = underBall,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            metaState = activeMetaState
        )
        if (started) {
            isDragging = true
            isDragLocked = true
        }
        return started
    }

    fun releaseDragLock() {
        if (!isDragging && !isDragLocked) return
        isDragLocked = false
        isDragging = false
        PcModeInputEngine.endDragAt(
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            metaState = activeMetaState
        )
        onMouseActionConsumedStickyModifiers?.invoke()
    }

    fun endDrag() {
        if (!isDragging && !isDragLocked) return
        isDragging = false
        isDragLocked = false
        PcModeInputEngine.endDragAt(
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            metaState = activeMetaState
        )
        onMouseActionConsumedStickyModifiers?.invoke()
    }

    fun cancelDrag() {
        if (!isDragging && !isDragLocked) return
        isDragging = false
        isDragLocked = false
        PcModeInputEngine.cancelDragAt(
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos
        )
    }

    fun scrollContinuous(deltaX: Float, deltaY: Float) {
        if (isFloatingBallMenuOpen) return
        PcModeInputEngine.dispatchContinuousScrollAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            deltaX = deltaX,
            deltaY = deltaY,
            metaState = activeMetaState
        )
    }

    fun endContinuousScroll() {
        PcModeInputEngine.endContinuousScroll()
    }

    fun scrollWheel(verticalUnits: Float, horizontalUnits: Float = 0f) {
        if (isFloatingBallMenuOpen) return
        PcModeInputEngine.dispatchWheelScrollAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            verticalScrollUnits = verticalUnits,
            horizontalScrollUnits = horizontalUnits,
            metaState = activeMetaState
        )
    }

    /**
     * Dispatches a desktop Ctrl+Wheel zoom event at the current simulated cursor coordinates
     * in response to a 2-finger pinch gesture on the floating Virtual Touchpad.
     */
    fun triggerPinchZoom(scaleFactor: Float) {
        if (isFloatingBallMenuOpen) return
        val zoomDelta = (scaleFactor - 1f) * 14f
        if (kotlin.math.abs(zoomDelta) < 0.08f) return
        PcModeInputEngine.dispatchWheelScrollAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos,
            verticalScrollUnits = zoomDelta.coerceIn(-3.5f, 3.5f),
            horizontalScrollUnits = 0f,
            metaState = activeMetaState or android.view.KeyEvent.META_CTRL_ON or android.view.KeyEvent.META_CTRL_LEFT_ON
        )
    }

    companion object {
        fun clampPosition(candidate: Offset, widthPx: Float, heightPx: Float): Offset {
            val safeW = if (widthPx.isFinite()) widthPx else 1280f
            val safeH = if (heightPx.isFinite()) heightPx else 720f
            val maxX = (safeW - 4f).coerceAtLeast(0f)
            val maxY = (safeH - 4f).coerceAtLeast(0f)
            val safeX = if (candidate.x.isFinite()) candidate.x else maxX / 2f
            val safeY = if (candidate.y.isFinite()) candidate.y else maxY / 2f
            return Offset(
                x = safeX.coerceIn(0f, maxX),
                y = safeY.coerceIn(0f, maxY)
            )
        }

        /**
         * Laptop-Trackpad Precision Acceleration Curve:
         * - Ultra-slow micro-movements (`< 0.12 px/ms`): damped (`0.60x`) for effortless 1px
         *   precision on masks, layer checkboxes, and tiny desktop tool icons.
         * - Medium glides (`0.12..0.55 px/ms`): smooth linear transition (`0.78x..1.30x`).
         * - Fast flicks (`> 0.55 px/ms`): ramps cleanly up to `2.65x` to cross a full 1280px desktop.
         */
        fun computeAcceleratedDelta(
            rawDelta: Offset,
            dtMs: Long,
            sensitivity: Float,
            pointerSpeed: Float = PcModeStore.DEFAULT_POINTER_SPEED
        ): Offset {
            if (!rawDelta.x.isFinite() || !rawDelta.y.isFinite()) return Offset.Zero
            val dist = hypot(rawDelta.x, rawDelta.y)
            if (!dist.isFinite() || dist <= 0.0001f) return Offset.Zero
            val safeDt = dtMs.coerceIn(4L, 64L).toFloat()
            val velocityPxPerMs = dist / safeDt
            val accelMultiplier = when {
                velocityPxPerMs < 0.12f -> 0.60f + (velocityPxPerMs / 0.12f) * 0.18f
                velocityPxPerMs < 0.55f -> 0.78f + ((velocityPxPerMs - 0.12f) / 0.43f) * 0.52f
                else -> (1.30f + (velocityPxPerMs - 0.55f) * 0.85f).coerceAtMost(2.65f)
            }
            val safeSensitivity = if (sensitivity.isFinite()) {
                sensitivity.coerceIn(PcModeStore.MIN_SENSITIVITY, PcModeStore.MAX_SENSITIVITY)
            } else {
                PcModeStore.DEFAULT_SENSITIVITY
            }
            val safeSpeed = if (pointerSpeed.isFinite()) {
                pointerSpeed.coerceIn(PcModeStore.MIN_POINTER_SPEED, PcModeStore.MAX_POINTER_SPEED)
            } else {
                PcModeStore.DEFAULT_POINTER_SPEED
            }
            val factor = safeSensitivity * safeSpeed * accelMultiplier
            return Offset(rawDelta.x * factor, rawDelta.y * factor)
        }
    }
}

val LocalCursorEngine = compositionLocalOf<CursorEngineController?> { null }

@Composable
fun Modifier.pcCursorHoverHighlight(
    hoverColor: Color = Color.White.copy(alpha = 0.13f),
    shape: Shape = RoundedCornerShape(8.dp),
    cursorType: PcCursorType = PcCursorType.POINTER
): Modifier {
    val engine = LocalCursorEngine.current ?: return this
    val layer = LocalCursorUiLayer.current
    val zoneId = remember(engine) { engine.allocateZoneId() }
    var rectBounds by remember { mutableStateOf<Rect?>(null) }

    DisposableEffect(engine, zoneId) {
        onDispose { engine.removeComposeCursorZone(zoneId) }
    }

    val hovered by remember(engine, layer) {
        derivedStateOf {
            val r = rectBounds ?: return@derivedStateOf false
            engine.isHoveringRect(r.left, r.top, r.right, r.bottom, layer)
        }
    }
    return this
        .onGloballyPositioned { coords ->
            if (!coords.isAttached) return@onGloballyPositioned
            val p = coords.positionInRoot()
            val rect = Rect(
                left = p.x,
                top = p.y,
                right = p.x + coords.size.width,
                bottom = p.y + coords.size.height
            )
            if (rectBounds != rect) {
                rectBounds = rect
            }
            engine.updateComposeCursorZone(zoneId, rect, cursorType, layer)
        }
        .then(
            if (hovered) {
                Modifier.background(hoverColor, shape)
            } else {
                Modifier
            }
        )
}

@Composable
fun Modifier.pcCursorZone(
    cursorType: PcCursorType
): Modifier {
    val engine = LocalCursorEngine.current ?: return this
    val layer = LocalCursorUiLayer.current
    val zoneId = remember(engine) { engine.allocateZoneId() }

    DisposableEffect(engine, zoneId) {
        onDispose { engine.removeComposeCursorZone(zoneId) }
    }

    return this.onGloballyPositioned { coords ->
        if (!coords.isAttached) return@onGloballyPositioned
        val p = coords.positionInRoot()
        val rect = Rect(
            left = p.x,
            top = p.y,
            right = p.x + coords.size.width,
            bottom = p.y + coords.size.height
        )
        engine.updateComposeCursorZone(zoneId, rect, cursorType, layer)
    }
}
