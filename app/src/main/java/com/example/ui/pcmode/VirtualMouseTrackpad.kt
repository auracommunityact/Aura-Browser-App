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
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.settings.TouchpadSettings
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Hardware-accelerated 60fps Ubuntu / macOS style SVG Arrow Pointer rendered in a top-level
 * overlay (`zIndex(2147483647f)`, zero pointer interception).
 * Uses `Modifier.graphicsLayer { translationX; translationY }` so pointer motion runs smoothly
 * on the GPU without triggering layout passes.
 *
 * Visual feedback:
 * - Left-Click: crisp ice-white/cyan ripple ring
 * - Double-Click: dual concentric ripple rings
 * - Right-Click: warm orange/amber ripple ring
 * - Drag Mode (`isDragging`): grabbing hand indicator + active drag ring
 */
@Composable
fun VirtualMouseCursorOverlay(
    cursorEngine: CursorEngineController,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val density = LocalDensity.current
    val cursorScale = cursorEngine.cursorScale
    val canvasSizeDp = (84f * cursorScale.coerceAtLeast(1f)).dp
    val hotspotPx = with(density) { (32f * cursorScale.coerceAtLeast(1f)).dp.toPx() }

    val leftPulse = remember { Animatable(1f) }
    val doublePulse = remember { Animatable(1f) }
    val rightPulse = remember { Animatable(1f) }

    LaunchedEffect(cursorEngine.leftClickPulse) {
        if (cursorEngine.leftClickPulse > 0) {
            leftPulse.snapTo(0f)
            leftPulse.animateTo(1f, animationSpec = tween(durationMillis = 240))
        }
    }

    LaunchedEffect(cursorEngine.doubleClickPulse) {
        if (cursorEngine.doubleClickPulse > 0) {
            doublePulse.snapTo(0f)
            doublePulse.animateTo(1f, animationSpec = tween(durationMillis = 320))
        }
    }

    LaunchedEffect(cursorEngine.rightClickPulse) {
        if (cursorEngine.rightClickPulse > 0) {
            rightPulse.snapTo(0f)
            rightPulse.animateTo(1f, animationSpec = tween(durationMillis = 280))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(100000f)
            .testTag("pc_mode_virtual_cursor_overlay")
    ) {
        val isDragging = cursorEngine.isDragging
        val cursorType = cursorEngine.activeCursorType
        Canvas(
            modifier = Modifier
                .size(canvasSizeDp)
                .graphicsLayer {
                    val p = cursorEngine.pos
                    translationX = p.x - hotspotPx
                    translationY = p.y - hotspotPx
                }
        ) {
            val tip = Offset(hotspotPx, hotspotPx)

            // Left-Click ripple ring
            if (leftPulse.value < 1f) {
                val p = leftPulse.value
                drawCircle(
                    color = Color(0xFF9CEBFF).copy(alpha = (1f - p) * 0.85f),
                    radius = (4.dp.toPx() + 18.dp.toPx() * p) * cursorScale,
                    center = tip,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Double-Click secondary outer ring
            if (doublePulse.value < 1f) {
                val p = doublePulse.value
                drawCircle(
                    color = Color.White.copy(alpha = (1f - p) * 0.78f),
                    radius = (7.dp.toPx() + 24.dp.toPx() * p) * cursorScale,
                    center = tip,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }

            // Right-Click orange/amber ripple ring
            if (rightPulse.value < 1f) {
                val p = rightPulse.value
                drawCircle(
                    color = Color(0xFFFF9800).copy(alpha = (1f - p) * 0.90f),
                    radius = (5.dp.toPx() + 21.dp.toPx() * p) * cursorScale,
                    center = tip,
                    style = Stroke(width = 2.4.dp.toPx())
                )
            }

            if (isDragging) {
                // Active grab ring + crisp Ubuntu/macOS grabbing hand icon scaled by cursorSize
                drawCircle(
                    color = UbuntuOrange.copy(alpha = 0.24f),
                    radius = 15.dp.toPx() * cursorScale,
                    center = tip
                )
                drawCircle(
                    color = UbuntuOrange.copy(alpha = 0.85f),
                    radius = 15.dp.toPx() * cursorScale,
                    center = tip,
                    style = Stroke(width = 1.6.dp.toPx())
                )

                val s = 1.1.dp.toPx() * cursorScale
                translate(left = tip.x - 6.5f * s, top = tip.y - 6.5f * s) {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.42f),
                        topLeft = Offset(1.5f * s, 4.5f * s),
                        size = Size(12.5f * s, 10.5f * s),
                        cornerRadius = CornerRadius(4.5f * s, 4.5f * s)
                    )
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(0.5f * s, 3.5f * s),
                        size = Size(12.5f * s, 10.5f * s),
                        cornerRadius = CornerRadius(4.2f * s, 4.2f * s)
                    )
                    drawRoundRect(
                        color = Color(0xFF101014),
                        topLeft = Offset(0.5f * s, 3.5f * s),
                        size = Size(12.5f * s, 10.5f * s),
                        cornerRadius = CornerRadius(4.2f * s, 4.2f * s),
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                    for (fx in listOf(3.8f, 6.8f, 9.8f)) {
                        drawLine(
                            color = Color(0xFF101014),
                            start = Offset(fx * s, 3.8f * s),
                            end = Offset(fx * s, 7.8f * s),
                            strokeWidth = 1.2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            } else {
                when (cursorType) {
                    PcCursorType.DEFAULT -> drawDesktopArrowPointer(tip = tip, cursorScale = cursorScale)
                    PcCursorType.POINTER -> drawDesktopHandPointer(tip = tip, cursorScale = cursorScale)
                    PcCursorType.TEXT -> drawDesktopTextIBeam(center = tip, cursorScale = cursorScale)
                    PcCursorType.MOVE -> drawDesktopMoveArrows(center = tip, cursorScale = cursorScale)
                    PcCursorType.EW_RESIZE -> drawDesktopDoubleArrow(center = tip, cursorScale = cursorScale, degrees = 0f)
                    PcCursorType.NS_RESIZE -> drawDesktopDoubleArrow(center = tip, cursorScale = cursorScale, degrees = 90f)
                    PcCursorType.NWSE_RESIZE -> drawDesktopDoubleArrow(center = tip, cursorScale = cursorScale, degrees = 45f)
                    PcCursorType.NESW_RESIZE -> drawDesktopDoubleArrow(center = tip, cursorScale = cursorScale, degrees = -45f)
                }
            }
        }
    }
}

/**
 * Shared vector Canvas renderer for the desktop arrow pointer (`default`).
 * Scales smoothly across the entire 1%–100% size range with zero pixelation.
 */
internal fun DrawScope.drawDesktopArrowPointer(
    tip: Offset,
    cursorScale: Float
) {
    val safeScale = cursorScale.coerceIn(0.55f, 2.2f)
    // Calibrated so cursorScale = 1.0f (24px default) draws a crisp 24dp-tall desktop arrow
    // (16px -> 16dp, 48px -> 48dp) with zero pixelation.
    val unit = (24f / 21.5f).dp.toPx() * safeScale
    val arrowPath = Path().apply {
        moveTo(0f, 0f)
        lineTo(0f, 18.8f * unit)
        lineTo(4.5f * unit, 14.6f * unit)
        lineTo(7.9f * unit, 21.5f * unit)
        lineTo(10.6f * unit, 20.1f * unit)
        lineTo(7.2f * unit, 13.3f * unit)
        lineTo(13.5f * unit, 13.3f * unit)
        close()
    }

    val shadowDx = (1.1f + 0.35f * safeScale).dp.toPx()
    val shadowDy = (1.5f + 0.45f * safeScale).dp.toPx()
    val strokePx = (1.05f + 0.50f * safeScale).dp.toPx()

    translate(left = tip.x + shadowDx, top = tip.y + shadowDy) {
        drawPath(path = arrowPath, color = Color.Black.copy(alpha = 0.45f))
    }

    translate(left = tip.x, top = tip.y) {
        drawPath(path = arrowPath, color = Color.White)
        drawPath(
            path = arrowPath,
            color = Color(0xFF101014),
            style = Stroke(width = strokePx, join = StrokeJoin.Round)
        )
    }
}

/**
 * Classic PC Pointing-Hand vector cursor (`pointer`) with hotspot precisely at the index fingertip.
 */
internal fun DrawScope.drawDesktopHandPointer(
    tip: Offset,
    cursorScale: Float
) {
    val safeScale = cursorScale.coerceIn(0.35f, 2.2f)
    val u = 1.05.dp.toPx() * safeScale
    val strokePx = (1.0f + 0.42f * safeScale).dp.toPx()

    // Coordinates anchored so (0, 0) is the center of the index fingertip
    val handPath = Path().apply {
        moveTo(-1.8f * u, 1.8f * u)
        cubicTo(-1.8f * u, -0.4f * u, 1.8f * u, -0.4f * u, 1.8f * u, 1.8f * u)
        lineTo(1.8f * u, 8.2f * u)
        // Middle finger hump
        cubicTo(2.4f * u, 6.8f * u, 5.2f * u, 6.8f * u, 5.4f * u, 8.7f * u)
        // Ring finger hump
        cubicTo(6.1f * u, 7.5f * u, 8.7f * u, 7.7f * u, 8.8f * u, 9.5f * u)
        // Pinky finger hump
        cubicTo(9.4f * u, 8.6f * u, 11.7f * u, 9.0f * u, 11.7f * u, 11.0f * u)
        lineTo(11.4f * u, 15.6f * u)
        cubicTo(11.1f * u, 18.8f * u, 9.2f * u, 20.4f * u, 6.4f * u, 20.6f * u)
        lineTo(1.0f * u, 20.6f * u)
        cubicTo(-1.6f * u, 20.4f * u, -3.6f * u, 18.6f * u, -5.0f * u, 16.0f * u)
        // Thumb extending left
        lineTo(-7.2f * u, 12.2f * u)
        cubicTo(-8.2f * u, 10.6f * u, -6.4f * u, 8.9f * u, -4.7f * u, 10.0f * u)
        lineTo(-1.8f * u, 12.0f * u)
        close()
    }

    val shadowDx = (1.0f + 0.35f * safeScale).dp.toPx()
    val shadowDy = (1.4f + 0.45f * safeScale).dp.toPx()

    translate(left = tip.x + shadowDx, top = tip.y + shadowDy) {
        drawPath(path = handPath, color = Color.Black.copy(alpha = 0.42f))
    }

    translate(left = tip.x, top = tip.y) {
        drawPath(path = handPath, color = Color.White)
        drawPath(
            path = handPath,
            color = Color(0xFF101014),
            style = Stroke(width = strokePx, join = StrokeJoin.Round, cap = StrokeCap.Round)
        )
        // Subtle finger crease lines
        val creaseStroke = (0.75f + 0.25f * safeScale).dp.toPx()
        drawLine(Color(0xFF101014), Offset(1.8f * u, 8.5f * u), Offset(1.8f * u, 12.5f * u), strokeWidth = creaseStroke, cap = StrokeCap.Round)
        drawLine(Color(0xFF101014), Offset(5.3f * u, 8.8f * u), Offset(5.3f * u, 12.7f * u), strokeWidth = creaseStroke, cap = StrokeCap.Round)
        drawLine(Color(0xFF101014), Offset(8.7f * u, 9.6f * u), Offset(8.6f * u, 13.0f * u), strokeWidth = creaseStroke, cap = StrokeCap.Round)
    }
}

/**
 * Classic PC vertical I-Beam cursor (`text`) with crisp dual-contrast halo so it stays legible
 * over both dark and white webpage backgrounds. Hotspot is centered at [center].
 */
internal fun DrawScope.drawDesktopTextIBeam(
    center: Offset,
    cursorScale: Float
) {
    val safeScale = cursorScale.coerceIn(0.35f, 2.2f)
    val u = 1.05.dp.toPx() * safeScale
    val halfH = 9.5f * u
    val serifW = 4.2f * u
    val outerStroke = (2.6f + 0.8f * safeScale).dp.toPx()
    val innerStroke = (1.25f + 0.45f * safeScale).dp.toPx()

    fun drawIBeamStrokes(color: Color, strokeWidth: Float) {
        // Vertical stem
        drawLine(color, Offset(center.x, center.y - halfH), Offset(center.x, center.y + halfH), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        // Top serif
        drawLine(color, Offset(center.x - serifW, center.y - halfH), Offset(center.x + serifW, center.y - halfH), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        // Bottom serif
        drawLine(color, Offset(center.x - serifW, center.y + halfH), Offset(center.x + serifW, center.y + halfH), strokeWidth = strokeWidth, cap = StrokeCap.Round)
    }

    // Dark outline casing + crisp white core for universal contrast
    drawIBeamStrokes(Color(0xFF101014), outerStroke)
    drawIBeamStrokes(Color.White, innerStroke)
}

/**
 * Classic 4-way Move Arrows cursor (`move`) centered at [center].
 */
internal fun DrawScope.drawDesktopMoveArrows(
    center: Offset,
    cursorScale: Float
) {
    drawDesktopDoubleArrow(center = center, cursorScale = cursorScale, degrees = 0f)
    drawDesktopDoubleArrow(center = center, cursorScale = cursorScale, degrees = 90f)
}

/**
 * Crisp vector double-headed resize arrow (`ew-resize`, `ns-resize`, `nwse-resize`, `nesw-resize`)
 * rotated by [degrees] and centered at [center].
 */
internal fun DrawScope.drawDesktopDoubleArrow(
    center: Offset,
    cursorScale: Float,
    degrees: Float
) {
    val safeScale = cursorScale.coerceIn(0.35f, 2.2f)
    val u = 1.05.dp.toPx() * safeScale
    val halfLen = 10.5f * u
    val headLen = 4.5f * u
    val headHalfW = 4.2f * u
    val shaftHalfW = 1.35f * u
    val strokePx = (0.95f + 0.40f * safeScale).dp.toPx()

    val arrowPath = Path().apply {
        moveTo(-halfLen, 0f)
        lineTo(-halfLen + headLen, -headHalfW)
        lineTo(-halfLen + headLen, -shaftHalfW)
        lineTo(halfLen - headLen, -shaftHalfW)
        lineTo(halfLen - headLen, -headHalfW)
        lineTo(halfLen, 0f)
        lineTo(halfLen - headLen, headHalfW)
        lineTo(halfLen - headLen, shaftHalfW)
        lineTo(-halfLen + headLen, shaftHalfW)
        lineTo(-halfLen + headLen, headHalfW)
        close()
    }

    rotate(degrees = degrees, pivot = center) {
        translate(left = center.x + 0.8.dp.toPx(), top = center.y + 1.0.dp.toPx()) {
            drawPath(path = arrowPath, color = Color.Black.copy(alpha = 0.40f))
        }
        translate(left = center.x, top = center.y) {
            drawPath(path = arrowPath, color = Color.White)
            drawPath(
                path = arrowPath,
                color = Color(0xFF101014),
                style = Stroke(width = strokePx, join = StrokeJoin.Round)
            )
        }
    }
}

/**
 * Mode 3 (PC Mode – Virtual Touchpad): Floating, Repositionable Laptop-Style Virtual Touchpad Panel.
 * - Draggable smoothly by its top header bar (clamped strictly inside viewport bounds across rotation).
 * - Dedicated **Minimize (`—`)** button collapsing to a compact movable restore chip AND **Close (`×`)** button.
 * - Full multi-gesture touchpad surface governed live by [touchpadSettings]:
 *   1-finger move, tap-to-click, double-tap, 2-finger tap right-click, 2-finger vertical & horizontal
 *   scroll (respecting natural scrolling), double-tap-and-hold drag & drop, and 2-finger pinch zoom.
 * - Strictly consumes all panel touches so the webpage never scrolls underneath while using the touchpad.
 * - Dedicated Left-Click, Drag-Lock, Middle-Click & Right-Click controls + tactile scroll strip.
 */
@Composable
fun VirtualTrackpadWidget(
    cursorEngine: CursorEngineController,
    containerWidthPx: Float,
    containerHeightPx: Float,
    onOpenContextMenu: () -> Unit,
    onMinimizeToNormal: () -> Unit,
    touchpadSettings: TouchpadSettings = TouchpadSettings(),
    isMinimized: Boolean = false,
    onMinimize: () -> Unit = {},
    onRestore: () -> Unit = {},
    onPinchZoom: (Float) -> Unit = { cursorEngine.triggerPinchZoom(it) },
    onBeforeVirtualClick: () -> Boolean = { true },
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val latestOnOpenContextMenu by rememberUpdatedState(onOpenContextMenu)
    val latestOnPinchZoom by rememberUpdatedState(onPinchZoom)
    val latestOnBeforeVirtualClick by rememberUpdatedState(onBeforeVirtualClick)
    val latestSettings by rememberUpdatedState(touchpadSettings)

    val widgetWidthDp = 282.dp
    val widgetHeightDp = 198.dp
    val widgetWidthPx = with(density) { widgetWidthDp.toPx() }
    val widgetHeightPx = with(density) { widgetHeightDp.toPx() }
    val marginPx = with(density) { 12.dp.toPx() }

    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    val maxLeftDrag = -(containerWidthPx - widgetWidthPx - marginPx * 2f).coerceAtLeast(0f)
    val maxUpDrag = -(containerHeightPx - widgetHeightPx - marginPx * 2f).coerceAtLeast(0f)
    val clampedOffset = Offset(
        x = dragOffset.x.coerceIn(maxLeftDrag, 0f),
        y = dragOffset.y.coerceIn(maxUpDrag, 0f)
    )

    // Keep drag offset cleanly clamped after screen rotation / multi-window resize
    LaunchedEffect(maxLeftDrag, maxUpDrag) {
        dragOffset = Offset(
            x = dragOffset.x.coerceIn(maxLeftDrag, 0f),
            y = dragOffset.y.coerceIn(maxUpDrag, 0f)
        )
    }

    val classicRecognizer = remember(cursorEngine) {
        TouchpadGestureRecognizer(
            callbacks = object : TouchpadGestureCallbacks {
                override fun onMoveCursor(rawDelta: Offset, dtMs: Long) {
                    cursorEngine.moveByRawDelta(rawDelta, dtMs)
                }

                override fun onLeftClick() {
                    if (!latestOnBeforeVirtualClick()) return
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    cursorEngine.triggerLeftClick()
                }

                override fun onDoubleClick() {
                    if (!latestOnBeforeVirtualClick()) return
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cursorEngine.triggerDoubleClick()
                }

                override fun onRightClick() {
                    if (!latestOnBeforeVirtualClick()) return
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cursorEngine.triggerRightClick(latestOnOpenContextMenu)
                }

                override fun onDragStart() {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cursorEngine.beginDrag()
                }

                override fun onDragEnd() {
                    cursorEngine.endDrag()
                }

                override fun onTwoFingerScroll(deltaX: Float, deltaY: Float) {
                    cursorEngine.scrollContinuous(deltaX, deltaY)
                }

                override fun onTwoFingerScrollEnd() {
                    cursorEngine.endContinuousScroll()
                }

                override fun onPinchZoom(scaleFactor: Float) {
                    latestOnPinchZoom(scaleFactor)
                }
            },
            initialSettings = touchpadSettings
        )
    }

    LaunchedEffect(touchpadSettings) {
        classicRecognizer.updateSettings(touchpadSettings)
    }

    DisposableEffect(classicRecognizer, cursorEngine) {
        onDispose {
            classicRecognizer.reset()
            cursorEngine.updateVirtualTouchpadBounds(null)
        }
    }

    // Compact Minimized Restore Pill (1-tap restore without leaving Virtual Touchpad mode)
    if (isMinimized) {
        CompositionLocalProvider(LocalCursorUiLayer provides CursorUiLayer.FLOATING_TOOL) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .zIndex(99900f)
                    .padding(end = 14.dp, bottom = 58.dp),
                contentAlignment = Alignment.BottomEnd
            ) {
                Surface(
                    onClick = onRestore,
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xEC161924),
                    border = BorderStroke(1.dp, Win12AccentBlue.copy(alpha = 0.65f)),
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            val p = coords.positionInRoot()
                            cursorEngine.updateVirtualTouchpadBounds(
                                Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                            )
                        }
                        .testTag("pc_mode_trackpad_minimized_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TouchApp,
                            contentDescription = "Restore Virtual Touchpad",
                            tint = Win12AccentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Touchpad",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = Color.White
                        )
                    }
                }
            }
        }
        return
    }

    CompositionLocalProvider(LocalCursorUiLayer provides CursorUiLayer.FLOATING_TOOL) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(99900f)
            .padding(end = 12.dp, bottom = 12.dp),
        contentAlignment = Alignment.BottomEnd
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xCC16151D),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
            shadowElevation = 16.dp,
            modifier = Modifier
                .offset { IntOffset(clampedOffset.x.roundToInt(), clampedOffset.y.roundToInt()) }
                .size(width = widgetWidthDp, height = widgetHeightDp)
                .onGloballyPositioned { coords ->
                    val p = coords.positionInRoot()
                    cursorEngine.updateVirtualTouchpadBounds(
                        Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                    )
                }
                .testTag("pc_mode_trackpad_widget")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xDE1B2030),
                                Color(0xDC141722),
                                Color(0xE20F121B)
                            )
                        )
                    )
            ) {
                // Draggable Top Header Bar with Minimize (—) and Close (×)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .background(Color(0xEB1F2638))
                        .pcCursorZone(PcCursorType.MOVE)
                        .pointerInput(maxLeftDrag, maxUpDrag) {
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
                            contentDescription = "Drag virtual touchpad",
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (cursorEngine.isDragging) "Touchpad • DRAGGING" else "Virtual Touchpad",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (cursorEngine.isDragging) UbuntuOrange else Color.White.copy(alpha = 0.92f)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable(onClick = onMinimize)
                                .testTag("pc_mode_trackpad_minimize_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Remove,
                                contentDescription = "Minimize virtual touchpad",
                                tint = Color.White.copy(alpha = 0.84f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable(onClick = onMinimizeToNormal)
                                .testTag("pc_mode_trackpad_close_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close virtual touchpad",
                                tint = Color.White.copy(alpha = 0.84f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }

                // Glassmorphic Touchpad Area + Right-Edge Vertical Scroll Strip
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Main Multi-Gesture Touchpad Surface
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = if (cursorEngine.isDragging) 0.14f else 0.08f),
                                        Color.White.copy(alpha = 0.03f)
                                    )
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = if (cursorEngine.isDragging) {
                                    UbuntuOrange.copy(alpha = 0.75f)
                                } else {
                                    Color.White.copy(alpha = 0.16f)
                                },
                                shape = RoundedCornerShape(11.dp)
                            )
                            .pointerInput(classicRecognizer) {
                                awaitEachGesture {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        event.changes.forEach { it.consume() }
                                        val pressed = event.changes
                                            .filter { it.pressed }
                                            .map { TouchPointSample(it.id.value, it.position) }
                                        classicRecognizer.onFrame(pressed, SystemClock.uptimeMillis())
                                        if (pressed.isEmpty()) break
                                    }
                                }
                            }
                            .testTag("pc_mode_trackpad_surface"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (cursorEngine.isDragging) {
                                "Dragging • Release to drop"
                            } else {
                                "Slide • Tap • 2F Scroll • Hold"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = if (cursorEngine.isDragging) {
                                Color(0xFFFFD8C8)
                            } else {
                                Color.White.copy(alpha = 0.44f)
                            }
                        )
                    }

                    // Tactile Vertical Scroll Strip on Right Edge (drag smoothly OR tap top/bottom)
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                            .pointerInput(cursorEngine) {
                                awaitEachGesture {
                                    val firstEvent = awaitPointerEvent(PointerEventPass.Main)
                                    val down = firstEvent.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
                                    down.consume()
                                    val startY = down.position.y
                                    var lastY = startY
                                    var totalMoved = 0f
                                    var didContinuousScroll = false

                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Main)
                                        val change = ev.changes.firstOrNull { it.id == down.id }
                                            ?: ev.changes.firstOrNull()
                                        if (change == null || !change.pressed) {
                                            change?.consume()
                                            break
                                        }
                                        change.consume()
                                        val dy = change.position.y - lastY
                                        lastY = change.position.y
                                        if (abs(dy) > 0.2f) {
                                            totalMoved += abs(dy)
                                            didContinuousScroll = true
                                            val scrollSign = if (latestSettings.naturalScrolling) 1f else -1f
                                            cursorEngine.scrollContinuous(0f, dy * 1.45f * scrollSign)
                                        }
                                    }

                                    if (didContinuousScroll) {
                                        cursorEngine.endContinuousScroll()
                                    }
                                    if (totalMoved < 8f) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (startY < size.height / 2f) {
                                            cursorEngine.scrollWheel(4.5f)
                                        } else {
                                            cursorEngine.scrollWheel(-4.5f)
                                        }
                                    }
                                }
                            }
                            .testTag("pc_mode_scroll_strip"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "Scroll up",
                                tint = Color.White.copy(alpha = 0.80f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("pc_mode_scroll_up")
                            )
                            // Tactile scroll ridge lines
                            Column(
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                repeat(4) {
                                    Box(
                                        modifier = Modifier
                                            .width(14.dp)
                                            .height(1.5.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.28f))
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Scroll down",
                                tint = Color.White.copy(alpha = 0.80f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("pc_mode_scroll_down")
                            )
                        }
                    }
                }

                // Dedicated Tactile Left-Click, Drag-Lock, Middle-Click & Right-Click Buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(35.dp)
                        .padding(start = 7.dp, end = 7.dp, bottom = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Left-Click Button
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            cursorEngine.triggerLeftClick()
                        },
                        shape = RoundedCornerShape(9.dp),
                        color = Color.White.copy(alpha = 0.13f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier
                            .weight(1.15f)
                            .fillMaxHeight()
                            .testTag("pc_mode_left_click")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (cursorEngine.isDragging) "Drop" else "Left",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Color.White.copy(alpha = 0.96f)
                            )
                        }
                    }

                    // One-Hand Drag-Lock Toggle (paint / drag layers effortlessly)
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            cursorEngine.toggleDragLock()
                        },
                        shape = RoundedCornerShape(9.dp),
                        color = if (cursorEngine.isDragLocked) {
                            UbuntuOrange.copy(alpha = 0.40f)
                        } else {
                            Color.White.copy(alpha = 0.09f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (cursorEngine.isDragLocked) UbuntuOrange else Color.White.copy(alpha = 0.18f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("pc_mode_drag_lock")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (cursorEngine.isDragLocked) "Hold ON" else "DragLock",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (cursorEngine.isDragLocked) Color(0xFFFFE0B2) else Color.White.copy(alpha = 0.88f)
                            )
                        }
                    }

                    // Middle-Click Button
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            cursorEngine.triggerMiddleClick()
                        },
                        shape = RoundedCornerShape(9.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier
                            .width(34.dp)
                            .fillMaxHeight()
                            .testTag("pc_mode_middle_click")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "M",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color.White.copy(alpha = 0.86f)
                            )
                        }
                    }

                    // Right-Click Button
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            cursorEngine.triggerRightClick(onOpenContextMenu)
                        },
                        shape = RoundedCornerShape(9.dp),
                        color = UbuntuOrange.copy(alpha = 0.26f),
                        border = BorderStroke(1.dp, UbuntuOrange.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("pc_mode_right_click")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Right",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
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
}

