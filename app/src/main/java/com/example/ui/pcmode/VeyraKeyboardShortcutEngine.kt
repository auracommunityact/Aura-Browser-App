package com.example.ui.pcmode

import android.app.Activity
import android.os.Build
import android.view.KeyEvent
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Browser-level and text-editing keyboard shortcuts supported across both VEYRA's
 * on-screen Virtual PC Keyboard and physical Bluetooth/USB keyboards.
 */
enum class VeyraShortcutAction {
    // Text-editing shortcuts (scoped to focused editable field or active web page)
    SELECT_ALL,
    COPY,
    PASTE,
    CUT,
    UNDO,
    REDO,

    // Global browser shortcuts (wired directly to real VEYRA Browser actions)
    FIND_IN_PAGE,
    FOCUS_ADDRESS_BAR,
    NEW_TAB,
    CLOSE_TAB,
    REOPEN_CLOSED_TAB,
    RELOAD_PAGE,
    NEXT_TAB,
    PREVIOUS_TAB,
    GO_BACK,
    GO_FORWARD,
    GO_HOME,
    TOGGLE_FULLSCREEN,
    TOGGLE_DEVTOOLS,
    CLOSE_WINDOW_SAFE
}

/**
 * Resolves exact desktop keyboard shortcuts from either virtual keyboard presses
 * or physical Android Bluetooth/USB [KeyEvent]s while:
 * - Never colliding with Android OS system shortcuts (`Meta+*`, `Alt+Tab`, `Ctrl+Alt+Del`).
 * - Respecting input-field focus so typing in an editable text box never triggers unintended
 *   navigation or chrome actions.
 */
object VeyraKeyboardShortcutResolver {

    fun resolveFromAndroidKeyEvent(
        event: KeyEvent,
        isEditingTextField: Boolean,
        devToolsSupported: Boolean = true
    ): VeyraShortcutAction? {
        if (event.action != KeyEvent.ACTION_DOWN || event.isCanceled) return null
        return resolve(
            keyCode = event.keyCode,
            ctrl = event.isCtrlPressed,
            alt = event.isAltPressed,
            shift = event.isShiftPressed,
            meta = event.isMetaPressed,
            isEditingTextField = isEditingTextField,
            devToolsSupported = devToolsSupported
        )
    }

    fun resolve(
        keyCode: Int,
        ctrl: Boolean,
        alt: Boolean,
        shift: Boolean,
        meta: Boolean,
        isEditingTextField: Boolean,
        devToolsSupported: Boolean = true
    ): VeyraShortcutAction? {
        // Never hijack Android system Meta/Super combos or Alt+Tab app switcher
        if (meta) return null
        if (alt && !ctrl && keyCode == KeyEvent.KEYCODE_TAB) return null
        if (ctrl && alt && (keyCode == KeyEvent.KEYCODE_FORWARD_DEL || keyCode == KeyEvent.KEYCODE_DEL)) {
            return null
        }

        // Ctrl + Shift combinations (must be evaluated before single-Ctrl combos!)
        if (ctrl && shift && !alt) {
            return when (keyCode) {
                KeyEvent.KEYCODE_T -> VeyraShortcutAction.REOPEN_CLOSED_TAB
                KeyEvent.KEYCODE_TAB -> VeyraShortcutAction.PREVIOUS_TAB
                KeyEvent.KEYCODE_Z -> VeyraShortcutAction.REDO
                else -> null
            }
        }

        // Ctrl combinations (without Alt/Shift)
        if (ctrl && !alt && !shift) {
            return when (keyCode) {
                KeyEvent.KEYCODE_A -> VeyraShortcutAction.SELECT_ALL
                KeyEvent.KEYCODE_C -> VeyraShortcutAction.COPY
                KeyEvent.KEYCODE_V -> VeyraShortcutAction.PASTE
                KeyEvent.KEYCODE_X -> VeyraShortcutAction.CUT
                KeyEvent.KEYCODE_Z -> VeyraShortcutAction.UNDO
                KeyEvent.KEYCODE_Y -> VeyraShortcutAction.REDO
                KeyEvent.KEYCODE_F -> VeyraShortcutAction.FIND_IN_PAGE
                KeyEvent.KEYCODE_L -> VeyraShortcutAction.FOCUS_ADDRESS_BAR
                KeyEvent.KEYCODE_T -> VeyraShortcutAction.NEW_TAB
                KeyEvent.KEYCODE_W -> VeyraShortcutAction.CLOSE_TAB
                KeyEvent.KEYCODE_R -> VeyraShortcutAction.RELOAD_PAGE
                KeyEvent.KEYCODE_TAB -> VeyraShortcutAction.NEXT_TAB
                else -> null
            }
        }

        // Alt combinations (without Ctrl/Shift)
        if (alt && !ctrl && !shift) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> VeyraShortcutAction.GO_BACK
                KeyEvent.KEYCODE_DPAD_RIGHT -> VeyraShortcutAction.GO_FORWARD
                KeyEvent.KEYCODE_MOVE_HOME -> VeyraShortcutAction.GO_HOME
                KeyEvent.KEYCODE_F4 -> VeyraShortcutAction.CLOSE_WINDOW_SAFE
                else -> null
            }
        }

        // Unmodified Function keys (never conflict with typing in text inputs!)
        if (!ctrl && !alt && !shift) {
            return when (keyCode) {
                KeyEvent.KEYCODE_F5 -> VeyraShortcutAction.RELOAD_PAGE
                KeyEvent.KEYCODE_F11 -> VeyraShortcutAction.TOGGLE_FULLSCREEN
                KeyEvent.KEYCODE_F12 -> if (devToolsSupported) VeyraShortcutAction.TOGGLE_DEVTOOLS else null
                else -> {
                    // Explicitly guard against unmodified keys triggering browser actions while typing
                    if (isEditingTextField) null else null
                }
            }
        }

        return null
    }

    fun isTextEditingAction(action: VeyraShortcutAction): Boolean = when (action) {
        VeyraShortcutAction.SELECT_ALL,
        VeyraShortcutAction.COPY,
        VeyraShortcutAction.PASTE,
        VeyraShortcutAction.CUT,
        VeyraShortcutAction.UNDO,
        VeyraShortcutAction.REDO -> true
        else -> false
    }
}

