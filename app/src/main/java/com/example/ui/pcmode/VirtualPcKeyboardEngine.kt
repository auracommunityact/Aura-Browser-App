package com.example.ui.pcmode

import android.view.KeyEvent

/**
 * Immutable keyboard modifier state machine for the Full In-App Virtual PC Keyboard:
 * - Single-tap `Ctrl`, `Shift`, or `Alt` -> [ModifierLatchState.ARMED] (Sticky: auto-releases
 *   after the next key press or mouse click/drag-end).
 * - Double-tap within 380ms -> [ModifierLatchState.LOCKED] (stays active with bright highlight
 *   until tapped again).
 * - `Caps Lock` -> toggles uppercase alphabetic output independently of Shift.
 */
data class PcKeyboardModifierState(
    val ctrl: ModifierLatchState = ModifierLatchState.OFF,
    val shift: ModifierLatchState = ModifierLatchState.OFF,
    val alt: ModifierLatchState = ModifierLatchState.OFF,
    val capsLock: Boolean = false,
    val lastCtrlTapMs: Long = 0L,
    val lastShiftTapMs: Long = 0L,
    val lastAltTapMs: Long = 0L
) {
    val isShiftEffective: Boolean
        get() = shift.isActive

    val isCtrlEffective: Boolean
        get() = ctrl.isActive

    val isAltEffective: Boolean
        get() = alt.isActive

    val hasAnyStickyOrLocked: Boolean
        get() = ctrl.isActive || shift.isActive || alt.isActive

    fun stateOf(key: StickyModifierKey): ModifierLatchState = when (key) {
        StickyModifierKey.CTRL -> ctrl
        StickyModifierKey.SHIFT -> shift
        StickyModifierKey.ALT -> alt
    }

    /**
     * Computes exact Android [KeyEvent] / [android.view.MotionEvent] `metaState` bitmask
     * so native key events and trusted `SOURCE_MOUSE` clicks/drags/wheels carry real modifiers.
     */
    fun toAndroidMetaState(): Int {
        var meta = 0
        if (ctrl.isActive) {
            meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        }
        if (shift.isActive) {
            meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        }
        if (alt.isActive) {
            meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        }
        if (capsLock) {
            meta = meta or KeyEvent.META_CAPS_LOCK_ON
        }
        return meta
    }

    fun onModifierTapped(
        key: StickyModifierKey,
        nowMs: Long,
        doubleTapWindowMs: Long = 380L
    ): PcKeyboardModifierState {
        fun transition(current: ModifierLatchState, lastTap: Long): ModifierLatchState {
            return when (current) {
                ModifierLatchState.OFF -> ModifierLatchState.ARMED
                ModifierLatchState.ARMED -> {
                    if (nowMs - lastTap in 0L..doubleTapWindowMs) {
                        ModifierLatchState.LOCKED
                    } else {
                        ModifierLatchState.OFF
                    }
                }
                ModifierLatchState.LOCKED -> ModifierLatchState.OFF
            }
        }
        return when (key) {
            StickyModifierKey.CTRL -> copy(
                ctrl = transition(ctrl, lastCtrlTapMs),
                lastCtrlTapMs = nowMs
            )
            StickyModifierKey.SHIFT -> copy(
                shift = transition(shift, lastShiftTapMs),
                lastShiftTapMs = nowMs
            )
            StickyModifierKey.ALT -> copy(
                alt = transition(alt, lastAltTapMs),
                lastAltTapMs = nowMs
            )
        }
    }

    fun toggleCapsLock(): PcKeyboardModifierState = copy(capsLock = !capsLock)

    /**
     * Auto-releases single-tap Sticky (`ARMED`) modifiers while preserving `LOCKED` modifiers
     * and `capsLock`.
     */
    fun consumeSticky(): PcKeyboardModifierState = copy(
        ctrl = if (ctrl == ModifierLatchState.ARMED) ModifierLatchState.OFF else ctrl,
        shift = if (shift == ModifierLatchState.ARMED) ModifierLatchState.OFF else shift,
        alt = if (alt == ModifierLatchState.ARMED) ModifierLatchState.OFF else alt
    )

    /**
     * Clears all stuck Ctrl/Shift/Alt modifiers cleanly when the keyboard is dismissed
     * or the activity pauses.
     */
    fun resetTransientModifiers(): PcKeyboardModifierState = copy(
        ctrl = ModifierLatchState.OFF,
        shift = ModifierLatchState.OFF,
        alt = ModifierLatchState.OFF,
        lastCtrlTapMs = 0L,
        lastShiftTapMs = 0L,
        lastAltTapMs = 0L
    )

    fun toStickyModifiersState(): StickyModifiersState = StickyModifiersState(
        ctrl = ctrl,
        alt = alt,
        shift = shift,
        lastCtrlTapMs = lastCtrlTapMs,
        lastAltTapMs = lastAltTapMs,
        lastShiftTapMs = lastShiftTapMs
    )
}

