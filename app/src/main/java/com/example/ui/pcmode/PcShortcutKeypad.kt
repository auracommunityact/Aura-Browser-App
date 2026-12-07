package com.example.ui.pcmode

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.KeyboardCommandKey
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import kotlin.math.roundToInt

/**
 * Latch state for PC sticky modifiers (`Ctrl`, `Alt`, `Shift`):
 * - [OFF]: Inactive
 * - [ARMED]: Single-tap active (`aria-pressed="true"`). Applies to the very next key pressed
 *   (from this PC Keypad OR from the device's mobile keyboard) and then resets automatically.
 * - [LOCKED]: Double-tapped to stay latched across multiple keys until tapped again.
 */
enum class ModifierLatchState {
    OFF,
    ARMED,
    LOCKED;

    val isActive: Boolean get() = this != OFF
    val isLocked: Boolean get() = this == LOCKED
}

enum class StickyModifierKey {
    CTRL,
    ALT,
    SHIFT
}

/**
 * Pure, immutable state machine for sticky PC modifier keys (`Ctrl`, `Alt`, `Shift`).
 */
data class StickyModifiersState(
    val ctrl: ModifierLatchState = ModifierLatchState.OFF,
    val alt: ModifierLatchState = ModifierLatchState.OFF,
    val shift: ModifierLatchState = ModifierLatchState.OFF,
    val lastCtrlTapMs: Long = 0L,
    val lastAltTapMs: Long = 0L,
    val lastShiftTapMs: Long = 0L
) {
    fun stateOf(key: StickyModifierKey): ModifierLatchState = when (key) {
        StickyModifierKey.CTRL -> ctrl
        StickyModifierKey.ALT -> alt
        StickyModifierKey.SHIFT -> shift
    }

    val hasAnyActive: Boolean
        get() = ctrl.isActive || alt.isActive || shift.isActive

    /**
     * Handles a tap on `Ctrl`, `Alt`, or `Shift`:
     * - `OFF` -> `ARMED`
     * - `ARMED` within [doubleTapWindowMs] -> `LOCKED`
     * - `ARMED` after [doubleTapWindowMs] -> `OFF`
     * - `LOCKED` -> `OFF`
     */
    fun onModifierTapped(
        key: StickyModifierKey,
        nowMs: Long,
        doubleTapWindowMs: Long = 380L
    ): StickyModifiersState {
        fun transition(current: ModifierLatchState, lastTap: Long): ModifierLatchState {
            return when (current) {
                ModifierLatchState.OFF -> ModifierLatchState.ARMED
                ModifierLatchState.ARMED -> {
                    if (nowMs - lastTap in 1L..doubleTapWindowMs) {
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
            StickyModifierKey.ALT -> copy(
                alt = transition(alt, lastAltTapMs),
                lastAltTapMs = nowMs
            )
            StickyModifierKey.SHIFT -> copy(
                shift = transition(shift, lastShiftTapMs),
                lastShiftTapMs = nowMs
            )
        }
    }

    /**
     * Consumes single-tap (`ARMED`) modifiers after a key press while keeping `LOCKED` modifiers active.
     */
    fun consumeArmed(): StickyModifiersState = copy(
        ctrl = if (ctrl == ModifierLatchState.ARMED) ModifierLatchState.OFF else ctrl,
        alt = if (alt == ModifierLatchState.ARMED) ModifierLatchState.OFF else alt,
        shift = if (shift == ModifierLatchState.ARMED) ModifierLatchState.OFF else shift
    )
}

/**
 * Specification for a real PC hardware key or 1-tap PC shortcut dispatched onto the active DOM
 * element (`document.activeElement || document.body`) and GeckoView engine.
 */
data class PcHardwareKeySpec(
    val id: String,
    val label: String,
    val domKey: String,
    val domCode: String,
    val keyCode: Int,
    val androidKeyCode: Int = KeyEvent.KEYCODE_UNKNOWN,
    val ctrlKey: Boolean = false,
    val altKey: Boolean = false,
    val shiftKey: Boolean = false,
    val metaKey: Boolean = false,
    val sendKeyPress: Boolean = false,
    val useNativeClipboardBridge: Boolean = false
)

object PcHardwareKeyCatalog {
    // Row 1 non-sticky keys
    val ESC = PcHardwareKeySpec("esc", "Esc", "Escape", "Escape", 27, KeyEvent.KEYCODE_ESCAPE)
    val TAB = PcHardwareKeySpec("tab", "Tab", "Tab", "Tab", 9, KeyEvent.KEYCODE_TAB)
    val WIN = PcHardwareKeySpec("win", "Win", "Meta", "MetaLeft", 91, KeyEvent.KEYCODE_META_LEFT, metaKey = true)
    val DEL = PcHardwareKeySpec("del", "Del", "Delete", "Delete", 46, KeyEvent.KEYCODE_FORWARD_DEL)

    // Row 2: Navigation & Arrows
    val ROW_2_NAVIGATION: List<PcHardwareKeySpec> = listOf(
        PcHardwareKeySpec("home", "Home", "Home", "Home", 36, KeyEvent.KEYCODE_MOVE_HOME),
        PcHardwareKeySpec("end", "End", "End", "End", 35, KeyEvent.KEYCODE_MOVE_END),
        PcHardwareKeySpec("pgup", "PgUp", "PageUp", "PageUp", 33, KeyEvent.KEYCODE_PAGE_UP),
        PcHardwareKeySpec("pgdn", "PgDn", "PageDown", "PageDown", 34, KeyEvent.KEYCODE_PAGE_DOWN),
        PcHardwareKeySpec("arrow_left", "←", "ArrowLeft", "ArrowLeft", 37, KeyEvent.KEYCODE_DPAD_LEFT),
        PcHardwareKeySpec("arrow_up", "↑", "ArrowUp", "ArrowUp", 38, KeyEvent.KEYCODE_DPAD_UP),
        PcHardwareKeySpec("arrow_down", "↓", "ArrowDown", "ArrowDown", 40, KeyEvent.KEYCODE_DPAD_DOWN),
        PcHardwareKeySpec("arrow_right", "→", "ArrowRight", "ArrowRight", 39, KeyEvent.KEYCODE_DPAD_RIGHT)
    )

    // Row 3: Function Keys F1–F12 (horizontally scrollable)
    val ROW_3_FUNCTION_KEYS: List<PcHardwareKeySpec> = (1..12).map { n ->
        PcHardwareKeySpec(
            id = "f$n",
            label = "F$n",
            domKey = "F$n",
            domCode = "F$n",
            keyCode = 111 + n,
            androidKeyCode = KeyEvent.KEYCODE_F1 + (n - 1)
        )
    }

    // Row 4: Quick 1-Tap PC Website Shortcuts
    val ROW_4_SHORTCUTS: List<PcHardwareKeySpec> = listOf(
        PcHardwareKeySpec("ctrl_c", "Ctrl+C", "c", "KeyC", 67, KeyEvent.KEYCODE_C, ctrlKey = true, useNativeClipboardBridge = true),
        PcHardwareKeySpec("ctrl_v", "Ctrl+V", "v", "KeyV", 86, KeyEvent.KEYCODE_V, ctrlKey = true, useNativeClipboardBridge = true),
        PcHardwareKeySpec("ctrl_z", "Ctrl+Z", "z", "KeyZ", 90, KeyEvent.KEYCODE_Z, ctrlKey = true, useNativeClipboardBridge = true),
        PcHardwareKeySpec("ctrl_a", "Ctrl+A", "a", "KeyA", 65, KeyEvent.KEYCODE_A, ctrlKey = true, useNativeClipboardBridge = true),
        PcHardwareKeySpec("ctrl_f", "Ctrl+F", "f", "KeyF", 70, KeyEvent.KEYCODE_F, ctrlKey = true),
        PcHardwareKeySpec("ctrl_s", "Ctrl+S", "s", "KeyS", 83, KeyEvent.KEYCODE_S, ctrlKey = true)
    )
}

/**
 * Compact, translucent dark glassmorphic, freely draggable PC Shortcut Keypad overlay
 * containing ONLY essential PC hardware keys missing on standard mobile keyboards.
 *
 * - Docked cleanly at the bottom of the screen with a drag handle to reposition anywhere.
 * - Never steals focus from the active input box or webpage element.
 * - Sits at `zIndex = 99965f` (above webpages, modals, hamburger menu & trackpad, and strictly
 *   underneath the Veyra Floating Ball at `99980f` and topmost Virtual Cursor at `2147483647f`).
 */
@Composable
fun PcShortcutKeypadOverlay(
    visible: Boolean,
    containerWidthPx: Float,
    containerHeightPx: Float,
    stickyModifiers: StickyModifiersState,
    onModifierTap: (StickyModifierKey) -> Unit,
    onHardwareKeyPress: (PcHardwareKeySpec) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val defaultWidthPx = with(density) { 548.dp.toPx() }.roundToInt()
    val defaultHeightPx = with(density) { 184.dp.toPx() }.roundToInt()
    var measuredW by remember { mutableIntStateOf(defaultWidthPx) }
    var measuredH by remember { mutableIntStateOf(defaultHeightPx) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    val marginPx = with(density) { 10.dp.toPx() }
    val maxHalfX = ((containerWidthPx - measuredW) * 0.5f - marginPx).coerceAtLeast(0f)
    val maxUpDrag = -(containerHeightPx - measuredH - marginPx * 2f).coerceAtLeast(0f)
    val clampedOffset = Offset(
        x = dragOffset.x.coerceIn(-maxHalfX, maxHalfX),
        y = dragOffset.y.coerceIn(maxUpDrag, 0f)
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { it / 3 },
        exit = fadeOut(tween(120)) + slideOutVertically(tween(140)) { it / 3 },
        modifier = modifier
            .fillMaxSize()
            .zIndex(99965f)
            .padding(bottom = 10.dp, start = 10.dp, end = 10.dp)
    ) {
        CompositionLocalProvider(LocalCursorUiLayer provides CursorUiLayer.FLOATING_TOOL) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xDC111520),
                border = BorderStroke(
                    1.dp,
                    Brush.linearGradient(
                        colors = listOf(
                            DesktopAccentBlue.copy(alpha = 0.48f),
                            Color.White.copy(alpha = 0.16f)
                        )
                    )
                ),
                shadowElevation = 20.dp,
                modifier = Modifier
                    .offset { IntOffset(clampedOffset.x.roundToInt(), clampedOffset.y.roundToInt()) }
                    .widthIn(min = 420.dp, max = 568.dp)
                    .fillMaxWidth(0.76f)
                    .onSizeChanged { sz ->
                        if (sz.width > 0) measuredW = sz.width
                        if (sz.height > 0) measuredH = sz.height
                    }
                    .testTag("pc_shortcut_keypad_overlay")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xE61B2133),
                                    Color(0xE2121622),
                                    Color(0xEC0D101A)
                                )
                            )
                        )
                ) {
                    // Draggable Top Header Bar (reposition handle + active modifier pills + close ×)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .background(Color.White.copy(alpha = 0.05f))
                            .pcCursorZone(PcCursorType.MOVE)
                            .pointerInput(maxHalfX, maxUpDrag) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    dragOffset = Offset(
                                        x = (dragOffset.x + dragAmount.x).coerceIn(-maxHalfX, maxHalfX),
                                        y = (dragOffset.y + dragAmount.y).coerceIn(maxUpDrag, 0f)
                                    )
                                }
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("pc_keypad_drag_handle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragIndicator,
                            contentDescription = "Drag PC Shortcut Keypad",
                            tint = Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(14.dp)
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardCommandKey,
                            contentDescription = null,
                            tint = DesktopAccentBlue,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "PC Shortcut Keypad",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White.copy(alpha = 0.92f)
                        )

                        Spacer(Modifier.weight(1f))

                        // Live sticky modifier badges
                        if (stickyModifiers.ctrl.isActive) {
                            StickyBadge(
                                label = if (stickyModifiers.ctrl.isLocked) "CTRL LOCK" else "CTRL",
                                locked = stickyModifiers.ctrl.isLocked
                            )
                        }
                        if (stickyModifiers.alt.isActive) {
                            StickyBadge(
                                label = if (stickyModifiers.alt.isLocked) "ALT LOCK" else "ALT",
                                locked = stickyModifiers.alt.isLocked
                            )
                        }
                        if (stickyModifiers.shift.isActive) {
                            StickyBadge(
                                label = if (stickyModifiers.shift.isLocked) "SHIFT LOCK" else "SHIFT",
                                locked = stickyModifiers.shift.isLocked
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .pcCursorHoverHighlight(Color(0xFFE53935).copy(alpha = 0.75f), CircleShape)
                                .clickable(onClick = onClose)
                                .testTag("pc_keypad_close"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close PC Shortcut Keypad",
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        // ROW 1: Modifiers & System: Esc, Tab, Ctrl (Sticky), Alt (Sticky), Shift (Sticky), Win, Del
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            PcKeycapButton(
                                label = "Esc",
                                accent = Color(0xFFFF8A80),
                                testTag = "pc_key_esc",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onHardwareKeyPress(PcHardwareKeyCatalog.ESC)
                                }
                            )
                            PcKeycapButton(
                                label = "Tab",
                                testTag = "pc_key_tab",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onHardwareKeyPress(PcHardwareKeyCatalog.TAB)
                                }
                            )
                            StickyModifierKeycap(
                                label = "Ctrl",
                                state = stickyModifiers.ctrl,
                                testTag = "pc_key_ctrl",
                                modifier = Modifier.weight(1.15f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onModifierTap(StickyModifierKey.CTRL)
                                }
                            )
                            StickyModifierKeycap(
                                label = "Alt",
                                state = stickyModifiers.alt,
                                testTag = "pc_key_alt",
                                modifier = Modifier.weight(1.05f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onModifierTap(StickyModifierKey.ALT)
                                }
                            )
                            StickyModifierKeycap(
                                label = "Shift",
                                state = stickyModifiers.shift,
                                testTag = "pc_key_shift",
                                modifier = Modifier.weight(1.15f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onModifierTap(StickyModifierKey.SHIFT)
                                }
                            )
                            PcKeycapButton(
                                label = "Win",
                                testTag = "pc_key_win",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onHardwareKeyPress(PcHardwareKeyCatalog.WIN)
                                }
                            )
                            PcKeycapButton(
                                label = "Del",
                                accent = VeyraWarningAmber,
                                testTag = "pc_key_del",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onHardwareKeyPress(PcHardwareKeyCatalog.DEL)
                                }
                            )
                        }

                        // ROW 2: Navigation & Arrows: Home, End, PgUp, PgDn, ←, ↑, ↓, →
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            PcHardwareKeyCatalog.ROW_2_NAVIGATION.forEach { spec ->
                                val isArrow = spec.id.startsWith("arrow_")
                                PcKeycapButton(
                                    label = spec.label,
                                    accent = if (isArrow) DesktopAccentBlue else Color.White,
                                    boldGlyph = isArrow,
                                    testTag = "pc_key_${spec.id}",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onHardwareKeyPress(spec)
                                    }
                                )
                            }
                        }

                        // ROW 3: Function Keys F1–F12 (Horizontally Scrollable)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            PcHardwareKeyCatalog.ROW_3_FUNCTION_KEYS.forEach { spec ->
                                PcKeycapButton(
                                    label = spec.label,
                                    heightDp = 28,
                                    testTag = "pc_key_${spec.id}",
                                    modifier = Modifier.width(44.dp),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onHardwareKeyPress(spec)
                                    }
                                )
                            }
                        }

                        // ROW 4: Quick 1-Tap PC Website Shortcuts: Ctrl+C, Ctrl+V, Ctrl+Z, Ctrl+A, Ctrl+F, Ctrl+S
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            PcHardwareKeyCatalog.ROW_4_SHORTCUTS.forEach { spec ->
                                PcKeycapButton(
                                    label = spec.label,
                                    accent = DesktopAccentBlue,
                                    isShortcutPill = true,
                                    testTag = "pc_key_${spec.id}",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onHardwareKeyPress(spec)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun StickyModifierKeycap(
    label: String,
    state: ModifierLatchState,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val bgColor = when {
        state == ModifierLatchState.LOCKED -> VeyraSuccessGreen.copy(alpha = 0.28f)
        state == ModifierLatchState.ARMED -> DesktopAccentBlue.copy(alpha = 0.30f)
        pressed -> Color.White.copy(alpha = 0.24f)
        else -> Color(0xFF23293A)
    }
    val borderColor = when {
        state == ModifierLatchState.LOCKED -> VeyraSuccessGreen
        state == ModifierLatchState.ARMED -> DesktopAccentBlue
        else -> Color.White.copy(alpha = 0.16f)
    }
    val textColor = when {
        state == ModifierLatchState.LOCKED -> Color(0xFFB9F6CA)
        state == ModifierLatchState.ARMED -> Color(0xFFE0F7FA)
        else -> Color.White.copy(alpha = 0.94f)
    }

    Box(
        modifier = modifier
            .height(31.dp)
            .clip(shape)
            .background(bgColor)
            .border(width = if (state.isActive) 1.4.dp else 1.dp, color = borderColor, shape = shape)
            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.14f), shape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .semantics {
                contentDescription = "$label modifier"
                stateDescription = when (state) {
                    ModifierLatchState.OFF -> "not pressed"
                    ModifierLatchState.ARMED -> "pressed sticky"
                    ModifierLatchState.LOCKED -> "pressed locked"
                }
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (state.isActive) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (state.isLocked) VeyraSuccessGreen else DesktopAccentBlue)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PcKeycapButton(
    label: String,
    accent: Color = Color.White,
    boldGlyph: Boolean = false,
    isShortcutPill: Boolean = false,
    heightDp: Int = 31,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val baseBg = when {
        pressed -> DesktopAccentBlue.copy(alpha = 0.34f)
        isShortcutPill -> DesktopAccentBlue.copy(alpha = 0.13f)
        else -> Color(0xFF1F2433)
    }
    val borderColor = when {
        pressed -> DesktopAccentBlue
        isShortcutPill -> DesktopAccentBlue.copy(alpha = 0.42f)
        else -> Color.White.copy(alpha = 0.14f)
    }

    Box(
        modifier = modifier
            .height(heightDp.dp)
            .clip(shape)
            .background(baseBg)
            .border(1.dp, borderColor, shape)
            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.14f), shape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .semantics { contentDescription = "PC key $label" }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (boldGlyph) 13.sp else if (isShortcutPill) 10.sp else 10.5.sp,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = if (boldGlyph || isShortcutPill) FontWeight.Bold else FontWeight.SemiBold
            ),
            color = if (pressed) Color.White else accent.copy(alpha = 0.94f),
            maxLines = 1
        )
    }
}

@Composable
private fun StickyBadge(label: String, locked: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background((if (locked) VeyraSuccessGreen else DesktopAccentBlue).copy(alpha = 0.22f))
            .border(
                width = 0.8.dp,
                color = (if (locked) VeyraSuccessGreen else DesktopAccentBlue).copy(alpha = 0.65f),
                shape = RoundedCornerShape(5.dp)
            )
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.5.sp,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold
            ),
            color = if (locked) VeyraSuccessGreen else DesktopAccentBlue
        )
    }
}