/**
 * Sleek Ubuntu / Xfce style custom Context Menu opened on Right-Click.
 * Smartly measures its own rendered size and clamps inside screen bounds so it NEVER overflows off-screen.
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
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onOpenNewTab: () -> Unit,
    onInspect: () -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val menuWidthDp = 204.dp
    val defaultWidthPx = with(density) { menuWidthDp.toPx() }.roundToInt()
    val defaultHeightPx = with(density) { 276.dp.toPx() }.roundToInt()
    var measuredWidthPx by remember { mutableIntStateOf(defaultWidthPx) }
    var measuredHeightPx by remember { mutableIntStateOf(defaultHeightPx) }

    val marginPx = with(density) { 8.dp.toPx() }
    val topSafePx = with(density) { 34.dp.toPx() }

    val maxX = (containerWidthPx - measuredWidthPx - marginPx).coerceAtLeast(marginPx)
    val maxY = (containerHeightPx - measuredHeightPx - marginPx).coerceAtLeast(topSafePx)

    // Flip smartly to the left or above cursor if near right/bottom screen edges
    val preferredX = if (cursorPosPx.x + measuredWidthPx + marginPx > containerWidthPx) {
        cursorPosPx.x - measuredWidthPx
    } else {
        cursorPosPx.x
    }
    val preferredY = if (cursorPosPx.y + measuredHeightPx + marginPx > containerHeightPx) {
        cursorPosPx.y - measuredHeightPx
    } else {
        cursorPosPx.y
    }

    val xOffset = preferredX.coerceIn(marginPx, maxX)
    val yOffset = preferredY.coerceIn(topSafePx, maxY)

    CompositionLocalProvider(LocalCursorUiLayer provides CursorUiLayer.CONTEXT_MENU) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(99950f)
            .clickable(onClick = onDismiss)
            .testTag("pc_mode_context_menu_backdrop")
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xF61C1C23),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
            shadowElevation = 18.dp,
            modifier = Modifier
                .offset { IntOffset(xOffset.roundToInt(), yOffset.roundToInt()) }
                .width(menuWidthDp)
                .onSizeChanged { sz ->
                    if (sz.width > 0) measuredWidthPx = sz.width
                    if (sz.height > 0) measuredHeightPx = sz.height
                }
                .clickable(enabled = false) {}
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
                    onCopy()
                }
                PcContextMenuItem(Icons.Default.ContentPaste, "Paste", enabled = true) {
                    onDismiss()
                    onPaste()
                }
                PcContextMenuItem(Icons.Default.OpenInNew, "New Tab", enabled = true) {
                    onDismiss()
                    onOpenNewTab()
                }
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                PcContextMenuItem(Icons.Default.Terminal, "Inspect Element", enabled = true) {
                    onDismiss()
                    onInspect()
                }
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
            .padding(horizontal = 5.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (enabled) {
                    Modifier.pcCursorHoverHighlight(Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                } else {
                    Modifier
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 8.dp),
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
