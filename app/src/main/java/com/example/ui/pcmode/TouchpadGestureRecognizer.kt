package com.example.ui.pcmode

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import kotlin.math.hypot

/**
 * Pure, testable scheduler abstraction so gesture timeouts (single-click disambiguation,
 * tap-and-hold drag promotion, and 550ms long-press right-click) work identically on Android
 * and in deterministic JVM Robolectric tests.
 */
interface GestureScheduler {
    fun schedule(delayMs: Long, task: Runnable): Any
    fun cancel(token: Any)
}

class MainLooperGestureScheduler : GestureScheduler {
    private val handler = Handler(Looper.getMainLooper())
    override fun schedule(delayMs: Long, task: Runnable): Any {
        handler.postDelayed(task, delayMs)
        return task
    }
    override fun cancel(token: Any) {
        (token as? Runnable)?.let { handler.removeCallbacks(it) }
    }
}

data class TouchPointSample(
    val id: Long,
    val position: Offset
)

interface TouchpadGestureCallbacks {
    fun onMoveCursor(rawDelta: Offset, dtMs: Long)
    fun onLeftClick()
    fun onDoubleClick()
    fun onRightClick()
    fun onDragStart()
    fun onDragEnd()
    fun onTwoFingerScroll(deltaX: Float, deltaY: Float)
    fun onTwoFingerScrollEnd()
}

/**
 * Complete State-Machine Gesture Recognizer shared by Advance Mode (full-screen invisible touchpad)
 * and Classic Mode (floating glassmorphic trackpad surface).
 *
 * Supported Gestures:
 * 1. **1-Finger Move**: Smooth `(dx, dy)` delta movement with frame timing for velocity acceleration.
 * 2. **1-Finger Quick Tap** (`< 200ms`, movement `< 8px`): Left-Click at exact arrow tip.
 * 3. **1-Finger Double Tap** (two quick taps within `300ms`): Double-Click (`dblclick` + word selection).
 * 4. **1-Finger Tap-and-Hold / Drag** (tap, then touch down again within `250ms` and drag/hold):
 *    Enters Drag Mode (`onDragStart`), streams cursor movement while dragging, and finishes with `onDragEnd`.
 * 5. **2-Finger Drag** (Up/Down/Left/Right): Smooth multi-directional scrolling under cursor.
 * 6. **2-Finger Tap** OR **1-Finger Long Press (`>= 550ms` without moving)**: Right-Click + Context Menu.
 */