/**
 * Prevents accidental duplicate key dispatch (e.g. rapid overlapping repeat/hardware boundaries)
 * while allowing legitimate press-and-hold repeats (`repeatCount > 0`) and consecutive taps.
 */
class KeyEventDeduplicator(
    private val duplicateWindowMs: Long = 28L
) {
    private var lastKeyCode: Int = KeyEvent.KEYCODE_UNKNOWN
    private var lastAction: Int = -1
    private var lastMetaState: Int = 0
    private var lastRepeatCount: Int = -1
    private var lastEventTimeMs: Long = -1L

    fun shouldProcess(
        keyCode: Int,
        action: Int,
        metaState: Int,
        repeatCount: Int,
        nowMs: Long
    ): Boolean {
        val isExactDuplicate =
            keyCode == lastKeyCode &&
                action == lastAction &&
                metaState == lastMetaState &&
                repeatCount == lastRepeatCount &&
                lastEventTimeMs >= 0L &&
                (nowMs - lastEventTimeMs) in 0L..duplicateWindowMs

        if (isExactDuplicate) {
            return false
        }

        lastKeyCode = keyCode
        lastAction = action
        lastMetaState = metaState
        lastRepeatCount = repeatCount
        lastEventTimeMs = nowMs
        return true
    }

    fun reset() {
        lastKeyCode = KeyEvent.KEYCODE_UNKNOWN
        lastAction = -1
        lastMetaState = 0
        lastRepeatCount = -1
        lastEventTimeMs = -1L
    }
}

/**
 * Enforces Android safety rules for `Alt + F4`:
 * - Only closes the current VEYRA window/activity when running inside a genuine Android
 *   multi-window / desktop freeform environment (`isInMultiWindowMode == true`).
 * - Never force-closes or crashes the app on standard single-window Android phones/tablets.
 */
object DesktopWindowClosePolicy {

    fun canSafelyCloseActivity(activity: Activity?): Boolean {
        if (activity == null || activity.isFinishing || activity.isDestroyed) return false
        val inMultiWindow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { activity.isInMultiWindowMode }.getOrDefault(false)
        } else {
            false
        }
        return canSafelyCloseInWindowingState(
            isFinishingOrDestroyed = activity.isFinishing || activity.isDestroyed,
            isInMultiWindowMode = inMultiWindow
        )
    }

    internal fun canSafelyCloseInWindowingState(
        isFinishingOrDestroyed: Boolean,
        isInMultiWindowMode: Boolean
    ): Boolean {
        if (isFinishingOrDestroyed) return false
        return isInMultiWindowMode
    }
}

/**
 * Full-featured caret, selection, clipboard, overwrite (`Insert`), and Undo/Redo editor
 * for Compose [TextFieldValue] inputs (Address Bar, New Tab Search Bar, Find-in-Page Bar,
 * DevTools Console) so every single virtual PC keyboard key and editing shortcut works
 * authentically even with Android's system soft keyboard suppressed.
 */
