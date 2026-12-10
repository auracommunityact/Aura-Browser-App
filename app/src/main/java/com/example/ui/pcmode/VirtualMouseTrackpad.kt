package com.example.ui.pcmode

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Rect as AndroidRect
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.settings.TouchpadSettings
import com.example.ui.theme.JetBrainsMonoFamily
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

private tailrec fun Context.findTouchpadHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findTouchpadHostActivity()
    else -> null
}

/**
 * Mode 3 — **PC Mode – Full-Screen Virtual Touchpad** for VEYRA Browser.
 *
 * Design & Architectural Guarantees:
 * - Occupies **100% of the available screen** with an opaque matte precision-glass laptop trackpad
 *   surface, temporarily hiding the browser interface and webpage behind it WITHOUT closing,
 *   refreshing, detaching, or unloading the live GeckoView session (scroll position, DOM state,
 *   and tabs remain 100% preserved).
 * - Supports **both portrait and landscape** orientations seamlessly while active, restoring the
 *   previous PC Mode orientation immediately upon exit.
 * - Prevents accidental Android edge-navigation gestures where technically permitted via immersive
 *   transient system bars + Android 10+ `setSystemGestureExclusionRects` along vertical edges.
 * - Full multi-gesture laptop trackpad surface governed live by [touchpadSettings]:
 *   1-finger move, single tap (left click), double tap (double click), 2-finger tap (right click),
 *   2-finger vertical & horizontal scroll (respecting natural scrolling), double-tap-and-hold
 *   drag & drop, and 2-finger pinch zoom (`Ctrl+Wheel`).
 * - Provides a small **Exit Touchpad** control and optional **Left Click / Right Click** mechanical
 *   buttons toggleable anytime.
 * - Displays the minimal, high-contrast simulated browser cursor above the trackpad via
 *   [VirtualMouseCursorOverlay] (strictly distinct from Android's native OS mouse pointer).
 */
