package com.example

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.example.settings.PcModeStore
import com.example.settings.PcPointerMode
import com.example.ui.pcmode.CursorEngineController
import com.example.ui.pcmode.GestureScheduler
import com.example.ui.pcmode.TouchPointSample
import com.example.ui.pcmode.TouchpadGestureCallbacks
import com.example.ui.pcmode.TouchpadGestureRecognizer
import com.example.ui.settings.SettingsSearchEntry
import com.example.ui.settings.SettingsSearchMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraPcModeAndSettingsSearchTest {

    private class FakeGestureScheduler : GestureScheduler {
        private data class ScheduledTask(val runAtMs: Long, val task: Runnable)
        private val tasks = mutableListOf<ScheduledTask>()
        var nowMs: Long = 0L

        override fun schedule(delayMs: Long, task: Runnable): Any {
            val item = ScheduledTask(nowMs + delayMs, task)
            tasks.add(item)
            return item
        }

        override fun cancel(token: Any) {
            tasks.remove(token)
        }

        fun advanceTo(targetMs: Long) {
            nowMs = targetMs
            while (true) {
                val due = tasks.filter { it.runAtMs <= nowMs }.minByOrNull { it.runAtMs } ?: break
                tasks.remove(due)
                due.task.run()
            }
        }
    }

    private val sampleEntries = listOf(
        SettingsSearchEntry(
            id = "pc_mode",
            section = "PC MODE",
            title = "PC Mode (Ubuntu Desktop)",
            subtitle = "Ubuntu / Xfce landscape desktop UI, 1280px viewport & virtual mouse",
            keywords = "pc mode ubuntu desktop xfce linux computer virtual mouse cursor trackpad"
        ),
        SettingsSearchEntry(
            id = "pc_pointer_mode",
            section = "PC MODE",
            title = "PC Pointer / Cursor Mode",
            subtitle = "Full-screen invisible touchpad: 1-finger move/tap, 2-finger scroll/right-click",
            keywords = "pointer cursor mode normal classic advance trackpad mouse touchpad gesture"
        ),
        SettingsSearchEntry(
            id = "pc_cursor_sensitivity",
            section = "PC MODE",
            title = "PC Cursor Sensitivity",
            subtitle = "Speed multiplier for Classic Trackpad & Advance full-screen touchpad",
            keywords = "cursor sensitivity speed mouse trackpad touchpad pointer"
        ),
        SettingsSearchEntry(
            id = "private_dns_adblocker",
            section = "PRIVACY & SECURITY",
            title = "VEYRA Private DNS",
            subtitle = "Automatic • AdGuard DNS",
            keywords = "adblock adblocker ad blocker private dns doh adguard block ads trackers"
        ),
        SettingsSearchEntry(
            id = "theme_mode",
            section = "APPEARANCE",
            title = "Theme Mode",
            subtitle = "Dark-first Midnight Navy or Ice Light",
            keywords = "dark mode light mode theme appearance"
        ),
        SettingsSearchEntry(
            id = "wifi_only_downloads",
            section = "DOWNLOADS",
            title = "Wi-Fi Only Downloads",
            subtitle = "Pause downloads automatically when switched to cellular data",
            keywords = "wifi cellular data saver"
        ),
        SettingsSearchEntry(
            id = "passkeys_autofill",
            section = "PRIVACY & SECURITY",
            title = "Passkeys, WebAuthn & Autofill",
            subtitle = "WebAuthn/FIDO2 bridge, Credential Manager & password managers",
            keywords = "passkey webauthn fido2 credential manager autofill"
        )
    )

    @Test
    fun `pc mode store persists enabled flag and boot splash one-shot`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PcModeStore.setPcModeEnabled(context, false)
        assertFalse(PcModeStore.isPcModeEnabled(context))
        assertTrue(PcModeStore.consumePendingBootSplash(context))
        assertFalse(PcModeStore.consumePendingBootSplash(context))

        PcModeStore.setPcModeEnabled(context, true)
        assertTrue(PcModeStore.isPcModeEnabled(context))
        assertTrue(PcModeStore.consumePendingBootSplash(context))
        assertFalse(PcModeStore.consumePendingBootSplash(context))

        PcModeStore.setPcModeEnabled(context, false)
        assertFalse(PcModeStore.isPcModeEnabled(context))
    }

    @Test
    fun `pc pointer mode and cursor sensitivity persist and clamp bounds cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(PcPointerMode.CLASSIC, PcPointerMode.fromRaw("unknown_mode"))
        assertEquals(PcPointerMode.NORMAL, PcPointerMode.fromRaw("normal"))
        assertEquals(PcPointerMode.ADVANCE, PcPointerMode.fromRaw("ADVANCE"))

        PcModeStore.setPointerMode(context, PcPointerMode.ADVANCE)
        assertEquals(PcPointerMode.ADVANCE, PcModeStore.getPointerMode(context))
        assertEquals(PcPointerMode.ADVANCE, PcModeStore.getLastActiveVirtualPointerMode(context))

        PcModeStore.setPointerMode(context, PcPointerMode.NORMAL)
        assertEquals(PcPointerMode.NORMAL, PcModeStore.getPointerMode(context))
        // Toggling Virtual Mouse OFF must still remember ADVANCE as last active virtual mode
        assertEquals(PcPointerMode.ADVANCE, PcModeStore.getLastActiveVirtualPointerMode(context))

        PcModeStore.setPointerMode(context, PcPointerMode.CLASSIC)
        assertEquals(PcPointerMode.CLASSIC, PcModeStore.getPointerMode(context))
        assertEquals(PcPointerMode.CLASSIC, PcModeStore.getLastActiveVirtualPointerMode(context))

        PcModeStore.setCursorSensitivity(context, 0.1f)
        assertEquals(PcModeStore.MIN_SENSITIVITY, PcModeStore.getCursorSensitivity(context), 0.001f)

        PcModeStore.setCursorSensitivity(context, 9.9f)
        assertEquals(PcModeStore.MAX_SENSITIVITY, PcModeStore.getCursorSensitivity(context), 0.001f)

        PcModeStore.setCursorSensitivity(context, 2.25f)
        assertEquals(2.25f, PcModeStore.getCursorSensitivity(context), 0.001f)

        PcModeStore.setCursorSizePercent(context, -10)
        assertEquals(PcModeStore.MIN_CURSOR_SIZE_PERCENT, PcModeStore.getCursorSizePercent(context))

        PcModeStore.setCursorSizePercent(context, 250)
        assertEquals(PcModeStore.MAX_CURSOR_SIZE_PERCENT, PcModeStore.getCursorSizePercent(context))

        PcModeStore.setCursorSizePercent(context, 72)
        assertEquals(72, PcModeStore.getCursorSizePercent(context))

        val scaleMin = PcModeStore.cursorSizePercentToScale(1)
        val scaleMid = PcModeStore.cursorSizePercentToScale(50)
        val scaleMax = PcModeStore.cursorSizePercentToScale(100)
        assertEquals(0.40f, scaleMin, 0.001f)
        assertTrue(scaleMid > scaleMin && scaleMid < scaleMax)
        assertEquals(1.80f, scaleMax, 0.001f)
    }

    @Test
    fun `cursor engine clamps strictly to viewport minus 4px and accelerates fast swipes`() {
        val clampedMin = CursorEngineController.clampPosition(Offset(-50f, -20f), 1280f, 720f)
        assertEquals(0f, clampedMin.x, 0.001f)
        assertEquals(0f, clampedMin.y, 0.001f)

        val clampedMax = CursorEngineController.clampPosition(Offset(1400f, 900f), 1280f, 720f)
        assertEquals(1276f, clampedMax.x, 0.001f)
        assertEquals(716f, clampedMax.y, 0.001f)

        val slowDelta = CursorEngineController.computeAcceleratedDelta(Offset(1f, 0f), 16L, 1.6f)
        val fastDelta = CursorEngineController.computeAcceleratedDelta(Offset(20f, 0f), 16L, 1.6f)
        // Fast swipe per-pixel gain must strictly exceed slow micro-adjustment gain
        assertTrue((fastDelta.x / 20f) > (slowDelta.x / 1f))
    }

    @Test
    fun `touchpad gesture state machine recognizes all 6 pointer gestures accurately`() {
        val scheduler = FakeGestureScheduler()
        var moves = 0
        var leftClicks = 0
        var doubleClicks = 0
        var rightClicks = 0
        var dragStarts = 0
        var dragEnds = 0
        var scrollFrames = 0
        var scrollEnds = 0

        val recognizer = TouchpadGestureRecognizer(
            scheduler = scheduler,
            callbacks = object : TouchpadGestureCallbacks {
                override fun onMoveCursor(rawDelta: Offset, dtMs: Long) { moves++ }
                override fun onLeftClick() { leftClicks++ }
                override fun onDoubleClick() { doubleClicks++ }
                override fun onRightClick() { rightClicks++ }
                override fun onDragStart() { dragStarts++ }
                override fun onDragEnd() { dragEnds++ }
                override fun onTwoFingerScroll(deltaX: Float, deltaY: Float) { scrollFrames++ }
                override fun onTwoFingerScrollEnd() { scrollEnds++ }
            }
        )

        // 1. Quick Single Tap -> Left Click after 250ms disambiguation window
        scheduler.nowMs = 100L
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(100f, 100f))), 100L)
        scheduler.advanceTo(160L)
        recognizer.onFrame(emptyList(), 160L)
        assertEquals(0, leftClicks)
        scheduler.advanceTo(420L)
        assertEquals(1, leftClicks)

        // 2. Double Tap within 300ms -> Double Click (no extra single click)
        scheduler.advanceTo(1000L)
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(100f, 100f))), 1000L)
        scheduler.advanceTo(1050L)
        recognizer.onFrame(emptyList(), 1050L)
        scheduler.advanceTo(1160L)
        recognizer.onFrame(listOf(TouchPointSample(2L, Offset(101f, 101f))), 1160L)
        scheduler.advanceTo(1210L)
        recognizer.onFrame(emptyList(), 1210L)
        scheduler.advanceTo(1600L)
        assertEquals(1, leftClicks)
        assertEquals(1, doubleClicks)

        // 3. Tap-and-Hold Drag -> Drag Start + Move + Drag End
        scheduler.advanceTo(2000L)
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(50f, 50f))), 2000L)
        scheduler.advanceTo(2050L)
        recognizer.onFrame(emptyList(), 2050L)
        scheduler.advanceTo(2160L)
        recognizer.onFrame(listOf(TouchPointSample(2L, Offset(50f, 50f))), 2160L)
        scheduler.advanceTo(2200L)
        recognizer.onFrame(listOf(TouchPointSample(2L, Offset(80f, 55f))), 2200L)
        assertEquals(1, dragStarts)
        assertTrue(moves >= 1)
        scheduler.advanceTo(2280L)
        recognizer.onFrame(emptyList(), 2280L)
        assertEquals(1, dragEnds)

        // 4. 2-Finger Drag -> Continuous Scroll + Scroll End
        scheduler.advanceTo(3000L)
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(100f, 100f)), TouchPointSample(2L, Offset(140f, 100f))),
            3000L
        )
        scheduler.advanceTo(3020L)
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(100f, 125f)), TouchPointSample(2L, Offset(140f, 125f))),
            3020L
        )
        scheduler.advanceTo(3050L)
        recognizer.onFrame(emptyList(), 3050L)
        assertEquals(1, scrollFrames)
        assertEquals(1, scrollEnds)
        assertEquals(0, rightClicks)

        // 5. 2-Finger Tap -> Right Click
        scheduler.advanceTo(4000L)
        recognizer.onFrame(
            listOf(TouchPointSample(1L, Offset(200f, 200f)), TouchPointSample(2L, Offset(240f, 200f))),
            4000L
        )
        scheduler.advanceTo(4080L)
        recognizer.onFrame(emptyList(), 4080L)
        assertEquals(1, rightClicks)

        // 6. 1-Finger Long Press (>= 550ms without moving) -> Right Click
        scheduler.advanceTo(5000L)
        recognizer.onFrame(listOf(TouchPointSample(1L, Offset(300f, 300f))), 5000L)
        scheduler.advanceTo(5560L)
        assertEquals(2, rightClicks)
        recognizer.onFrame(emptyList(), 5600L)
    }

    @Test
    fun `settings search matcher supports single and multi token queries across metadata`() {
        assertEquals(sampleEntries.size, SettingsSearchMatcher.filter(sampleEntries, "") { it }.size)
        assertEquals(sampleEntries.size, SettingsSearchMatcher.filter(sampleEntries, "   ") { it }.size)

        val pcByKeyword = SettingsSearchMatcher.filter(sampleEntries, "ubuntu") { it }
        assertEquals(listOf("pc_mode"), pcByKeyword.map { it.id })

        val pointerByMode = SettingsSearchMatcher.filter(sampleEntries, "classic normal advance") { it }
        assertEquals(listOf("pc_pointer_mode"), pointerByMode.map { it.id })

        val sensByQuery = SettingsSearchMatcher.filter(sampleEntries, "cursor sensitivity") { it }
        assertEquals(listOf("pc_cursor_sensitivity"), sensByQuery.map { it.id })

        val dnsBySynonym = SettingsSearchMatcher.filter(sampleEntries, "adblocker") { it }
        assertEquals(listOf("private_dns_adblocker"), dnsBySynonym.map { it.id })

        val themeByQuery = SettingsSearchMatcher.filter(sampleEntries, "dark theme") { it }
        assertEquals(listOf("theme_mode"), themeByQuery.map { it.id })

        val wifiDownload = SettingsSearchMatcher.filter(sampleEntries, "downloads wifi") { it }
        assertEquals(listOf("wifi_only_downloads"), wifiDownload.map { it.id })

        val noMatch = SettingsSearchMatcher.filter(sampleEntries, "nonexistent_setting_xyz") { it }
        assertTrue(noMatch.isEmpty())
    }

    @Test
    fun `floating ball snaps smoothly to nearest corner with 16px margin and positions menu strictly inward`() {
        val w = 1280f
        val h = 720f
        val ball = 52f
        val margin = 16f

        assertEquals(
            com.example.ui.pcmode.FloatingBallCorner.TOP_LEFT,
            com.example.ui.pcmode.FloatingBallSnapMath.computeNearestCorner(120f, 90f, w, h)
        )
        assertEquals(
            com.example.ui.pcmode.FloatingBallCorner.TOP_RIGHT,
            com.example.ui.pcmode.FloatingBallSnapMath.computeNearestCorner(1100f, 100f, w, h)
        )
        assertEquals(
            com.example.ui.pcmode.FloatingBallCorner.BOTTOM_LEFT,
            com.example.ui.pcmode.FloatingBallSnapMath.computeNearestCorner(200f, 620f, w, h)
        )
        assertEquals(
            com.example.ui.pcmode.FloatingBallCorner.BOTTOM_RIGHT,
            com.example.ui.pcmode.FloatingBallSnapMath.computeNearestCorner(1150f, 650f, w, h)
        )

        val menuW = 236f
        val menuH = 268f
        com.example.ui.pcmode.FloatingBallCorner.entries.forEach { corner ->
            val ballPos = com.example.ui.pcmode.FloatingBallSnapMath.computeCornerPosition(corner, w, h, ball, margin)
            assertTrue(ballPos.x >= margin - 0.1f && ballPos.x + ball <= w - margin + 0.1f)
            assertTrue(ballPos.y >= margin - 0.1f && ballPos.y + ball <= h - margin + 0.1f)

            val menuPos = com.example.ui.pcmode.FloatingBallSnapMath.computeInwardMenuPosition(
                corner = corner,
                ballTopLeft = ballPos,
                ballSizePx = ball,
                menuWidthPx = menuW,
                menuHeightPx = menuH,
                viewportWidth = w,
                viewportHeight = h,
                gapPx = 10f,
                safeMarginPx = 12f
            )
            // Menu must NEVER overflow any edge of the screen
            assertTrue("Menu X overflow for $corner", menuPos.x >= 12f && menuPos.x + menuW <= w - 12f)
            assertTrue("Menu Y overflow for $corner", menuPos.y >= 12f && menuPos.y + menuH <= h - 12f)
        }
    }

    @Test
    fun `dynamic multi-state pc cursor resolves all css cursor tokens and aliases accurately`() {
        assertEquals(com.example.ui.pcmode.PcCursorType.DEFAULT, com.example.ui.pcmode.PcCursorType.fromCssToken("default"))
        assertEquals(com.example.ui.pcmode.PcCursorType.POINTER, com.example.ui.pcmode.PcCursorType.fromCssToken("pointer"))
        assertEquals(com.example.ui.pcmode.PcCursorType.TEXT, com.example.ui.pcmode.PcCursorType.fromCssToken("text"))
        assertEquals(com.example.ui.pcmode.PcCursorType.MOVE, com.example.ui.pcmode.PcCursorType.fromCssToken("move"))
        assertEquals(com.example.ui.pcmode.PcCursorType.MOVE, com.example.ui.pcmode.PcCursorType.fromCssToken("grab"))
        assertEquals(com.example.ui.pcmode.PcCursorType.EW_RESIZE, com.example.ui.pcmode.PcCursorType.fromCssToken("ew-resize"))
        assertEquals(com.example.ui.pcmode.PcCursorType.EW_RESIZE, com.example.ui.pcmode.PcCursorType.fromCssToken("col-resize"))
        assertEquals(com.example.ui.pcmode.PcCursorType.NS_RESIZE, com.example.ui.pcmode.PcCursorType.fromCssToken("ns-resize"))
        assertEquals(com.example.ui.pcmode.PcCursorType.NWSE_RESIZE, com.example.ui.pcmode.PcCursorType.fromCssToken("nwse-resize"))
        assertEquals(com.example.ui.pcmode.PcCursorType.NESW_RESIZE, com.example.ui.pcmode.PcCursorType.fromCssToken("nesw-resize"))
    }

    @Test
    fun `gecko runtime disables double tap zooming in pc mode and preserves it in mobile mode`() {
        val pcSettings = com.example.browser.GeckoRuntimeProvider.buildRuntimeSettings(
            com.example.settings.BrowserPreferences(pcModeEnabled = true)
        )
        assertFalse(pcSettings.doubleTapZoomingEnabled)

        val mobileSettings = com.example.browser.GeckoRuntimeProvider.buildRuntimeSettings(
            com.example.settings.BrowserPreferences(pcModeEnabled = false)
        )
        assertTrue(mobileSettings.doubleTapZoomingEnabled)
    }

    @Test
    fun `sticky modifiers arm on single tap lock on double tap and consume armed without clearing locked`() {
        var state = com.example.ui.pcmode.StickyModifiersState()
        assertFalse(state.hasAnyActive)

        // Single tap Ctrl -> ARMED
        state = state.onModifierTapped(com.example.ui.pcmode.StickyModifierKey.CTRL, nowMs = 1000L)
        assertEquals(com.example.ui.pcmode.ModifierLatchState.ARMED, state.ctrl)
        assertTrue(state.hasAnyActive)

        // Double tap Ctrl within 380ms -> LOCKED
        state = state.onModifierTapped(com.example.ui.pcmode.StickyModifierKey.CTRL, nowMs = 1200L)
        assertEquals(com.example.ui.pcmode.ModifierLatchState.LOCKED, state.ctrl)

        // Single tap Shift -> ARMED
        state = state.onModifierTapped(com.example.ui.pcmode.StickyModifierKey.SHIFT, nowMs = 1500L)
        assertEquals(com.example.ui.pcmode.ModifierLatchState.ARMED, state.shift)

        // Consume after key press: Shift resets to OFF while LOCKED Ctrl stays LOCKED
        state = state.consumeArmed()
        assertEquals(com.example.ui.pcmode.ModifierLatchState.LOCKED, state.ctrl)
        assertEquals(com.example.ui.pcmode.ModifierLatchState.OFF, state.shift)

        // Tap LOCKED Ctrl again -> OFF
        state = state.onModifierTapped(com.example.ui.pcmode.StickyModifierKey.CTRL, nowMs = 2000L)
        assertEquals(com.example.ui.pcmode.ModifierLatchState.OFF, state.ctrl)
        assertFalse(state.hasAnyActive)
    }

    @Test
    fun `pc shortcut keypad catalog provides all required hardware keys with accurate dom codes`() {
        assertEquals("Escape", com.example.ui.pcmode.PcHardwareKeyCatalog.ESC.domKey)
        assertEquals(27, com.example.ui.pcmode.PcHardwareKeyCatalog.ESC.keyCode)
        assertEquals("Tab", com.example.ui.pcmode.PcHardwareKeyCatalog.TAB.domKey)
        assertEquals(9, com.example.ui.pcmode.PcHardwareKeyCatalog.TAB.keyCode)
        assertEquals("Meta", com.example.ui.pcmode.PcHardwareKeyCatalog.WIN.domKey)
        assertEquals("Delete", com.example.ui.pcmode.PcHardwareKeyCatalog.DEL.domKey)
        assertEquals(46, com.example.ui.pcmode.PcHardwareKeyCatalog.DEL.keyCode)

        assertEquals(8, com.example.ui.pcmode.PcHardwareKeyCatalog.ROW_2_NAVIGATION.size)
        assertEquals(12, com.example.ui.pcmode.PcHardwareKeyCatalog.ROW_3_FUNCTION_KEYS.size)
        assertEquals("F1", com.example.ui.pcmode.PcHardwareKeyCatalog.ROW_3_FUNCTION_KEYS.first().domKey)
        assertEquals(112, com.example.ui.pcmode.PcHardwareKeyCatalog.ROW_3_FUNCTION_KEYS.first().keyCode)
        assertEquals("F12", com.example.ui.pcmode.PcHardwareKeyCatalog.ROW_3_FUNCTION_KEYS.last().domKey)
        assertEquals(123, com.example.ui.pcmode.PcHardwareKeyCatalog.ROW_3_FUNCTION_KEYS.last().keyCode)

        val shortcuts = com.example.ui.pcmode.PcHardwareKeyCatalog.ROW_4_SHORTCUTS
        assertEquals(listOf("Ctrl+C", "Ctrl+V", "Ctrl+Z", "Ctrl+A", "Ctrl+F", "Ctrl+S"), shortcuts.map { it.label })
        assertTrue(shortcuts.all { it.ctrlKey })
    }

    @Test
    fun `pc arrow size px persists with 16px to 48px bounds and accurate 24px baseline scaling`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(24, PcModeStore.DEFAULT_CURSOR_SIZE_PX)
        assertEquals(16, PcModeStore.MIN_CURSOR_SIZE_PX)
        assertEquals(48, PcModeStore.MAX_CURSOR_SIZE_PX)

        PcModeStore.setCursorSizePx(context, 4)
        assertEquals(16, PcModeStore.getCursorSizePx(context))

        PcModeStore.setCursorSizePx(context, 96)
        assertEquals(48, PcModeStore.getCursorSizePx(context))

        PcModeStore.setCursorSizePx(context, 32)
        assertEquals(32, PcModeStore.getCursorSizePx(context))

        assertEquals(16f / 24f, PcModeStore.cursorSizePxToScale(16), 0.001f)
        assertEquals(1.0f, PcModeStore.cursorSizePxToScale(24), 0.001f)
        assertEquals(2.0f, PcModeStore.cursorSizePxToScale(48), 0.001f)
    }

    @Test
    fun `active topmost popup layer isolates virtual cursor hover and icon detection from background`() {
        val controller = CursorEngineController(
            initialMode = com.example.settings.PcPointerMode.CLASSIC,
            initialCursorSizePx = 24
        )
        controller.updateViewportBounds(1280f, 720f)
        val p = controller.pos

        val bgZoneId = controller.allocateZoneId()
        val modalZoneId = controller.allocateZoneId()
        val bgRect = androidx.compose.ui.geometry.Rect(p.x - 100f, p.y - 100f, p.x + 100f, p.y + 100f)
        val modalRect = androidx.compose.ui.geometry.Rect(p.x - 60f, p.y - 60f, p.x + 60f, p.y + 60f)

        controller.updateComposeCursorZone(
            zoneId = bgZoneId,
            rect = bgRect,
            cursorType = com.example.ui.pcmode.PcCursorType.POINTER,
            layer = com.example.ui.pcmode.CursorUiLayer.BASE_CONTENT
        )

        // Base layer active: background zone hovers and shows POINTER
        controller.syncHostTargets(
            rootView = null,
            geckoView = null,
            rootWindowPos = Offset.Zero,
            isViewportOccluded = false,
            topLayer = com.example.ui.pcmode.CursorUiLayer.BASE_CONTENT
        )
        assertTrue(controller.isHoveringRect(bgRect.left, bgRect.top, bgRect.right, bgRect.bottom, com.example.ui.pcmode.CursorUiLayer.BASE_CONTENT))
        assertEquals(com.example.ui.pcmode.PcCursorType.POINTER, controller.activeCursorType)

        // Open modal layer: background zone is strictly blocked, cursor resets to DEFAULT outside modal
        controller.syncHostTargets(
            rootView = null,
            geckoView = null,
            rootWindowPos = Offset.Zero,
            isViewportOccluded = true,
            topLayer = com.example.ui.pcmode.CursorUiLayer.MODAL
        )
        assertFalse(controller.isHoveringRect(bgRect.left, bgRect.top, bgRect.right, bgRect.bottom, com.example.ui.pcmode.CursorUiLayer.BASE_CONTENT))
        assertEquals(com.example.ui.pcmode.PcCursorType.DEFAULT, controller.activeCursorType)

        // Register zone inside active MODAL: hover and TEXT cursor work strictly inside modal
        controller.updateComposeCursorZone(
            zoneId = modalZoneId,
            rect = modalRect,
            cursorType = com.example.ui.pcmode.PcCursorType.TEXT,
            layer = com.example.ui.pcmode.CursorUiLayer.MODAL
        )
        assertTrue(controller.isHoveringRect(modalRect.left, modalRect.top, modalRect.right, modalRect.bottom, com.example.ui.pcmode.CursorUiLayer.MODAL))
        assertEquals(com.example.ui.pcmode.PcCursorType.TEXT, controller.activeCursorType)
    }

    @Test
    fun `floating ball and its menu are strictly excluded from virtual pc arrow interaction`() {
        val controller = CursorEngineController(
            initialMode = com.example.settings.PcPointerMode.ADVANCE,
            initialCursorSizePx = 28
        )
        controller.updateViewportBounds(1280f, 720f)
        val p = controller.pos
        val ballRect = androidx.compose.ui.geometry.Rect(p.x - 26f, p.y - 26f, p.x + 26f, p.y + 26f)
        val menuRect = androidx.compose.ui.geometry.Rect(p.x - 240f, p.y - 120f, p.x - 36f, p.y + 120f)

        controller.updateFloatingBallBounds(ballRect = ballRect, menuRect = menuRect, menuOpen = false)
        assertTrue(controller.isPointOverFloatingBall(p))
        assertTrue(controller.isPointOverFloatingBallOrMenu(p))
        // When menu is closed, menu rect does not match and clicking directly over ball with no GeckoView is ignored
        assertFalse(controller.isPointOverFloatingBallOrMenu(Offset(menuRect.center.x, menuRect.center.y)))
        assertFalse(controller.triggerLeftClick())

        // Menu open -> both ball & menu match direct-touch exclusion and virtual arrow hover/click is blocked
        controller.updateFloatingBallBounds(ballRect = ballRect, menuRect = menuRect, menuOpen = true)
        assertTrue(controller.isPointOverFloatingBallOrMenu(Offset(menuRect.center.x, menuRect.center.y)))
        assertFalse(controller.isHoveringRect(ballRect.left, ballRect.top, ballRect.right, ballRect.bottom, com.example.ui.pcmode.CursorUiLayer.BASE_CONTENT))
        assertFalse(controller.triggerLeftClick())
        assertEquals(com.example.ui.pcmode.PcCursorType.DEFAULT, controller.activeCursorType)
    }

    @Test
    fun `virtual pc keyboard modifier state supports sticky armed locked caps lock and exact android metastate`() {
        var mod = com.example.ui.pcmode.PcKeyboardModifierState()
        assertEquals(0, mod.toAndroidMetaState())
        assertFalse(mod.hasAnyStickyOrLocked)

        // Single-tap Ctrl -> ARMED
        mod = mod.onModifierTapped(com.example.ui.pcmode.StickyModifierKey.CTRL, nowMs = 1000L)
        assertEquals(com.example.ui.pcmode.ModifierLatchState.ARMED, mod.ctrl)
        assertTrue((mod.toAndroidMetaState() and android.view.KeyEvent.META_CTRL_ON) != 0)

        // Double-tap Ctrl within 380ms -> LOCKED
        mod = mod.onModifierTapped(com.example.ui.pcmode.StickyModifierKey.CTRL, nowMs = 1220L)
        assertEquals(com.example.ui.pcmode.ModifierLatchState.LOCKED, mod.ctrl)

        // Single-tap Shift -> ARMED + CapsLock ON
        mod = mod.onModifierTapped(com.example.ui.pcmode.StickyModifierKey.SHIFT, nowMs = 1500L)
        mod = mod.toggleCapsLock()
        val combinedMeta = mod.toAndroidMetaState()
        assertTrue((combinedMeta and android.view.KeyEvent.META_CTRL_ON) != 0)
        assertTrue((combinedMeta and android.view.KeyEvent.META_SHIFT_ON) != 0)
        assertTrue((combinedMeta and android.view.KeyEvent.META_CAPS_LOCK_ON) != 0)

        // Consume sticky: ARMED Shift releases, LOCKED Ctrl and CapsLock remain active
        mod = mod.consumeSticky()
        assertEquals(com.example.ui.pcmode.ModifierLatchState.LOCKED, mod.ctrl)
        assertEquals(com.example.ui.pcmode.ModifierLatchState.OFF, mod.shift)
        assertTrue(mod.capsLock)
    }

    @Test
    fun `virtual pc keyboard layout includes complete 75 percent desktop keyset and compose text bridge works`() {
        val all = com.example.ui.pcmode.VirtualPcKeyboardLayout.ALL_KEYS
        val ids = all.map { it.id }.toSet()

        assertTrue(ids.contains("esc"))
        assertTrue(ids.contains("bracket_left"))
        assertTrue(ids.contains("bracket_right"))
        assertTrue(ids.contains("arrow_up"))
        assertTrue(ids.contains("arrow_down"))
        assertTrue(ids.contains("arrow_left"))
        assertTrue(ids.contains("arrow_right"))
        assertTrue(ids.contains("home"))
        assertTrue(ids.contains("end"))
        assertTrue(ids.contains("pgup"))
        assertTrue(ids.contains("pgdn"))
        assertTrue(ids.contains("ins"))
        assertTrue(ids.contains("del"))
        for (n in 1..12) {
            assertTrue("Missing F$n", ids.contains("f$n"))
        }

        val space = all.first { it.id == "space" }
        assertTrue(space.isHoldable)
        assertTrue(space.isRepeatable)
        assertTrue(all.first { it.id == "backspace" }.isRepeatable)
        assertTrue(all.first { it.id == "arrow_left" }.isRepeatable)

        // Test Compose text bridge (Omnibox / Search typing with zero system IME)
        val keyA = all.first { it.id == "key_a" }
        val keyV = all.first { it.id == "key_v" }
        val enter = all.first { it.id == "enter" }
        val esc = all.first { it.id == "esc_main" }
        val backspace = all.first { it.id == "backspace" }

        val plainA = com.example.ui.pcmode.PcComposeTextBridge.applyKeyToText(
            "photope",
            keyA,
            com.example.ui.pcmode.PcKeyboardModifierState()
        )
        assertEquals(com.example.ui.pcmode.PcComposeTextBridge.TextEditResult.Updated("photopea"), plainA)

        val shiftedA = com.example.ui.pcmode.PcComposeTextBridge.applyKeyToText(
            "",
            keyA,
            com.example.ui.pcmode.PcKeyboardModifierState(shift = com.example.ui.pcmode.ModifierLatchState.ARMED)
        )
        assertEquals(com.example.ui.pcmode.PcComposeTextBridge.TextEditResult.Updated("A"), shiftedA)

        val pasted = com.example.ui.pcmode.PcComposeTextBridge.applyKeyToText(
            "https://",
            keyV,
            com.example.ui.pcmode.PcKeyboardModifierState(ctrl = com.example.ui.pcmode.ModifierLatchState.ARMED),
            clipboardText = "photopea.com"
        )
        assertEquals(com.example.ui.pcmode.PcComposeTextBridge.TextEditResult.Updated("https://photopea.com"), pasted)

        val deleted = com.example.ui.pcmode.PcComposeTextBridge.applyKeyToText(
            "abc",
            backspace,
            com.example.ui.pcmode.PcKeyboardModifierState()
        )
        assertEquals(com.example.ui.pcmode.PcComposeTextBridge.TextEditResult.Updated("ab"), deleted)

        assertEquals(
            com.example.ui.pcmode.PcComposeTextBridge.TextEditResult.Submit,
            com.example.ui.pcmode.PcComposeTextBridge.applyKeyToText("test", enter, com.example.ui.pcmode.PcKeyboardModifierState())
        )
        assertEquals(
            com.example.ui.pcmode.PcComposeTextBridge.TextEditResult.DismissFocus,
            com.example.ui.pcmode.PcComposeTextBridge.applyKeyToText("test", esc, com.example.ui.pcmode.PcKeyboardModifierState())
        )
    }

    @Test
    fun `cursor engine excludes virtual keyboard and mouse rail from advance interception and supports drag lock`() {
        val controller = CursorEngineController(initialMode = PcPointerMode.ADVANCE)
        controller.updateViewportBounds(1280f, 720f)

        val kbRect = androidx.compose.ui.geometry.Rect(140f, 480f, 1140f, 710f)
        val railRect = androidx.compose.ui.geometry.Rect(1205f, 160f, 1272f, 520f)
        controller.updateVirtualKeyboardBounds(kbRect)
        controller.updateMouseRailBounds(railRect)

        assertTrue(controller.isPointOverDirectTouchOverlay(Offset(640f, 600f)))
        assertTrue(controller.isPointOverDirectTouchOverlay(Offset(1240f, 320f)))
        assertFalse(controller.isPointOverDirectTouchOverlay(Offset(500f, 200f)))

        // Drag-Lock toggle engages isDragLocked + isDragging and releasing invokes sticky-modifier callback
        var stickyConsumedCount = 0
        controller.onMouseActionConsumedStickyModifiers = { stickyConsumedCount++ }
        assertTrue(controller.toggleDragLock())
        assertTrue(controller.isDragLocked)
        assertTrue(controller.isDragging)
        assertFalse(controller.toggleDragLock())
        assertFalse(controller.isDragLocked)
        assertFalse(controller.isDragging)
        assertEquals(1, stickyConsumedCount)
    }

    @Test
    fun `desktop spoof injector exposes modern chrome desktop ua and pc mode geckoview blocks system ime`() {
        val ua = com.example.ui.pcmode.DesktopSpoofInjector.DESKTOP_CHROME_USER_AGENT
        assertTrue(ua.contains("Windows NT 10.0; Win64; x64"))
        assertTrue(ua.contains("Chrome/"))
        assertFalse(ua.contains("Mobile"))
        assertEquals(1280, com.example.ui.pcmode.DesktopSpoofInjector.DESKTOP_VIEWPORT_WIDTH_PX)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val pcGeckoView = com.example.ui.pcmode.PcModeGeckoView(context)
        pcGeckoView.suppressSystemIme = true
        assertFalse(pcGeckoView.onCheckIsTextEditor())
        assertEquals(null, pcGeckoView.onCreateInputConnection(android.view.inputmethod.EditorInfo()))
    }
}


