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
 * VEYRA PC MODE 2.0 — **Transparent Full-Screen Smart Touchpad**.
 *
 * Strict UI & Architectural Guarantees:
 * - Occupies **100% of the available screen** with a **fully transparent** gesture input surface
 *   (no black, blurred, tinted, or opaque background).
 * - The live browser webpage remains **100% visible, live, and interactive** underneath without
 *   unloading, reloading, recreating, or refreshing GeckoView (URL, tabs, scroll position,
 *   history, session, and authentication state are completely preserved).
 * - Displays **ZERO** Left Click buttons, **ZERO** Right Click buttons, **ZERO** Exit Touchpad
 *   buttons, **ZERO** floating touchpad panels, and **ZERO** decorative overlays — the ONLY
 *   visible pointer is the desktop mouse cursor rendered by [VirtualMouseCursorOverlay].
 * - Translates all finger gestures directly into native browser pointer/mouse/touch events via
 *   [TouchpadGestureRecognizer] + [CursorEngineController] + [PcModeInputEngine]:
 *   - 1-finger move -> move mouse cursor (1:1 exact visual coordinates)
 *   - Single tap -> trusted Left Click
 *   - Two-finger tap -> trusted Right Click
 *   - Two-finger vertical/horizontal movement -> smooth scrolling (hold briefly for Precision Scroll)
 *   - Double tap -> Double Click; Double tap + hold + move -> Drag & drop / text drag
 *   - Long press -> Native browser text selection (selection handles + native Copy/Paste/Select All)
 *     or native context menu
 *   - Pinch in/out -> Zoom webpage
 *   - Invisible Exit -> Android system Back gesture/button OR configurable 3-finger hold gesture.
 */
@Composable
fun FullScreenVirtualTouchpadOverlay(
    cursorEngine: CursorEngineController,
    touchpadSettings: TouchpadSettings,
    onUpdateTouchpadSettings: (TouchpadSettings) -> Unit = {},
    onExitTouchpad: () -> Unit,
    onPinchZoom: (Float) -> Unit = { cursorEngine.triggerPinchZoom(it) },
    onBeforeVirtualClick: () -> Boolean = { true },
    onPhysicalMouseObserved: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hostActivity = remember(context) { PcModeActivationManager.findValidHostActivity(context) }
    val rootView = LocalView.current
    val haptic = LocalHapticFeedback.current

    val latestOnPinchZoom by rememberUpdatedState(onPinchZoom)
    val latestOnBeforeVirtualClick by rememberUpdatedState(onBeforeVirtualClick)
    val latestOnPhysicalMouseObserved by rememberUpdatedState(onPhysicalMouseObserved)
    val latestOnExitTouchpad by rememberUpdatedState(onExitTouchpad)

    // Invisible Exit #1: Android system Back gesture / Back button exits touchpad mode cleanly
    // without unloading the webpage or navigating browser history accidentally.
    BackHandler {
        latestOnExitTouchpad()
    }

    // Support both Portrait & Landscape orientations smoothly while active, keeping immersive bars
    // clean and restoring the previous orientation on exit without Activity recreation.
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
        // Keep Android edge-back gestures clear so users can always exit via system Back gesture
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && rootView.isAttachedToWindow) {
            runCatching { rootView.systemGestureExclusionRects = emptyList() }
        }
        onDispose {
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

                override fun onLongPressSelect() {
                    if (!latestOnBeforeVirtualClick()) return
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cursorEngine.triggerLongPressSelect()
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

                override fun onThreeFingerHoldExit() {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    latestOnExitTouchpad()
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

    // 100% transparent full-screen gesture surface — live webpage stays completely visible underneath.
    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(99990f)
            .testTag("pc_mode_fullscreen_touchpad_root")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(recognizer) {
                    awaitEachGesture {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            // Allow synthetic native dispatches to reach the live GeckoView/chrome beneath
                            if (SyntheticPointerDispatch.isActive) continue

                            // Never intercept real physical USB/Bluetooth mouse events
                            if (event.changes.any { it.type == PointerType.Mouse }) {
                                latestOnPhysicalMouseObserved(SystemClock.uptimeMillis())
                                continue
                            }

                            val touchChanges = event.changes.filter { it.type == PointerType.Touch }
                            if (touchChanges.isEmpty()) continue

                            // Consume raw touch to prevent duplicate browser touch delivery
                            touchChanges.forEach { it.consume() }
                            val pressed = touchChanges
                                .filter { it.pressed }
                                .map { TouchPointSample(it.id.value, it.position) }
                            recognizer.onFrame(pressed, SystemClock.uptimeMillis())
                            if (pressed.isEmpty()) {
                                break
                            }
                        }
                    }
                }
                .testTag("pc_mode_fullscreen_touchpad_surface")
        )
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
