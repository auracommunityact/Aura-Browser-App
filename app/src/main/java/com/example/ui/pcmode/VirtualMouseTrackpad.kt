package com.example.ui.pcmode

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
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
import androidx.compose.foundation.layout.Spacer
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
import org.mozilla.geckoview.GeckoView
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Dispatches real mouse/touch input events at the virtual pointer tip into the live [GeckoView].
 */
object PcModeGeckoInputDispatcher {

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun toGeckoLocalCoords(
        geckoView: GeckoView,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ): Offset? {
        if (geckoView.width <= 0 || geckoView.height <= 0) return null
        val viewLoc = IntArray(2)
        geckoView.getLocationInWindow(viewLoc)
        val localX = (rootWindowPos.x + cursorRootPx.x) - viewLoc[0]
        val localY = (rootWindowPos.y + cursorRootPx.y) - viewLoc[1]
        if (localX < 0f || localY < 0f || localX > geckoView.width || localY > geckoView.height) {
            return null
        }
        return Offset(localX, localY)
    }

    fun dispatchHoverMove(
        geckoView: GeckoView?,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ) {
        val gv = geckoView ?: return
        val local = toGeckoLocalCoords(gv, rootWindowPos, cursorRootPx) ?: return
        val now = SystemClock.uptimeMillis()
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_MOUSE
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = local.x
                y = local.y
                pressure = 0f
                size = 1f
            }
        )
        val hover = MotionEvent.obtain(
            now,
            now,
            MotionEvent.ACTION_HOVER_MOVE,
            1,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        runCatching { gv.dispatchGenericMotionEvent(hover) }
        hover.recycle()
    }

    fun dispatchLeftClick(
        geckoView: GeckoView?,
        rootWindowPos: Offset,
        cursorRootPx: Offset
    ): Boolean {
        val gv = geckoView ?: return false
        val local = toGeckoLocalCoords(gv, rootWindowPos, cursorRootPx) ?: return false
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            local.x,
            local.y,
            0
        )
        runCatching { gv.dispatchTouchEvent(down) }
        down.recycle()

        mainHandler.postDelayed({
            val upTime = SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(
                downTime,
                upTime,
                MotionEvent.ACTION_UP,
                local.x,
                local.y,
                0
            )
            runCatching { gv.dispatchTouchEvent(up) }
            up.recycle()
        }, 32L)
        return true
    }

    fun dispatchScroll(
        geckoView: GeckoView?,
        rootWindowPos: Offset,
        cursorRootPx: Offset,
        verticalScrollUnits: Float
    ): Boolean {
        val gv = geckoView ?: return false
        val local = toGeckoLocalCoords(gv, rootWindowPos, cursorRootPx)
            ?: Offset(gv.width / 2f, gv.height / 2f)
        val now = SystemClock.uptimeMillis()
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_MOUSE
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = local.x
                y = local.y
                setAxisValue(MotionEvent.AXIS_VSCROLL, verticalScrollUnits)
            }
        )
        val scrollEvent = MotionEvent.obtain(
            now,
            now,
            MotionEvent.ACTION_SCROLL,
            1,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        val handled = runCatching { gv.dispatchGenericMotionEvent(scrollEvent) }.getOrDefault(false)
        scrollEvent.recycle()

        // Smooth touch-drag scroll fallback if GeckoView ignores mouse wheel in an offline/empty state
        if (!handled) {
            val dragDelta = verticalScrollUnits * 55f
            val downTime = SystemClock.uptimeMillis()
            val start = Offset(local.x, local.y.coerceIn(40f, (gv.height - 40f).coerceAtLeast(40f)))
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, start.x, start.y, 0)
            runCatching { gv.dispatchTouchEvent(down) }
            down.recycle()

            val steps = 4
            for (i in 1..steps) {
                val fraction = i / steps.toFloat()
                mainHandler.postDelayed({
                    val t = SystemClock.uptimeMillis()
                    val y = start.y + dragDelta * fraction
                    val action = if (i == steps) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
                    val ev = MotionEvent.obtain(downTime, t, action, start.x, y, 0)
                    runCatching { gv.dispatchTouchEvent(ev) }
                    ev.recycle()
                }, i * 16L)
            }
        }
        return true
    }
}

