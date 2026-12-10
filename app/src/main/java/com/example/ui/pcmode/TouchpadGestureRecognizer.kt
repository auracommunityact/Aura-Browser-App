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
    fun onLongPressSelect() { onRightClick() }
    fun onDragStart()
    fun onDragEnd()
    fun onTwoFingerScroll(deltaX: Float, deltaY: Float)
    fun onTwoFingerScrollEnd()
    fun onPinchZoom(scaleFactor: Float) {}
    fun onThreeFingerHoldExit() {}
}

/**
 * Complete State-Machine Gesture Recognizer shared by Floating Virtual Touchpad (Mode 3)
 * and optional Full-Screen Direct Touchpad mode.
 *
 * Supported Gestures (all governed live by [TouchpadSettings]):
 * 1. **1-Finger Move**: Smooth `(dx, dy)` delta movement with frame timing for velocity acceleration.
 * 2. **1-Finger Quick Tap** (`< 200ms`, movement `< 8px`): Left-Click at exact pointer tip (when `tapToClick` enabled).
 * 3. **1-Finger Double Tap** (two quick taps within `300ms`): Double-Click (when `tapToClick` enabled).
 * 4. **1-Finger Double-Tap-and-Hold / Drag**: Enters Drag Mode (`onDragStart`), streams cursor movement,
 *    and drops cleanly on release (`onDragEnd`) (when `dragAndDrop` enabled).
 * 5. **2-Finger Drag** (Vertical & Horizontal): Smooth scrolling respecting `twoFingerScrolling` and `naturalScrolling`.
 * 6. **2-Finger Tap** OR **1-Finger Long Press (`>= 550ms` without moving)**: Right-Click (when `rightClickGesture` enabled).
 * 7. **2-Finger Pinch**: Smooth zoom (`onPinchZoom`) disambiguated cleanly from parallel 2-finger scrolling.
 */
