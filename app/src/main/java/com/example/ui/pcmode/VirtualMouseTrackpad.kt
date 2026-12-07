package com.example.ui.pcmode

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Custom PC Mouse Pointer Arrow SVG rendered globally on top of the entire screen (`zIndex(99999f)`)
 * with zero pointer interception (`pointer-events: none` equivalent).
 */
@Composable
fun VirtualMouseCursorOverlay(
    cursorPosPx: Offset,
    clickPulseTrigger: Int,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val pulseProgress = remember { Animatable(0f) }
    LaunchedEffect(clickPulseTrigger) {
        if (clickPulseTrigger > 0) {
            pulseProgress.snapTo(0f)
            pulseProgress.animateTo(1f, animationSpec = tween(durationMillis = 250))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(99999f)
            .testTag("pc_mode_virtual_cursor_overlay")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val scale = 1.22.dp.toPx()
            val arrowPath = Path().apply {
                moveTo(0f, 0f)
                lineTo(0f, 19f * scale)
                lineTo(4.6f * scale, 14.8f * scale)
                lineTo(8.0f * scale, 21.8f * scale)
                lineTo(10.8f * scale, 20.4f * scale)
                lineTo(7.4f * scale, 13.5f * scale)
                lineTo(13.6f * scale, 13.5f * scale)
                close()
            }

            if (clickPulseTrigger > 0 && pulseProgress.value < 1f) {
                val p = pulseProgress.value
                drawCircle(
                    color = UbuntuOrange.copy(alpha = (1f - p) * 0.72f),
                    radius = (4.dp.toPx() + 18.dp.toPx() * p),
                    center = cursorPosPx,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Soft drop shadow
            translate(left = cursorPosPx.x + 1.5.dp.toPx(), top = cursorPosPx.y + 2.dp.toPx()) {
                drawPath(path = arrowPath, color = Color.Black.copy(alpha = 0.45f))
            }

            // Classic white PC arrow with crisp dark outline
            translate(left = cursorPosPx.x, top = cursorPosPx.y) {
                drawPath(path = arrowPath, color = Color.White)
                drawPath(
                    path = arrowPath,
                    color = Color(0xFF101014),
                    style = Stroke(width = 1.65.dp.toPx(), join = StrokeJoin.Round)
                )
            }
        }
    }
}

/**
 * Mode 2 (Classic): Draggable, semi-transparent Virtual Mouse / Trackpad Widget in the
 * bottom-right corner featuring:
 * - Touch-drag pad with velocity acceleration and configurable [cursorSensitivity]
 * - Tap-to-click + Left-Click button
 * - Right-Click button (opens custom Ubuntu Desktop Context Menu at cursor tip)
 * - Scroll Up / Scroll Down buttons
 */
@Composable
fun VirtualTrackpadWidget(
    containerWidthPx: Float,
    containerHeightPx: Float,
    cursorSensitivity: Float,
    onMoveCursorDelta: (Offset) -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onScrollWheel: (Float) -> Unit,
    onMinimizeToNormal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val widgetWidthDp = 232.dp
    val widgetHeightDp = 172.dp
    val widgetWidthPx = with(density) { widgetWidthDp.toPx() }
    val widgetHeightPx = with(density) { widgetHeightDp.toPx() }
    val marginPx = with(density) { 14.dp.toPx() }

    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    val maxLeftDrag = -(containerWidthPx - widgetWidthPx - marginPx * 2f).coerceAtLeast(0f)
    val maxUpDrag = -(containerHeightPx - widgetHeightPx - marginPx * 2f).coerceAtLeast(0f)
    val clampedOffset = Offset(
        x = dragOffset.x.coerceIn(maxLeftDrag, 0f),
        y = dragOffset.y.coerceIn(maxUpDrag, 0f)
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(99900f)
            .padding(end = 14.dp, bottom = 14.dp),
        contentAlignment = Alignment.BottomEnd
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xD81B1920),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
            shadowElevation = 12.dp,
            modifier = Modifier
                .offset { IntOffset(clampedOffset.x.roundToInt(), clampedOffset.y.roundToInt()) }
                .size(width = widgetWidthDp, height = widgetHeightDp)
                .testTag("pc_mode_trackpad_widget")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Draggable Handle Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(25.dp)
                        .background(Color(0xEB2C001E))
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                dragOffset = Offset(
                                    x = (dragOffset.x + dragAmount.x).coerceIn(maxLeftDrag, 0f),
                                    y = (dragOffset.y + dragAmount.y).coerceIn(maxUpDrag, 0f)
                                )
                            }
                        }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragIndicator,
                            contentDescription = "Drag virtual mouse pad",
                            tint = Color.White.copy(alpha = 0.75f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Classic Trackpad",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White.copy(alpha = 0.90f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onMinimizeToNormal),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Switch to Normal touch mode",
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                // Trackpad Surface + Scroll Up/Down Buttons
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                            .pointerInput(cursorSensitivity) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    var totalMovedPx = 0f
                                    val startTime = SystemClock.uptimeMillis()
                                    var pointerUp = false
                                    while (!pointerUp) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                        if (change == null || !change.pressed) {
                                            pointerUp = true
                                            change?.consume()
                                        } else {
                                            val delta = change.positionChange()
                                            if (delta != Offset.Zero) {
                                                val dist = hypot(delta.x, delta.y)
                                                totalMovedPx += dist
                                                // Smooth velocity acceleration curve scaled by cursorSensitivity
                                                val accel = (1f + (dist / 22f).coerceAtMost(1.35f))
                                                onMoveCursorDelta(delta * cursorSensitivity * accel)
                                                change.consume()
                                            }
                                        }
                                    }
                                    val duration = SystemClock.uptimeMillis() - startTime
                                    if (totalMovedPx < 10f && duration < 320L) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onLeftClick()
                                    }
                                }
                            }
                            .testTag("pc_mode_trackpad_surface"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Slide to move • Tap to click",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = Color.White.copy(alpha = 0.42f)
                        )
                    }

                    // Scroll Up & Down Buttons
                    Column(
                        modifier = Modifier
                            .width(36.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                        verticalArrangement = Arrangement.SpaceEvenly,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onScrollWheel(4.5f)
                                }
                                .testTag("pc_mode_scroll_up"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "Scroll up",
                                tint = Color.White.copy(alpha = 0.90f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onScrollWheel(-4.5f)
                                }
                                .testTag("pc_mode_scroll_down"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Scroll down",
                                tint = Color.White.copy(alpha = 0.90f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Left-Click & Right-Click Buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(33.dp)
                        .padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onLeftClick()
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("pc_mode_left_click")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Left Click",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = Color.White.copy(alpha = 0.94f)
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onRightClick()
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = UbuntuOrange.copy(alpha = 0.26f),
                        border = BorderStroke(1.dp, UbuntuOrange.copy(alpha = 0.60f)),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("pc_mode_right_click")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Right Click",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = Color(0xFFFFD8C8)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Custom Desktop Context Menu opened on Right-Click (Classic button or Advance 2-finger tap / long-press).
 */
@Composable
fun PcContextMenuPopup(
    cursorPosPx: Offset,
    containerWidthPx: Float,
    containerHeightPx: Float,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onCopyUrl: () -> Unit,
    onOpenNewTab: () -> Unit,
    onInspect: () -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val menuWidthDp = 198.dp
    val menuWidthPx = with(density) { menuWidthDp.toPx() }
    val estimatedMenuHeightPx = with(density) { 240.dp.toPx() }

    val xOffset = cursorPosPx.x.coerceIn(8f, (containerWidthPx - menuWidthPx - 8f).coerceAtLeast(8f))
    val yOffset = cursorPosPx.y.coerceIn(34f, (containerHeightPx - estimatedMenuHeightPx - 8f).coerceAtLeast(34f))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(99950f)
            .clickable(onClick = onDismiss)
            .testTag("pc_mode_context_menu_backdrop")
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xF41E1E24),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
            shadowElevation = 14.dp,
            modifier = Modifier
                .offset { IntOffset(xOffset.roundToInt(), yOffset.roundToInt()) }
                .width(menuWidthDp)
                .testTag("pc_mode_context_menu")
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                PcContextMenuItem(Icons.AutoMirrored.Filled.ArrowBack, "Back", enabled = canGoBack) {
                    onDismiss()
                    onBack()
                }
                PcContextMenuItem(Icons.AutoMirrored.Filled.ArrowForward, "Forward", enabled = canGoForward) {
                    onDismiss()
                    onForward()
                }
                PcContextMenuItem(Icons.Default.Refresh, "Reload", enabled = true) {
                    onDismiss()
                    onReload()
                }
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                PcContextMenuItem(Icons.Default.ContentCopy, "Copy", enabled = true) {
                    onDismiss()
                    onCopyUrl()
                }
                PcContextMenuItem(Icons.Default.OpenInNew, "New Tab", enabled = true) {
                    onDismiss()
                    onOpenNewTab()
                }
                PcContextMenuItem(Icons.Default.Terminal, "Inspect", enabled = true) {
                    onDismiss()
                    onInspect()
                }
            }
        }
    }
}

@Composable
private fun PcContextMenuItem(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) UbuntuOrange else Color.White.copy(alpha = 0.28f),
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
        )
    }
}