@Composable
fun FullScreenVirtualTouchpadOverlay(
    cursorEngine: CursorEngineController,
    touchpadSettings: TouchpadSettings,
    onUpdateTouchpadSettings: (TouchpadSettings) -> Unit,
    onExitTouchpad: () -> Unit,
    onPinchZoom: (Float) -> Unit = { cursorEngine.triggerPinchZoom(it) },
    onBeforeVirtualClick: () -> Boolean = { true },
    onPhysicalMouseObserved: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hostActivity = remember(context) { context.findTouchpadHostActivity() }
    val rootView = LocalView.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val latestOnPinchZoom by rememberUpdatedState(onPinchZoom)
    val latestOnBeforeVirtualClick by rememberUpdatedState(onBeforeVirtualClick)
    val latestOnPhysicalMouseObserved by rememberUpdatedState(onPhysicalMouseObserved)
    val latestOnExitTouchpad by rememberUpdatedState(onExitTouchpad)

    var activeFeedbackLabel by remember { mutableStateOf<String?>(null) }

    // Hardware / 3-button back exits Full-Screen Virtual Touchpad cleanly without navigating webpage
    BackHandler {
        latestOnExitTouchpad()
    }

    // Unlock both Portrait & Landscape orientations while Full-Screen Touchpad is active,
    // keep immersive system bars hidden, and restore exact previous orientation on exit.
    DisposableEffect(hostActivity, rootView) {
        val liveActivity = PcModeActivationManager.findValidHostActivity(context) ?: hostActivity
        val caps = PcModeActivationManager.inspectCapabilities(liveActivity, context)
        val previousOrientation = runCatching { liveActivity?.requestedOrientation }.getOrNull()
        if (liveActivity != null && !liveActivity.isFinishing && !liveActivity.isDestroyed) {
            PcModeActivationManager.applySystemWindowState(
                activity = liveActivity,
                pcModeEnabled = true,
                fullScreenTouchpadActive = true,
                capabilities = caps
            )
        }
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && rootView.isAttachedToWindow) {
                runCatching { rootView.systemGestureExclusionRects = emptyList() }.onFailure { err ->
                    PcModeCrashLogger.logWarning(
                        phase = "touchpad_clear_gesture_exclusion",
                        message = "Failed clearing systemGestureExclusionRects on touchpad exit",
                        throwable = err
                    )
                }
            }
            val restoreActivity = PcModeActivationManager.findValidHostActivity(context)
            if (restoreActivity != null && previousOrientation != null &&
                PcModeActivationManager.inspectCapabilities(restoreActivity, context).canRequestOrientationLock
            ) {
                runCatching {
                    restoreActivity.requestedOrientation = previousOrientation
                }.onFailure { err ->
                    PcModeCrashLogger.logWarning(
                        phase = "touchpad_restore_orientation",
                        message = "Failed restoring orientation after touchpad exit",
                        throwable = err
                    )
                }
            }
        }
    }

    val recognizer = remember(cursorEngine) {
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
                    cursorEngine.triggerRightClick(onOpenContextMenu = {})
                }

                override fun onDragStart() {
                    activeFeedbackLabel = "DRAGGING"
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cursorEngine.beginDrag()
                }

                override fun onDragEnd() {
                    activeFeedbackLabel = null
                    cursorEngine.endDrag()
                }

                override fun onTwoFingerScroll(deltaX: Float, deltaY: Float) {
                    activeFeedbackLabel = "SCROLLING"
                    cursorEngine.scrollContinuous(deltaX, deltaY)
                }

                override fun onTwoFingerScrollEnd() {
                    activeFeedbackLabel = null
                    cursorEngine.endContinuousScroll()
                }

                override fun onPinchZoom(scaleFactor: Float) {
                    activeFeedbackLabel = "ZOOMING"
                    latestOnPinchZoom(scaleFactor)
                }
            },
            initialSettings = touchpadSettings
        )
    }

    LaunchedEffect(touchpadSettings) {
        recognizer.updateSettings(touchpadSettings)
    }

    DisposableEffect(recognizer, cursorEngine) {
        onDispose {
            recognizer.reset()
            cursorEngine.cancelDrag()
            cursorEngine.endContinuousScroll()
        }
    }

    val edgeStripWidthPx = with(density) { 40.dp.toPx() }.roundToInt()
    val maxAndroidEdgeExclusionHeightPx = with(density) { 200.dp.toPx() }.roundToInt()
    var lastExclusionW by remember { mutableIntStateOf(-1) }
    var lastExclusionH by remember { mutableIntStateOf(-1) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .zIndex(99990f)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF131722),
                        Color(0xFF0C0F16),
                        Color(0xFF07090E)
                    )
                )
            )
            .onGloballyPositioned { coords ->
                if (!coords.isAttached) return@onGloballyPositioned
                // Prevent accidental Android edge-back gestures within Android's permitted 200dp edge cap
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && rootView.isAttachedToWindow) {
                    val w = coords.size.width
                    val h = coords.size.height
                    if (w >= 8 && h >= 8 && (w != lastExclusionW || h != lastExclusionH)) {
                        lastExclusionW = w
                        lastExclusionH = h
                        val exclH = minOf(h, maxAndroidEdgeExclusionHeightPx).coerceAtLeast(1)
                        val topY = ((h - exclH) / 2).coerceIn(0, h - 1)
                        val bottomY = (topY + exclH).coerceIn(topY + 1, h)
                        val leftRight = edgeStripWidthPx.coerceIn(1, (w / 4).coerceAtLeast(1))
                        val rightLeft = (w - edgeStripWidthPx).coerceIn((w * 3 / 4).coerceAtMost(w - 1), w - 1)
                        val rects = buildList {
                            if (leftRight > 0 && bottomY > topY) {
                                add(AndroidRect(0, topY, leftRight, bottomY))
                            }
                            if (w > rightLeft && bottomY > topY) {
                                add(AndroidRect(rightLeft, topY, w, bottomY))
                            }
                        }
                        if (rects.isNotEmpty()) {
                            runCatching {
                                rootView.systemGestureExclusionRects = rects
                            }.onFailure { err ->
                                PcModeCrashLogger.logWarning(
                                    phase = "touchpad_gesture_exclusion",
                                    message = "Failed setting systemGestureExclusionRects for w=$w h=$h",
                                    throwable = err
                                )
                            }
                        }
                    }
                }
            }
            .testTag("pc_mode_fullscreen_touchpad_root")
    ) {
        val isPortrait = maxHeight >= maxWidth
        val isDragging = cursorEngine.isDragging

        // 1. FULL-BLEED PRECISION-GLASS TOUCHPAD GESTURE SURFACE (100% of available screen)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    // Subtle precision matte trackpad micro-dot surface texture
                    val stepPx = 28.dp.toPx()
                    val dotRadius = 0.85.dp.toPx()
                    val dotColor = Color.White.copy(alpha = 0.045f)
                    var y = stepPx
                    while (y < size.height) {
                        var x = stepPx
                        while (x < size.width) {
                            drawCircle(
                                color = dotColor,
                                radius = dotRadius,
                                center = Offset(x, y)
                            )
                            x += stepPx
                        }
                        y += stepPx
                    }

                    // Hairline etched glass inset frame
                    val inset = 10.dp.toPx()
                    val frameColor = if (isDragging) {
                        UbuntuOrange.copy(alpha = 0.42f)
                    } else {
                        Color.White.copy(alpha = 0.08f)
                    }
                    drawRoundRect(
                        color = frameColor,
                        topLeft = Offset(inset, inset),
                        size = Size(
                            (size.width - inset * 2f).coerceAtLeast(1f),
                            (size.height - inset * 2f).coerceAtLeast(1f)
                        ),
                        cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
                .pointerInput(recognizer) {
                    awaitEachGesture {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (SyntheticPointerDispatch.isActive) continue

                            // Never hijack real physical USB/Bluetooth mouse events
                            if (event.changes.any { it.type == PointerType.Mouse }) {
                                latestOnPhysicalMouseObserved(SystemClock.uptimeMillis())
                                continue
                            }

                            event.changes.forEach { it.consume() }
                            val pressed = event.changes
                                .filter { it.pressed && it.type == PointerType.Touch }
                                .map { TouchPointSample(it.id.value, it.position) }
                            recognizer.onFrame(pressed, SystemClock.uptimeMillis())
                            if (pressed.isEmpty()) {
                                if (!cursorEngine.isDragging) {
                                    activeFeedbackLabel = null
                                }
                                break
                            }
                        }
                    }
                }
                .testTag("pc_mode_fullscreen_touchpad_surface")
        )

        // 2. MINIMAL TOP SAFE-AREA HEADER: Subtle Trackpad Label + Small Exit Touchpad Control
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White.copy(alpha = 0.05f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TouchApp,
                            contentDescription = null,
                            tint = Win12AccentBlue.copy(alpha = 0.85f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "VEYRA Touchpad",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }

                // Live compact gesture indicator pill (shown only during Drag / Scroll / Zoom)
                val statusText = when {
                    isDragging -> "DRAGGING"
                    activeFeedbackLabel != null -> activeFeedbackLabel
                    else -> null
                }
                AnimatedVisibility(
                    visible = statusText != null,
                    enter = fadeIn(tween(120)),
                    exit = fadeOut(tween(160))
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isDragging) UbuntuOrange.copy(alpha = 0.24f) else Win12AccentBlue.copy(alpha = 0.18f),
                        border = BorderStroke(
                            1.dp,
                            if (isDragging) UbuntuOrange.copy(alpha = 0.65f) else Win12AccentBlue.copy(alpha = 0.50f)
                        )
                    ) {
                        Text(
                            text = statusText.orEmpty(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JetBrainsMonoFamily
                            ),
                            color = if (isDragging) Color(0xFFFFD8C8) else Win12AccentBlue,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Compact optional click-buttons visibility toggle
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onUpdateTouchpadSettings(
                            touchpadSettings.copy(showClickButtons = !touchpadSettings.showClickButtons)
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (touchpadSettings.showClickButtons) {
                        Win12AccentBlue.copy(alpha = 0.16f)
                    } else {
                        Color.White.copy(alpha = 0.05f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (touchpadSettings.showClickButtons) {
                            Win12AccentBlue.copy(alpha = 0.45f)
                        } else {
                            Color.White.copy(alpha = 0.12f)
                        }
                    ),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("pc_mode_fullscreen_touchpad_buttons_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mouse,
                            contentDescription = if (touchpadSettings.showClickButtons) {
                                "Hide left and right click buttons"
                            } else {
                                "Show left and right click buttons"
                            },
                            tint = if (touchpadSettings.showClickButtons) Win12AccentBlue else Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(14.dp)
                        )
                        if (!isPortrait) {
                            Text(
                                text = "Buttons",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = if (touchpadSettings.showClickButtons) Color.White else Color.White.copy(alpha = 0.65f)
                            )
                        }
                    }
                }

                // Small, clearly visible Exit Touchpad control
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExitTouchpad()
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF1A202E),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pc_mode_fullscreen_touchpad_exit_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Exit Touchpad",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Exit Touchpad",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White
                        )
                    }
                }
            }
        }

        // 3. QUIET CENTER GESTURE HINT (ultra-subtle watermark, zero visual clutter)
        Text(
            text = if (isDragging) {
                "Dragging • Lift finger to drop"
            } else {
                "1F Move & Tap  •  2F Scroll, Tap (Right-Click) & Pinch Zoom  •  Double-Tap & Hold to Drag"
            },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (isDragging) UbuntuOrange.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.22f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(
                    bottom = if (touchpadSettings.showClickButtons) {
                        if (isPortrait) 86.dp else 72.dp
                    } else {
                        18.dp
                    },
                    start = 20.dp,
                    end = 20.dp
                )
        )

        // 4. OPTIONAL LAPTOP-STYLE MECHANICAL LEFT-CLICK & RIGHT-CLICK BUTTONS
        if (touchpadSettings.showClickButtons) {
            val buttonHeight = if (isPortrait) 62.dp else 52.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(buttonHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF141824))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .testTag("pc_mode_fullscreen_touchpad_click_bar"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Click Zone
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable {
                            if (latestOnBeforeVirtualClick()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                cursorEngine.triggerLeftClick()
                            }
                        }
                        .testTag("pc_mode_fullscreen_touchpad_left_click"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isDragging) "Drop (Left Click)" else "Left Click",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White.copy(alpha = 0.86f)
                    )
                }

                // Hairline Mechanical Split Divider
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight(0.62f)
                        .background(Color.White.copy(alpha = 0.14f))
                )

                // Right Click Zone
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable {
                            if (latestOnBeforeVirtualClick()) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                cursorEngine.triggerRightClick(onOpenContextMenu = {})
                            }
                        }
                        .testTag("pc_mode_fullscreen_touchpad_right_click"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Right Click",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White.copy(alpha = 0.86f)
                    )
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
