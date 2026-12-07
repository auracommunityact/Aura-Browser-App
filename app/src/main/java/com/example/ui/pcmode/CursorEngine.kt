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
 * Dedicated Global Cursor State & 60fps Controller for VEYRA PC Mode.
 * Manages:
 * - [mode]: `NORMAL`, `CLASSIC`, or `ADVANCE`
 * - [pos]: `(x, y)` clamped strictly within `0..(viewportWidth - 4)` and `0..(viewportHeight - 4)`
 * - [sensitivity]: `0.8f..3.0f` (default `1.6f`) with smooth velocity acceleration
 * - [cursorSizePx]: `16px..48px` (default `24px`) for dynamic vector scaling
 * - [activeTopLayer]: enforces strict topmost popup/modal layer isolation
 * - [floatingBallRect] / [floatingBallMenuRect]: direct-finger-only exclusion regions ignored by the virtual arrow
 * - [isDragging]: active click-and-drag state for text selection, sliders, scrollbars & windows
 * - Visual feedback triggers: [leftClickPulse], [doubleClickPulse], [rightClickPulse]
 */
@Stable
class CursorEngineController(
    initialMode: PcPointerMode = PcPointerMode.CLASSIC,
    initialSensitivity: Float = PcModeStore.DEFAULT_SENSITIVITY,
    initialCursorSizePx: Int = PcModeStore.DEFAULT_CURSOR_SIZE_PX
) {
    var mode by mutableStateOf(initialMode)
        private set

    var pos by mutableStateOf(Offset(260f, 180f))
        private set

    var sensitivity by mutableFloatStateOf(
        initialSensitivity.coerceIn(PcModeStore.MIN_SENSITIVITY, PcModeStore.MAX_SENSITIVITY)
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

    private val composeCursorZones = mutableStateMapOf<Int, ComposeCursorZoneEntry>()
    private var nextZoneId = 1

    /**
     * Resolves the active cursor icon dynamically while strictly respecting:
     * 1. Direct-finger-only Floating Ball exclusion (virtual arrow ignores ball & its menu).
     * 2. Active Topmost Layer isolation (background layers never affect cursor behind an open popup/modal).
     * 3. Native Compose UI hover zones at or above [activeTopLayer].
     * 4. Real-time DOM cursor type from `document.elementFromPoint(x, y)` when unoccluded over GeckoView.
     */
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
        composeCursorZones[zoneId] = ComposeCursorZoneEntry(rect, cursorType, layer)
    }

    fun removeComposeCursorZone(zoneId: Int) {
        composeCursorZones.remove(zoneId)
    }

    fun updateFloatingBallBounds(ballRect: Rect?, menuRect: Rect?, menuOpen: Boolean) {
        floatingBallRect = ballRect
        floatingBallMenuRect = if (menuOpen) menuRect else null
        isFloatingBallMenuOpen = menuOpen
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

    fun syncWebCursorType(cursorType: PcCursorType) {
        if (webCursorType != cursorType) {
            webCursorType = cursorType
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
        newCursorSizePx: Int = cursorSizePx
    ) {
        if (mode != newMode) {
            if (isDragging) {
                cancelDrag()
            }
            PcModeInputEngine.endContinuousScroll()
            mode = newMode
        }
        sensitivity = newSensitivity.coerceIn(PcModeStore.MIN_SENSITIVITY, PcModeStore.MAX_SENSITIVITY)
        cursorSizePx = newCursorSizePx.coerceIn(
            PcModeStore.MIN_CURSOR_SIZE_PX,
            PcModeStore.MAX_CURSOR_SIZE_PX
        )
    }

    /**
     * Returns true ONLY when the virtual mouse cursor is visible, hovering directly inside
     * [left]..[right] / [top]..[bottom], the Floating Ball Menu is not blocking, AND [layer]
     * is not occluded by a higher-priority active modal/popup layer.
     */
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
        topLayer: CursorUiLayer = CursorUiLayer.BASE_CONTENT
    ) {
        rootViewRef = rootView
        geckoViewRef = geckoView
        rootWindowPosRef = rootWindowPos
        isViewportOccludedRef = isViewportOccluded
        if (activeTopLayer != topLayer) {
            activeTopLayer = topLayer
        }
    }

    fun updateViewportBounds(widthPx: Float, heightPx: Float) {
        val safeW = widthPx.coerceAtLeast(8f)
        val safeH = heightPx.coerceAtLeast(8f)
        viewportWidthPx = safeW
        viewportHeightPx = safeH
        if (!initializedBounds) {
            pos = clampPosition(Offset(safeW * 0.48f, safeH * 0.44f), safeW, safeH)
            initializedBounds = true
        } else {
            pos = clampPosition(pos, safeW, safeH)
        }
    }

    fun moveByRawDelta(rawDelta: Offset, dtMs: Long = 16L) {
        if (rawDelta == Offset.Zero) return
        val scaled = computeAcceleratedDelta(
            rawDelta = rawDelta,
            dtMs = dtMs,
            sensitivity = sensitivity
        )
        val next = clampPosition(pos + scaled, viewportWidthPx, viewportHeightPx)
        pos = next

        if (isDragging) {
            PcModeInputEngine.moveDragTo(
                rootWindowPos = rootWindowPosRef,
                cursorRootPx = next
            )
        } else {
            // Throttle hover dispatch & live DOM cursor probing to ~60Hz while position updates every frame
            val now = SystemClock.uptimeMillis()
            if (now - lastHoverDispatchMs >= 14L) {
                lastHoverDispatchMs = now
                PcModeInputEngine.dispatchHoverAt(
                    rootView = rootViewRef,
                    geckoView = geckoViewRef,
                    isViewportOccluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT,
                    rootWindowPos = rootWindowPosRef,
                    cursorRootPx = next
                )
            }
        }
    }

    fun triggerLeftClick(): Boolean {
        if (isFloatingBallMenuOpen) return false
        if (isDragging) {
            endDrag()
            return true
        }
        val occluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT
        val underBall = isPointOverFloatingBall(pos)
        // If virtual cursor is positioned directly under the Floating Ball over Compose UI
        // (no webpage beneath), ignore so the Floating Ball is NEVER triggered by the virtual arrow.
        if (underBall && (occluded || geckoViewRef == null)) {
            return false
        }
        leftClickPulse++
        return PcModeInputEngine.dispatchLeftClickAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = occluded,
            bypassFloatingBallToGecko = underBall,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos
        )
    }

    fun triggerDoubleClick(): Boolean {
        if (isFloatingBallMenuOpen) return false
        if (isDragging) {
            cancelDrag()
        }
        val occluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT
        val underBall = isPointOverFloatingBall(pos)
        if (underBall && (occluded || geckoViewRef == null)) {
            return false
        }
        leftClickPulse++
        doubleClickPulse++
        return PcModeInputEngine.dispatchDoubleClickAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = occluded,
            bypassFloatingBallToGecko = underBall,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos
        )
    }

    fun triggerRightClick(onOpenContextMenu: () -> Unit) {
        if (isFloatingBallMenuOpen) return
        if (isDragging) {
            cancelDrag()
        }
        rightClickPulse++
        PcModeInputEngine.dispatchRightClickAt(
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef || activeTopLayer != CursorUiLayer.BASE_CONTENT,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos
        )
        onOpenContextMenu()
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
            cursorRootPx = pos
        )
        if (started) {
            isDragging = true
        }
    }

    fun endDrag() {
        if (!isDragging) return
        isDragging = false
        PcModeInputEngine.endDragAt(
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos
        )
    }

    fun cancelDrag() {
        if (!isDragging) return
        isDragging = false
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
            deltaY = deltaY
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
            horizontalScrollUnits = horizontalUnits
        )
    }

    companion object {
        /**
         * Clamps pointer strictly within `0..(width - 4)` and `0..(height - 4)`.
         */
        fun clampPosition(candidate: Offset, widthPx: Float, heightPx: Float): Offset {
            val maxX = (widthPx - 4f).coerceAtLeast(0f)
            val maxY = (heightPx - 4f).coerceAtLeast(0f)
            return Offset(
                x = candidate.x.coerceIn(0f, maxX),
                y = candidate.y.coerceIn(0f, maxY)
            )
        }

        /**
         * Precision-first velocity acceleration curve:
         * - Tiny micro-adjustments (`< 2px/frame`) stay crisp with minimal gain for exact button targeting.
         * - Fast swipes smoothly ramp up acceleration up to `2.45x` to traverse full 1280px desktops in one flick.
         */
        fun computeAcceleratedDelta(
            rawDelta: Offset,
            dtMs: Long,
            sensitivity: Float
        ): Offset {
            val dist = hypot(rawDelta.x, rawDelta.y)
            if (dist <= 0.0001f) return Offset.Zero
            val safeDt = dtMs.coerceIn(4L, 64L).toFloat()
            val velocityPxPerMs = dist / safeDt
            val accelMultiplier = when {
                velocityPxPerMs < 0.15f -> 0.88f
                velocityPxPerMs < 0.60f -> 1.0f + (velocityPxPerMs - 0.15f) * 0.65f
                else -> (1.29f + (velocityPxPerMs - 0.60f) * 0.72f).coerceAtMost(2.45f)
            }
            val factor = sensitivity.coerceIn(PcModeStore.MIN_SENSITIVITY, PcModeStore.MAX_SENSITIVITY) * accelMultiplier
            return Offset(rawDelta.x * factor, rawDelta.y * factor)
        }
    }
}

val LocalCursorEngine = compositionLocalOf<CursorEngineController?> { null }

/**
 * Lightweight 60fps-safe hover highlight + dynamic cursor shape registration for Desktop PC Mode
 * buttons, menu items, and modal rows — strictly obeying [LocalCursorUiLayer] isolation.
 */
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
            val p = coords.positionInRoot()
            val rect = Rect(
                left = p.x,
                top = p.y,
                right = p.x + coords.size.width,
                bottom = p.y + coords.size.height
            )
            rectBounds = rect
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

/**
 * Registers a Compose area (e.g., Address Bar I-Beam text field or Draggable Header move handle)
 * so the virtual cursor switches icon cleanly when hovering over native desktop chrome,
 * strictly obeying [LocalCursorUiLayer] isolation.
 */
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