enum class PcKeyVisualRole {
    STANDARD,
    MODIFIER,
    ACCENT_ACTION,
    NAV_ARROW,
    FUNCTION,
    ESCAPE,
    SPACE
}

/**
 * Full hardware specification for a key on the 65%/75% Virtual PC Keyboard.
 */
data class PcVirtualKeySpec(
    val id: String,
    val label: String,
    val shiftLabel: String? = null,
    val domKey: String,
    val shiftDomKey: String = domKey,
    val domCode: String,
    val domKeyCode: Int,
    val androidKeyCode: Int,
    val weight: Float = 1f,
    val isAlphabetic: Boolean = false,
    val isRepeatable: Boolean = false,
    val isHoldable: Boolean = false,
    val modifierKey: StickyModifierKey? = null,
    val isCapsLock: Boolean = false,
    val role: PcKeyVisualRole = PcKeyVisualRole.STANDARD
) {
    /**
     * Resolves the effective character string for display and Compose text insertion,
     * respecting both `Shift` and `Caps Lock`.
     */
    fun resolveDisplayLabel(shiftActive: Boolean, capsLock: Boolean): String {
        if (isAlphabetic) {
            val upper = shiftActive xor capsLock
            return if (upper) label.uppercase() else label.lowercase()
        }
        return if (shiftActive && shiftLabel != null) shiftLabel else label
    }

    fun resolveDomKey(shiftActive: Boolean, capsLock: Boolean): String {
        if (isAlphabetic) {
            val upper = shiftActive xor capsLock
            return if (upper) domKey.uppercase() else domKey.lowercase()
        }
        return if (shiftActive) shiftDomKey else domKey
    }

    fun resolveTypedChar(shiftActive: Boolean, capsLock: Boolean): String? {
        if (modifierKey != null || isCapsLock) return null
        if (id == "space") return " "
        val key = resolveDomKey(shiftActive, capsLock)
        return if (key.length == 1) key else null
    }
}

/**
 * Complete 65%/75% PC Keyboard layout catalog containing every desktop key needed for
 * Photopea, code editors, and pro web apps:
 * - Toggleable `F1–F12` function row (+ `Esc`, `Ins`, `Del`)
 * - Full Number row with shift symbols + `Backspace` + `Home`
 * - Full QWERTY + `Tab`, `[` `{`, `]` `}`, `\` `|` + `Del`
 * - Home row + `Caps Lock`, `;` `:`, `'` `"`, `Enter` + `PgUp`
 * - Bottom alpha + `Shift`, `,` `<`, `.` `>`, `/` `?`, `Shift`, `↑` + `PgDn`
 * - Modifier/Space/Arrow row + `Ctrl`, `Alt`, wide holdable `Space`, `Ins`, `End`, and inverted-T `←` `↓` `→`
 */
object VirtualPcKeyboardLayout {

