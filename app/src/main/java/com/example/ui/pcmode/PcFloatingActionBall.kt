package com.example.ui.pcmode

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardCommandKey
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.designsystem.VeyraLogoMark
import com.example.settings.PcPointerMode
import com.example.ui.theme.VeyraSuccessGreen
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class FloatingBallCorner {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT
}

/**
 * Pure corner-snapping and inward floating-menu positioning math for the Veyra Floating Action Ball.
 */
object FloatingBallSnapMath {

    fun computeNearestCorner(
        ballCenterX: Float,
        ballCenterY: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): FloatingBallCorner {
        val isLeft = ballCenterX <= viewportWidth * 0.5f
        val isTop = ballCenterY <= viewportHeight * 0.5f
        return when {
            isTop && isLeft -> FloatingBallCorner.TOP_LEFT
            isTop && !isLeft -> FloatingBallCorner.TOP_RIGHT
            !isTop && isLeft -> FloatingBallCorner.BOTTOM_LEFT
            else -> FloatingBallCorner.BOTTOM_RIGHT
        }
    }

    fun computeCornerPosition(
        corner: FloatingBallCorner,
        viewportWidth: Float,
        viewportHeight: Float,
        ballSizePx: Float,
        marginPx: Float
    ): Offset {
        val maxX = (viewportWidth - ballSizePx - marginPx).coerceAtLeast(marginPx)
        val maxY = (viewportHeight - ballSizePx - marginPx).coerceAtLeast(marginPx)
        return when (corner) {
            FloatingBallCorner.TOP_LEFT -> Offset(marginPx, marginPx)
            FloatingBallCorner.TOP_RIGHT -> Offset(maxX, marginPx)
            FloatingBallCorner.BOTTOM_LEFT -> Offset(marginPx, maxY)
            FloatingBallCorner.BOTTOM_RIGHT -> Offset(maxX, maxY)
        }
    }

    /**
     * Positions the floating menu cleanly INWARD right next to the snapped corner ball so it
     * NEVER overflows off-screen regardless of which corner the ball occupies.
     */
    fun computeInwardMenuPosition(
        corner: FloatingBallCorner,
        ballTopLeft: Offset,
        ballSizePx: Float,
        menuWidthPx: Float,
        menuHeightPx: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        gapPx: Float,
        safeMarginPx: Float
    ): Offset {
        val rawX = when (corner) {
            FloatingBallCorner.TOP_LEFT, FloatingBallCorner.BOTTOM_LEFT -> ballTopLeft.x
            FloatingBallCorner.TOP_RIGHT, FloatingBallCorner.BOTTOM_RIGHT ->
                ballTopLeft.x + ballSizePx - menuWidthPx
        }
        val rawY = when (corner) {
            FloatingBallCorner.TOP_LEFT, FloatingBallCorner.TOP_RIGHT ->
                ballTopLeft.y + ballSizePx + gapPx
            FloatingBallCorner.BOTTOM_LEFT, FloatingBallCorner.BOTTOM_RIGHT ->
                ballTopLeft.y - menuHeightPx - gapPx
        }
        val maxX = (viewportWidth - menuWidthPx - safeMarginPx).coerceAtLeast(safeMarginPx)
        val maxY = (viewportHeight - menuHeightPx - safeMarginPx).coerceAtLeast(safeMarginPx)
        return Offset(
            x = rawX.coerceIn(safeMarginPx, maxX),
            y = rawY.coerceIn(safeMarginPx, maxY)
        )
    }
}

/**
 * Direct-finger-touch-only tap modifier.
 * Strictly accepts ONLY real physical finger touch events (`!SyntheticPointerDispatch.isActive &&
 * PointerType.Touch`) and completely ignores all synthetic virtual PC arrow pointer events.
 */
@Composable
private fun Modifier.directFingerTouchOnlyTap(
    onTap: () -> Unit
): Modifier {
    val latestOnTap by rememberUpdatedState(onTap)
    val slopPx = with(LocalDensity.current) { 12.dp.toPx() }
    return this.pointerInput(slopPx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
            if (SyntheticPointerDispatch.isActive || down.type != PointerType.Touch) {
                return@awaitEachGesture
            }
            down.consume()
            val startPos = down.position
            var movedTooFar = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                if (SyntheticPointerDispatch.isActive) return@awaitEachGesture
                val change = event.changes.firstOrNull { it.id == down.id }
                    ?: event.changes.firstOrNull()
                if (change == null) break
                if (!change.pressed) {
                    change.consume()
                    val dist = hypot(change.position.x - startPos.x, change.position.y - startPos.y)
                    val insideBounds = change.position.x in 0f..size.width.toFloat() &&
                        change.position.y in 0f..size.height.toFloat()
                    if (!movedTooFar && dist <= slopPx && insideBounds) {
                        latestOnTap()
                    }
                    break
                }
                val dist = hypot(change.position.x - startPos.x, change.position.y - startPos.y)
                if (dist > slopPx) movedTooFar = true
            }
        }
    }
}

