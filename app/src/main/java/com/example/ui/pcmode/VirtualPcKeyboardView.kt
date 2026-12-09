package com.example.ui.pcmode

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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Full In-App Floating / Dockable 65%–75% Virtual PC Keyboard Overlay for VEYRA PC Mode:
 * - Zero screen resize / layout jumping (floats cleanly at `zIndex = 99965f`).
 * - Complete PC keyset: `Esc`, toggleable `F1–F12`, Number row, full QWERTY, `Tab`, `Caps Lock`,
 *   `Ctrl`, `Shift`, `Alt`, holdable `Space` (for `Space+Drag` Photopea canvas pan), `Enter`,
 *   `Backspace`, `Delete`, `Insert`, `Home`, `End`, `PgUp`, `PgDn`, `[` `]`, punctuation, and
 *   a dedicated inverted-T **Arrow Keys** cluster (`↑` directly above `↓`, flanked by `←` `→`).
 * - Sticky single-tap & Locked double-tap modifiers (`Ctrl`, `Shift`, `Alt`) with live highlights.
 * - True press-and-hold + continuous key-repeat (`Arrows`, `Backspace`, `Delete`, `Space`).
 * - Ghost Mode opacity slider (`25%`–`100%`), resizable height (`172.dp`–`310.dp`), free dragging
 *   + instant Bottom Dock button, and subtle haptic feedback on every key press.
 */
