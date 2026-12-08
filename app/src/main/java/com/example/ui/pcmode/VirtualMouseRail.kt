package com.example.ui.pcmode

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.settings.PcModeStore
import com.example.settings.PcPointerMode
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Compact, Freely Movable One-Hand Floating Mouse Rail for VEYRA PC Mode:
 * - Dedicated **Left Click (L)**, **Right Click (R)**, and **Middle Click (M)** buttons
 * - **Drag-Lock Toggle (`DRAG`)**: tap once to lock left-click down so users can paint brushstrokes,
 *   lasso-select, or drag layers effortlessly with one finger
 * - Dedicated **Vertical Scroll Strip** for smooth 60–120fps mouse wheel scrolling (combines
 *   automatically with sticky `Ctrl`/`Alt` for smooth Photopea canvas zooming!)
 * - Adjustable **Cursor Sensitivity (`−` / `+`)** + live speed badge
 * - Quick toggle between **Trackpad / Touch Cursor / Direct Touch** + **PC Keyboard** shortcut
 */
@Composable
fun VirtualMouseRailOverlay(
    visible: Boolean,
    cursorEngine: CursorEngineController,
    pointerMode: PcPointerMode,
    sensitivity: Float,
    isVirtualKeyboardOpen: Boolean,
    containerWidthPx: Float,
    containerHeightPx: Float,
    onOpenContextMenu: () -> Unit,
    onSensitivityChanged: (Float) -> Unit,
    onToggleTrackpadVsDirectTouch: () -> Unit,
    onToggleVirtualKeyboard: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val railWidthDp = 62.dp
    val defaultWidthPx = with(density) { railWidthDp.toPx() }.roundToInt()
    val defaultHeightPx = with(density) { 334.dp.toPx() }.roundToInt()
    var measuredW by remember { mutableIntStateOf(defaultWidthPx) }
    var measuredH by remember { mutableIntStateOf(defaultHeightPx) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    val marginPx = with(density) { 8.dp.toPx() }
    val maxLeftDrag = -(containerWidthPx - measuredW - marginPx * 2f).coerceAtLeast(0f)
    val maxVerticalHalf = ((containerHeightPx - measuredH) * 0.5f - marginPx).coerceAtLeast(0f)
    val clampedOffset = Offset(
        x = dragOffset.x.coerceIn(maxLeftDrag, 0f),
        y = dragOffset.y.coerceIn(-maxVerticalHalf, maxVerticalHalf)
    )

    DisposableEffect(visible, cursorEngine) {
        if (!visible) {
            cursorEngine.updateMouseRailBounds(null)
        }
        onDispose {
            cursorEngine.updateMouseRailBounds(null)
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(130)) + scaleIn(initialScale = 0.92f, animationSpec = tween(150)),
        exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.92f, animationSpec = tween(100)),
        modifier = modifier
            .fillMaxSize()
            .zIndex(99920f)
            .padding(end = 8.dp, top = 80.dp, bottom = 12.dp)
    ) {
        CompositionLocalProvider(LocalCursorUiLayer provides CursorUiLayer.FLOATING_TOOL) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.CenterEnd
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xDC111521),
                    border = BorderStroke(
                        1.dp,
                        if (cursorEngine.isDragLocked) {
                            VeyraWarningAmber.copy(alpha = 0.85f)
                        } else {
                            DesktopAccentBlue.copy(alpha = 0.42f)
                        }
                    ),
                    shadowElevation = 18.dp,
                    modifier = Modifier
                        .offset { IntOffset(clampedOffset.x.roundToInt(), clampedOffset.y.roundToInt()) }
                        .width(railWidthDp)
                        .onSizeChanged { sz ->
                            if (sz.width > 0) measuredW = sz.width
                            if (sz.height > 0) measuredH = sz.height
                        }
                        .onGloballyPositioned { coords ->
                            val p = coords.positionInRoot()
                            cursorEngine.updateMouseRailBounds(
                                Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                            )
                        }
                        .testTag("pc_floating_mouse_rail")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xE81C2234),
                                        Color(0xE4121623),
                                        Color(0xEC0C101A)
                                    )
                                )
                            )
                            .padding(horizontal = 5.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Drag Handle + Close button
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .pointerInput(maxLeftDrag, maxVerticalHalf) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        dragOffset = Offset(
                                            x = (dragOffset.x + dragAmount.x).coerceIn(maxLeftDrag, 0f),
                                            y = (dragOffset.y + dragAmount.y).coerceIn(-maxVerticalHalf, maxVerticalHalf)
                                        )
                                    }
                                }
                                .padding(horizontal = 4.dp)
                                .testTag("pc_mouse_rail_drag_handle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Icon(
                                imageVector = Icons.Default.DragIndicator,
                                contentDescription = "Move Mouse Rail",
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(13.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onDismiss()
                                    }
                                    .testTag("pc_mouse_rail_close"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Hide Mouse Rail",
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }

                        // Dedicated Left Click + Right Click side-by-side pair
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            MouseRailButton(
                                label = "L",
                                active = false,
                                accent = DesktopAccentBlue,
                                testTag = "pc_rail_left_click",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    cursorEngine.triggerLeftClick()
                                }
                            )
                            MouseRailButton(
                                label = "R",
                                active = false,
                                accent = UbuntuOrange,
                                testTag = "pc_rail_right_click",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    cursorEngine.triggerRightClick(onOpenContextMenu)
                                }
                            )
                        }

                        // Drag-Lock Toggle (1-hand painting / layer dragging!)
                        val dragLocked = cursorEngine.isDragLocked
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                cursorEngine.toggleDragLock()
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (dragLocked) {
                                VeyraWarningAmber.copy(alpha = 0.30f)
                            } else {
                                Color.White.copy(alpha = 0.08f)
                            },
                            border = BorderStroke(
                                width = if (dragLocked) 1.3.dp else 0.9.dp,
                                color = if (dragLocked) VeyraWarningAmber else Color.White.copy(alpha = 0.16f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(30.dp)
                                .testTag("pc_rail_drag_lock")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(
                                    imageVector = if (dragLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = if (dragLocked) "Release Drag Lock" else "Enable Drag Lock",
                                    tint = if (dragLocked) VeyraWarningAmber else Color.White.copy(alpha = 0.82f),
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = if (dragLocked) "HOLD" else "DRAG",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 8.5.sp,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (dragLocked) VeyraWarningAmber else Color.White.copy(alpha = 0.90f)
                                )
                            }
                        }

                        // Middle Click compact button
                        MouseRailButton(
                            label = "MID",
                            active = false,
                            accent = Color(0xFFB3C7FF),
                            heightDp = 24,
                            testTag = "pc_rail_middle_click",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                cursorEngine.triggerMiddleClick()
                            }
                        )

                        // Dedicated Vertical Scroll Strip (smooth wheel scrolling + Ctrl/Alt zoom!)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(74.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.07f))
                                .border(0.9.dp, DesktopAccentBlue.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                                .pointerInput(cursorEngine) {
                                    awaitEachGesture {
                                        val firstEvent = awaitPointerEvent(PointerEventPass.Main)
                                        val down = firstEvent.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
                                        down.consume()
                                        val startY = down.position.y
                                        var lastY = startY
                                        var totalMoved = 0f
                                        var didContinuous = false

                                        while (true) {
                                            val ev = awaitPointerEvent(PointerEventPass.Main)
                                            val ch = ev.changes.firstOrNull { it.id == down.id }
                                                ?: ev.changes.firstOrNull()
                                            if (ch == null || !ch.pressed) {
                                                ch?.consume()
                                                break
                                            }
                                            ch.consume()
                                            val dy = ch.position.y - lastY
                                            lastY = ch.position.y
                                            if (abs(dy) > 0.2f) {
                                                totalMoved += abs(dy)
                                                didContinuous = true
                                                cursorEngine.scrollContinuous(0f, dy * 1.45f)
                                            }
                                        }

                                        if (didContinuous) {
                                            cursorEngine.endContinuousScroll()
                                        }
                                        if (totalMoved < 8f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (startY < size.height / 2f) {
                                                cursorEngine.scrollWheel(4.0f)
                                            } else {
                                                cursorEngine.scrollWheel(-4.0f)
                                            }
                                        }
                                    }
                                }
                                .testTag("pc_rail_scroll_strip"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(vertical = 3.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = "Wheel Scroll Up",
                                    tint = DesktopAccentBlue.copy(alpha = 0.85f),
                                    modifier = Modifier.size(14.dp)
                                )
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    repeat(4) {
                                        Box(
                                            modifier = Modifier
                                                .width(18.dp)
                                                .height(1.5.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.30f))
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Wheel Scroll Down",
                                    tint = DesktopAccentBlue.copy(alpha = 0.85f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                        // Cursor Speed / Sensitivity Quick Controls
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.1fx", sensitivity),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 8.5.sp,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = DesktopAccentBlue
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                MouseRailButton(
                                    label = "−",
                                    active = false,
                                    accent = Color.White,
                                    heightDp = 22,
                                    testTag = "pc_rail_speed_down",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSensitivityChanged(
                                            (sensitivity - 0.2f).coerceIn(
                                                PcModeStore.MIN_SENSITIVITY,
                                                PcModeStore.MAX_SENSITIVITY
                                            )
                                        )
                                    }
                                )
                                MouseRailButton(
                                    label = "+",
                                    active = false,
                                    accent = Color.White,
                                    heightDp = 22,
                                    testTag = "pc_rail_speed_up",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSensitivityChanged(
                                            (sensitivity + 0.2f).coerceIn(
                                                PcModeStore.MIN_SENSITIVITY,
                                                PcModeStore.MAX_SENSITIVITY
                                            )
                                        )
                                    }
                                )
                            }
                        }

                        // Quick Mode Toggle (Trackpad vs Direct Touch) + PC Keyboard Toggle
                        val isDirectTouch = pointerMode == PcPointerMode.NORMAL
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleTrackpadVsDirectTouch()
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isDirectTouch) {
                                VeyraSuccessGreen.copy(alpha = 0.20f)
                            } else {
                                DesktopAccentBlue.copy(alpha = 0.16f)
                            },
                            border = BorderStroke(
                                0.9.dp,
                                if (isDirectTouch) VeyraSuccessGreen.copy(alpha = 0.65f) else DesktopAccentBlue.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .testTag("pc_rail_mode_toggle")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(
                                    imageVector = if (isDirectTouch) Icons.Default.TouchApp else Icons.Default.Mouse,
                                    contentDescription = "Toggle Trackpad / Direct Touch",
                                    tint = if (isDirectTouch) VeyraSuccessGreen else DesktopAccentBlue,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = when (pointerMode) {
                                        PcPointerMode.NORMAL -> "TCH"
                                        PcPointerMode.CLASSIC -> "PAD"
                                        PcPointerMode.ADVANCE -> "ADV"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 8.5.sp,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = Color.White
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleVirtualKeyboard()
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isVirtualKeyboardOpen) {
                                VeyraSuccessGreen.copy(alpha = 0.24f)
                            } else {
                                Color.White.copy(alpha = 0.08f)
                            },
                            border = BorderStroke(
                                0.9.dp,
                                if (isVirtualKeyboardOpen) VeyraSuccessGreen else Color.White.copy(alpha = 0.16f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .testTag("pc_rail_keyboard_toggle")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Keyboard,
                                    contentDescription = "Toggle Virtual PC Keyboard",
                                    tint = if (isVirtualKeyboardOpen) VeyraSuccessGreen else Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "KB",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 8.5.sp,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (isVirtualKeyboardOpen) VeyraSuccessGreen else Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MouseRailButton(
    label: String,
    active: Boolean,
    accent: Color,
    heightDp: Int = 28,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (active) accent.copy(alpha = 0.32f) else accent.copy(alpha = 0.13f),
        border = BorderStroke(0.9.dp, accent.copy(alpha = if (active) 0.90f else 0.42f)),
        modifier = modifier
            .height(heightDp.dp)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}