/**
 * Custom PC Mouse Pointer Arrow SVG rendered on top of the entire screen (`zIndex(9999f)`)
 * with zero pointer interception (equivalent to `pointer-events: none`).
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
            pulseProgress.animateTo(1f, animationSpec = tween(durationMillis = 260))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(9999f)
            .testTag("pc_mode_virtual_cursor_overlay")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val scale = 1.18.dp.toPx()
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
                    color = UbuntuOrange.copy(alpha = (1f - p) * 0.65f),
                    radius = (4.dp.toPx() + 18.dp.toPx() * p),
                    center = cursorPosPx,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Soft drop shadow
            translate(left = cursorPosPx.x + 1.5.dp.toPx(), top = cursorPosPx.y + 2.dp.toPx()) {
                drawPath(path = arrowPath, color = Color.Black.copy(alpha = 0.42f))
            }

            // Classic white PC arrow with crisp black outline
            translate(left = cursorPosPx.x, top = cursorPosPx.y) {
                drawPath(path = arrowPath, color = Color.White)
                drawPath(
                    path = arrowPath,
                    color = Color(0xFF121212),
                    style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round)
                )
            }
        }
    }
}

/**
 * Draggable, semi-transparent Virtual Trackpad Widget in the bottom-right corner with:
 * - Touch drag surface to move the virtual mouse arrow smoothly
 * - Tap-to-click + physical Left-Click button
 * - Right-Click button (opens custom Ubuntu context menu)
 * - Scroll Up / Scroll Down wheel buttons
 */
@Composable
fun VirtualTrackpadWidget(
    containerWidthPx: Float,
    containerHeightPx: Float,
    onMoveCursorDelta: (Offset) -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onScrollWheel: (Float) -> Unit,
    onCloseTrackpad: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val widgetWidthDp = 226.dp
    val widgetHeightDp = 166.dp
    val widgetWidthPx = with(density) { widgetWidthDp.toPx() }
    val widgetHeightPx = with(density) { widgetHeightDp.toPx() }
    val marginPx = with(density) { 14.dp.toPx() }

    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    // Clamp widget drag offset cleanly inside desktop container
    val maxLeftDrag = -(containerWidthPx - widgetWidthPx - marginPx * 2f).coerceAtLeast(0f)
    val maxUpDrag = -(containerHeightPx - widgetHeightPx - marginPx * 2f).coerceAtLeast(0f)
    val clampedOffset = Offset(
        x = dragOffset.x.coerceIn(maxLeftDrag, 0f),
        y = dragOffset.y.coerceIn(maxUpDrag, 0f)
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(9990f)
            .padding(end = 14.dp, bottom = 14.dp),
        contentAlignment = Alignment.BottomEnd
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xD41B191E),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
            shadowElevation = 10.dp,
            modifier = Modifier
                .offset { IntOffset(clampedOffset.x.roundToInt(), clampedOffset.y.roundToInt()) }
                .size(width = widgetWidthDp, height = widgetHeightDp)
                .testTag("pc_mode_trackpad_widget")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Draggable Top Handle Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .background(Color(0xE62C001E))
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
                            contentDescription = "Drag trackpad",
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Trackpad",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onCloseTrackpad),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Hide trackpad",
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                // Middle Touchpad Area + Scroll Wheel Strip
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Touchpad Surface (Drag = Move Cursor, Tap = Left Click)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                            .pointerInput(Unit) {
                                val sensitivity = 1.45f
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
                                                totalMovedPx += hypot(delta.x, delta.y)
                                                onMoveCursorDelta(delta * sensitivity)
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
                            color = Color.White.copy(alpha = 0.36f)
                        )
                    }

                    // Scroll Wheel Buttons (Up / Down)
                    Column(
                        modifier = Modifier
                            .width(34.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp)),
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
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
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
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Bottom Left-Click & Right-Click Mouse Buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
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
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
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
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onRightClick()
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = UbuntuOrange.copy(alpha = 0.24f),
                        border = BorderStroke(1.dp, UbuntuOrange.copy(alpha = 0.55f)),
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
 * Custom Ubuntu/Xfce Right-Click Context Menu anchored near the virtual mouse pointer tip.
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
    onToggleTerminal: () -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val menuWidthDp = 198.dp
    val menuWidthPx = with(density) { menuWidthDp.toPx() }
    val estimatedMenuHeightPx = with(density) { 236.dp.toPx() }

    val xOffset = cursorPosPx.x.coerceIn(8f, (containerWidthPx - menuWidthPx - 8f).coerceAtLeast(8f))
    val yOffset = cursorPosPx.y.coerceIn(32f, (containerHeightPx - estimatedMenuHeightPx - 8f).coerceAtLeast(32f))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(9995f)
            .clickable(onClick = onDismiss)
            .testTag("pc_mode_context_menu_backdrop")
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xF2221E24),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            shadowElevation = 12.dp,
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
                PcContextMenuItem(Icons.Default.Refresh, "Reload Page", enabled = true) {
                    onDismiss()
                    onReload()
                }
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.10f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                PcContextMenuItem(Icons.Default.ContentCopy, "Copy Page URL", enabled = true) {
                    onDismiss()
                    onCopyUrl()
                }
                PcContextMenuItem(Icons.Default.OpenInNew, "New Desktop Tab", enabled = true) {
                    onDismiss()
                    onOpenNewTab()
                }
                PcContextMenuItem(Icons.Default.Terminal, "Inspect / DevTools", enabled = true) {
                    onDismiss()
                    onToggleTerminal()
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
