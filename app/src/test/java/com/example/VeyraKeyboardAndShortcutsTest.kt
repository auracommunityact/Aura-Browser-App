package com.example

import android.view.KeyEvent
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.ui.pcmode.DesktopWindowClosePolicy
import com.example.ui.pcmode.KeyEventDeduplicator
import com.example.ui.pcmode.ModifierLatchState
import com.example.ui.pcmode.PcKeyboardModifierState
import com.example.ui.pcmode.PcVirtualKeySpec
import com.example.ui.pcmode.StickyModifierKey
import com.example.ui.pcmode.VeyraEditableFieldHistory
import com.example.ui.pcmode.VeyraKeyboardShortcutResolver
import com.example.ui.pcmode.VeyraShortcutAction
import com.example.ui.pcmode.VeyraTextFieldKeyProcessor
import com.example.ui.pcmode.VirtualPcKeyboardLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraKeyboardAndShortcutsTest {

    private val allLayoutKeys: List<PcVirtualKeySpec> = VirtualPcKeyboardLayout.ALL_KEYS

    private fun keyById(id: String): PcVirtualKeySpec =
        allLayoutKeys.firstOrNull { it.id == id }
            ?: error("Missing key spec for id=$id in VirtualPcKeyboardLayout")

    @Test
    fun modifierKeys_supportStickyLockCapsLockMetaMaskAndReset() {
        var state = PcKeyboardModifierState()

        // Single-tap Ctrl -> ARMED
        state = state.onModifierTapped(StickyModifierKey.CTRL, nowMs = 100L)
        assertEquals(ModifierLatchState.ARMED, state.ctrl)
        assertTrue(state.isCtrlEffective)
        assertTrue((state.toAndroidMetaState() and KeyEvent.META_CTRL_ON) != 0)

        // Second tap within 380ms -> LOCKED
        state = state.onModifierTapped(StickyModifierKey.CTRL, nowMs = 300L)
        assertEquals(ModifierLatchState.LOCKED, state.ctrl)

        // Single-tap Shift -> ARMED
        state = state.onModifierTapped(StickyModifierKey.SHIFT, nowMs = 500L)
        assertEquals(ModifierLatchState.ARMED, state.shift)
        assertTrue((state.toAndroidMetaState() and KeyEvent.META_SHIFT_ON) != 0)

        // Single-tap Alt -> ARMED
        state = state.onModifierTapped(StickyModifierKey.ALT, nowMs = 600L)
        assertEquals(ModifierLatchState.ARMED, state.alt)
        assertTrue((state.toAndroidMetaState() and KeyEvent.META_ALT_ON) != 0)

        // Toggle Caps Lock
        state = state.toggleCapsLock()
        assertTrue(state.capsLock)
        assertTrue((state.toAndroidMetaState() and KeyEvent.META_CAPS_LOCK_ON) != 0)

        // consumeSticky releases ARMED Shift & Alt, preserves LOCKED Ctrl & Caps Lock
        val afterConsume = state.consumeSticky()
        assertEquals(ModifierLatchState.LOCKED, afterConsume.ctrl)
        assertEquals(ModifierLatchState.OFF, afterConsume.shift)
        assertEquals(ModifierLatchState.OFF, afterConsume.alt)
        assertTrue(afterConsume.capsLock)

        // resetTransientModifiers clears all stuck Ctrl/Shift/Alt on dismiss or pause
        val afterReset = afterConsume.resetTransientModifiers()
        assertEquals(ModifierLatchState.OFF, afterReset.ctrl)
        assertEquals(ModifierLatchState.OFF, afterReset.shift)
        assertEquals(ModifierLatchState.OFF, afterReset.alt)
        assertFalse(afterReset.hasAnyStickyOrLocked)
        assertTrue(afterReset.capsLock)
    }

    @Test
    fun allRequiredBrowserAndEditingShortcuts_resolveAccurately() {
        // Editing shortcuts
        assertEquals(
            VeyraShortcutAction.SELECT_ALL,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_A, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = true)
        )
        assertEquals(
            VeyraShortcutAction.COPY,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_C, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = true)
        )
        assertEquals(
            VeyraShortcutAction.PASTE,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_V, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = true)
        )
        assertEquals(
            VeyraShortcutAction.CUT,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_X, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = true)
        )
        assertEquals(
            VeyraShortcutAction.UNDO,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_Z, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = true)
        )
        assertEquals(
            VeyraShortcutAction.REDO,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_Y, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = true)
        )
        assertEquals(
            VeyraShortcutAction.REDO,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_Z, ctrl = true, alt = false, shift = true, meta = false, isEditingTextField = true)
        )

        // Global browser shortcuts
        assertEquals(
            VeyraShortcutAction.FIND_IN_PAGE,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_F, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.FOCUS_ADDRESS_BAR,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_L, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.NEW_TAB,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_T, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.CLOSE_TAB,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_W, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.REOPEN_CLOSED_TAB,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_T, ctrl = true, alt = false, shift = true, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.RELOAD_PAGE,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_R, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.NEXT_TAB,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_TAB, ctrl = true, alt = false, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.PREVIOUS_TAB,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_TAB, ctrl = true, alt = false, shift = true, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.GO_BACK,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_DPAD_LEFT, ctrl = false, alt = true, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.GO_FORWARD,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_DPAD_RIGHT, ctrl = false, alt = true, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.GO_HOME,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_MOVE_HOME, ctrl = false, alt = true, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.RELOAD_PAGE,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_F5, ctrl = false, alt = false, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.TOGGLE_FULLSCREEN,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_F11, ctrl = false, alt = false, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.TOGGLE_DEVTOOLS,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_F12, ctrl = false, alt = false, shift = false, meta = false, isEditingTextField = false)
        )
        assertEquals(
            VeyraShortcutAction.CLOSE_WINDOW_SAFE,
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_F4, ctrl = false, alt = true, shift = false, meta = false, isEditingTextField = false)
        )
    }

    @Test
    fun systemShortcutsAndPlainTyping_areNeverHijacked() {
        // Android system shortcuts must pass through untouched
        assertNull(
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_L, ctrl = false, alt = false, shift = false, meta = true, isEditingTextField = false)
        )
        assertNull(
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_TAB, ctrl = false, alt = true, shift = false, meta = false, isEditingTextField = false)
        )
        assertNull(
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_FORWARD_DEL, ctrl = true, alt = true, shift = false, meta = false, isEditingTextField = false)
        )
        // Normal typing in text field must not trigger browser shortcuts
        assertNull(
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_T, ctrl = false, alt = false, shift = false, meta = false, isEditingTextField = true)
        )
        assertNull(
            VeyraKeyboardShortcutResolver.resolve(KeyEvent.KEYCODE_W, ctrl = false, alt = false, shift = true, meta = false, isEditingTextField = true)
        )
    }

    @Test
    fun physicalHardwareKeyEvents_resolveAcrossBluetoothAndUsbKeyboards() {
        fun downEvent(keyCode: Int, metaState: Int): KeyEvent =
            KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, 0, metaState)

        assertEquals(
            VeyraShortcutAction.NEW_TAB,
            VeyraKeyboardShortcutResolver.resolveFromAndroidKeyEvent(
                downEvent(KeyEvent.KEYCODE_T, KeyEvent.META_CTRL_ON),
                isEditingTextField = false
            )
        )
        assertEquals(
            VeyraShortcutAction.REOPEN_CLOSED_TAB,
            VeyraKeyboardShortcutResolver.resolveFromAndroidKeyEvent(
                downEvent(KeyEvent.KEYCODE_T, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON),
                isEditingTextField = false
            )
        )
        assertEquals(
            VeyraShortcutAction.FOCUS_ADDRESS_BAR,
            VeyraKeyboardShortcutResolver.resolveFromAndroidKeyEvent(
                downEvent(KeyEvent.KEYCODE_L, KeyEvent.META_CTRL_ON),
                isEditingTextField = false
            )
        )
        assertEquals(
            VeyraShortcutAction.GO_BACK,
            VeyraKeyboardShortcutResolver.resolveFromAndroidKeyEvent(
                downEvent(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_ALT_ON),
                isEditingTextField = false
            )
        )
        assertEquals(
            VeyraShortcutAction.RELOAD_PAGE,
            VeyraKeyboardShortcutResolver.resolveFromAndroidKeyEvent(
                downEvent(KeyEvent.KEYCODE_F5, 0),
                isEditingTextField = false
            )
        )
        // ACTION_UP must not re-fire shortcut
        val upEvent = KeyEvent(0L, 0L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_T, 0, KeyEvent.META_CTRL_ON)
        assertNull(
            VeyraKeyboardShortcutResolver.resolveFromAndroidKeyEvent(upEvent, isEditingTextField = false)
        )
    }

    @Test
    fun keyEventDeduplicator_blocksAccidentalDuplicatesButAllowsRepeatsAndLaterTaps() {
        val dedup = KeyEventDeduplicator(duplicateWindowMs = 28L)

        assertTrue(dedup.shouldProcess(KeyEvent.KEYCODE_A, KeyEvent.ACTION_DOWN, 0, 0, nowMs = 1000L))
        // Identical duplicate within 28ms window is suppressed
        assertFalse(dedup.shouldProcess(KeyEvent.KEYCODE_A, KeyEvent.ACTION_DOWN, 0, 0, nowMs = 1012L))
        // Legitimate hold-repeat (repeatCount > 0) is allowed
        assertTrue(dedup.shouldProcess(KeyEvent.KEYCODE_A, KeyEvent.ACTION_DOWN, 0, 1, nowMs = 1020L))
        // ACTION_UP is allowed
        assertTrue(dedup.shouldProcess(KeyEvent.KEYCODE_A, KeyEvent.ACTION_UP, 0, 0, nowMs = 1025L))
        // Fresh tap after window is allowed
        assertTrue(dedup.shouldProcess(KeyEvent.KEYCODE_A, KeyEvent.ACTION_DOWN, 0, 0, nowMs = 1100L))
    }

    @Test
    fun altF4SafeWindowClosePolicy_neverClosesStandardSingleWindowApp() {
        // Standard single-window Android phone/tablet -> MUST NOT terminate app
        assertFalse(
            DesktopWindowClosePolicy.canSafelyCloseInWindowingState(
                isFinishingOrDestroyed = false,
                isInMultiWindowMode = false
            )
        )
        // Multi-window / desktop freeform mode -> allowed safely
        assertTrue(
            DesktopWindowClosePolicy.canSafelyCloseInWindowingState(
                isFinishingOrDestroyed = false,
                isInMultiWindowMode = true
            )
        )
        // Already finishing/destroyed -> blocked
        assertFalse(
            DesktopWindowClosePolicy.canSafelyCloseInWindowingState(
                isFinishingOrDestroyed = true,
                isInMultiWindowMode = true
            )
        )
        // Null activity -> safe false
        assertFalse(DesktopWindowClosePolicy.canSafelyCloseActivity(null))
    }

    @Test
    fun composeEditableField_supportsFullEditingShortcutsAndNavigationKeys() {
        val history = VeyraEditableFieldHistory()
        val ctrlMod = PcKeyboardModifierState(ctrl = ModifierLatchState.ARMED)
        val shiftMod = PcKeyboardModifierState(shift = ModifierLatchState.ARMED)
        val ctrlShiftMod = PcKeyboardModifierState(
            ctrl = ModifierLatchState.ARMED,
            shift = ModifierLatchState.ARMED
        )
        val plainMod = PcKeyboardModifierState()

        var value = TextFieldValue("hello world", TextRange(11))

        // Ctrl+A selects all
        val selectAll = VeyraTextFieldKeyProcessor.applyKey(value, keyById("key_a"), ctrlMod, history = history)
        assertTrue(selectAll is VeyraTextFieldKeyProcessor.ProcessResult.Updated)
        value = (selectAll as VeyraTextFieldKeyProcessor.ProcessResult.Updated).value
        assertEquals(TextRange(0, 11), value.selection)

        // Ctrl+C copies selection
        val copyRes = VeyraTextFieldKeyProcessor.applyKey(value, keyById("key_c"), ctrlMod, history = history)
        assertEquals(VeyraTextFieldKeyProcessor.ProcessResult.CopyOnly("hello world"), copyRes)

        // Ctrl+X cuts selection and records Undo snapshot
        val cutRes = VeyraTextFieldKeyProcessor.applyKey(value, keyById("key_x"), ctrlMod, history = history)
        assertTrue(cutRes is VeyraTextFieldKeyProcessor.ProcessResult.Updated)
        val cutUpdated = cutRes as VeyraTextFieldKeyProcessor.ProcessResult.Updated
        assertEquals("hello world", cutUpdated.clipboardWrite)
        assertEquals("", cutUpdated.value.text)
        value = cutUpdated.value

        // Ctrl+V pastes clipboard text
        val pasteRes = VeyraTextFieldKeyProcessor.applyKey(
            value,
            keyById("key_v"),
            ctrlMod,
            clipboardText = "veyra browser",
            history = history
        ) as VeyraTextFieldKeyProcessor.ProcessResult.Updated
        value = pasteRes.value
        assertEquals("veyra browser", value.text)
        assertEquals(TextRange(13), value.selection)

        // Ctrl+Z undoes paste -> back to ""
        val undo1 = VeyraTextFieldKeyProcessor.applyKey(value, keyById("key_z"), ctrlMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated
        assertEquals("", undo1.value.text)

        // Ctrl+Y redoes paste -> "veyra browser"
        val redo1 = VeyraTextFieldKeyProcessor.applyKey(undo1.value, keyById("key_y"), ctrlMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated
        assertEquals("veyra browser", redo1.value.text)

        // Undo again then Ctrl+Shift+Z redoes
        val undo2 = VeyraTextFieldKeyProcessor.applyKey(redo1.value, keyById("key_z"), ctrlMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated
        val redo2 = VeyraTextFieldKeyProcessor.applyKey(undo2.value, keyById("key_z"), ctrlShiftMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated
        assertEquals("veyra browser", redo2.value.text)
        value = redo2.value

        // Home moves caret to 0, Delete forward-deletes 'v'
        value = (VeyraTextFieldKeyProcessor.applyKey(value, keyById("home"), plainMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated).value
        assertEquals(TextRange(0), value.selection)

        value = (VeyraTextFieldKeyProcessor.applyKey(value, keyById("del"), plainMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated).value
        assertEquals("eyra browser", value.text)
        assertEquals(TextRange(0), value.selection)

        // Insert toggles overwrite mode and typing replaces character at caret
        val insRes = VeyraTextFieldKeyProcessor.applyKey(value, keyById("ins"), plainMod, overwriteMode = false, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated
        assertEquals(true, insRes.overwriteModeToggled)
        value = (VeyraTextFieldKeyProcessor.applyKey(value, keyById("key_v"), shiftMod, overwriteMode = true, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated).value
        assertEquals("Vyra browser", value.text)

        // End moves to end, Backspace removes trailing 'r'
        value = (VeyraTextFieldKeyProcessor.applyKey(value, keyById("end"), plainMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated).value
        assertEquals(TextRange(12), value.selection)
        value = (VeyraTextFieldKeyProcessor.applyKey(value, keyById("backspace"), plainMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated).value
        assertEquals("Vyra browse", value.text)

        // Arrow Left & Shift+Arrow Left selection extension
        value = (VeyraTextFieldKeyProcessor.applyKey(value, keyById("arrow_left"), plainMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated).value
        assertEquals(TextRange(10), value.selection)
        value = (VeyraTextFieldKeyProcessor.applyKey(value, keyById("arrow_left"), shiftMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated).value
        assertEquals(TextRange(10, 9), value.selection)

        // PageUp -> start, PageDown -> end
        value = (VeyraTextFieldKeyProcessor.applyKey(value, keyById("pgup"), plainMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated).value
        assertEquals(TextRange(0), value.selection)
        value = (VeyraTextFieldKeyProcessor.applyKey(value, keyById("pgdn"), plainMod, history = history)
            as VeyraTextFieldKeyProcessor.ProcessResult.Updated).value
        assertEquals(TextRange(11), value.selection)

        // Tab / Shift+Tab / Enter / Esc
        assertEquals(
            VeyraTextFieldKeyProcessor.ProcessResult.MoveFocusNext,
            VeyraTextFieldKeyProcessor.applyKey(value, keyById("tab"), plainMod)
        )
        assertEquals(
            VeyraTextFieldKeyProcessor.ProcessResult.MoveFocusPrevious,
            VeyraTextFieldKeyProcessor.applyKey(value, keyById("tab"), shiftMod)
        )
        assertEquals(
            VeyraTextFieldKeyProcessor.ProcessResult.Submit,
            VeyraTextFieldKeyProcessor.applyKey(value, keyById("enter"), plainMod)
        )
        assertEquals(
            VeyraTextFieldKeyProcessor.ProcessResult.DismissFocus,
            VeyraTextFieldKeyProcessor.applyKey(value, keyById("esc"), plainMod)
        )
    }

    @Test
    fun virtualKeyboardLayout_containsAllRequiredSpecialAndFunctionKeys() {
        val requiredIds = listOf(
            "esc", "tab", "caps_lock", "ctrl_left", "alt_left", "shift_left", "shift_right",
            "enter", "backspace", "del", "ins", "home", "end", "pgup", "pgdn",
            "arrow_up", "arrow_down", "arrow_left", "arrow_right",
            "f1", "f2", "f3", "f4", "f5", "f6", "f7", "f8", "f9", "f10", "f11", "f12"
        )
        requiredIds.forEach { id ->
            val spec = allLayoutKeys.firstOrNull { it.id == id }
            assertNotNull("Expected key spec '$id' in VirtualPcKeyboardLayout", spec)
        }
    }
}