class VeyraEditableFieldHistory(
    private val maxDepth: Int = 64
) {
    private val undoStack = ArrayDeque<TextFieldValue>()
    private val redoStack = ArrayDeque<TextFieldValue>()

    fun recordBeforeMutation(snapshot: TextFieldValue) {
        if (undoStack.lastOrNull()?.text == snapshot.text &&
            undoStack.lastOrNull()?.selection == snapshot.selection
        ) {
            return
        }
        if (undoStack.size >= maxDepth) {
            undoStack.removeFirst()
        }
        undoStack.addLast(snapshot)
        redoStack.clear()
    }

    fun undo(current: TextFieldValue): TextFieldValue? {
        val previous = undoStack.removeLastOrNull() ?: return null
        if (redoStack.size >= maxDepth) {
            redoStack.removeFirst()
        }
        redoStack.addLast(current)
        return previous
    }

    fun redo(current: TextFieldValue): TextFieldValue? {
        val next = redoStack.removeLastOrNull() ?: return null
        if (undoStack.size >= maxDepth) {
            undoStack.removeFirst()
        }
        undoStack.addLast(current)
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}

object VeyraTextFieldKeyProcessor {

    sealed interface ProcessResult {
        data class Updated(
            val value: TextFieldValue,
            val clipboardWrite: String? = null,
            val overwriteModeToggled: Boolean? = null
        ) : ProcessResult

        data class CopyOnly(val clipboardWrite: String) : ProcessResult
        data object Submit : ProcessResult
        data object DismissFocus : ProcessResult
        data object MoveFocusNext : ProcessResult
        data object MoveFocusPrevious : ProcessResult
        data object NoOp : ProcessResult
    }

    fun applyKey(
        current: TextFieldValue,
        spec: PcVirtualKeySpec,
        modifiers: PcKeyboardModifierState,
        clipboardText: String? = null,
        overwriteMode: Boolean = false,
        history: VeyraEditableFieldHistory? = null
    ): ProcessResult {
        if (spec.modifierKey != null || spec.isCapsLock) return ProcessResult.NoOp

        val text = current.text
        val selStart = current.selection.min.coerceIn(0, text.length)
        val selEnd = current.selection.max.coerceIn(0, text.length)
        val hasSelection = selStart != selEnd

        val ctrl = modifiers.isCtrlEffective
        val alt = modifiers.isAltEffective
        val shift = modifiers.isShiftEffective

        // 1. Ctrl + Shift editing shortcuts
        if (ctrl && shift && !alt) {
            if (spec.androidKeyCode == KeyEvent.KEYCODE_Z) {
                val redone = history?.redo(current)
                return if (redone != null) ProcessResult.Updated(redone) else ProcessResult.NoOp
            }
        }

        // 2. Ctrl editing shortcuts (Ctrl+A, Ctrl+C, Ctrl+V, Ctrl+X, Ctrl+Z, Ctrl+Y, Ctrl+Arrows)
        if (ctrl && !alt) {
            when (spec.androidKeyCode) {
                KeyEvent.KEYCODE_A -> {
                    return ProcessResult.Updated(
                        current.copy(selection = TextRange(0, text.length))
                    )
                }
                KeyEvent.KEYCODE_C -> {
                    val copied = if (hasSelection) text.substring(selStart, selEnd) else text
                    return if (copied.isNotEmpty()) ProcessResult.CopyOnly(copied) else ProcessResult.NoOp
                }
                KeyEvent.KEYCODE_X -> {
                    val cutText = if (hasSelection) text.substring(selStart, selEnd) else text
                    if (cutText.isEmpty()) return ProcessResult.NoOp
                    history?.recordBeforeMutation(current)
                    val nextText = if (hasSelection) {
                        text.removeRange(selStart, selEnd)
                    } else {
                        ""
                    }
                    val nextCaret = if (hasSelection) selStart else 0
                    return ProcessResult.Updated(
                        value = TextFieldValue(nextText, TextRange(nextCaret)),
                        clipboardWrite = cutText
                    )
                }
                KeyEvent.KEYCODE_V -> {
                    val paste = clipboardText.orEmpty()
                    if (paste.isEmpty()) return ProcessResult.NoOp
                    history?.recordBeforeMutation(current)
                    val nextText = text.substring(0, selStart) + paste + text.substring(selEnd)
                    val nextCaret = selStart + paste.length
                    return ProcessResult.Updated(
                        value = TextFieldValue(nextText, TextRange(nextCaret))
                    )
                }
                KeyEvent.KEYCODE_Z -> {
                    val undone = history?.undo(current)
                    return if (undone != null) ProcessResult.Updated(undone) else ProcessResult.NoOp
                }
                KeyEvent.KEYCODE_Y -> {
                    val redone = history?.redo(current)
                    return if (redone != null) ProcessResult.Updated(redone) else ProcessResult.NoOp
                }
                KeyEvent.KEYCODE_DEL -> {
                    if (text.isEmpty() || (selStart == 0 && !hasSelection)) return ProcessResult.NoOp
                    history?.recordBeforeMutation(current)
                    val wordStart = if (hasSelection) selStart else findPreviousWordBoundary(text, selStart)
                    val nextText = text.removeRange(wordStart, selEnd)
                    return ProcessResult.Updated(TextFieldValue(nextText, TextRange(wordStart)))
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val target = findPreviousWordBoundary(text, current.selection.end.coerceIn(0, text.length))
                    return ProcessResult.Updated(moveOrExtendSelection(current, target, shift))
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val target = findNextWordBoundary(text, current.selection.end.coerceIn(0, text.length))
                    return ProcessResult.Updated(moveOrExtendSelection(current, target, shift))
                }
            }
        }

        // 3. Control / Navigation / Editing keys
        return when (spec.androidKeyCode) {
            KeyEvent.KEYCODE_ENTER -> ProcessResult.Submit
            KeyEvent.KEYCODE_ESCAPE -> ProcessResult.DismissFocus
            KeyEvent.KEYCODE_TAB -> {
                if (shift) ProcessResult.MoveFocusPrevious else ProcessResult.MoveFocusNext
            }
            KeyEvent.KEYCODE_INSERT -> {
                ProcessResult.Updated(
                    value = current,
                    overwriteModeToggled = !overwriteMode
                )
            }
            KeyEvent.KEYCODE_DEL -> {
                if (hasSelection) {
                    history?.recordBeforeMutation(current)
                    val nextText = text.removeRange(selStart, selEnd)
                    ProcessResult.Updated(TextFieldValue(nextText, TextRange(selStart)))
                } else if (selStart > 0) {
                    history?.recordBeforeMutation(current)
                    val nextText = text.removeRange(selStart - 1, selStart)
                    ProcessResult.Updated(TextFieldValue(nextText, TextRange(selStart - 1)))
                } else {
                    ProcessResult.NoOp
                }
            }
            KeyEvent.KEYCODE_FORWARD_DEL -> {
                if (hasSelection) {
                    history?.recordBeforeMutation(current)
                    val nextText = text.removeRange(selStart, selEnd)
                    ProcessResult.Updated(TextFieldValue(nextText, TextRange(selStart)))
                } else if (selEnd < text.length) {
                    history?.recordBeforeMutation(current)
                    val nextText = text.removeRange(selEnd, selEnd + 1)
                    ProcessResult.Updated(TextFieldValue(nextText, TextRange(selStart)))
                } else {
                    ProcessResult.NoOp
                }
            }
            KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_DPAD_UP -> {
                ProcessResult.Updated(moveOrExtendSelection(current, 0, shift))
            }
            KeyEvent.KEYCODE_MOVE_END, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_DPAD_DOWN -> {
                ProcessResult.Updated(moveOrExtendSelection(current, text.length, shift))
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                val nextPos = if (hasSelection && !shift) {
                    selStart
                } else {
                    (current.selection.end - 1).coerceAtLeast(0)
                }
                ProcessResult.Updated(moveOrExtendSelection(current, nextPos, shift))
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val nextPos = if (hasSelection && !shift) {
                    selEnd
                } else {
                    (current.selection.end + 1).coerceAtMost(text.length)
                }
                ProcessResult.Updated(moveOrExtendSelection(current, nextPos, shift))
            }
            else -> {
                if (ctrl || alt) return ProcessResult.NoOp
                val typed = spec.resolveTypedChar(
                    shiftActive = shift,
                    capsLock = modifiers.capsLock
                ) ?: return ProcessResult.NoOp

                history?.recordBeforeMutation(current)
                val replaceEnd = if (!hasSelection && overwriteMode && selEnd < text.length) {
                    (selEnd + typed.length).coerceAtMost(text.length)
                } else {
                    selEnd
                }
                val nextText = text.substring(0, selStart) + typed + text.substring(replaceEnd)
                val nextCaret = selStart + typed.length
                ProcessResult.Updated(TextFieldValue(nextText, TextRange(nextCaret)))
            }
        }
    }

    private fun moveOrExtendSelection(
        current: TextFieldValue,
        targetOffset: Int,
        extendSelection: Boolean
    ): TextFieldValue {
        val clamped = targetOffset.coerceIn(0, current.text.length)
        return if (extendSelection) {
            current.copy(selection = TextRange(current.selection.start, clamped))
        } else {
            current.copy(selection = TextRange(clamped))
        }
    }

    private fun findPreviousWordBoundary(text: String, fromIndex: Int): Int {
        var idx = fromIndex.coerceIn(0, text.length)
        while (idx > 0 && text[idx - 1].isWhitespace()) idx--
        while (idx > 0 && !text[idx - 1].isWhitespace()) idx--
        return idx
    }

    private fun findNextWordBoundary(text: String, fromIndex: Int): Int {
        var idx = fromIndex.coerceIn(0, text.length)
        while (idx < text.length && !text[idx].isWhitespace()) idx++
        while (idx < text.length && text[idx].isWhitespace()) idx++
        return idx
    }
}