class TouchpadGestureRecognizer(
    private val callbacks: TouchpadGestureCallbacks,
    private val scheduler: GestureScheduler = MainLooperGestureScheduler(),
    private val tapMoveSlopPx: Float = DEFAULT_TAP_SLOP_PX,
    private val twoFingerTapSlopPx: Float = DEFAULT_TWO_FINGER_TAP_SLOP_PX,
    initialSettings: com.example.settings.TouchpadSettings = com.example.settings.TouchpadSettings()
) {
    private enum class Phase {
        IDLE,
        ONE_FINGER_DOWN,
        SECOND_TAP_CANDIDATE,
        DRAGGING,
        TWO_FINGER_ACTIVE,
        THREE_FINGER_HOLD,
        LONG_PRESS_FIRED,
        THREE_FINGER_EXIT_FIRED
    }

    @Volatile
    private var settings: com.example.settings.TouchpadSettings = initialSettings.sanitized()

    private var phase: Phase = Phase.IDLE
    private var gestureStartTimeMs: Long = 0L
    private var twoFingerStartTimeMs: Long = 0L
    private var lastFrameTimeMs: Long = 0L
    private var singleMoveTotalPx: Float = 0f
    private var twoFingerMoveTotalPx: Float = 0f
    private var threeFingerMoveTotalPx: Float = 0f
    private var twoFingerSpanDeltaTotalPx: Float = 0f
    private var lastTwoFingerSpanPx: Float = 0f
    private var maxPointerCountInGesture: Int = 0
    private var previousPoints: Map<Long, Offset> = emptyMap()

    // Tap / Double-Tap / Tap-and-Hold Drag / Three-Finger Exit state
    private var lastTapUpTimeMs: Long = -10_000L
    private var pendingSingleClickToken: Any? = null
    private var longPressToken: Any? = null
    private var tapHoldPromoteToken: Any? = null
    private var threeFingerExitToken: Any? = null
    private var isTwoFingerScrolling: Boolean = false
    private var isTwoFingerPrecisionScroll: Boolean = false
    private var isTwoFingerPinching: Boolean = false

    fun updateSettings(newSettings: com.example.settings.TouchpadSettings) {
        settings = newSettings.sanitized()
        if (!settings.rightClickGesture) {
            cancelLongPressTimer()
        }
        if (!settings.threeFingerHoldExit) {
            cancelThreeFingerExitTimer()
        }
        if (!settings.dragAndDrop) {
            cancelTapHoldPromoteTimer()
            if (phase == Phase.DRAGGING) {
                callbacks.onDragEnd()
                phase = Phase.IDLE
            }
        }
        if (!settings.twoFingerScrolling && isTwoFingerScrolling) {
            isTwoFingerScrolling = false
            isTwoFingerPrecisionScroll = false
            callbacks.onTwoFingerScrollEnd()
        }
    }

    fun currentSettings(): com.example.settings.TouchpadSettings = settings

    fun reset() {
        cancelAllTimers()
        if (phase == Phase.DRAGGING) {
            callbacks.onDragEnd()
        }
        if (isTwoFingerScrolling) {
            isTwoFingerScrolling = false
            isTwoFingerPrecisionScroll = false
            callbacks.onTwoFingerScrollEnd()
        }
        isTwoFingerPinching = false
        phase = Phase.IDLE
        previousPoints = emptyMap()
        singleMoveTotalPx = 0f
        twoFingerMoveTotalPx = 0f
        threeFingerMoveTotalPx = 0f
        twoFingerSpanDeltaTotalPx = 0f
        lastTwoFingerSpanPx = 0f
        maxPointerCountInGesture = 0
    }

    /**
     * Feeds a native Android [MotionEvent] (used by [GeckoView]'s `OnTouchListener`).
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

        // Transition into 3-finger hold exit detection when 3+ fingers land cleanly
        if (count >= 3 &&
            phase != Phase.THREE_FINGER_HOLD &&
            phase != Phase.THREE_FINGER_EXIT_FIRED &&
            phase != Phase.DRAGGING
        ) {
            cancelLongPressTimer()
            cancelTapHoldPromoteTimer()
            cancelPendingSingleClick()
            if (isTwoFingerScrolling) {
                isTwoFingerScrolling = false
                isTwoFingerPrecisionScroll = false
                callbacks.onTwoFingerScrollEnd()
            }
            isTwoFingerPinching = false
            phase = Phase.THREE_FINGER_HOLD
            threeFingerMoveTotalPx = 0f
            previousPoints = pressedPointers.associate { it.id to it.position }
            if (settings.threeFingerHoldExit) {
                scheduleThreeFingerExitTimer()
            }
            return
        }

        // Transition into 2-finger mode if a 2nd finger lands before dragging/long-press
        if (count == 2 &&
            phase != Phase.TWO_FINGER_ACTIVE &&
            phase != Phase.THREE_FINGER_HOLD &&
            phase != Phase.THREE_FINGER_EXIT_FIRED &&
            phase != Phase.DRAGGING &&
            phase != Phase.LONG_PRESS_FIRED
        ) {
            cancelLongPressTimer()
            cancelTapHoldPromoteTimer()
            cancelPendingSingleClick()
            phase = Phase.TWO_FINGER_ACTIVE
            twoFingerStartTimeMs = timestampMs
            twoFingerMoveTotalPx = 0f
            twoFingerSpanDeltaTotalPx = 0f
            isTwoFingerPinching = false
            isTwoFingerPrecisionScroll = false
            lastTwoFingerSpanPx = computeSpan(pressedPointers[0].position, pressedPointers[1].position)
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
                            cancelTapHoldPromoteTimer()
                            cancelPendingSingleClick()
                            if (settings.dragAndDrop) {
                                // Double-tap-and-hold Drag triggered!
                                phase = Phase.DRAGGING
                                callbacks.onDragStart()
                                callbacks.onMoveCursor(delta, dtMs)
                            } else {
                                phase = Phase.ONE_FINGER_DOWN
                                callbacks.onMoveCursor(delta, dtMs)
                            }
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
                    val p0 = pressedPointers[0]
                    val p1 = pressedPointers[1]
                    val currSpan = computeSpan(p0.position, p1.position)
                    val prevSpan = lastTwoFingerSpanPx.takeIf { it > 0.5f } ?: currSpan
                    val spanDiff = currSpan - prevSpan
                    val absSpanDiff = kotlin.math.abs(spanDiff)
                    twoFingerSpanDeltaTotalPx += absSpanDiff
                    lastTwoFingerSpanPx = currSpan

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

                        if (!isTwoFingerScrolling && !isTwoFingerPinching) {
                            if (twoFingerSpanDeltaTotalPx >= PINCH_START_SPAN_DELTA_PX &&
                                twoFingerSpanDeltaTotalPx > twoFingerMoveTotalPx * 1.15f &&
                                prevSpan > 12f
                            ) {
                                isTwoFingerPinching = true
                            } else if (settings.twoFingerScrolling &&
                                twoFingerMoveTotalPx >= 4f &&
                                dist > 0.25f
                            ) {
                                isTwoFingerScrolling = true
                                // Two-finger hold before sliding activates fine-grained precision scrolling
                                isTwoFingerPrecisionScroll =
                                    (timestampMs - twoFingerStartTimeMs) >= TWO_FINGER_PRECISION_HOLD_MS
                            }
                        }

                        if (isTwoFingerPinching) {
                            if (prevSpan > 12f && absSpanDiff > 0.75f) {
                                val rawScale = (currSpan / prevSpan).coerceIn(0.82f, 1.22f)
                                callbacks.onPinchZoom(rawScale)
                            }
                        } else if (isTwoFingerScrolling && settings.twoFingerScrolling && dist > 0.25f) {
                            val scrollSign = if (settings.naturalScrolling) 1f else -1f
                            val precisionScale = if (isTwoFingerPrecisionScroll) PRECISION_SCROLL_FACTOR else 1f
                            callbacks.onTwoFingerScroll(
                                avgDx * scrollSign * precisionScale,
                                avgDy * scrollSign * precisionScale
                            )
                        }
                    }
                }
            }

            Phase.THREE_FINGER_HOLD -> {
                if (count < 3) {
                    cancelThreeFingerExitTimer()
                } else {
                    var maxSingleDrift = 0f
                    pressedPointers.forEach { pt ->
                        val prev = previousPoints[pt.id]
                        if (prev != null) {
                            val d = hypot(pt.position.x - prev.x, pt.position.y - prev.y)
                            if (d > maxSingleDrift) maxSingleDrift = d
                        }
                    }
                    threeFingerMoveTotalPx += maxSingleDrift
                    if (threeFingerMoveTotalPx > THREE_FINGER_HOLD_SLOP_PX) {
                        cancelThreeFingerExitTimer()
                    }
                }
            }

            Phase.LONG_PRESS_FIRED, Phase.THREE_FINGER_EXIT_FIRED, Phase.IDLE -> Unit
        }

        previousPoints = pressedPointers.associate { it.id to it.position }
    }

    private fun handleGestureStart(pressedPointers: List<TouchPointSample>, timestampMs: Long) {
        gestureStartTimeMs = timestampMs
        twoFingerStartTimeMs = timestampMs
        lastFrameTimeMs = timestampMs
        singleMoveTotalPx = 0f
        twoFingerMoveTotalPx = 0f
        threeFingerMoveTotalPx = 0f
        twoFingerSpanDeltaTotalPx = 0f
        isTwoFingerPinching = false
        isTwoFingerPrecisionScroll = false
        maxPointerCountInGesture = pressedPointers.size
        previousPoints = pressedPointers.associate { it.id to it.position }

        if (pressedPointers.size >= 3) {
            cancelPendingSingleClick()
            phase = Phase.THREE_FINGER_HOLD
            if (settings.threeFingerHoldExit) {
                scheduleThreeFingerExitTimer()
            }
            return
        }

        if (pressedPointers.size >= 2) {
            cancelPendingSingleClick()
            lastTwoFingerSpanPx = computeSpan(pressedPointers[0].position, pressedPointers[1].position)
            phase = Phase.TWO_FINGER_ACTIVE
            return
        }

        lastTwoFingerSpanPx = 0f
        val timeSinceLastTap = timestampMs - lastTapUpTimeMs
        if ((settings.tapToClick || settings.dragAndDrop) && timeSinceLastTap in 0L..TAP_AND_DRAG_WINDOW_MS) {
            // Second finger touch within 250ms of tap 1: could become Double-Tap OR Double-Tap-and-Hold Drag
            cancelPendingSingleClick()
            phase = Phase.SECOND_TAP_CANDIDATE
            if (settings.dragAndDrop) {
                scheduleTapHoldPromoteTimer()
            }
        } else {
            phase = Phase.ONE_FINGER_DOWN
            if (settings.rightClickGesture) {
                scheduleLongPressTimer()
            }
        }
    }

    private fun handleAllPointersUp(timestampMs: Long) {
        val duration = timestampMs - gestureStartTimeMs
        val currentPhase = phase
        cancelLongPressTimer()
        cancelTapHoldPromoteTimer()
        cancelThreeFingerExitTimer()

        if (isTwoFingerScrolling) {
            isTwoFingerScrolling = false
            isTwoFingerPrecisionScroll = false
            callbacks.onTwoFingerScrollEnd()
        }
        val wasPinching = isTwoFingerPinching
        isTwoFingerPinching = false

        when (currentPhase) {
            Phase.DRAGGING -> {
                callbacks.onDragEnd()
                lastTapUpTimeMs = -10_000L
            }

            Phase.TWO_FINGER_ACTIVE -> {
                if (!wasPinching &&
                    settings.rightClickGesture &&
                    twoFingerMoveTotalPx < twoFingerTapSlopPx &&
                    twoFingerSpanDeltaTotalPx < twoFingerTapSlopPx &&
                    duration <= TWO_FINGER_TAP_MAX_MS
                ) {
                    callbacks.onRightClick()
                }
                lastTapUpTimeMs = -10_000L
            }

            Phase.SECOND_TAP_CANDIDATE -> {
                val totalSinceTap1 = timestampMs - lastTapUpTimeMs
                if (settings.tapToClick) {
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
                } else {
                    lastTapUpTimeMs = -10_000L
                }
            }

            Phase.ONE_FINGER_DOWN -> {
                if (maxPointerCountInGesture == 1 &&
                    singleMoveTotalPx < tapMoveSlopPx &&
                    duration <= QUICK_TAP_MAX_MS
                ) {
                    if (settings.tapToClick || settings.dragAndDrop) {
                        lastTapUpTimeMs = timestampMs
                    } else {
                        lastTapUpTimeMs = -10_000L
                    }
                    if (settings.tapToClick) {
                        schedulePendingSingleClick()
                    }
                } else {
                    lastTapUpTimeMs = -10_000L
                }
            }

            Phase.LONG_PRESS_FIRED, Phase.THREE_FINGER_HOLD, Phase.THREE_FINGER_EXIT_FIRED, Phase.IDLE -> {
                lastTapUpTimeMs = -10_000L
            }
        }

        phase = Phase.IDLE
        previousPoints = emptyMap()
        singleMoveTotalPx = 0f
        twoFingerMoveTotalPx = 0f
        threeFingerMoveTotalPx = 0f
        twoFingerSpanDeltaTotalPx = 0f
        lastTwoFingerSpanPx = 0f
        maxPointerCountInGesture = 0
    }

    private fun computeSpan(a: Offset, b: Offset): Float = hypot(a.x - b.x, a.y - b.y)

    private fun schedulePendingSingleClick() {
        cancelPendingSingleClick()
        pendingSingleClickToken = scheduler.schedule(TAP_AND_DRAG_WINDOW_MS) {
            pendingSingleClickToken = null
            if (phase == Phase.IDLE && settings.tapToClick) {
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
            if (phase == Phase.ONE_FINGER_DOWN &&
                settings.rightClickGesture &&
                singleMoveTotalPx < tapMoveSlopPx
            ) {
                phase = Phase.LONG_PRESS_FIRED
                callbacks.onLongPressSelect()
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
            if (phase == Phase.SECOND_TAP_CANDIDATE && settings.dragAndDrop) {
                phase = Phase.DRAGGING
                callbacks.onDragStart()
            }
        }
    }

    private fun cancelTapHoldPromoteTimer() {
        tapHoldPromoteToken?.let { scheduler.cancel(it) }
        tapHoldPromoteToken = null
    }

    private fun scheduleThreeFingerExitTimer() {
        cancelThreeFingerExitTimer()
        threeFingerExitToken = scheduler.schedule(THREE_FINGER_HOLD_EXIT_MS) {
            threeFingerExitToken = null
            if (phase == Phase.THREE_FINGER_HOLD &&
                settings.threeFingerHoldExit &&
                threeFingerMoveTotalPx <= THREE_FINGER_HOLD_SLOP_PX
            ) {
                phase = Phase.THREE_FINGER_EXIT_FIRED
                callbacks.onThreeFingerHoldExit()
            }
        }
    }

    private fun cancelThreeFingerExitTimer() {
        threeFingerExitToken?.let { scheduler.cancel(it) }
        threeFingerExitToken = null
    }

    private fun cancelAllTimers() {
        cancelPendingSingleClick()
        cancelLongPressTimer()
        cancelTapHoldPromoteTimer()
        cancelThreeFingerExitTimer()
    }

    companion object {
        const val QUICK_TAP_MAX_MS = 200L
        const val TAP_AND_DRAG_WINDOW_MS = 250L
        const val DOUBLE_TAP_WINDOW_MS = 300L
        const val TAP_HOLD_PROMOTE_MS = 170L
        const val LONG_PRESS_RIGHT_CLICK_MS = 550L
        const val TWO_FINGER_TAP_MAX_MS = 340L
        const val TWO_FINGER_PRECISION_HOLD_MS = 180L
        const val PRECISION_SCROLL_FACTOR = 0.55f
        const val THREE_FINGER_HOLD_EXIT_MS = 650L
        const val THREE_FINGER_HOLD_SLOP_PX = 28f
        const val DEFAULT_TAP_SLOP_PX = 8f
        const val DRAG_ACTIVATE_SLOP_PX = 5f
        const val DEFAULT_TWO_FINGER_TAP_SLOP_PX = 18f
        const val PINCH_START_SPAN_DELTA_PX = 18f
    }
}