@Composable
fun VirtualPcKeyboardView(
    visible: Boolean,
    containerWidthPx: Float,
    containerHeightPx: Float,
    modifierState: PcKeyboardModifierState,
    isSpaceHeld: Boolean,
    onModifierTap: (StickyModifierKey) -> Unit,
    onToggleCapsLock: () -> Unit,
    onKeyDown: (spec: PcVirtualKeySpec, repeatCount: Int) -> Unit,
    onKeyUp: (spec: PcVirtualKeySpec) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val cursorEngine = LocalCursorEngine.current

    var showFunctionRow by remember { mutableStateOf(false) }
    var keyboardOpacity by remember { mutableFloatStateOf(0.92f) }
    var keyboardHeightDp by remember { mutableFloatStateOf(214f) }
    var showOpacityControl by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    val defaultWidthPx = with(density) { 680.dp.toPx() }.roundToInt()
    val defaultHeightPx = with(density) { 220.dp.toPx() }.roundToInt()
    var measuredW by remember { mutableIntStateOf(defaultWidthPx) }
    var measuredH by remember { mutableIntStateOf(defaultHeightPx) }

    val marginPx = with(density) { 8.dp.toPx() }
    val maxHalfX = ((containerWidthPx - measuredW) * 0.5f - marginPx).coerceAtLeast(0f)
    val maxUpDrag = -(containerHeightPx - measuredH - marginPx * 2f).coerceAtLeast(0f)
    val clampedOffset = Offset(
        x = dragOffset.x.coerceIn(-maxHalfX, maxHalfX),
        y = dragOffset.y.coerceIn(maxUpDrag, 0f)
    )

    DisposableEffect(visible, cursorEngine) {
        if (!visible) {
            cursorEngine?.updateVirtualKeyboardBounds(null)
        }
        onDispose {
            cursorEngine?.updateVirtualKeyboardBounds(null)
        }
    }

    val effectiveHeightDp = (keyboardHeightDp + if (showFunctionRow) 32f else 0f).coerceIn(172f, 324f)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)) + slideInVertically(tween(170)) { it / 3 },
        exit = fadeOut(tween(110)) + slideOutVertically(tween(130)) { it / 3 },
        modifier = modifier
            .fillMaxSize()
            .zIndex(99965f)
            .padding(bottom = 6.dp, start = 8.dp, end = 8.dp)
    ) {
        CompositionLocalProvider(LocalCursorUiLayer provides CursorUiLayer.FLOATING_TOOL) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0E121C),
                    border = BorderStroke(
                        1.dp,
                        Brush.linearGradient(
                            colors = listOf(
                                DesktopAccentBlue.copy(alpha = 0.52f),
                                Color.White.copy(alpha = 0.16f)
                            )
                        )
                    ),
                    shadowElevation = 22.dp,
                    modifier = Modifier
                        .offset { IntOffset(clampedOffset.x.roundToInt(), clampedOffset.y.roundToInt()) }
                        .alpha(keyboardOpacity.coerceIn(0.25f, 1f))
                        .widthIn(min = 520.dp, max = 780.dp)
                        .fillMaxWidth(0.92f)
                        .height(effectiveHeightDp.dp)
                        .onSizeChanged { sz ->
                            if (sz.width > 0) measuredW = sz.width
                            if (sz.height > 0) measuredH = sz.height
                        }
                        .onGloballyPositioned { coords ->
                            if (!coords.isAttached) return@onGloballyPositioned
                            val p = coords.positionInRoot()
                            cursorEngine?.updateVirtualKeyboardBounds(
                                Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                            )
                        }
                        .testTag("pc_virtual_keyboard_overlay")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF171D2D),
                                        Color(0xFF101420),
                                        Color(0xFF0B0E17)
                                    )
                                )
                            )
                    ) {
                        // Top Ergonomic Header: Drag Handle + Fn Toggle + Ghost Opacity + Resize Height + Dock + Close
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(30.dp)
                                .background(Color.White.copy(alpha = 0.055f))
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
                                .padding(horizontal = 8.dp)
                                .testTag("pc_virtual_keyboard_header"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DragIndicator,
                                contentDescription = "Drag Virtual PC Keyboard",
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(14.dp)
                            )
                            Icon(
                                imageVector = Icons.Default.Keyboard,
                                contentDescription = null,
                                tint = DesktopAccentBlue,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "PC Keyboard 75%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color.White.copy(alpha = 0.92f)
                            )

                            // Toggle F1–F12 Row
                            KeyboardHeaderPill(
                                label = "F1–F12",
                                active = showFunctionRow,
                                testTag = "pc_kb_toggle_fn_row",
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showFunctionRow = !showFunctionRow
                                }
                            )

                            // Ghost Mode Opacity Toggle / Inline Slider
                            KeyboardHeaderIconPill(
                                icon = Icons.Default.Opacity,
                                contentDescription = "Toggle Ghost Mode Opacity",
                                active = showOpacityControl || keyboardOpacity < 0.85f,
                                testTag = "pc_kb_opacity_toggle",
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showOpacityControl = !showOpacityControl
                                }
                            )

                            if (showOpacityControl) {
                                Slider(
                                    value = keyboardOpacity,
                                    onValueChange = { keyboardOpacity = it.coerceIn(0.25f, 1.0f) },
                                    valueRange = 0.25f..1.0f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = DesktopAccentBlue,
                                        activeTrackColor = DesktopAccentBlue,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                                    ),
                                    modifier = Modifier
                                        .width(86.dp)
                                        .height(20.dp)
                                        .testTag("pc_kb_opacity_slider")
                                )
                                Text(
                                    text = "${(keyboardOpacity * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.sp,
                                        fontFamily = JetBrainsMonoFamily
                                    ),
                                    color = DesktopAccentBlue
                                )
                            }

                            // Height Resizer (Compact / Medium / Tall cycle + drag vertically)
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.07f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                                    .pointerInput(Unit) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            keyboardHeightDp = (keyboardHeightDp - dragAmount.y * 0.45f)
                                                .coerceIn(172f, 292f)
                                        }
                                    }
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        keyboardHeightDp = when {
                                            keyboardHeightDp < 195f -> 218f
                                            keyboardHeightDp < 245f -> 268f
                                            else -> 180f
                                        }
                                    }
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                                    .testTag("pc_kb_height_resize"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Height,
                                    contentDescription = "Resize keyboard height",
                                    tint = Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = "Size",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = Color.White.copy(alpha = 0.80f)
                                )
                            }

                            // Snap back to bottom dock if floated away
                            if (dragOffset != Offset.Zero) {
                                KeyboardHeaderIconPill(
                                    icon = Icons.Default.VerticalAlignBottom,
                                    contentDescription = "Dock keyboard to bottom",
                                    active = false,
                                    testTag = "pc_kb_dock_bottom",
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        dragOffset = Offset.Zero
                                    }
                                )
                            }

                            Spacer(Modifier.weight(1f))

                            // Live Active Modifier & Space-Hold Status Badges
                            if (modifierState.ctrl.isActive) {
                                KeyboardModifierBadge(
                                    label = if (modifierState.ctrl.isLocked) "CTRL🔒" else "CTRL",
                                    locked = modifierState.ctrl.isLocked
                                )
                            }
                            if (modifierState.shift.isActive) {
                                KeyboardModifierBadge(
                                    label = if (modifierState.shift.isLocked) "SHIFT🔒" else "SHIFT",
                                    locked = modifierState.shift.isLocked
                                )
                            }
                            if (modifierState.alt.isActive) {
                                KeyboardModifierBadge(
                                    label = if (modifierState.alt.isLocked) "ALT🔒" else "ALT",
                                    locked = modifierState.alt.isLocked
                                )
                            }
                            if (modifierState.capsLock) {
                                KeyboardModifierBadge(label = "CAPS", locked = true)
                            }
                            if (isSpaceHeld) {
                                KeyboardModifierBadge(label = "PAN", locked = true)
                            }

                            // Close Keyboard button
                            Box(
                                modifier = Modifier
                                    .size(21.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.09f))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onClose()
                                    }
                                    .testTag("pc_kb_close"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Hide Virtual PC Keyboard",
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                        // Key Grid Container (Zero-gap responsive 75% key rows)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 5.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (showFunctionRow) {
                                PcKeyboardRow(
                                    keys = VirtualPcKeyboardLayout.ROW_FUNCTION,
                                    modifierState = modifierState,
                                    isSpaceHeld = isSpaceHeld,
                                    onModifierTap = onModifierTap,
                                    onToggleCapsLock = onToggleCapsLock,
                                    onKeyDown = onKeyDown,
                                    onKeyUp = onKeyUp,
                                    modifier = Modifier.weight(0.86f)
                                )
                            }
                            PcKeyboardRow(
                                keys = VirtualPcKeyboardLayout.ROW_NUMBERS,
                                modifierState = modifierState,
                                isSpaceHeld = isSpaceHeld,
                                onModifierTap = onModifierTap,
                                onToggleCapsLock = onToggleCapsLock,
                                onKeyDown = onKeyDown,
                                onKeyUp = onKeyUp,
                                modifier = Modifier.weight(1f)
                            )
                            PcKeyboardRow(
                                keys = VirtualPcKeyboardLayout.ROW_QWERTY,
                                modifierState = modifierState,
                                isSpaceHeld = isSpaceHeld,
                                onModifierTap = onModifierTap,
                                onToggleCapsLock = onToggleCapsLock,
                                onKeyDown = onKeyDown,
                                onKeyUp = onKeyUp,
                                modifier = Modifier.weight(1f)
                            )
                            PcKeyboardRow(
                                keys = VirtualPcKeyboardLayout.ROW_ASDF,
                                modifierState = modifierState,
                                isSpaceHeld = isSpaceHeld,
                                onModifierTap = onModifierTap,
                                onToggleCapsLock = onToggleCapsLock,
                                onKeyDown = onKeyDown,
                                onKeyUp = onKeyUp,
                                modifier = Modifier.weight(1f)
                            )
                            PcKeyboardRow(
                                keys = VirtualPcKeyboardLayout.ROW_ZXCV,
                                modifierState = modifierState,
                                isSpaceHeld = isSpaceHeld,
                                onModifierTap = onModifierTap,
                                onToggleCapsLock = onToggleCapsLock,
                                onKeyDown = onKeyDown,
                                onKeyUp = onKeyUp,
                                modifier = Modifier.weight(1f)
                            )
                            PcKeyboardRow(
                                keys = VirtualPcKeyboardLayout.ROW_BOTTOM,
                                modifierState = modifierState,
                                isSpaceHeld = isSpaceHeld,
                                onModifierTap = onModifierTap,
                                onToggleCapsLock = onToggleCapsLock,
                                onKeyDown = onKeyDown,
                                onKeyUp = onKeyUp,
                                modifier = Modifier.weight(1.04f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PcKeyboardRow(
    keys: List<PcVirtualKeySpec>,
    modifierState: PcKeyboardModifierState,
    isSpaceHeld: Boolean,
    onModifierTap: (StickyModifierKey) -> Unit,
    onToggleCapsLock: () -> Unit,
    onKeyDown: (PcVirtualKeySpec, Int) -> Unit,
    onKeyUp: (PcVirtualKeySpec) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.5.dp)
    ) {
        keys.forEach { spec ->
            PcMechanicalKeycap(
                spec = spec,
                modifierState = modifierState,
                isSpaceHeld = isSpaceHeld && spec.id == "space",
                onModifierTap = onModifierTap,
                onToggleCapsLock = onToggleCapsLock,
                onKeyDown = onKeyDown,
                onKeyUp = onKeyUp,
                modifier = Modifier
                    .weight(spec.weight)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun PcMechanicalKeycap(
    spec: PcVirtualKeySpec,
    modifierState: PcKeyboardModifierState,
    isSpaceHeld: Boolean,
    onModifierTap: (StickyModifierKey) -> Unit,
    onToggleCapsLock: () -> Unit,
    onKeyDown: (PcVirtualKeySpec, Int) -> Unit,
    onKeyUp: (PcVirtualKeySpec) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnModifierTap by rememberUpdatedState(onModifierTap)
    val latestOnToggleCapsLock by rememberUpdatedState(onToggleCapsLock)
    val latestOnKeyDown by rememberUpdatedState(onKeyDown)
    val latestOnKeyUp by rememberUpdatedState(onKeyUp)

    var isPressed by remember { mutableStateOf(false) }

    val modLatchState = spec.modifierKey?.let { modifierState.stateOf(it) } ?: ModifierLatchState.OFF
    val isCapsActive = spec.isCapsLock && modifierState.capsLock

    val shape = RoundedCornerShape(6.dp)
    val bgColor = when {
        isPressed -> DesktopAccentBlue.copy(alpha = 0.42f)
        isSpaceHeld -> VeyraWarningAmber.copy(alpha = 0.30f)
        modLatchState == ModifierLatchState.LOCKED || isCapsActive -> VeyraSuccessGreen.copy(alpha = 0.28f)
        modLatchState == ModifierLatchState.ARMED -> DesktopAccentBlue.copy(alpha = 0.30f)
        spec.role == PcKeyVisualRole.ESCAPE -> Color(0xFF2E1A22)
        spec.role == PcKeyVisualRole.ACCENT_ACTION -> Color(0xFF1A2940)
        spec.role == PcKeyVisualRole.MODIFIER -> Color(0xFF1D2333)
        spec.role == PcKeyVisualRole.NAV_ARROW -> Color(0xFF192232)
        spec.role == PcKeyVisualRole.FUNCTION -> Color(0xFF181D2A)
        else -> Color(0xFF212636)
    }

    val borderColor = when {
        isPressed -> DesktopAccentBlue
        isSpaceHeld -> VeyraWarningAmber
        modLatchState == ModifierLatchState.LOCKED || isCapsActive -> VeyraSuccessGreen
        modLatchState == ModifierLatchState.ARMED -> DesktopAccentBlue
        spec.role == PcKeyVisualRole.ESCAPE -> Color(0xFFFF8A80).copy(alpha = 0.48f)
        spec.role == PcKeyVisualRole.ACCENT_ACTION -> DesktopAccentBlue.copy(alpha = 0.45f)
        spec.role == PcKeyVisualRole.NAV_ARROW -> DesktopAccentBlue.copy(alpha = 0.30f)
        else -> Color.White.copy(alpha = 0.13f)
    }

    val primaryTextColor = when {
        isPressed -> Color.White
        modLatchState == ModifierLatchState.LOCKED || isCapsActive -> Color(0xFFB9F6CA)
        modLatchState == ModifierLatchState.ARMED -> Color(0xFFE0F7FA)
        spec.role == PcKeyVisualRole.ESCAPE -> Color(0xFFFF9E94)
        spec.role == PcKeyVisualRole.NAV_ARROW && spec.id.startsWith("arrow_") -> DesktopAccentBlue
        else -> Color.White.copy(alpha = 0.94f)
    }

    val displayLabel = spec.resolveDisplayLabel(
        shiftActive = modifierState.isShiftEffective,
        capsLock = modifierState.capsLock
    )
    val secondaryLegend = if (!spec.isAlphabetic && spec.shiftLabel != null) {
        if (modifierState.isShiftEffective) spec.label else spec.shiftLabel
    } else {
        null
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(
                width = if (isPressed || modLatchState.isActive || isCapsActive || isSpaceHeld) 1.3.dp else 0.9.dp,
                color = borderColor,
                shape = shape
            )
            .pointerInput(spec.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                    down.consume()
                    isPressed = true

                    if (spec.modifierKey != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnModifierTap(spec.modifierKey)
                        // Wait cleanly for finger lift
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                            ch?.consume()
                            if (ch == null || !ch.pressed) break
                        }
                        isPressed = false
                        return@awaitEachGesture
                    }

                    if (spec.isCapsLock) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnToggleCapsLock()
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                            ch?.consume()
                            if (ch == null || !ch.pressed) break
                        }
                        isPressed = false
                        return@awaitEachGesture
                    }

                    // Standard / Arrow / Backspace / Holdable Space key:
                    // Fire immediate ACTION_DOWN + launch hold/repeat loop until physical finger lift!
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnKeyDown(spec, 0)

                    var repeatJob: Job? = null
                    if (spec.isRepeatable) {
                        repeatJob = scope.launch {
                            delay(340L)
                            var repeatCount = 1
                            while (true) {
                                latestOnKeyDown(spec, repeatCount++)
                                delay(52L)
                            }
                        }
                    }

                    try {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                            ch?.consume()
                            if (ch == null || !ch.pressed) break
                        }
                    } finally {
                        repeatJob?.cancel()
                        isPressed = false
                        latestOnKeyUp(spec)
                    }
                }
            }
            .semantics { contentDescription = "PC keyboard key ${spec.label}" }
            .testTag("pc_vk_${spec.id}"),
        contentAlignment = Alignment.Center
    ) {
        if (secondaryLegend != null) {
            // Dual-legend keycap (e.g. shifted symbol top-right, active character center-bottom)
            Text(
                text = secondaryLegend,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 7.5.sp,
                    fontFamily = JetBrainsMonoFamily
                ),
                color = Color.White.copy(alpha = 0.42f),
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 1.dp, end = 3.dp)
            )
        }

        if (modLatchState.isActive || isCapsActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 3.dp, start = 3.dp)
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(
                        if (modLatchState.isLocked || isCapsActive) VeyraSuccessGreen else DesktopAccentBlue
                    )
            )
        }

        val fontSizeSp = when {
            spec.id.startsWith("arrow_") -> 13.sp
            spec.label.length == 1 -> 11.5.sp
            spec.label.length <= 3 -> 9.5.sp
            else -> 8.5.sp
        }
        Text(
            text = if (spec.id == "space" && isSpaceHeld) "SPACE (HOLD)" else displayLabel,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = fontSizeSp,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = if (spec.id.startsWith("arrow_") || modLatchState.isActive) FontWeight.Bold else FontWeight.SemiBold
            ),
            color = primaryTextColor,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun KeyboardHeaderPill(
    label: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (active) DesktopAccentBlue.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.07f))
            .border(
                width = 0.8.dp,
                color = if (active) DesktopAccentBlue.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.14f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold
            ),
            color = if (active) DesktopAccentBlue else Color.White.copy(alpha = 0.82f)
        )
    }
}

@Composable
private fun KeyboardHeaderIconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(shape)
            .background(if (active) DesktopAccentBlue.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.07f))
            .border(
                width = 0.8.dp,
                color = if (active) DesktopAccentBlue.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.14f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) DesktopAccentBlue else Color.White.copy(alpha = 0.80f),
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun KeyboardModifierBadge(label: String, locked: Boolean) {
    val color = if (locked) VeyraSuccessGreen else DesktopAccentBlue
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = 0.22f))
            .border(0.8.dp, color.copy(alpha = 0.70f), RoundedCornerShape(5.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.5.sp,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold
            ),
            color = color
        )
    }
}