    private fun letter(ch: Char): PcVirtualKeySpec {
        val up = ch.uppercaseChar()
        val low = ch.lowercaseChar()
        return PcVirtualKeySpec(
            id = "key_$low",
            label = up.toString(),
            domKey = low.toString(),
            shiftDomKey = up.toString(),
            domCode = "Key$up",
            domKeyCode = up.code,
            androidKeyCode = KeyEvent.KEYCODE_A + (up.code - 'A'.code),
            weight = 1f,
            isAlphabetic = true,
            isRepeatable = true
        )
    }

    private fun sym(
        id: String,
        base: String,
        shifted: String,
        domCode: String,
        domKeyCode: Int,
        androidKeyCode: Int,
        weight: Float = 1f
    ): PcVirtualKeySpec = PcVirtualKeySpec(
        id = id,
        label = base,
        shiftLabel = shifted,
        domKey = base,
        shiftDomKey = shifted,
        domCode = domCode,
        domKeyCode = domKeyCode,
        androidKeyCode = androidKeyCode,
        weight = weight,
        isRepeatable = true
    )

    val KEY_ESC = PcVirtualKeySpec(
        id = "esc",
        label = "Esc",
        domKey = "Escape",
        domCode = "Escape",
        domKeyCode = 27,
        androidKeyCode = KeyEvent.KEYCODE_ESCAPE,
        weight = 1.05f,
        role = PcKeyVisualRole.ESCAPE
    )

    val ROW_FUNCTION: List<PcVirtualKeySpec> = buildList {
        add(KEY_ESC.copy(weight = 1.1f))
        for (n in 1..12) {
            add(
                PcVirtualKeySpec(
                    id = "f$n",
                    label = "F$n",
                    domKey = "F$n",
                    domCode = "F$n",
                    domKeyCode = 111 + n,
                    androidKeyCode = KeyEvent.KEYCODE_F1 + (n - 1),
                    weight = 1f,
                    role = PcKeyVisualRole.FUNCTION
                )
            )
        }
        add(
            PcVirtualKeySpec(
                id = "ins_fn",
                label = "Ins",
                domKey = "Insert",
                domCode = "Insert",
                domKeyCode = 45,
                androidKeyCode = KeyEvent.KEYCODE_INSERT,
                weight = 1.05f,
                role = PcKeyVisualRole.NAV_ARROW
            )
        )
        add(
            PcVirtualKeySpec(
                id = "del_fn",
                label = "Del",
                domKey = "Delete",
                domCode = "Delete",
                domKeyCode = 46,
                androidKeyCode = KeyEvent.KEYCODE_FORWARD_DEL,
                weight = 1.05f,
                isRepeatable = true,
                role = PcKeyVisualRole.NAV_ARROW
            )
        )
    }

