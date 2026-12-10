package com.example

import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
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
import com.example.ui.pcmode.PcModeInputEngine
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
 * Comprehensive JVM / Robolectric verification suite for VEYRA Browser's Four-Mode Input Control
 * System & Full-Screen Virtual Touchpad:
 * 1. Persisted Four-Mode model (`TOUCH_MOBILE`, `PC_TOUCHSCREEN`, `PC_VIRTUAL_TOUCHPAD`, `EXTERNAL_MOUSE`)
 *    and all persisted `TouchpadSettings` (speed, sensitivity, tap-to-click, natural scrolling,
 *    two-finger scrolling, right-click gesture, drag & drop, optional Left/Right click buttons).
 * 2. Unified `VeyraInputCoordinator` Full-Screen Virtual Touchpad activation/exit (hiding browser
 *    UI while keeping webpage live, zero floating touchpad anywhere, exact restoration on exit),
 *    strict non-auto-switching when hardware mice connect/disconnect, and duplicate-click prevention.
 * 3. Normalized Full-Screen Virtual Touchpad -> GeckoView coordinate mapping across both portrait
 *    and landscape orientations.
 * 4. Real `ExternalMouseDetector` hardware device & `MotionEvent` classification (excluding virtual devices).
 * 5. `TouchpadGestureRecognizer` live gesture behavior for all gestures + 2-finger pinch zoom + `ACTION_CANCEL`.
 * 6. `CursorEngineController` pointer speed & sensitivity scaling and orientation resize clamping.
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
        assertEquals(BrowserInputMode.TOUCH_MOBILE, PcModeStore.getInputMode(context))
        assertFalse(PcModeStore.isPcModeEnabled(context))

        PcModeStore.setInputMode(context, BrowserInputMode.PC_TOUCHSCREEN)
        assertEquals(BrowserInputMode.PC_TOUCHSCREEN, PcModeStore.getInputMode(context))
        assertTrue(PcModeStore.isPcModeEnabled(context))
        assertEquals(BrowserInputMode.PC_TOUCHSCREEN, PcModeStore.getLastPcInputMode(context))
        assertFalse(BrowserInputMode.PC_TOUCHSCREEN.usesSimulatedBrowserCursor)

        PcModeStore.setInputMode(context, BrowserInputMode.PC_VIRTUAL_TOUCHPAD)
        assertEquals(BrowserInputMode.PC_VIRTUAL_TOUCHPAD, PcModeStore.getInputMode(context))
        assertTrue(PcModeStore.isPcModeEnabled(context))
        assertTrue(BrowserInputMode.PC_VIRTUAL_TOUCHPAD.usesSimulatedBrowserCursor)
        assertFalse(BrowserInputMode.PC_VIRTUAL_TOUCHPAD.usesNativeOsPointer)

        PcModeStore.setInputMode(context, BrowserInputMode.EXTERNAL_MOUSE)
        assertEquals(BrowserInputMode.EXTERNAL_MOUSE, PcModeStore.getInputMode(context))
        assertTrue(PcModeStore.isPcModeEnabled(context))
        assertFalse(BrowserInputMode.EXTERNAL_MOUSE.usesSimulatedBrowserCursor)
        assertTrue(BrowserInputMode.EXTERNAL_MOUSE.usesNativeOsPointer)

        PcModeStore.setInputMode(context, BrowserInputMode.TOUCH_MOBILE)
        assertEquals(BrowserInputMode.TOUCH_MOBILE, PcModeStore.getInputMode(context))
        assertFalse(PcModeStore.isPcModeEnabled(context))
        assertEquals(BrowserInputMode.EXTERNAL_MOUSE, PcModeStore.getLastPcInputMode(context))

        PcModeStore.setPcModeEnabled(context, true)
        assertEquals(BrowserInputMode.EXTERNAL_MOUSE, PcModeStore.getInputMode(context))
    }

    @Test
    fun pcModeStore_persistsAndClampsAllTouchpadSettingsIncludingClickButtons() {
        val custom = TouchpadSettings(
            pointerSpeed = 9.9f,          // clamped to MAX_POINTER_SPEED (2.5f)
            pointerSensitivity = 0.1f,    // clamped to MIN_SENSITIVITY (0.8f)
            tapToClick = false,
            naturalScrolling = false,
            twoFingerScrolling = false,
            rightClickGesture = false,
            dragAndDrop = false,
            showClickButtons = false,
            threeFingerHoldExit = false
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
        assertFalse(restored.showClickButtons)
        assertFalse(restored.threeFingerHoldExit)

        // First-time PC Mode onboarding persistence & reset
        assertFalse(PcModeStore.isPcOnboardingCompleted(context))
        PcModeStore.setPcOnboardingCompleted(context, true)
        assertTrue(PcModeStore.isPcOnboardingCompleted(context))
        PcModeStore.resetPcOnboarding(context)
        assertFalse(PcModeStore.isPcOnboardingCompleted(context))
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
    // 2. Unified Coordinator: Full-Screen Virtual Touchpad & Zero Floating Panel
    // -------------------------------------------------------------------------

    @Test
    fun coordinator_producesExactRoutingPolicyAndFullScreenTouchpadLifecycle() {
        val coordinator = VeyraInputCoordinator(
            initialInputMode = BrowserInputMode.TOUCH_MOBILE,
            initialPointerMode = PcPointerMode.NORMAL
        )

        // Mode 1: Touch Mode (cannot open PC full-screen touchpad in mobile mode)
        coordinator.activateFullScreenTouchpad()
        val touchPolicy = coordinator.currentPolicy()
        assertFalse(touchPolicy.usesDesktopRendering)
        assertFalse(touchPolicy.showFullScreenVirtualTouchpad)
        assertFalse(touchPolicy.hideBrowserChromeForTouchpad)
        assertFalse(touchPolicy.showSimulatedVirtualCursor)
        assertTrue(touchPolicy.allowDirectTouchOnWebpage)
        assertFalse(touchPolicy.suppressSystemIme)

        // Mode 2: PC Mode – Touchscreen (no simulated cursor, native touch & pinch zoom)
        coordinator.syncFromPreferences(
            newInputMode = BrowserInputMode.PC_TOUCHSCREEN,
            newPointerMode = PcPointerMode.NORMAL,
            newTouchpadSettings = TouchpadSettings()
        )
        val pcTouchPolicy = coordinator.currentPolicy()
        assertTrue(pcTouchPolicy.usesDesktopRendering)
        assertFalse(pcTouchPolicy.showFullScreenVirtualTouchpad)
        assertFalse(pcTouchPolicy.hideBrowserChromeForTouchpad)
        assertFalse(pcTouchPolicy.showSimulatedVirtualCursor)
        assertTrue(pcTouchPolicy.allowDirectTouchOnWebpage)
        assertTrue(pcTouchPolicy.allowNativePinchZoomOnWebpage)

        // Mode 3: PC Mode – Full-Screen Virtual Touchpad activated from toolbar icon
        coordinator.syncFromPreferences(
            newInputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
            newPointerMode = PcPointerMode.CLASSIC,
            newTouchpadSettings = TouchpadSettings()
        )
        // Before activating full-screen touchpad, NO floating panel or floating cursor appears
        assertFalse(coordinator.currentPolicy().showFullScreenVirtualTouchpad)
        assertFalse(coordinator.currentPolicy().showSimulatedVirtualCursor)

        // Tap toolbar Touchpad icon -> activates Transparent Full-Screen Smart Touchpad 2.0
        coordinator.activateFullScreenTouchpad()
        val activeFullScreenPolicy = coordinator.currentPolicy()
        assertTrue(activeFullScreenPolicy.usesDesktopRendering)
        assertTrue(activeFullScreenPolicy.showFullScreenVirtualTouchpad)
        assertFalse(activeFullScreenPolicy.hideBrowserChromeForTouchpad)
        assertTrue(activeFullScreenPolicy.showSimulatedVirtualCursor)
        assertFalse(activeFullScreenPolicy.useDirectGeckoNormalizedMapping)
        assertFalse(activeFullScreenPolicy.allowDirectTouchOnWebpage)
        assertTrue(activeFullScreenPolicy.passPhysicalMouseNatively)

        // Exit touchpad (Back or 3-finger hold) -> immediately restores direct touch without reloading page
        coordinator.exitFullScreenTouchpad()
        val restoredPolicy = coordinator.currentPolicy()
        assertTrue(restoredPolicy.usesDesktopRendering)
        assertFalse(restoredPolicy.showFullScreenVirtualTouchpad)
        assertFalse(restoredPolicy.hideBrowserChromeForTouchpad)
        assertFalse(restoredPolicy.showSimulatedVirtualCursor)
        assertFalse(restoredPolicy.useDirectGeckoNormalizedMapping)
        assertTrue(restoredPolicy.allowDirectTouchOnWebpage)

        // Mode 4: External Mouse (MUST hide simulated virtual cursor so no double cursor with OS pointer!)
        coordinator.syncFromPreferences(
            newInputMode = BrowserInputMode.EXTERNAL_MOUSE,
            newPointerMode = PcPointerMode.NORMAL,
            newTouchpadSettings = TouchpadSettings()
        )
        val externalMousePolicy = coordinator.currentPolicy()
        assertTrue(externalMousePolicy.usesDesktopRendering)
        assertFalse(externalMousePolicy.showFullScreenVirtualTouchpad)
        assertFalse(externalMousePolicy.showSimulatedVirtualCursor)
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

        coordinator.syncConnectedMice(listOf(logitechMouse))
        assertTrue(coordinator.hasConnectedExternalMouse)
        assertEquals(1, coordinator.connectedExternalMice.size)
        assertEquals(BrowserInputMode.PC_TOUCHSCREEN, coordinator.inputMode)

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

        assertTrue(coordinator.shouldAcceptClick(InputClickSource.VIRTUAL_TOUCHPAD, nowMs = 1_000L))
        assertFalse(coordinator.shouldAcceptClick(InputClickSource.DIRECT_TOUCH, nowMs = 1_030L))
        assertTrue(coordinator.shouldAcceptClick(InputClickSource.DIRECT_TOUCH, nowMs = 1_080L))

        coordinator.onPhysicalMouseEventObserved(nowMs = 2_000L)
        assertFalse(coordinator.shouldAcceptClick(InputClickSource.VIRTUAL_TOUCHPAD, nowMs = 2_090L))
        assertTrue(coordinator.shouldAcceptClick(InputClickSource.VIRTUAL_TOUCHPAD, nowMs = 2_150L))
    }

    // -------------------------------------------------------------------------
    // 3. Full-Screen Virtual Touchpad Normalized Coordinate Mapping (Portrait & Landscape)
    // -------------------------------------------------------------------------

    @Test
    fun normalizedTouchpadMapping_mapsAccuratelyAcrossLandscapeAndPortraitOrientations() {
        // Landscape full-screen touchpad (1920x1080) -> GeckoView content pane (1920x920)
        val landscapeCenter = PcModeInputEngine.mapNormalizedTouchpadCoords(
            cursorPx = Offset(960f, 540f),
            touchpadWidthPx = 1920f,
            touchpadHeightPx = 1080f,
            targetWidthPx = 1920f,
            targetHeightPx = 920f
        )
        assertEquals(960f, landscapeCenter.x, 0.5f)
        assertEquals(460f, landscapeCenter.y, 0.5f)

        // Portrait full-screen touchpad (1080x2340) -> GeckoView content pane (1080x2180)
        val portraitTopLeft = PcModeInputEngine.mapNormalizedTouchpadCoords(
            cursorPx = Offset(0f, 0f),
            touchpadWidthPx = 1080f,
            touchpadHeightPx = 2340f,
            targetWidthPx = 1080f,
            targetHeightPx = 2180f
        )
        assertEquals(0f, portraitTopLeft.x, 0.01f)
        assertEquals(0f, portraitTopLeft.y, 0.01f)

        val portraitBottomRight = PcModeInputEngine.mapNormalizedTouchpadCoords(
            cursorPx = Offset(1080f, 2340f),
            touchpadWidthPx = 1080f,
            touchpadHeightPx = 2340f,
            targetWidthPx = 1080f,
            targetHeightPx = 2180f
        )
        assertEquals(1079f, portraitBottomRight.x, 0.5f)
        assertEquals(2179f, portraitBottomRight.y, 0.5f)
    }

    // -------------------------------------------------------------------------
    // 4. External Mouse Hardware Classification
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
        assertFalse(
            ExternalMouseDetector.isPhysicalMouseDescriptor(
                sources = InputDevice.SOURCE_MOUSE,
                isVirtual = true,
                name = "Virtual"
            )
        )
        assertFalse(
            ExternalMouseDetector.isPhysicalMouseDescriptor(
                sources = InputDevice.SOURCE_TOUCHSCREEN,
                isVirtual = false,
                name = "fts_ts"
            )
        )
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
    // 5. Touchpad Gesture Recognizer & All Settings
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

    private class RecordingCallbacks(
        private val separateLongPressSelect: Boolean = false
    ) : TouchpadGestureCallbacks {
        val moves = mutableListOf<Offset>()
        var leftClicks = 0
        var doubleClicks = 0
        var rightClicks = 0
        var longPressSelects = 0
        var threeFingerHoldExits = 0
        var dragStarts = 0
        var dragEnds = 0
        val scrolls = mutableListOf<Offset>()
        var scrollEnds = 0
        val pinchScales = mutableListOf<Float>()

        override fun onMoveCursor(rawDelta: Offset, dtMs: Long) { moves.add(rawDelta) }
        override fun onLeftClick() { leftClicks++ }
        override fun onDoubleClick() { doubleClicks++ }
        override fun onRightClick() { rightClicks++ }
        override fun onLongPressSelect() {
            if (separateLongPressSelect) {
                longPressSelects++
            } else {
                onRightClick()
            }
        }
        override fun onThreeFingerHoldExit() { threeFingerHoldExits++ }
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

        scheduler.nowMs = 100L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(50f, 50f))), 100L)
        scheduler.nowMs = 160L
        recognizer.onFrame(emptyList(), 160L)
        scheduler.advanceTo(450L)
        assertEquals(1, cb.leftClicks)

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
        assertTrue(cb.scrolls.last().y > 0f)
        assertTrue(cb.scrolls.last().x > 0f)
        assertEquals(1, cb.scrollEnds)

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
        assertTrue(cb.scrolls.last().y < 0f)
        assertTrue(cb.scrolls.last().x < 0f)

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

        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(30f, 30f)), TouchPointSample(2L, Offset(80f, 30f))),
            100L
        )
        recognizer.onFrame(emptyList(), 180L)
        assertEquals(1, cb.rightClicks)

        scheduler.nowMs = 500L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(40f, 40f))), 500L)
        scheduler.advanceTo(1100L)
        recognizer.onFrame(emptyList(), 1120L)
        assertEquals(2, cb.rightClicks)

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

        assertTrue(cb.pinchScales.any { it > 1.0f })
        assertTrue(cb.scrolls.isEmpty())
        assertEquals(0, cb.rightClicks)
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

        coordinator.handlePointerCancel(cursorEngine, listOf(recognizer))
        assertEquals(1, cb.dragEnds)
        assertFalse(cursorEngine.isDragging)
        assertFalse(cursorEngine.isDragLocked)
    }

    // -------------------------------------------------------------------------
    // 6. Cursor Engine Speed/Sensitivity Scaling & Orientation Resize Clamping
    // -------------------------------------------------------------------------

    @Test
    fun cursorEngine_scalesWithPointerSpeedAndSensitivity_andClampsOnOrientationSwitch() {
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
        // Rotate to portrait viewport -> cursor clamps cleanly inside [0..w-4, 0..h-4]
        engine.updateViewportBounds(720f, 1280f)
        assertTrue(engine.pos.x in 0f..716f)
        assertTrue(engine.pos.y in 0f..1276f)
    }

    @Test
    fun touchpadRecognizer_smartTouchpad2_longPressSelect_precisionScroll_andThreeFingerHoldExit() {
        val scheduler = FakeGestureScheduler()
        val cb = RecordingCallbacks(separateLongPressSelect = true)
        val recognizer = TouchpadGestureRecognizer(
            callbacks = cb,
            scheduler = scheduler,
            initialSettings = TouchpadSettings(
                rightClickGesture = true,
                twoFingerScrolling = true,
                naturalScrolling = true,
                threeFingerHoldExit = true
            )
        )

        // 1. Long press invokes native browser text selection (separate from 2-finger right click)
        scheduler.nowMs = 100L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(120f, 120f))), 100L)
        scheduler.advanceTo(700L)
        recognizer.onFrame(emptyList(), 720L)
        assertEquals(1, cb.longPressSelects)
        assertEquals(0, cb.rightClicks)

        // 2. Two-finger hold (>180ms) before moving engages precision scrolling (finer delta)
        scheduler.nowMs = 1000L
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(40f, 40f)), TouchPointSample(2L, Offset(100f, 40f))),
            1000L
        )
        scheduler.nowMs = 1220L
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(40f, 80f)), TouchPointSample(2L, Offset(100f, 80f))),
            1220L
        )
        recognizer.onFrame(emptyList(), 1250L)
        assertEquals(1, cb.scrolls.size)
        val precisionDeltaY = cb.scrolls.last().y

        cb.scrolls.clear()
        // Immediate two-finger swipe without pause -> standard scroll (larger delta than precision)
        scheduler.nowMs = 2000L
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(40f, 40f)), TouchPointSample(2L, Offset(100f, 40f))),
            2000L
        )
        scheduler.nowMs = 2020L
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(40f, 80f)), TouchPointSample(2L, Offset(100f, 80f))),
            2020L
        )
        recognizer.onFrame(emptyList(), 2050L)
        assertEquals(1, cb.scrolls.size)
        assertTrue(precisionDeltaY < cb.scrolls.last().y)

        // 3. Steady three-finger hold for >= 650ms triggers invisible exit
        scheduler.nowMs = 3000L
        recognizer.onFrame(
            listOf(
                TouchPointSample(1L, Offset(60f, 100f)),
                TouchPointSample(2L, Offset(120f, 100f)),
                TouchPointSample(3L, Offset(180f, 100f))
            ),
            3000L
        )
        scheduler.advanceTo(3700L)
        recognizer.onFrame(emptyList(), 3750L)
        assertEquals(1, cb.threeFingerHoldExits)

        // 4. Three-finger hold disabled in settings -> never exits
        recognizer.updateSettings(TouchpadSettings(threeFingerHoldExit = false))
        scheduler.nowMs = 5000L
        recognizer.onFrame(
            listOf(
                TouchPointSample(1L, Offset(60f, 100f)),
                TouchPointSample(2L, Offset(120f, 100f)),
                TouchPointSample(3L, Offset(180f, 100f))
            ),
            5000L
        )
        scheduler.advanceTo(6000L)
        recognizer.onFrame(emptyList(), 6050L)
        assertEquals(1, cb.threeFingerHoldExits)
    }
}
