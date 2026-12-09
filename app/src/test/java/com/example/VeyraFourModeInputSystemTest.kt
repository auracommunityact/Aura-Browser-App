package com.example

import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.test.core.app.ApplicationProvider
import com.example.settings.BrowserInputMode
import com.example.settings.PcModeStore
import com.example.settings.PcPointerMode
import com.example.settings.TouchpadSettings
import com.example.ui.pcmode.ConnectedExternalMouse
import com.example.ui.pcmode.CursorEngineController
import com.example.ui.pcmode.ExternalMouseDetector
import com.example.ui.pcmode.GestureScheduler
import com.example.ui.pcmode.InputClickSource
import com.example.ui.pcmode.SyntheticPointerDispatch
import com.example.ui.pcmode.TouchPointSample
import com.example.ui.pcmode.TouchpadGestureCallbacks
import com.example.ui.pcmode.TouchpadGestureRecognizer
import com.example.ui.pcmode.VeyraInputCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive JVM / Robolectric verification suite for the VEYRA Browser Four-Mode Input Control System:
 * 1. Persisted Four-Mode model (`TOUCH_MOBILE`, `PC_TOUCHSCREEN`, `PC_VIRTUAL_TOUCHPAD`, `EXTERNAL_MOUSE`)
 *    and all 7 `TouchpadSettings` options.
 * 2. Unified `VeyraInputCoordinator` routing policies, panel minimize/restore/close transitions,
 *    strict non-auto-switching when mice connect/disconnect, duplicate-click prevention, and rotation clamping.
 * 3. Real `ExternalMouseDetector` hardware device & `MotionEvent` classification (excluding virtual devices).
 * 4. `TouchpadGestureRecognizer` live gesture behavior for all 7 settings + 2-finger pinch-to-zoom + `ACTION_CANCEL`.
 * 5. `CursorEngineController` pointer speed & sensitivity scaling, virtual touchpad exclusion bounds, and resize clamping.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraFourModeInputSystemTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("veyra_pc_mode_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    // -------------------------------------------------------------------------
    // 1. Persisted Four-Mode Model & Touchpad Settings
    // -------------------------------------------------------------------------

    @Test
    fun pcModeStore_persistsAllFourInputModesAndSynchronizesPcFlag() {
        // Default: Touch Mode (mobile)
        assertEquals(BrowserInputMode.TOUCH_MOBILE, PcModeStore.getInputMode(context))
        assertFalse(PcModeStore.isPcModeEnabled(context))

        // Mode 2: PC Mode – Touchscreen
        PcModeStore.setInputMode(context, BrowserInputMode.PC_TOUCHSCREEN)
        assertEquals(BrowserInputMode.PC_TOUCHSCREEN, PcModeStore.getInputMode(context))
        assertTrue(PcModeStore.isPcModeEnabled(context))
        assertEquals(BrowserInputMode.PC_TOUCHSCREEN, PcModeStore.getLastPcInputMode(context))
        assertFalse(BrowserInputMode.PC_TOUCHSCREEN.usesSimulatedBrowserCursor)

        // Mode 3: PC Mode – Virtual Touchpad
        PcModeStore.setInputMode(context, BrowserInputMode.PC_VIRTUAL_TOUCHPAD)
        assertEquals(BrowserInputMode.PC_VIRTUAL_TOUCHPAD, PcModeStore.getInputMode(context))
        assertTrue(PcModeStore.isPcModeEnabled(context))
        assertTrue(BrowserInputMode.PC_VIRTUAL_TOUCHPAD.usesSimulatedBrowserCursor)
        assertFalse(BrowserInputMode.PC_VIRTUAL_TOUCHPAD.usesNativeOsPointer)

        // Mode 4: External Mouse (Bluetooth / USB)
        PcModeStore.setInputMode(context, BrowserInputMode.EXTERNAL_MOUSE)
        assertEquals(BrowserInputMode.EXTERNAL_MOUSE, PcModeStore.getInputMode(context))
        assertTrue(PcModeStore.isPcModeEnabled(context))
        assertFalse(BrowserInputMode.EXTERNAL_MOUSE.usesSimulatedBrowserCursor)
        assertTrue(BrowserInputMode.EXTERNAL_MOUSE.usesNativeOsPointer)

        // Switching back to Touch Mode disables PC Mode, yet remembers last PC input mode
        PcModeStore.setInputMode(context, BrowserInputMode.TOUCH_MOBILE)
        assertEquals(BrowserInputMode.TOUCH_MOBILE, PcModeStore.getInputMode(context))
        assertFalse(PcModeStore.isPcModeEnabled(context))
        assertEquals(BrowserInputMode.EXTERNAL_MOUSE, PcModeStore.getLastPcInputMode(context))

        // Re-enabling PC Mode restores last PC input mode
        PcModeStore.setPcModeEnabled(context, true)
        assertEquals(BrowserInputMode.EXTERNAL_MOUSE, PcModeStore.getInputMode(context))
    }

    @Test
    fun pcModeStore_persistsAndClampsAllSevenTouchpadSettings() {
        val custom = TouchpadSettings(
            pointerSpeed = 9.9f,          // above max -> clamped to MAX_POINTER_SPEED (2.5f)
            pointerSensitivity = 0.1f,    // below min -> clamped to MIN_SENSITIVITY (0.8f)
            tapToClick = false,
            naturalScrolling = false,
            twoFingerScrolling = false,
            rightClickGesture = false,
            dragAndDrop = false
        )
        PcModeStore.setTouchpadSettings(context, custom)

        val restored = PcModeStore.getTouchpadSettings(context)
        assertEquals(PcModeStore.MAX_POINTER_SPEED, restored.pointerSpeed, 0.001f)
        assertEquals(PcModeStore.MIN_SENSITIVITY, restored.pointerSensitivity, 0.001f)
        assertFalse(restored.tapToClick)
        assertFalse(restored.naturalScrolling)
        assertFalse(restored.twoFingerScrolling)
        assertFalse(restored.rightClickGesture)
        assertFalse(restored.dragAndDrop)
    }

    @Test
    fun browserInputModeResolve_handlesLegacyPointerModesCleanly() {
        assertEquals(
            BrowserInputMode.TOUCH_MOBILE,
            BrowserInputMode.resolve(raw = null, pcModeEnabled = false, pointerMode = PcPointerMode.CLASSIC)
        )
        assertEquals(
            BrowserInputMode.PC_TOUCHSCREEN,
            BrowserInputMode.resolve(raw = null, pcModeEnabled = true, pointerMode = PcPointerMode.NORMAL)
        )
        assertEquals(
            BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
            BrowserInputMode.resolve(raw = null, pcModeEnabled = true, pointerMode = PcPointerMode.CLASSIC)
        )
        assertEquals(
            BrowserInputMode.EXTERNAL_MOUSE,
            BrowserInputMode.resolve(
                raw = BrowserInputMode.EXTERNAL_MOUSE.storageKey,
                pcModeEnabled = true,
                pointerMode = PcPointerMode.NORMAL
            )
        )
    }

    // -------------------------------------------------------------------------
    // 2. Unified Input Coordinator Policies & Non-Auto-Switching Guarantee
    // -------------------------------------------------------------------------

    @Test
    fun coordinator_producesExactRoutingPolicyForAllFourModes() {
        val coordinator = VeyraInputCoordinator(
            initialInputMode = BrowserInputMode.TOUCH_MOBILE,
            initialPointerMode = PcPointerMode.NORMAL
        )

        // Mode 1: Touch Mode
        val touchPolicy = coordinator.currentPolicy()
        assertFalse(touchPolicy.usesDesktopRendering)
        assertFalse(touchPolicy.showSimulatedVirtualCursor)
        assertFalse(touchPolicy.showFloatingTouchpadPanel)
        assertTrue(touchPolicy.allowDirectTouchOnWebpage)
        assertTrue(touchPolicy.allowNativePinchZoomOnWebpage)
        assertFalse(touchPolicy.suppressSystemIme)

        // Mode 2: PC Mode – Touchscreen (MUST hide simulated cursor & allow native touch/pinch)
        coordinator.syncFromPreferences(
            newInputMode = BrowserInputMode.PC_TOUCHSCREEN,
            newPointerMode = PcPointerMode.NORMAL,
            newTouchpadSettings = TouchpadSettings()
        )
        val pcTouchPolicy = coordinator.currentPolicy()
        assertTrue(pcTouchPolicy.usesDesktopRendering)
        assertFalse(pcTouchPolicy.showSimulatedVirtualCursor)
        assertFalse(pcTouchPolicy.showFloatingTouchpadPanel)
        assertFalse(pcTouchPolicy.interceptFullscreenTouchAsTouchpad)
        assertTrue(pcTouchPolicy.allowDirectTouchOnWebpage)
        assertTrue(pcTouchPolicy.allowNativePinchZoomOnWebpage)

        // Mode 3: PC Mode – Virtual Touchpad (shows floating touchpad & simulated cursor)
        coordinator.syncFromPreferences(
            newInputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
            newPointerMode = PcPointerMode.CLASSIC,
            newTouchpadSettings = TouchpadSettings()
        )
        val touchpadPolicy = coordinator.currentPolicy()
        assertTrue(touchpadPolicy.usesDesktopRendering)
        assertTrue(touchpadPolicy.showSimulatedVirtualCursor)
        assertTrue(touchpadPolicy.showFloatingTouchpadPanel)
        assertFalse(touchpadPolicy.interceptFullscreenTouchAsTouchpad)
        assertTrue(touchpadPolicy.passPhysicalMouseNatively)

        // Minimize -> keeps simulated cursor active with compact restore pill
        coordinator.minimizeTouchpadPanel()
        assertFalse(coordinator.isTouchpadPanelOpen)
        assertTrue(coordinator.isTouchpadPanelMinimized)
        assertTrue(coordinator.currentPolicy().showSimulatedVirtualCursor)

        // Toolbar tap from minimized -> restores floating touchpad panel
        coordinator.toggleTouchpadPanelFromToolbar()
        assertTrue(coordinator.isTouchpadPanelOpen)
        assertFalse(coordinator.isTouchpadPanelMinimized)

        // Close panel completely -> hides both panel and simulated cursor
        coordinator.closeTouchpadPanel()
        assertFalse(coordinator.isTouchpadPanelOpen)
        assertFalse(coordinator.isTouchpadPanelMinimized)
        assertFalse(coordinator.currentPolicy().showSimulatedVirtualCursor)

        // Mode 4: External Mouse (MUST hide simulated virtual cursor so no double cursor!)
        coordinator.syncFromPreferences(
            newInputMode = BrowserInputMode.EXTERNAL_MOUSE,
            newPointerMode = PcPointerMode.NORMAL,
            newTouchpadSettings = TouchpadSettings()
        )
        val externalMousePolicy = coordinator.currentPolicy()
        assertTrue(externalMousePolicy.usesDesktopRendering)
        assertFalse(externalMousePolicy.showSimulatedVirtualCursor)
        assertFalse(externalMousePolicy.showFloatingTouchpadPanel)
        assertFalse(externalMousePolicy.interceptFullscreenTouchAsTouchpad)
        assertTrue(externalMousePolicy.passPhysicalMouseNatively)
    }

    @Test
    fun coordinator_neverAutoSwitchesUserInputModeWhenMouseConnectsOrDisconnects() {
        val coordinator = VeyraInputCoordinator(
            initialInputMode = BrowserInputMode.PC_TOUCHSCREEN,
            initialPointerMode = PcPointerMode.NORMAL
        )
        assertFalse(coordinator.hasConnectedExternalMouse)

        val logitechMouse = ConnectedExternalMouse(
            deviceId = 42,
            name = "Logitech MX Master 3S",
            isExternal = true,
            supportsRelativePointer = true
        )

        // Connect Bluetooth mouse -> status updates, mode stays PC_TOUCHSCREEN!
        coordinator.syncConnectedMice(listOf(logitechMouse))
        assertTrue(coordinator.hasConnectedExternalMouse)
        assertEquals(1, coordinator.connectedExternalMice.size)
        assertEquals(BrowserInputMode.PC_TOUCHSCREEN, coordinator.inputMode)

        // User manually selects EXTERNAL_MOUSE -> disconnect mouse -> mode stays EXTERNAL_MOUSE!
        coordinator.syncFromPreferences(
            newInputMode = BrowserInputMode.EXTERNAL_MOUSE,
            newPointerMode = PcPointerMode.NORMAL,
            newTouchpadSettings = TouchpadSettings()
        )
        coordinator.syncConnectedMice(emptyList())
        assertFalse(coordinator.hasConnectedExternalMouse)
        assertEquals(BrowserInputMode.EXTERNAL_MOUSE, coordinator.inputMode)
    }

    @Test
    fun coordinator_preventsDuplicateClicksAndGivesPhysicalMousePriority() {
        val coordinator = VeyraInputCoordinator(
            initialInputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
            initialPointerMode = PcPointerMode.CLASSIC
        )

        // First virtual touchpad click succeeds
        assertTrue(coordinator.shouldAcceptClick(InputClickSource.VIRTUAL_TOUCHPAD, nowMs = 1_000L))
        // Cross-source duplicate within 60ms is rejected
        assertFalse(coordinator.shouldAcceptClick(InputClickSource.DIRECT_TOUCH, nowMs = 1_030L))
        // After 60ms window, direct touch is accepted
        assertTrue(coordinator.shouldAcceptClick(InputClickSource.DIRECT_TOUCH, nowMs = 1_080L))

        // Real physical mouse event observed at t=2000 -> virtual click within 120ms is suppressed
        coordinator.onPhysicalMouseEventObserved(nowMs = 2_000L)
        assertFalse(coordinator.shouldAcceptClick(InputClickSource.VIRTUAL_TOUCHPAD, nowMs = 2_090L))
        // After 120ms priority window, virtual click is allowed again
        assertTrue(coordinator.shouldAcceptClick(InputClickSource.VIRTUAL_TOUCHPAD, nowMs = 2_150L))
    }

    @Test
    fun coordinator_clampsFloatingPanelOffsetSafelyOnRotationAndResize() {
        val coordinator = VeyraInputCoordinator()
        // Panel dragged far to top-left in landscape (1920x1080)
        val landscapeOffset = Offset(x = -1400f, y = -700f)

        // Screen rotates to smaller viewport (720x1280) with panel 260x200 and margin 16
        val clamped = coordinator.clampPanelOffsetForViewport(
            currentOffset = landscapeOffset,
            panelWidthPx = 260f,
            panelHeightPx = 200f,
            viewportWidthPx = 720f,
            viewportHeightPx = 1280f,
            marginPx = 16f
        )
        // maxLeft = -(720 - 260 - 32) = -428f; maxUp = -(1280 - 200 - 32) = -1048f
        assertEquals(-428f, clamped.x, 0.01f)
        assertEquals(-700f, clamped.y, 0.01f)

        // Positive overshoot is clamped to 0f (bottom-right anchor)
        val clampedPositive = coordinator.clampPanelOffsetForViewport(
            currentOffset = Offset(120f, 95f),
            panelWidthPx = 260f,
            panelHeightPx = 200f,
            viewportWidthPx = 720f,
            viewportHeightPx = 1280f,
            marginPx = 16f
        )
        assertEquals(0f, clampedPositive.x, 0.01f)
        assertEquals(0f, clampedPositive.y, 0.01f)
    }

    // -------------------------------------------------------------------------
    // 3. External Mouse Hardware Classification
    // -------------------------------------------------------------------------

    @Test
    fun externalMouseDetector_classifiesPhysicalMiceAndRejectsVirtualOrTouchDevices() {
        assertTrue(
            ExternalMouseDetector.isPhysicalMouseDescriptor(
                sources = InputDevice.SOURCE_MOUSE,
                isVirtual = false,
                name = "Logitech USB Receiver"
            )
        )
        assertTrue(
            ExternalMouseDetector.isPhysicalMouseDescriptor(
                sources = InputDevice.SOURCE_MOUSE_RELATIVE,
                isVirtual = false,
                name = "Bluetooth Mouse"
            )
        )
        // Virtual Android input devices must be excluded
        assertFalse(
            ExternalMouseDetector.isPhysicalMouseDescriptor(
                sources = InputDevice.SOURCE_MOUSE,
                isVirtual = true,
                name = "Virtual"
            )
        )
        // Standard touchscreens must be excluded
        assertFalse(
            ExternalMouseDetector.isPhysicalMouseDescriptor(
                sources = InputDevice.SOURCE_TOUCHSCREEN,
                isVirtual = false,
                name = "fts_ts"
            )
        )
        // Synthetic virtual-touch stub names must be excluded
        assertFalse(
            ExternalMouseDetector.isPhysicalMouseDescriptor(
                sources = InputDevice.SOURCE_MOUSE,
                isVirtual = false,
                name = "virtual_touch_stub"
            )
        )
    }

    @Test
    fun externalMouseDetector_identifiesRealMouseMotionEventsAndIgnoresSyntheticDispatch() {
        val props = arrayOf(MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        })
        val coords = arrayOf(MotionEvent.PointerCoords().apply {
            x = 120f
            y = 220f
        })
        val realMouseEvent = MotionEvent.obtain(
            1000L, 1000L, MotionEvent.ACTION_DOWN,
            1, props, coords, 0, MotionEvent.BUTTON_PRIMARY,
            1f, 1f, 1, 0, InputDevice.SOURCE_MOUSE, 0
        )
        try {
            assertTrue(ExternalMouseDetector.isPhysicalMouseMotionEvent(realMouseEvent))

            // During VEYRA's own synthetic cursor injection, MUST return false
            val detectedDuringSynthetic = try {
                SyntheticPointerDispatch.isActive = true
                ExternalMouseDetector.isPhysicalMouseMotionEvent(realMouseEvent)
            } finally {
                SyntheticPointerDispatch.isActive = false
            }
            assertFalse(detectedDuringSynthetic)
        } finally {
            realMouseEvent.recycle()
        }

        val touchEvent = MotionEvent.obtain(
            1000L, 1000L, MotionEvent.ACTION_DOWN,
            100f, 100f, 0
        ).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        try {
            assertFalse(ExternalMouseDetector.isPhysicalMouseMotionEvent(touchEvent))
        } finally {
            touchEvent.recycle()
        }
    }

    // -------------------------------------------------------------------------
    // 4. Touchpad Gesture Recognizer & All 7 Touchpad Settings
    // -------------------------------------------------------------------------

    private class FakeGestureScheduler : GestureScheduler {
        private data class Entry(val dueAtMs: Long, val task: Runnable, var cancelled: Boolean = false)
        var nowMs: Long = 0L
        private val queue = mutableListOf<Entry>()

        override fun schedule(delayMs: Long, task: Runnable): Any {
            val entry = Entry(nowMs + delayMs, task)
            queue.add(entry)
            return entry
        }

        override fun cancel(token: Any) {
            (token as? Entry)?.cancelled = true
        }

        fun advanceTo(targetMs: Long) {
            nowMs = targetMs
            while (true) {
                val ready = queue
                    .filter { !it.cancelled && it.dueAtMs <= nowMs }
                    .minByOrNull { it.dueAtMs } ?: break
                queue.remove(ready)
                ready.task.run()
            }
        }
    }

    private class RecordingCallbacks : TouchpadGestureCallbacks {
        val moves = mutableListOf<Offset>()
        var leftClicks = 0
        var doubleClicks = 0
        var rightClicks = 0
        var dragStarts = 0
        var dragEnds = 0
        val scrolls = mutableListOf<Offset>()
        var scrollEnds = 0
        val pinchScales = mutableListOf<Float>()

        override fun onMoveCursor(rawDelta: Offset, dtMs: Long) { moves.add(rawDelta) }
        override fun onLeftClick() { leftClicks++ }
        override fun onDoubleClick() { doubleClicks++ }
        override fun onRightClick() { rightClicks++ }
        override fun onDragStart() { dragStarts++ }
        override fun onDragEnd() { dragEnds++ }
        override fun onTwoFingerScroll(deltaX: Float, deltaY: Float) { scrolls.add(Offset(deltaX, deltaY)) }
        override fun onTwoFingerScrollEnd() { scrollEnds++ }
        override fun onPinchZoom(scaleFactor: Float) { pinchScales.add(scaleFactor) }
    }

    @Test
    fun touchpadRecognizer_honorsTapToClickEnabledAndDisabled() {
        val scheduler = FakeGestureScheduler()
        val cb = RecordingCallbacks()
        val recognizer = TouchpadGestureRecognizer(
            callbacks = cb,
            scheduler = scheduler,
            initialSettings = TouchpadSettings(tapToClick = true)
        )

        // Single quick tap -> fires Left-Click after disambiguation window
        scheduler.nowMs = 100L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(50f, 50f))), 100L)
        scheduler.nowMs = 160L
        recognizer.onFrame(emptyList(), 160L)
        scheduler.advanceTo(450L)
        assertEquals(1, cb.leftClicks)

        // Disable tapToClick -> tap MUST NOT fire Left-Click
        recognizer.updateSettings(TouchpadSettings(tapToClick = false))
        scheduler.nowMs = 1000L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(50f, 50f))), 1000L)
        scheduler.nowMs = 1060L
        recognizer.onFrame(emptyList(), 1060L)
        scheduler.advanceTo(1400L)
        assertEquals(1, cb.leftClicks)
    }

    @Test
    fun touchpadRecognizer_honorsTwoFingerScrollingAndNaturalScrollingSign() {
        val scheduler = FakeGestureScheduler()
        val cb = RecordingCallbacks()
        val recognizer = TouchpadGestureRecognizer(
            callbacks = cb,
            scheduler = scheduler,
            initialSettings = TouchpadSettings(twoFingerScrolling = true, naturalScrolling = true)
        )

        // 2 fingers drag downward (+30px) & right (+10px) with naturalScrolling = true
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(40f, 40f)), TouchPointSample(2L, Offset(90f, 40f))),
            100L
        )
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(50f, 70f)), TouchPointSample(2L, Offset(100f, 70f))),
            120L
        )
        recognizer.onFrame(emptyList(), 140L)

        assertEquals(1, cb.scrolls.size)
        assertTrue("Natural scrolling should keep positive dy", cb.scrolls.last().y > 0f)
        assertTrue("Natural scrolling should keep positive dx", cb.scrolls.last().x > 0f)
        assertEquals(1, cb.scrollEnds)

        // Flip naturalScrolling = false (reverse/traditional scroll direction)
        cb.scrolls.clear()
        recognizer.updateSettings(TouchpadSettings(twoFingerScrolling = true, naturalScrolling = false))
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(40f, 40f)), TouchPointSample(2L, Offset(90f, 40f))),
            300L
        )
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(50f, 70f)), TouchPointSample(2L, Offset(100f, 70f))),
            320L
        )
        recognizer.onFrame(emptyList(), 340L)

        assertEquals(1, cb.scrolls.size)
        assertTrue("Non-natural scrolling must invert dy", cb.scrolls.last().y < 0f)
        assertTrue("Non-natural scrolling must invert dx", cb.scrolls.last().x < 0f)

        // Disable twoFingerScrolling -> NO scroll emitted
        cb.scrolls.clear()
        recognizer.updateSettings(TouchpadSettings(twoFingerScrolling = false, naturalScrolling = true))
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(40f, 40f)), TouchPointSample(2L, Offset(90f, 40f))),
            500L
        )
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(50f, 80f)), TouchPointSample(2L, Offset(100f, 80f))),
            520L
        )
        recognizer.onFrame(emptyList(), 540L)
        assertTrue(cb.scrolls.isEmpty())
    }

    @Test
    fun touchpadRecognizer_honorsRightClickGestureAndDragAndDropSettings() {
        val scheduler = FakeGestureScheduler()
        val cb = RecordingCallbacks()
        val recognizer = TouchpadGestureRecognizer(
            callbacks = cb,
            scheduler = scheduler,
            initialSettings = TouchpadSettings(rightClickGesture = true, dragAndDrop = true)
        )

        // 2-finger quick tap -> Right-Click
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(30f, 30f)), TouchPointSample(2L, Offset(80f, 30f))),
            100L
        )
        recognizer.onFrame(emptyList(), 180L)
        assertEquals(1, cb.rightClicks)

        // 1-finger long press (>= 550ms) -> Right-Click
        scheduler.nowMs = 500L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(40f, 40f))), 500L)
        scheduler.advanceTo(1100L)
        recognizer.onFrame(emptyList(), 1120L)
        assertEquals(2, cb.rightClicks)

        // Disable rightClickGesture -> neither 2-finger tap nor long press triggers Right-Click
        recognizer.updateSettings(TouchpadSettings(rightClickGesture = false, dragAndDrop = true))
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(30f, 30f)), TouchPointSample(2L, Offset(80f, 30f))),
            1500L
        )
        recognizer.onFrame(emptyList(), 1560L)
        scheduler.nowMs = 1700L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(40f, 40f))), 1700L)
        scheduler.advanceTo(2400L)
        recognizer.onFrame(emptyList(), 2420L)
        assertEquals(2, cb.rightClicks)

        // Double-tap-and-hold drag when dragAndDrop = true -> fires onDragStart + onDragEnd
        scheduler.nowMs = 3000L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(50f, 50f))), 3000L)
        scheduler.nowMs = 3060L
        recognizer.onFrame(emptyList(), 3060L)
        scheduler.nowMs = 3140L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(50f, 50f))), 3140L)
        scheduler.nowMs = 3180L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(70f, 50f))), 3180L)
        scheduler.nowMs = 3220L
        recognizer.onFrame(emptyList(), 3220L)
        assertEquals(1, cb.dragStarts)
        assertEquals(1, cb.dragEnds)

        // Disable dragAndDrop -> double-tap-and-hold MUST NOT start drag
        recognizer.updateSettings(TouchpadSettings(rightClickGesture = false, dragAndDrop = false))
        scheduler.nowMs = 4000L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(50f, 50f))), 4000L)
        scheduler.nowMs = 4060L
        recognizer.onFrame(emptyList(), 4060L)
        scheduler.nowMs = 4140L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(50f, 50f))), 4140L)
        scheduler.nowMs = 4180L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(80f, 50f))), 4180L)
        scheduler.nowMs = 4220L
        recognizer.onFrame(emptyList(), 4220L)
        assertEquals(1, cb.dragStarts)
    }

    @Test
    fun touchpadRecognizer_detectsTwoFingerPinchZoomWithoutTriggeringScrollOrRightClick() {
        val scheduler = FakeGestureScheduler()
        val cb = RecordingCallbacks()
        val recognizer = TouchpadGestureRecognizer(
            callbacks = cb,
            scheduler = scheduler,
            initialSettings = TouchpadSettings(twoFingerScrolling = true, rightClickGesture = true)
        )

        // Two fingers start 40px apart centered at x=100, then spread outward symmetrically to 120px apart
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(80f, 100f)), TouchPointSample(2L, Offset(120f, 100f))),
            100L
        )
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(60f, 100f)), TouchPointSample(2L, Offset(140f, 100f))),
            120L
        )
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(40f, 100f)), TouchPointSample(2L, Offset(160f, 100f))),
            140L
        )
        recognizer.onFrame(emptyList(), 160L)

        assertTrue("Pinch-out should emit zoom scale > 1.0f", cb.pinchScales.any { it > 1.0f })
        assertTrue("Pinch should NOT trigger 2-finger scroll", cb.scrolls.isEmpty())
        assertEquals("Pinch should NOT trigger right-click", 0, cb.rightClicks)
    }

    @Test
    fun pointerCancel_cleansUpActiveDragAndResetsRecognizerState() {
        val scheduler = FakeGestureScheduler()
        val cb = RecordingCallbacks()
        val recognizer = TouchpadGestureRecognizer(
            callbacks = cb,
            scheduler = scheduler,
            initialSettings = TouchpadSettings(dragAndDrop = true)
        )
        val cursorEngine = CursorEngineController()
        val coordinator = VeyraInputCoordinator()

        // Start a drag via double-tap-and-hold
        scheduler.nowMs = 100L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(50f, 50f))), 100L)
        scheduler.nowMs = 150L
        recognizer.onFrame(emptyList(), 150L)
        scheduler.nowMs = 220L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(50f, 50f))), 220L)
        scheduler.nowMs = 250L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(70f, 50f))), 250L)
        assertEquals(1, cb.dragStarts)
        assertEquals(0, cb.dragEnds)

        // System interrupts gesture with ACTION_CANCEL -> handlePointerCancel ends drag cleanly
        coordinator.handlePointerCancel(cursorEngine, listOf(recognizer))
        assertEquals(1, cb.dragEnds)
        assertFalse(cursorEngine.isDragging)
        assertFalse(cursorEngine.isDragLocked)
    }

    // -------------------------------------------------------------------------
    // 5. Cursor Engine Speed/Sensitivity Scaling, Touchpad Bounds & Resize Clamping
    // -------------------------------------------------------------------------

    @Test
    fun cursorEngine_scalesWithPointerSpeedAndSensitivity_andClampsOnResize() {
        val slow = CursorEngineController.computeAcceleratedDelta(
            rawDelta = Offset(10f, 0f),
            dtMs = 16L,
            sensitivity = 1.6f,
            pointerSpeed = 0.5f
        )
        val normal = CursorEngineController.computeAcceleratedDelta(
            rawDelta = Offset(10f, 0f),
            dtMs = 16L,
            sensitivity = 1.6f,
            pointerSpeed = 1.0f
        )
        val fast = CursorEngineController.computeAcceleratedDelta(
            rawDelta = Offset(10f, 0f),
            dtMs = 16L,
            sensitivity = 1.6f,
            pointerSpeed = 2.0f
        )
        assertTrue(slow.x < normal.x)
        assertTrue(normal.x < fast.x)
        assertEquals(normal.x * 2f, fast.x, 0.05f)

        val engine = CursorEngineController(
            initialMode = PcPointerMode.CLASSIC,
            initialSensitivity = 1.6f,
            initialPointerSpeed = 1.25f
        )
        engine.updateViewportBounds(1920f, 1080f)
        engine.moveByRawDelta(Offset(900f, 600f), dtMs = 16L)
        // Simulate rotation to smaller portrait viewport -> cursor clamps inside [0..w-4, 0..h-4]
        engine.updateViewportBounds(720f, 1280f)
        assertTrue(engine.pos.x in 0f..716f)
        assertTrue(engine.pos.y in 0f..1276f)

        // Touchpad overlay rect is properly excluded from background full-screen touch handlers
        engine.updateVirtualTouchpadBounds(Rect(400f, 500f, 700f, 800f))
        assertTrue(engine.isPointOverDirectTouchOverlay(Offset(550f, 650f)))
        assertFalse(engine.isPointOverDirectTouchOverlay(Offset(100f, 100f)))
    }
}