    val ROW_NUMBERS: List<PcVirtualKeySpec> = listOf(
        KEY_ESC.copy(id = "esc_main", weight = 0.95f),
        sym("grave", "`", "~", "Backquote", 192, KeyEvent.KEYCODE_GRAVE, 0.85f),
        sym("digit_1", "1", "!", "Digit1", 49, KeyEvent.KEYCODE_1),
        sym("digit_2", "2", "@", "Digit2", 50, KeyEvent.KEYCODE_2),
        sym("digit_3", "3", "#", "Digit3", 51, KeyEvent.KEYCODE_3),
        sym("digit_4", "4", "$", "Digit4", 52, KeyEvent.KEYCODE_4),
        sym("digit_5", "5", "%", "Digit5", 53, KeyEvent.KEYCODE_5),
        sym("digit_6", "6", "^", "Digit6", 54, KeyEvent.KEYCODE_6),
        sym("digit_7", "7", "&", "Digit7", 55, KeyEvent.KEYCODE_7),
        sym("digit_8", "8", "*", "Digit8", 56, KeyEvent.KEYCODE_8),
        sym("digit_9", "9", "(", "Digit9", 57, KeyEvent.KEYCODE_9),
        sym("digit_0", "0", ")", "Digit0", 48, KeyEvent.KEYCODE_0),
        sym("minus", "-", "_", "Minus", 189, KeyEvent.KEYCODE_MINUS),
        sym("equals", "=", "+", "Equal", 187, KeyEvent.KEYCODE_EQUALS),
        PcVirtualKeySpec(
            id = "backspace",
            label = "⌫",
            domKey = "Backspace",
            domCode = "Backspace",
            domKeyCode = 8,
            androidKeyCode = KeyEvent.KEYCODE_DEL,
            weight = 1.55f,
            isRepeatable = true,
            role = PcKeyVisualRole.ACCENT_ACTION
        ),
        PcVirtualKeySpec(
            id = "home",
            label = "Home",
            domKey = "Home",
            domCode = "Home",
            domKeyCode = 36,
            androidKeyCode = KeyEvent.KEYCODE_MOVE_HOME,
            weight = 1.05f,
            role = PcKeyVisualRole.NAV_ARROW
        )
    )

    val ROW_QWERTY: List<PcVirtualKeySpec> = listOf(
        PcVirtualKeySpec(
            id = "tab",
            label = "Tab",
            domKey = "Tab",
            domCode = "Tab",
            domKeyCode = 9,
            androidKeyCode = KeyEvent.KEYCODE_TAB,
            weight = 1.35f,
            role = PcKeyVisualRole.MODIFIER
        ),
        letter('Q'),
        letter('W'),
        letter('E'),
        letter('R'),
        letter('T'),
        letter('Y'),
        letter('U'),
        letter('I'),
        letter('O'),
        letter('P'),
        sym("bracket_left", "[", "{", "BracketLeft", 219, KeyEvent.KEYCODE_LEFT_BRACKET),
        sym("bracket_right", "]", "}", "BracketRight", 221, KeyEvent.KEYCODE_RIGHT_BRACKET),
        sym("backslash", "\\", "|", "Backslash", 220, KeyEvent.KEYCODE_BACKSLASH, 1.05f),
        PcVirtualKeySpec(
            id = "del",
            label = "Del",
            domKey = "Delete",
            domCode = "Delete",
            domKeyCode = 46,
            androidKeyCode = KeyEvent.KEYCODE_FORWARD_DEL,
            weight = 1.05f,
            isRepeatable = true,
            role = PcKeyVisualRole.NAV_ARROW
        )
    )

    val ROW_ASDF: List<PcVirtualKeySpec> = listOf(
        PcVirtualKeySpec(
            id = "caps_lock",
            label = "Caps",
            domKey = "CapsLock",
            domCode = "CapsLock",
            domKeyCode = 20,
            androidKeyCode = KeyEvent.KEYCODE_CAPS_LOCK,
            weight = 1.55f,
            isCapsLock = true,
            role = PcKeyVisualRole.MODIFIER
        ),
        letter('A'),
        letter('S'),
        letter('D'),
        letter('F'),
        letter('G'),
        letter('H'),
        letter('J'),
        letter('K'),
        letter('L'),
        sym("semicolon", ";", ":", "Semicolon", 186, KeyEvent.KEYCODE_SEMICOLON),
        sym("quote", "'", "\"", "Quote", 222, KeyEvent.KEYCODE_APOSTROPHE),
        PcVirtualKeySpec(
            id = "enter",
            label = "Enter",
            domKey = "Enter",
            domCode = "Enter",
            domKeyCode = 13,
            androidKeyCode = KeyEvent.KEYCODE_ENTER,
            weight = 1.85f,
            role = PcKeyVisualRole.ACCENT_ACTION
        ),
        PcVirtualKeySpec(
            id = "pgup",
            label = "PgUp",
            domKey = "PageUp",
            domCode = "PageUp",
            domKeyCode = 33,
            androidKeyCode = KeyEvent.KEYCODE_PAGE_UP,
            weight = 1.05f,
            isRepeatable = true,
            role = PcKeyVisualRole.NAV_ARROW
        )
    )