class TouchpadGestureRecognizer(
    private val callbacks: TouchpadGestureCallbacks,
    private val scheduler: GestureScheduler = MainLooperGestureScheduler(),
    private val tapMoveSlopPx: Float = DEFAULT_TAP_SLOP_PX,
    private val twoFingerTapSlopPx: Float = DEFAULT_TWO_FINGER_TAP_SLOP_PX
) {
    private enum class Phase {
        IDLE,
        ONE_FINGER_DOWN,
        SECOND_TAP_CANDIDATE,
        DRAGGING,
        TWO_FINGER_ACTIVE,
        LONG_PRESS_FIRED
    }

    private var phase: Phase = Phase.IDLE
    private var gestureStartTimeMs: Long = 0L
    private var lastFrameTimeMs: Long = 0L
    private var singleMoveTotalPx: Float = 0f
    private var twoFingerMoveTotalPx: Float = 0f
    private var maxPointerCountInGesture: Int = 0
    private var previousPoints: Map<Long, Offset> = emptyMap()

    // Tap / Double-Tap / Tap-and-Hold Drag state
    private var lastTapUpTimeMs: Long = -10_000L
    private var pendingSingleClickToken: Any? = null
    private var longPressToken: Any? = null
    private var tapHoldPromoteToken: Any? = null
    private var isTwoFingerScrolling: Boolean = false

    fun reset() {
        cancelAllTimers()
        if (phase == Phase.DRAGGING) {
            callbacks.onDragEnd()
        }
        if (isTwoFingerScrolling) {
            isTwoFingerScrolling = false
            callbacks.onTwoFingerScrollEnd()
        }
        phase = Phase.IDLE
        previousPoints = emptyMap()
        singleMoveTotalPx = 0f
        twoFingerMoveTotalPx = 0f
        maxPointerCountInGesture = 0
    }

    /**
     * Feeds a native Android [MotionEvent] (used by [GeckoView]'s `OnTouchListener` in Advance mode).
     */
    fun onAndroidMotionEvent(event: MotionEvent) {
        val action = event.actionMasked
        val now = event.eventTime
        when (action) {
            MotionEvent.ACTION_CANCEL -> {
                reset()
                return
            }
            MotionEvent.ACTION_UP -> {
                onFrame(emptyList(), now)
                return
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val upIndex = event.actionIndex
                val active = buildList(event.pointerCount - 1) {
                    for (i in 0 until event.pointerCount) {
                        if (i != upIndex) {
                            add(
                                TouchPointSample(
                                    id = event.getPointerId(i).toLong(),
                                    position = Offset(event.getX(i), event.getY(i))
                                )
                            )
                        }
                    }
                }
                onFrame(active, now)
                return
            }
            else -> {
                val active = buildList(event.pointerCount) {
                    for (i in 0 until event.pointerCount) {
                        add(
                            TouchPointSample(
                                id = event.getPointerId(i).toLong(),
                                position = Offset(event.getX(i), event.getY(i))
                            )
                        )
                    }
                }
                onFrame(active, now)
            }
        }
    }

    /**
     * Core frame ingestion API used by both Jetpack Compose `pointerInput` and Android `MotionEvent`.
     * Pass the list of currently pressed pointers (`emptyList()` when all fingers lift).
     */
    fun onFrame(pressedPointers: List<TouchPointSample>, timestampMs: Long) {
        if (pressedPointers.isEmpty()) {
            handleAllPointersUp(timestampMs)
            return
        }

        val count = pressedPointers.size
        maxPointerCountInGesture = maxOf(maxPointerCountInGesture, count)

        if (phase == Phase.IDLE) {
            handleGestureStart(pressedPointers, timestampMs)
            return
        }

        val dtMs = (timestampMs - lastFrameTimeMs).coerceIn(1L, 64L)
        lastFrameTimeMs = timestampMs

        // Transition into 2-finger mode if a 2nd finger lands before dragging/long-press
        if (count >= 2 && phase != Phase.TWO_FINGER_ACTIVE && phase != Phase.DRAGGING && phase != Phase.LONG_PRESS_FIRED) {
            cancelLongPressTimer()
            cancelTapHoldPromoteTimer()
            cancelPendingSingleClick()
            phase = Phase.TWO_FINGER_ACTIVE
            twoFingerMoveTotalPx = 0f
            previousPoints = pressedPointers.associate { it.id to it.position }
            return
        }

        when (phase) {
            Phase.ONE_FINGER_DOWN -> {
                val p = pressedPointers.first()
                val prev = previousPoints[p.id]
                if (prev != null) {
                    val delta = p.position - prev
                    val dist = hypot(delta.x, delta.y)
                    if (dist > 0f) {
                        singleMoveTotalPx += dist
                        if (singleMoveTotalPx >= tapMoveSlopPx) {
                            cancelLongPressTimer()
                        }
                        callbacks.onMoveCursor(delta, dtMs)
                    }
                }
            }

            Phase.SECOND_TAP_CANDIDATE -> {
                val p = pressedPointers.first()
                val prev = previousPoints[p.id]
                if (prev != null) {
                    val delta = p.position - prev
                    val dist = hypot(delta.x, delta.y)
                    if (dist > 0f) {
                        singleMoveTotalPx += dist
                        if (singleMoveTotalPx >= DRAG_ACTIVATE_SLOP_PX) {
                            // Tap-and-Hold Drag triggered!
                            cancelTapHoldPromoteTimer()
                            cancelPendingSingleClick()
                            phase = Phase.DRAGGING
                            callbacks.onDragStart()
                            callbacks.onMoveCursor(delta, dtMs)
                        }
                    }
                }
            }

            Phase.DRAGGING -> {
                val p = pressedPointers.first()
                val prev = previousPoints[p.id]
                if (prev != null) {
                    val delta = p.position - prev
                    if (delta != Offset.Zero) {
                        callbacks.onMoveCursor(delta, dtMs)
                    }
                }
            }

            Phase.TWO_FINGER_ACTIVE -> {
                if (count >= 2) {
                    var sumX = 0f
                    var sumY = 0f
                    var matched = 0
                    pressedPointers.forEach { pt ->
                        val prev = previousPoints[pt.id]
                        if (prev != null) {
                            sumX += (pt.position.x - prev.x)
                            sumY += (pt.position.y - prev.y)
                            matched++
                        }
                    }
                    if (matched > 0) {
                        val avgDx = sumX / matched
                        val avgDy = sumY / matched
                        val dist = hypot(avgDx, avgDy)
                        twoFingerMoveTotalPx += dist
                        if (twoFingerMoveTotalPx >= 4f && dist > 0.25f) {
                            isTwoFingerScrolling = true
                            callbacks.onTwoFingerScroll(avgDx, avgDy)
                        }
                    }
                }
            }

            Phase.LONG_PRESS_FIRED, Phase.IDLE -> Unit
        }

        previousPoints = pressedPointers.associate { it.id to it.position }
    }

    private fun handleGestureStart(pressedPointers: List<TouchPointSample>, timestampMs: Long) {
        gestureStartTimeMs = timestampMs
        lastFrameTimeMs = timestampMs
        singleMoveTotalPx = 0f
        twoFingerMoveTotalPx = 0f
        maxPointerCountInGesture = pressedPointers.size
        previousPoints = pressedPointers.associate { it.id to it.position }

        if (pressedPointers.size >= 2) {
            cancelPendingSingleClick()
            phase = Phase.TWO_FINGER_ACTIVE
            return
        }

        val timeSinceLastTap = timestampMs - lastTapUpTimeMs
        if (timeSinceLastTap in 0L..TAP_AND_DRAG_WINDOW_MS) {
            // Second finger touch within 250ms of tap 1: could become Double-Tap OR Tap-and-Hold Drag!
            cancelPendingSingleClick()
            phase = Phase.SECOND_TAP_CANDIDATE
            scheduleTapHoldPromoteTimer()
        } else {
            phase = Phase.ONE_FINGER_DOWN
            scheduleLongPressTimer()
        }
    }

    private fun handleAllPointersUp(timestampMs: Long) {
        val duration = timestampMs - gestureStartTimeMs
        val currentPhase = phase
        cancelLongPressTimer()
        cancelTapHoldPromoteTimer()

        if (isTwoFingerScrolling) {
            isTwoFingerScrolling = false
            callbacks.onTwoFingerScrollEnd()
        }

        when (currentPhase) {
            Phase.DRAGGING -> {
                callbacks.onDragEnd()
                lastTapUpTimeMs = -10_000L
            }

            Phase.TWO_FINGER_ACTIVE -> {
                if (twoFingerMoveTotalPx < twoFingerTapSlopPx && duration <= TWO_FINGER_TAP_MAX_MS) {
                    callbacks.onRightClick()
                }
                lastTapUpTimeMs = -10_000L
            }

            Phase.SECOND_TAP_CANDIDATE -> {
                val totalSinceTap1 = timestampMs - lastTapUpTimeMs
                if (singleMoveTotalPx < tapMoveSlopPx &&
                    duration <= QUICK_TAP_MAX_MS &&
                    totalSinceTap1 <= DOUBLE_TAP_WINDOW_MS + QUICK_TAP_MAX_MS
                ) {
                    lastTapUpTimeMs = -10_000L
                    callbacks.onDoubleClick()
                } else {
                    lastTapUpTimeMs = -10_000L
                    callbacks.onLeftClick()
                }
            }

            Phase.ONE_FINGER_DOWN -> {
                if (maxPointerCountInGesture == 1 &&
                    singleMoveTotalPx < tapMoveSlopPx &&
                    duration <= QUICK_TAP_MAX_MS
                ) {
                    lastTapUpTimeMs = timestampMs
                    schedulePendingSingleClick()
                } else {
                    lastTapUpTimeMs = -10_000L
                }
            }

            Phase.LONG_PRESS_FIRED, Phase.IDLE -> {
                lastTapUpTimeMs = -10_000L
            }
        }

        phase = Phase.IDLE
        previousPoints = emptyMap()
        singleMoveTotalPx = 0f
        twoFingerMoveTotalPx = 0f
        maxPointerCountInGesture = 0
    }

    private fun schedulePendingSingleClick() {
        cancelPendingSingleClick()
        pendingSingleClickToken = scheduler.schedule(TAP_AND_DRAG_WINDOW_MS) {
            pendingSingleClickToken = null
            if (phase == Phase.IDLE) {
                callbacks.onLeftClick()
            }
        }
    }

    private fun cancelPendingSingleClick() {
        pendingSingleClickToken?.let { scheduler.cancel(it) }
        pendingSingleClickToken = null
    }

    private fun scheduleLongPressTimer() {
        cancelLongPressTimer()
        longPressToken = scheduler.schedule(LONG_PRESS_RIGHT_CLICK_MS) {
            longPressToken = null
            if (phase == Phase.ONE_FINGER_DOWN && singleMoveTotalPx < tapMoveSlopPx) {
                phase = Phase.LONG_PRESS_FIRED
                callbacks.onRightClick()
            }
        }
    }

    private fun cancelLongPressTimer() {
        longPressToken?.let { scheduler.cancel(it) }
        longPressToken = null
    }

    private fun scheduleTapHoldPromoteTimer() {
        cancelTapHoldPromoteTimer()
        tapHoldPromoteToken = scheduler.schedule(TAP_HOLD_PROMOTE_MS) {
            tapHoldPromoteToken = null
            if (phase == Phase.SECOND_TAP_CANDIDATE) {
                phase = Phase.DRAGGING
                callbacks.onDragStart()
            }
        }
    }

    private fun cancelTapHoldPromoteTimer() {
        tapHoldPromoteToken?.let { scheduler.cancel(it) }
        tapHoldPromoteToken = null
    }

    private fun cancelAllTimers() {
        cancelPendingSingleClick()
        cancelLongPressTimer()
        cancelTapHoldPromoteTimer()
    }

    companion object {
        const val QUICK_TAP_MAX_MS = 200L
        const val TAP_AND_DRAG_WINDOW_MS = 250L
        const val DOUBLE_TAP_WINDOW_MS = 300L
        const val TAP_HOLD_PROMOTE_MS = 185L
        const val LONG_PRESS_RIGHT_CLICK_MS = 550L
        const val TWO_FINGER_TAP_MAX_MS = 340L
        const val DEFAULT_TAP_SLOP_PX = 8f
        const val DRAG_ACTIVATE_SLOP_PX = 5f
        const val DEFAULT_TWO_FINGER_TAP_SLOP_PX = 18f
    }
}