/**
 * Veyra Draggable Floating Action Ball (52dp x 52dp) & Inward Floating Menu for PC Mode:
 * - Controlled STRICTLY by direct physical finger touch (`!SyntheticPointerDispatch.isActive &&
 *   PointerType.Touch`). Completely ignores the custom virtual PC arrow so the virtual arrow
 *   glides underneath the ball (`zIndex = 100100f` vs virtual cursor `100000f`) and never hovers,
 *   drags, or triggers the ball or its menu.
 * - Freely draggable via real finger touch with smooth spring corner snapping to the nearest
 *   corner (Top-Left, Top-Right, Bottom-Left, Bottom-Right) with a 16dp margin.
 * - Tapping with a finger opens the inward floating menu with **"Open Keyboard"** & **"PC Keys"**.
 */
@Composable
fun VeyraFloatingActionBallOverlay(
    containerWidthPx: Float,
    containerHeightPx: Float,
    isMenuOpen: Boolean,
    isManualKeyboardOpen: Boolean,
    isPcKeypadOpen: Boolean,
    hasFocusedTextInput: Boolean,
    pointerMode: PcPointerMode,
    onMenuOpenChanged: (Boolean) -> Unit,
    onToggleManualKeyboard: () -> Unit,
    onTogglePcKeypad: () -> Unit,
    onCyclePointerMode: () -> Unit,
    onOpenMouseSettings: () -> Unit,
    onReloadPage: () -> Unit,
    onRequestExitPcMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val cursorEngine = LocalCursorEngine.current

    val ballSizeDp = 52.dp
    val cornerMarginDp = 16.dp
    val menuWidthDp = 236.dp
    val ballSizePx = with(density) { ballSizeDp.toPx() }
    val marginPx = with(density) { cornerMarginDp.toPx() }
    val gapPx = with(density) { 10.dp.toPx() }
    val safeMarginPx = with(density) { 12.dp.toPx() }
    val dragSlopPx = with(density) { 6.dp.toPx() }

    // Default to Bottom-Left so it never overlaps the Classic Trackpad in Bottom-Right
    var snappedCorner by remember { mutableStateOf(FloatingBallCorner.BOTTOM_LEFT) }
    var initialized by remember { mutableStateOf(false) }
    var isBeingDragged by remember { mutableStateOf(false) }

    val initialPos = FloatingBallSnapMath.computeCornerPosition(
        corner = snappedCorner,
        viewportWidth = containerWidthPx,
        viewportHeight = containerHeightPx,
        ballSizePx = ballSizePx,
        marginPx = marginPx
    )
    val ballAnim = remember { Animatable(initialPos, Offset.VectorConverter) }

    LaunchedEffect(containerWidthPx, containerHeightPx) {
        val target = FloatingBallSnapMath.computeCornerPosition(
            corner = snappedCorner,
            viewportWidth = containerWidthPx,
            viewportHeight = containerHeightPx,
            ballSizePx = ballSizePx,
            marginPx = marginPx
        )
        if (!initialized) {
            ballAnim.snapTo(target)
            initialized = true
        } else if (!isBeingDragged) {
            ballAnim.snapTo(target)
        }
    }

    val latestMenuOpen by rememberUpdatedState(isMenuOpen)
    val latestOnMenuOpenChanged by rememberUpdatedState(onMenuOpenChanged)

    val defaultMenuWidthPx = with(density) { menuWidthDp.toPx() }.roundToInt()
    val defaultMenuHeightPx = with(density) { 330.dp.toPx() }.roundToInt()
    var measuredMenuWidthPx by remember { mutableIntStateOf(defaultMenuWidthPx) }
    var measuredMenuHeightPx by remember { mutableIntStateOf(defaultMenuHeightPx) }

    val menuPos = FloatingBallSnapMath.computeInwardMenuPosition(
        corner = snappedCorner,
        ballTopLeft = ballAnim.value,
        ballSizePx = ballSizePx,
        menuWidthPx = measuredMenuWidthPx.toFloat(),
        menuHeightPx = measuredMenuHeightPx.toFloat(),
        viewportWidth = containerWidthPx,
        viewportHeight = containerHeightPx,
        gapPx = gapPx,
        safeMarginPx = safeMarginPx
    )

    // Sync exact live Floating Ball + Menu exclusion bounds into CursorEngineController
    // so Advance Mode lets direct finger touches through to the ball/menu while the virtual
    // cursor strictly ignores and never drags/clicks the Floating Ball or its Menu.
    val currentBallPos = ballAnim.value
    SideEffect {
        val bRect = Rect(
            left = currentBallPos.x,
            top = currentBallPos.y,
            right = currentBallPos.x + ballSizePx,
            bottom = currentBallPos.y + ballSizePx
        )
        val mRect = if (isMenuOpen) {
            Rect(
                left = menuPos.x,
                top = menuPos.y,
                right = menuPos.x + measuredMenuWidthPx.toFloat(),
                bottom = menuPos.y + measuredMenuHeightPx.toFloat()
            )
        } else {
            null
        }
        cursorEngine?.updateFloatingBallBounds(bRect, mRect, isMenuOpen)
    }

    DisposableEffect(cursorEngine) {
        onDispose {
            cursorEngine?.updateFloatingBallBounds(null, null, false)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(100100f)
    ) {
        // Direct-finger-only dismiss scrim when menu is expanded (completely ignores virtual arrow)
        if (isMenuOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .directFingerTouchOnlyTap { onMenuOpenChanged(false) }
                    .testTag("pc_floating_ball_menu_backdrop")
            )
        }

        val originX = when (snappedCorner) {
            FloatingBallCorner.TOP_LEFT, FloatingBallCorner.BOTTOM_LEFT -> 0f
            FloatingBallCorner.TOP_RIGHT, FloatingBallCorner.BOTTOM_RIGHT -> 1f
        }
        val originY = when (snappedCorner) {
            FloatingBallCorner.TOP_LEFT, FloatingBallCorner.TOP_RIGHT -> 0f
            FloatingBallCorner.BOTTOM_LEFT, FloatingBallCorner.BOTTOM_RIGHT -> 1f
        }

        AnimatedVisibility(
            visible = isMenuOpen,
            enter = fadeIn(tween(140)) + scaleIn(
                initialScale = 0.90f,
                transformOrigin = TransformOrigin(originX, originY),
                animationSpec = tween(160)
            ),
            exit = fadeOut(tween(110)) + scaleOut(
                targetScale = 0.92f,
                transformOrigin = TransformOrigin(originX, originY),
                animationSpec = tween(110)
            ),
            modifier = Modifier.offset {
                IntOffset(menuPos.x.roundToInt(), menuPos.y.roundToInt())
            }
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFA171B26),
                border = BorderStroke(
                    1.dp,
                    Brush.linearGradient(
                        colors = listOf(
                            DesktopAccentBlue.copy(alpha = 0.55f),
                            Color.White.copy(alpha = 0.16f)
                        )
                    )
                ),
                shadowElevation = 22.dp,
                modifier = Modifier
                    .width(menuWidthDp)
                    .onSizeChanged { sz ->
                        if (sz.width > 0) measuredMenuWidthPx = sz.width
                        if (sz.height > 0) measuredMenuHeightPx = sz.height
                    }
                    .pointerInput(Unit) {
                        // Consume direct finger touches on empty menu padding so they don't dismiss the menu,
                        // while strictly ignoring synthetic virtual arrow events.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!SyntheticPointerDispatch.isActive && down.type == PointerType.Touch) {
                                down.consume()
                            }
                        }
                    }
                    .testTag("pc_floating_ball_menu")
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VeyraLogoMark(size = 18.dp, cornerRadius = 5.dp, showBorder = false)
                        Text(
                            text = "VEYRA Quick Control",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isManualKeyboardOpen) VeyraSuccessGreen.copy(alpha = 0.20f)
                                    else Color.White.copy(alpha = 0.08f)
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isManualKeyboardOpen) "KB ON" else "KB LOCK",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (isManualKeyboardOpen) VeyraSuccessGreen else Color.White.copy(alpha = 0.65f)
                            )
                        }
                    }

                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.padding(vertical = 6.dp)
                    )

                    // Primary Action: Manual Open / Close Keyboard Toggle (Direct Finger Touch ONLY)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isManualKeyboardOpen) {
                            Color(0xFFE53935).copy(alpha = 0.22f)
                        } else {
                            DesktopAccentBlue.copy(alpha = 0.20f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isManualKeyboardOpen) {
                                Color(0xFFFF8A80).copy(alpha = 0.60f)
                            } else {
                                DesktopAccentBlue.copy(alpha = 0.65f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .directFingerTouchOnlyTap {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onMenuOpenChanged(false)
                                onToggleManualKeyboard()
                            }
                            .testTag("pc_floating_ball_keyboard_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isManualKeyboardOpen) Icons.Default.KeyboardHide else Icons.Default.Keyboard,
                                contentDescription = if (isManualKeyboardOpen) "Close Keyboard" else "Open Keyboard",
                                tint = if (isManualKeyboardOpen) Color(0xFFFF8A80) else DesktopAccentBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isManualKeyboardOpen) "Close Keyboard" else "Open Keyboard",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                                Text(
                                    text = when {
                                        isManualKeyboardOpen -> "Hide & re-lock auto keyboard"
                                        hasFocusedTextInput -> "Unlock active input to type"
                                        else -> "Manual typing mode (auto-blocked)"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    color = Color.White.copy(alpha = 0.66f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Secondary Primary Action: PC Keys Hardware Shortcut Keypad Toggle (Direct Finger Touch ONLY)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isPcKeypadOpen) {
                            VeyraSuccessGreen.copy(alpha = 0.20f)
                        } else {
                            Color.White.copy(alpha = 0.06f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isPcKeypadOpen) {
                                VeyraSuccessGreen.copy(alpha = 0.65f)
                            } else {
                                Color.White.copy(alpha = 0.16f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 8.dp, top = 6.dp)
                            .directFingerTouchOnlyTap {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onMenuOpenChanged(false)
                                onTogglePcKeypad()
                            }
                            .testTag("pc_floating_ball_pc_keys_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardCommandKey,
                                contentDescription = if (isPcKeypadOpen) "Close PC Keys" else "Open PC Keys",
                                tint = if (isPcKeypadOpen) VeyraSuccessGreen else Color(0xFFB3C7FF),
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "PC Keys",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                                Text(
                                    text = if (isPcKeypadOpen) {
                                        "Shortcut keypad active"
                                    } else {
                                        "Esc, Ctrl, Alt, Arrows, F1–F12"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    color = Color.White.copy(alpha = 0.66f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (isPcKeypadOpen) VeyraSuccessGreen.copy(alpha = 0.22f)
                                        else Color.White.copy(alpha = 0.08f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isPcKeypadOpen) "ON" else "OFF",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (isPcKeypadOpen) VeyraSuccessGreen else Color.White.copy(alpha = 0.65f)
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.padding(vertical = 6.dp)
                    )

                    val nextModeLabel = when (pointerMode) {
                        PcPointerMode.CLASSIC -> "Trackpad"
                        PcPointerMode.ADVANCE -> "Touch Cursor"
                        PcPointerMode.NORMAL -> "Off (Native)"
                    }
                    FloatingBallMenuRow(
                        icon = Icons.Default.Mouse,
                        label = "Mouse: $nextModeLabel",
                        accentTint = DesktopAccentBlue,
                        testTag = "pc_floating_ball_cycle_mouse",
                        onClick = {
                            onCyclePointerMode()
                        }
                    )
                    FloatingBallMenuRow(
                        icon = Icons.Default.Tune,
                        label = "Mouse & Cursor Settings",
                        testTag = "pc_floating_ball_mouse_settings",
                        onClick = {
                            onMenuOpenChanged(false)
                            onOpenMouseSettings()
                        }
                    )
                    FloatingBallMenuRow(
                        icon = Icons.Default.Refresh,
                        label = "Reload Page",
                        testTag = "pc_floating_ball_reload",
                        onClick = {
                            onMenuOpenChanged(false)
                            onReloadPage()
                        }
                    )
                    FloatingBallMenuRow(
                        icon = Icons.Default.PowerSettingsNew,
                        label = "Exit PC Mode",
                        accentTint = Color(0xFFFF8A80),
                        testTag = "pc_floating_ball_exit_pc",
                        onClick = {
                            onMenuOpenChanged(false)
                            onRequestExitPcMode()
                        }
                    )
                }
            }
        }

        // 52dp x 52dp Circular Draggable Floating Action Ball (STRICTLY DIRECT FINGER TOUCH ONLY)
        // Intentionally has NO pcCursorHoverHighlight so virtual arrow completely ignores it.
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        ballAnim.value.x.roundToInt(),
                        ballAnim.value.y.roundToInt()
                    )
                }
                .size(ballSizeDp)
                .shadow(
                    elevation = if (isBeingDragged) 18.dp else 12.dp,
                    shape = CircleShape,
                    ambientColor = DesktopAccentBlue,
                    spotColor = DesktopAccentBlue
                )
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF21293E), Color(0xFF121622))
                    )
                )
                .border(
                    width = if (isMenuOpen || isManualKeyboardOpen) 2.2.dp else 1.8.dp,
                    brush = Brush.sweepGradient(
                        colors = if (isManualKeyboardOpen) {
                            listOf(VeyraSuccessGreen, DesktopAccentBlue, VeyraSuccessGreen)
                        } else {
                            listOf(
                                DesktopAccentBlue,
                                Color(0xFF818CF8),
                                Color(0xFF38BDF8),
                                DesktopAccentBlue
                            )
                        }
                    ),
                    shape = CircleShape
                )
                .pointerInput(containerWidthPx, containerHeightPx, ballSizePx, marginPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // Strictly ignore all synthetic virtual-arrow clicks/drags & non-touch pointers!
                        if (SyntheticPointerDispatch.isActive || down.type != PointerType.Touch) {
                            return@awaitEachGesture
                        }
                        down.consume()
                        var totalMoved = 0f
                        var didDrag = false
                        var currentPos = ballAnim.value
                        val maxX = (containerWidthPx - ballSizePx - marginPx).coerceAtLeast(marginPx)
                        val maxY = (containerHeightPx - ballSizePx - marginPx).coerceAtLeast(marginPx)

                        while (true) {
                            val event = awaitPointerEvent()
                            if (SyntheticPointerDispatch.isActive) return@awaitEachGesture
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            if (change.type != PointerType.Touch) continue
                            val delta = change.position - change.previousPosition
                            val stepDist = hypot(delta.x, delta.y)
                            if (stepDist > 0.1f) {
                                totalMoved += stepDist
                                if (!didDrag && totalMoved >= dragSlopPx) {
                                    didDrag = true
                                    isBeingDragged = true
                                    if (latestMenuOpen) {
                                        latestOnMenuOpenChanged(false)
                                    }
                                }
                                if (didDrag) {
                                    change.consume()
                                    currentPos = Offset(
                                        x = (currentPos.x + delta.x).coerceIn(0f, containerWidthPx - ballSizePx),
                                        y = (currentPos.y + delta.y).coerceIn(0f, containerHeightPx - ballSizePx)
                                    )
                                    scope.launch { ballAnim.snapTo(currentPos) }
                                }
                            }
                        }

                        if (didDrag) {
                            isBeingDragged = false
                            val centerX = currentPos.x + ballSizePx * 0.5f
                            val centerY = currentPos.y + ballSizePx * 0.5f
                            val nearest = FloatingBallSnapMath.computeNearestCorner(
                                ballCenterX = centerX,
                                ballCenterY = centerY,
                                viewportWidth = containerWidthPx,
                                viewportHeight = containerHeightPx
                            )
                            snappedCorner = nearest
                            val snapTarget = FloatingBallSnapMath.computeCornerPosition(
                                corner = nearest,
                                viewportWidth = containerWidthPx,
                                viewportHeight = containerHeightPx,
                                ballSizePx = ballSizePx,
                                marginPx = marginPx
                            )
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch {
                                ballAnim.animateTo(
                                    targetValue = Offset(
                                        x = snapTarget.x.coerceIn(marginPx, maxX),
                                        y = snapTarget.y.coerceIn(marginPx, maxY)
                                    ),
                                    animationSpec = spring(
                                        dampingRatio = 0.74f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        } else {
                            // Clean physical finger tap without drag -> toggle inward floating menu
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnMenuOpenChanged(!latestMenuOpen)
                        }
                    }
                }
                .testTag("pc_floating_action_ball"),
            contentAlignment = Alignment.Center
        ) {
            VeyraLogoMark(size = 28.dp, cornerRadius = 8.dp, showBorder = false)

            // Active keyboard status indicator dot on top-right rim of the ball
            if (isManualKeyboardOpen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(VeyraSuccessGreen)
                        .border(1.5.dp, Color(0xFF121622), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun FloatingBallMenuRow(
    icon: ImageVector,
    label: String,
    accentTint: Color = Color.White.copy(alpha = 0.85f),
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .directFingerTouchOnlyTap(onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accentTint,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            ),
            color = Color.White.copy(alpha = 0.94f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