    val ROW_ZXCV: List<PcVirtualKeySpec> = listOf(
        PcVirtualKeySpec(
            id = "shift_left",
            label = "Shift",
            domKey = "Shift",
            domCode = "ShiftLeft",
            domKeyCode = 16,
            androidKeyCode = KeyEvent.KEYCODE_SHIFT_LEFT,
            weight = 1.85f,
            modifierKey = StickyModifierKey.SHIFT,
            role = PcKeyVisualRole.MODIFIER
        ),
        letter('Z'),
        letter('X'),
        letter('C'),
        letter('V'),
        letter('B'),
        letter('N'),
        letter('M'),
        sym("comma", ",", "<", "Comma", 188, KeyEvent.KEYCODE_COMMA),
        sym("period", ".", ">", "Period", 190, KeyEvent.KEYCODE_PERIOD),
        sym("slash", "/", "?", "Slash", 191, KeyEvent.KEYCODE_SLASH),
        PcVirtualKeySpec(
            id = "shift_right",
            label = "Shift",
            domKey = "Shift",
            domCode = "ShiftRight",
            domKeyCode = 16,
            androidKeyCode = KeyEvent.KEYCODE_SHIFT_RIGHT,
            weight = 1.15f,
            modifierKey = StickyModifierKey.SHIFT,
            role = PcKeyVisualRole.MODIFIER
        ),
        PcVirtualKeySpec(
            id = "arrow_up",
            label = "↑",
            domKey = "ArrowUp",
            domCode = "ArrowUp",
            domKeyCode = 38,
            androidKeyCode = KeyEvent.KEYCODE_DPAD_UP,
            weight = 1.0f,
            isRepeatable = true,
            role = PcKeyVisualRole.NAV_ARROW
        ),
        PcVirtualKeySpec(
            id = "pgdn",
            label = "PgDn",
            domKey = "PageDown",
            domCode = "PageDown",
            domKeyCode = 34,
            androidKeyCode = KeyEvent.KEYCODE_PAGE_DOWN,
            weight = 1.05f,
            isRepeatable = true,
            role = PcKeyVisualRole.NAV_ARROW
        )
    )

