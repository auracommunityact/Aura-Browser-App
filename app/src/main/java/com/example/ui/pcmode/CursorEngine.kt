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
 * Dedicated Global Cursor State & 60fps Controller for VEYRA PC Mode.
 * Manages:
 * - [mode]: `NORMAL`, `CLASSIC`, or `ADVANCE`
 * - [pos]: `(x, y)` clamped strictly within `0..(viewportWidth - 4)` and `0..(viewportHeight - 4)`
 * - [sensitivity]: `0.8f..3.0f` (default `1.6f`) with smooth velocity acceleration
 * - [isDragging]: active click-and-drag state for text selection, sliders, scrollbars & windows
 * - Visual feedback triggers: [leftClickPulse], [doubleClickPulse], [rightClickPulse]
 */
@Stable
class CursorEngineController(
    initialMode: PcPointerMode = PcPointerMode.CLASSIC,
    initialSensitivity: Float = PcModeStore.DEFAULT_SENSITIVITY,
    initialCursorSizePercent: Int = PcModeStore.DEFAULT_CURSOR_SIZE_PERCENT
) {
    var mode by mutableStateOf(initialMode)
        private set

    var pos by mutableStateOf(Offset(260f, 180f))
        private set

    var sensitivity by mutableFloatStateOf(
        initialSensitivity.coerceIn(PcModeStore.MIN_SENSITIVITY, PcModeStore.MAX_SENSITIVITY)
    )
        private set

    var cursorSizePercent by mutableIntStateOf(
        initialCursorSizePercent.coerceIn(PcModeStore.MIN_CURSOR_SIZE_PERCENT, PcModeStore.MAX_CURSOR_SIZE_PERCENT)
    )
        private set

    val cursorScale: Float
        get() = PcModeStore.cursorSizePercentToScale(cursorSizePercent)

    var isDragging by mutableStateOf(false)
        private set

    var webCursorType by mutableStateOf(PcCursorType.DEFAULT)
        private set

    private val composeCursorZones = mutableStateMapOf<Int, Pair<Rect, PcCursorType>>()
    private var nextZoneId = 1

    /**
     * Resolves the active cursor icon dynamically:
     * 1. Native Compose UI hover zones (address bar I-beam, toolbar buttons hand pointer,
     *    draggable headers move arrows) take priority when the cursor is over them.
     * 2. Otherwise, when over the unoccluded GeckoView webpage/iframe, uses the real-time
     *    DOM cursor type reported via `document.elementFromPoint(x, y)`.
     */
    val activeCursorType: PcCursorType
        get() {
            if (mode == PcPointerMode.NORMAL) return PcCursorType.DEFAULT
            val p = pos
            var matchedCompose: PcCursorType? = null
            for ((_, entry) in composeCursorZones) {
                val rect = entry.first
                if (p.x in rect.left..rect.right && p.y in rect.top..rect.bottom) {
                    matchedCompose = entry.second
                    // Specific non-default zones (TEXT/MOVE/RESIZE) override generic POINTER
                    if (matchedCompose != PcCursorType.POINTER && matchedCompose != PcCursorType.DEFAULT) {
                        break
                    }
                }
            }
            if (matchedCompose != null) return matchedCompose
            return if (isViewportOccludedRef) PcCursorType.DEFAULT else webCursorType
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

    fun updateComposeCursorZone(zoneId: Int, rect: Rect, cursorType: PcCursorType) {
        composeCursorZones[zoneId] = rect to cursorType
    }

    fun removeComposeCursorZone(zoneId: Int) {
        composeCursorZones.remove(zoneId)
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
        newCursorSizePercent: Int = cursorSizePercent
    ) {
        if (mode != newMode) {
            if (isDragging) {
                cancelDrag()
            }
            PcModeInputEngine.endContinuousScroll()
            mode = newMode
        }
        sensitivity = newSensitivity.coerceIn(PcModeStore.MIN_SENSITIVITY, PcModeStore.MAX_SENSITIVITY)
        cursorSizePercent = newCursorSizePercent.coerceIn(
            PcModeStore.MIN_CURSOR_SIZE_PERCENT,
            PcModeStore.MAX_CURSOR_SIZE_PERCENT
        )
    }

    /**
     * Returns true when the virtual mouse cursor is visible and hovering directly inside [boundsInRoot].
     */
    fun isHoveringRect(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        if (mode == PcPointerMode.NORMAL) return false
        val p = pos
        return p.x in left..right && p.y in top..bottom
    }

    fun syncHostTargets(
        rootView: View?,
        geckoView: GeckoView?,
        rootWindowPos: Offset,
        isViewportOccluded: Boolean
    ) {
        rootViewRef = rootView
        geckoViewRef = geckoView
        rootWindowPosRef = rootWindowPos
        isViewportOccludedRef = isViewportOccluded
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
            // Throttle hover dispatch to ~60Hz while position updates smoothly every frame
            val now = SystemClock.uptimeMillis()
            if (now - lastHoverDispatchMs >= 14L) {
                lastHoverDispatchMs = now
                PcModeInputEngine.dispatchHoverAt(
                    rootView = rootViewRef,
                    geckoView = geckoViewRef,
                    isViewportOccluded = isViewportOccludedRef,
                    rootWindowPos = rootWindowPosRef,
                    cursorRootPx = next
                )
            }
        }
    }

    fun triggerLeftClick(): Boolean {
        if (isDragging) {
            endDrag()
            return true
        }
        leftClickPulse++
        return PcModeInputEngine.dispatchLeftClickAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos
        )
    }

    fun triggerDoubleClick(): Boolean {
        if (isDragging) {
            cancelDrag()
        }
        leftClickPulse++
        doubleClickPulse++
        return PcModeInputEngine.dispatchDoubleClickAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos
        )
    }

    fun triggerRightClick(onOpenContextMenu: () -> Unit) {
        if (isDragging) {
            cancelDrag()
        }
        rightClickPulse++
        PcModeInputEngine.dispatchRightClickAt(
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef,
            rootWindowPos = rootWindowPosRef,
            cursorRootPx = pos
        )
        onOpenContextMenu()
    }

    fun beginDrag() {
        if (isDragging) return
        val started = PcModeInputEngine.startDragAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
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
        PcModeInputEngine.dispatchContinuousScrollAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef,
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
        PcModeInputEngine.dispatchWheelScrollAt(
            rootView = rootViewRef,
            geckoView = geckoViewRef,
            isViewportOccluded = isViewportOccludedRef,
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
 * buttons, menu items, and modal rows.
 */
@Composable
fun Modifier.pcCursorHoverHighlight(
    hoverColor: Color = Color.White.copy(alpha = 0.13f),
    shape: Shape = RoundedCornerShape(8.dp),
    cursorType: PcCursorType = PcCursorType.POINTER
): Modifier {
    val engine = LocalCursorEngine.current ?: return this
    val zoneId = remember(engine) { engine.allocateZoneId() }
    var rectBounds by remember { mutableStateOf<Rect?>(null) }

    DisposableEffect(engine, zoneId) {
        onDispose { engine.removeComposeCursorZone(zoneId) }
    }

    val hovered by remember(engine) {
        derivedStateOf {
            val r = rectBounds ?: return@derivedStateOf false
            engine.isHoveringRect(r.left, r.top, r.right, r.bottom)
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
            engine.updateComposeCursorZone(zoneId, rect, cursorType)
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
 * so the virtual cursor switches icon cleanly when hovering over native desktop chrome.
 */
@Composable
fun Modifier.pcCursorZone(
    cursorType: PcCursorType
): Modifier {
    val engine = LocalCursorEngine.current ?: return this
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
        engine.updateComposeCursorZone(zoneId, rect, cursorType)
    }
}