    val ROW_BOTTOM: List<PcVirtualKeySpec> = listOf(
        PcVirtualKeySpec(
            id = "ctrl_left",
            label = "Ctrl",
            domKey = "Control",
            domCode = "ControlLeft",
            domKeyCode = 17,
            androidKeyCode = KeyEvent.KEYCODE_CTRL_LEFT,
            weight = 1.30f,
            modifierKey = StickyModifierKey.CTRL,
            role = PcKeyVisualRole.MODIFIER
        ),
        PcVirtualKeySpec(
            id = "alt_left",
            label = "Alt",
            domKey = "Alt",
            domCode = "AltLeft",
            domKeyCode = 18,
            androidKeyCode = KeyEvent.KEYCODE_ALT_LEFT,
            weight = 1.15f,
            modifierKey = StickyModifierKey.ALT,
            role = PcKeyVisualRole.MODIFIER
        ),
        PcVirtualKeySpec(
            id = "space",
            label = "Space",
            domKey = " ",
            domCode = "Space",
            domKeyCode = 32,
            androidKeyCode = KeyEvent.KEYCODE_SPACE,
            weight = 5.55f,
            isRepeatable = true,
            isHoldable = true,
            role = PcKeyVisualRole.SPACE
        ),
        PcVirtualKeySpec(
            id = "ins",
            label = "Ins",
            domKey = "Insert",
            domCode = "Insert",
            domKeyCode = 45,
            androidKeyCode = KeyEvent.KEYCODE_INSERT,
            weight = 0.95f,
            role = PcKeyVisualRole.NAV_ARROW
        ),
        PcVirtualKeySpec(
            id = "end",
            label = "End",
            domKey = "End",
            domCode = "End",
            domKeyCode = 35,
            androidKeyCode = KeyEvent.KEYCODE_MOVE_END,
            weight = 0.95f,
            role = PcKeyVisualRole.NAV_ARROW
        ),
        // Inverted-T Arrow Keys bottom trio (with ↑ directly above ↓ in ROW_ZXCV)
        PcVirtualKeySpec(
            id = "arrow_left",
            label = "←",
            domKey = "ArrowLeft",
            domCode = "ArrowLeft",
            domKeyCode = 37,
            androidKeyCode = KeyEvent.KEYCODE_DPAD_LEFT,
            weight = 1.0f,
            isRepeatable = true,
            role = PcKeyVisualRole.NAV_ARROW
        ),
        PcVirtualKeySpec(
            id = "arrow_down",
            label = "↓",
            domKey = "ArrowDown",
            domCode = "ArrowDown",
            domKeyCode = 40,
            androidKeyCode = KeyEvent.KEYCODE_DPAD_DOWN,
            weight = 1.0f,
            isRepeatable = true,
            role = PcKeyVisualRole.NAV_ARROW
        ),
        PcVirtualKeySpec(
            id = "arrow_right",
            label = "→",
            domKey = "ArrowRight",
            domCode = "ArrowRight",
            domKeyCode = 39,
            androidKeyCode = KeyEvent.KEYCODE_DPAD_RIGHT,
            weight = 1.0f,
            isRepeatable = true,
            role = PcKeyVisualRole.NAV_ARROW
        )
    )

    val ALL_KEYS: List<PcVirtualKeySpec> =
        ROW_FUNCTION + ROW_NUMBERS + ROW_QWERTY + ROW_ASDF + ROW_ZXCV + ROW_BOTTOM
}

/**
 * Pure text-buffer bridge allowing the in-app Virtual PC Keyboard to type directly into
 * Compose text fields (Top Omnibox, New Tab Search Bar, DevTools Console) while Android's
 * system soft keyboard (IME) is strictly suppressed.
 */
object PcComposeTextBridge {

    sealed interface TextEditResult {
        data class Updated(val newText: String) : TextEditResult
        data object Submit : TextEditResult
        data object DismissFocus : TextEditResult
        data object NoOp : TextEditResult
    }

    fun applyKeyToText(
        currentText: String,
        spec: PcVirtualKeySpec,
        modifiers: PcKeyboardModifierState,
        clipboardText: String? = null
    ): TextEditResult {
        if (spec.modifierKey != null || spec.isCapsLock) return TextEditResult.NoOp

        if (modifiers.isCtrlEffective && !modifiers.isAltEffective) {
            return when (spec.id) {
                "key_v" -> {
                    if (!clipboardText.isNullOrEmpty()) {
                        TextEditResult.Updated(currentText + clipboardText)
                    } else {
                        TextEditResult.NoOp
                    }
                }
                "key_a" -> TextEditResult.NoOp
                "backspace" -> TextEditResult.Updated("")
                else -> TextEditResult.NoOp
            }
        }

        return when (spec.id) {
            "enter" -> TextEditResult.Submit
            "esc", "esc_main" -> TextEditResult.DismissFocus
            "backspace" -> {
                if (currentText.isNotEmpty()) {
                    TextEditResult.Updated(currentText.dropLast(1))
                } else {
                    TextEditResult.NoOp
                }
            }
            "del", "del_fn" -> TextEditResult.Updated("")
            else -> {
                val ch = spec.resolveTypedChar(
                    shiftActive = modifiers.isShiftEffective,
                    capsLock = modifiers.capsLock
                )
                if (ch != null) TextEditResult.Updated(currentText + ch) else TextEditResult.NoOp
            }
        }
    }
}
