package com.example.ui.pcmode

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.settings.BrowserInputMode
import com.example.settings.TouchpadSettings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class PcOnboardingStep {
    MODE_SELECT,
    GESTURE_TUTORIAL
}

enum class PcGestureTutorialLesson(
    val stepNumber: Int,
    val title: String,
    val gestureLabel: String,
    val description: String,
    val practiceHint: String
) {
    ONE_FINGER_MOVE(
        stepNumber = 1,
        title = "One-Finger Movement",
        gestureLabel = "1 Finger • Slide",
        description = "Glide one finger smoothly across the transparent screen to move the desktop mouse cursor with laptop precision.",
        practiceHint = "Try sliding 1 finger on the practice pad"
    ),
    SINGLE_TAP_LEFT_CLICK(
        stepNumber = 2,
        title = "Single-Tap Left Click",
        gestureLabel = "1 Finger • Quick Tap",
        description = "Tap once anywhere on screen to perform a left click right at the cursor tip — opening links, buttons, and menus.",
        practiceHint = "Try a quick single tap on the practice pad"
    ),
    TWO_FINGER_RIGHT_CLICK(
        stepNumber = 3,
        title = "Two-Finger Right Click",
        gestureLabel = "2 Fingers • Tap",
        description = "Tap simultaneously with two fingers to trigger a desktop right click for page and app context menus.",
        practiceHint = "Try tapping with 2 fingers together"
    ),
    TWO_FINGER_SCROLL(
        stepNumber = 4,
        title = "Two-Finger Scrolling",
        gestureLabel = "2 Fingers • Vertical or Horizontal",
        description = "Slide two fingers up, down, left, or right to scroll webpages smoothly. Pause briefly with two fingers before sliding for precision scroll.",
        practiceHint = "Try dragging 2 fingers vertically or horizontally"
    ),
    DOUBLE_TAP_HOLD_DRAG(
        stepNumber = 5,
        title = "Double-Tap & Hold to Drag",
        gestureLabel = "Double-Tap • Hold & Slide",
        description = "Double-tap, keep your finger down on the second tap, and move to drag files, sliders, text selections, or webpage elements.",
        practiceHint = "Try double-tap, hold, and slide to drag"
    ),
    LONG_PRESS_SELECT(
        stepNumber = 6,
        title = "Long Press for Text Selection",
        gestureLabel = "1 Finger • Press & Hold",
        description = "Press and hold one finger steadily to activate native browser text selection handles or context actions on links and inputs.",
        practiceHint = "Try pressing and holding 1 finger still"
    ),
    COPY_PASTE_NATIVE(
        stepNumber = 7,
        title = "Copy & Paste Natively",
        gestureLabel = "Native Selection Toolbar",
        description = "Once text is highlighted, use Android's native Copy, Paste, and Select All menu directly on the page — no extra touchpad buttons needed.",
        practiceHint = "Tap or long-press the sample text to preview selection"
    ),
    PINCH_ZOOM(
        stepNumber = 8,
        title = "Pinch to Zoom",
        gestureLabel = "2 Fingers • Pinch In / Out",
        description = "Spread or pinch two fingers anywhere on screen to zoom webpages smoothly. Exit touchpad anytime with Android Back or a 3-finger hold.",
        practiceHint = "Try pinching 2 fingers inward or outward"
    )
}

/**
 * First-Time VEYRA PC Mode Setup & Animated Interactive Gesture Tutorial Overlay.
 *
 * Shown automatically the first time a user activates PC Mode (before launching the transparent
 * touchpad) and replayable anytime from PC Mode Settings.
 */
@Composable
fun PcModeOnboardingOverlay(
    initialStep: PcOnboardingStep = PcOnboardingStep.MODE_SELECT,
    initialSelectedMode: BrowserInputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
    isReplayOnly: Boolean = false,
    onCompleteOnboarding: (selectedMode: BrowserInputMode) -> Unit,
    onDismissReplay: () -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    var step by remember(initialStep) { mutableStateOf(initialStep) }
    var selectedMode by remember(initialSelectedMode) {
        mutableStateOf(
            if (initialSelectedMode == BrowserInputMode.PC_TOUCHSCREEN) {
                BrowserInputMode.PC_TOUCHSCREEN
            } else {
                BrowserInputMode.PC_VIRTUAL_TOUCHPAD
            }
        )
    }
    var lessonIndex by remember { mutableIntStateOf(0) }
    var practicedLessons by remember { mutableStateOf(setOf<PcGestureTutorialLesson>()) }

    BackHandler {
        when {
            isReplayOnly -> onDismissReplay()
            step == PcOnboardingStep.GESTURE_TUTORIAL -> step = PcOnboardingStep.MODE_SELECT
            else -> onCompleteOnboarding(selectedMode)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100200f)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF141E33),
                        Color(0xFF0C111E),
                        Color(0xFF070A12)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("pc_mode_onboarding_root")
    ) {
        val isWide = maxWidth >= 660.dp

        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
            label = "pc_onboarding_step_transition"
        ) { currentStep ->
            when (currentStep) {
                PcOnboardingStep.MODE_SELECT -> {
                    ModeSelectionOnboardingStep(
                        isWide = isWide,
                        selectedMode = selectedMode,
                        onSelectMode = { mode ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedMode = mode
                        },
                        onContinue = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            lessonIndex = 0
                            step = PcOnboardingStep.GESTURE_TUTORIAL
                        }
                    )
                }

                PcOnboardingStep.GESTURE_TUTORIAL -> {
                    val lessons = PcGestureTutorialLesson.entries
                    val currentLesson = lessons[lessonIndex.coerceIn(0, lessons.lastIndex)]
                    InteractiveGestureTutorialStep(
                        isWide = isWide,
                        selectedMode = selectedMode,
                        lesson = currentLesson,
                        totalLessons = lessons.size,
                        practicedLessons = practicedLessons,
                        isReplayOnly = isReplayOnly,
                        onMarkPracticed = { practiced ->
                            practicedLessons = practicedLessons + practiced
                        },
                        onSelectLessonIndex = { idx ->
                            lessonIndex = idx.coerceIn(0, lessons.lastIndex)
                        },
                        onBackToModes = {
                            if (isReplayOnly) {
                                onDismissReplay()
                            } else {
                                step = PcOnboardingStep.MODE_SELECT
                            }
                        },
                        onFinish = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (isReplayOnly) {
                                onDismissReplay()
                            } else {
                                onCompleteOnboarding(selectedMode)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeSelectionOnboardingStep(
    isWide: Boolean,
    selectedMode: BrowserInputMode,
    onSelectMode: (BrowserInputMode) -> Unit,
    onContinue: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isWide) 32.dp else 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 860.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Win12AccentBlue.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, Win12AccentBlue.copy(alpha = 0.40f))
            ) {
                Text(
                    text = "VEYRA PC MODE 2.0",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    ),
                    color = Win12AccentBlue,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = "Welcome to VEYRA PC Mode",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isWide) 28.sp else 23.sp
                ),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("pc_onboarding_title")
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "Experience desktop browsing with intuitive finger-based controls.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Which interaction mode would you like to use?",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color(0xFFB9DCFF),
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(16.dp))

            val precisionFeatures = listOf(
                "Laptop-style mouse cursor",
                "Finger-based left and right click",
                "Two-finger scrolling",
                "Drag and drop",
                "Advanced pointer control"
            )
            val directTouchFeatures = listOf(
                "Interact directly with webpages",
                "No mouse cursor",
                "Natural touchscreen gestures",
                "Easy scrolling and text selection"
            )

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OnboardingModeCard(
                        title = "Precision Touchpad Mode",
                        badge = "RECOMMENDED",
                        icon = Icons.Default.Mouse,
                        features = precisionFeatures,
                        selected = selectedMode == BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
                        onClick = { onSelectMode(BrowserInputMode.PC_VIRTUAL_TOUCHPAD) },
                        testTag = "pc_onboarding_card_precision_touchpad",
                        modifier = Modifier.weight(1f)
                    )
                    OnboardingModeCard(
                        title = "Direct Touch Mode",
                        badge = "TOUCHSCREEN",
                        icon = Icons.Default.TouchApp,
                        features = directTouchFeatures,
                        selected = selectedMode == BrowserInputMode.PC_TOUCHSCREEN,
                        onClick = { onSelectMode(BrowserInputMode.PC_TOUCHSCREEN) },
                        testTag = "pc_onboarding_card_direct_touch",
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OnboardingModeCard(
                        title = "Precision Touchpad Mode",
                        badge = "RECOMMENDED",
                        icon = Icons.Default.Mouse,
                        features = precisionFeatures,
                        selected = selectedMode == BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
                        onClick = { onSelectMode(BrowserInputMode.PC_VIRTUAL_TOUCHPAD) },
                        testTag = "pc_onboarding_card_precision_touchpad",
                        modifier = Modifier.fillMaxWidth()
                    )
                    OnboardingModeCard(
                        title = "Direct Touch Mode",
                        badge = "TOUCHSCREEN",
                        icon = Icons.Default.TouchApp,
                        features = directTouchFeatures,
                        selected = selectedMode == BrowserInputMode.PC_TOUCHSCREEN,
                        onClick = { onSelectMode(BrowserInputMode.PC_TOUCHSCREEN) },
                        testTag = "pc_onboarding_card_direct_touch",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = onContinue,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Win12AccentBlue,
                    contentColor = Color(0xFF07111F)
                ),
                modifier = Modifier
                    .widthIn(min = 210.dp)
                    .heightIn(min = 48.dp)
                    .testTag("pc_onboarding_continue_button")
            ) {
                Text(
                    text = "Continue",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun OnboardingModeCard(
    title: String,
    badge: String,
    icon: ImageVector,
    features: List<String>,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (selected) Color(0xFF15243D) else Color(0xFF111624),
        border = BorderStroke(
            width = if (selected) 1.8.dp else 1.dp,
            color = if (selected) Win12AccentBlue else Color.White.copy(alpha = 0.12f)
        ),
        shadowElevation = if (selected) 10.dp else 2.dp,
        modifier = modifier.testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) Win12AccentBlue.copy(alpha = 0.22f)
                                else Color.White.copy(alpha = 0.07f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) Win12AccentBlue else Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (selected) Win12AccentBlue else Color.White.copy(alpha = 0.50f)
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = if (selected) "Selected" else "Not selected",
                    tint = if (selected) Win12AccentBlue else Color.White.copy(alpha = 0.18f),
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                features.forEach { bullet ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) Win12AccentBlue else Color.White.copy(alpha = 0.40f)
                                )
                        )
                        Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.84f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveGestureTutorialStep(
    isWide: Boolean,
    selectedMode: BrowserInputMode,
    lesson: PcGestureTutorialLesson,
    totalLessons: Int,
    practicedLessons: Set<PcGestureTutorialLesson>,
    isReplayOnly: Boolean,
    onMarkPracticed: (PcGestureTutorialLesson) -> Unit,
    onSelectLessonIndex: (Int) -> Unit,
    onBackToModes: () -> Unit,
    onFinish: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var practiceStatusText by remember(lesson) { mutableStateOf(lesson.practiceHint) }
    var practiceCursorPos by remember(lesson) { mutableStateOf(Offset(0.5f, 0.5f)) }
    var practiceDragActive by remember(lesson) { mutableStateOf(false) }
    var practiceSelectionShown by remember(lesson) { mutableStateOf(false) }

    val practiceRecognizer = remember(lesson) {
        TouchpadGestureRecognizer(
            callbacks = object : TouchpadGestureCallbacks {
                override fun onMoveCursor(rawDelta: Offset, dtMs: Long) {
                    practiceCursorPos = Offset(
                        x = (practiceCursorPos.x + rawDelta.x / 240f).coerceIn(0.08f, 0.92f),
                        y = (practiceCursorPos.y + rawDelta.y / 180f).coerceIn(0.12f, 0.88f)
                    )
                    if (lesson == PcGestureTutorialLesson.ONE_FINGER_MOVE) {
                        practiceStatusText = "Great! Smooth cursor glide detected."
                        onMarkPracticed(lesson)
                    }
                }

                override fun onLeftClick() {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (lesson == PcGestureTutorialLesson.SINGLE_TAP_LEFT_CLICK) {
                        practiceStatusText = "Great! Single-tap Left Click detected."
                        onMarkPracticed(lesson)
                    } else if (lesson == PcGestureTutorialLesson.COPY_PASTE_NATIVE) {
                        practiceSelectionShown = true
                        practiceStatusText = "Native Copy • Paste • Select All previewed!"
                        onMarkPracticed(lesson)
                    } else {
                        practiceStatusText = "Left Click detected"
                    }
                }

                override fun onDoubleClick() {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (lesson == PcGestureTutorialLesson.DOUBLE_TAP_HOLD_DRAG) {
                        practiceStatusText = "Double-tap detected! Hold on tap 2 and slide to drag."
                    } else {
                        practiceStatusText = "Double Click detected"
                    }
                }

                override fun onRightClick() {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (lesson == PcGestureTutorialLesson.TWO_FINGER_RIGHT_CLICK) {
                        practiceStatusText = "Great! Two-finger Right Click detected."
                        onMarkPracticed(lesson)
                    } else {
                        practiceStatusText = "Two-finger Right Click detected"
                    }
                }

                override fun onLongPressSelect() {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    practiceSelectionShown = true
                    if (lesson == PcGestureTutorialLesson.LONG_PRESS_SELECT ||
                        lesson == PcGestureTutorialLesson.COPY_PASTE_NATIVE
                    ) {
                        practiceStatusText = "Great! Native text selection activated."
                        onMarkPracticed(lesson)
                    } else {
                        practiceStatusText = "Long press selection detected"
                    }
                }

                override fun onDragStart() {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    practiceDragActive = true
                    if (lesson == PcGestureTutorialLesson.DOUBLE_TAP_HOLD_DRAG) {
                        practiceStatusText = "Awesome! Dragging active — lift to drop."
                        onMarkPracticed(lesson)
                    }
                }

                override fun onDragEnd() {
                    practiceDragActive = false
                    if (lesson == PcGestureTutorialLesson.DOUBLE_TAP_HOLD_DRAG) {
                        practiceStatusText = "Great! Drag & drop completed."
                        onMarkPracticed(lesson)
                    }
                }

                override fun onTwoFingerScroll(deltaX: Float, deltaY: Float) {
                    if (lesson == PcGestureTutorialLesson.TWO_FINGER_SCROLL) {
                        practiceStatusText = "Great! Two-finger scrolling detected."
                        onMarkPracticed(lesson)
                    } else {
                        practiceStatusText = "Two-finger scroll detected"
                    }
                }

                override fun onTwoFingerScrollEnd() = Unit

                override fun onPinchZoom(scaleFactor: Float) {
                    if (lesson == PcGestureTutorialLesson.PINCH_ZOOM) {
                        practiceStatusText = if (scaleFactor >= 1f) {
                            "Great! Pinch zoom-in detected."
                        } else {
                            "Great! Pinch zoom-out detected."
                        }
                        onMarkPracticed(lesson)
                    }
                }
            },
            initialSettings = TouchpadSettings()
        )
    }

    DisposableEffect(practiceRecognizer) {
        onDispose { practiceRecognizer.reset() }
    }

    val isCurrentPracticed = lesson in practicedLessons

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isWide) 28.dp else 18.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 920.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar: Back + Step counter + Mode badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = onBackToModes,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pc_tutorial_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isReplayOnly) "Close" else "Modes",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Gesture Tutorial • ${lesson.stepNumber} / $totalLessons",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Win12AccentBlue,
                        modifier = Modifier.testTag("pc_tutorial_step_counter")
                    )
                    Text(
                        text = selectedMode.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.60f)
                    )
                }

                Button(
                    onClick = onFinish,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Win12AccentBlue,
                        contentColor = Color(0xFF07111F)
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pc_onboarding_start_pc_mode_button")
                ) {
                    Text(
                        text = if (isReplayOnly) "Done" else "Start PC Mode",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            // Clickable 8-step lesson progress pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PcGestureTutorialLesson.entries.forEachIndexed { idx, item ->
                    val isCurrent = idx == lesson.ordinal
                    val practiced = item in practicedLessons
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                when {
                                    isCurrent -> Win12AccentBlue
                                    practiced -> VeyraSuccessGreen
                                    else -> Color.White.copy(alpha = 0.16f)
                                }
                            )
                            .clickable { onSelectLessonIndex(idx) }
                            .testTag("pc_tutorial_dot_${idx + 1}")
                    )
                }
            }

            // Main Animated Illustration + Live Practice Area
            val contentModifier = Modifier.fillMaxWidth()
            if (isWide) {
                Row(
                    modifier = contentModifier,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GestureDemoAnimationCard(
                        lesson = lesson,
                        modifier = Modifier
                            .weight(1f)
                            .height(226.dp)
                    )
                    InteractiveGesturePracticeCard(
                        lesson = lesson,
                        statusText = practiceStatusText,
                        isPracticed = isCurrentPracticed,
                        cursorPos = practiceCursorPos,
                        isDragging = practiceDragActive,
                        showSampleSelection = practiceSelectionShown,
                        recognizer = practiceRecognizer,
                        modifier = Modifier
                            .weight(1f)
                            .height(226.dp)
                    )
                }
            } else {
                Column(
                    modifier = contentModifier,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GestureDemoAnimationCard(
                        lesson = lesson,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(206.dp)
                    )
                    InteractiveGesturePracticeCard(
                        lesson = lesson,
                        statusText = practiceStatusText,
                        isPracticed = isCurrentPracticed,
                        cursorPos = practiceCursorPos,
                        isDragging = practiceDragActive,
                        showSampleSelection = practiceSelectionShown,
                        recognizer = practiceRecognizer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                    )
                }
            }

            // Invisible exit hint + Prev / Next controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = { onSelectLessonIndex(lesson.ordinal - 1) },
                    enabled = lesson.ordinal > 0,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pc_tutorial_prev_button")
                ) {
                    Text(text = "Previous", color = Color.White)
                }

                Text(
                    text = "Exit Touchpad anytime with Android Back or a 3-finger hold",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.56f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp)
                )

                if (lesson.ordinal < totalLessons - 1) {
                    Button(
                        onClick = { onSelectLessonIndex(lesson.ordinal + 1) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1F2D46),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pc_tutorial_next_button")
                    ) {
                        Text(text = "Next")
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    Button(
                        onClick = onFinish,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VeyraSuccessGreen,
                            contentColor = Color(0xFF06160D)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pc_tutorial_finish_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isReplayOnly) "Finish" else "Start PC Mode",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GestureDemoAnimationCard(
    lesson: PcGestureTutorialLesson,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "pc_gesture_demo")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pc_gesture_phase"
    )
    val smoothPulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pc_gesture_pulse"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF111726),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = modifier.testTag("pc_tutorial_animation_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = lesson.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.testTag("pc_tutorial_lesson_title")
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Win12AccentBlue.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, Win12AccentBlue.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = lesson.gestureLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Win12AccentBlue,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Animated finger & webpage visual canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0A0E18))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawAnimatedGestureLesson(
                        lesson = lesson,
                        phase = phase,
                        smoothPulse = smoothPulse
                    )
                }
            }

            Text(
                text = lesson.description,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f)
            )
        }
    }
}

@Composable
private fun InteractiveGesturePracticeCard(
    lesson: PcGestureTutorialLesson,
    statusText: String,
    isPracticed: Boolean,
    cursorPos: Offset,
    isDragging: Boolean,
    showSampleSelection: Boolean,
    recognizer: TouchpadGestureRecognizer,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF101625),
        border = BorderStroke(
            width = if (isPracticed) 1.5.dp else 1.dp,
            color = if (isPracticed) VeyraSuccessGreen.copy(alpha = 0.72f) else Win12AccentBlue.copy(alpha = 0.30f)
        ),
        modifier = modifier.testTag("pc_tutorial_practice_pad")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(recognizer) {
                    awaitEachGesture {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val touchChanges = event.changes.filter { it.type == PointerType.Touch }
                            if (touchChanges.isEmpty()) continue
                            touchChanges.forEach { it.consume() }
                            val pressed = touchChanges
                                .filter { it.pressed }
                                .map { TouchPointSample(it.id.value, it.position) }
                            recognizer.onFrame(pressed, SystemClock.uptimeMillis())
                            if (pressed.isEmpty()) break
                        }
                    }
                }
                .padding(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LIVE PRACTICE PAD",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = if (isPracticed) VeyraSuccessGreen else Win12AccentBlue
                    )
                    if (isPracticed) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Practiced",
                                tint = VeyraSuccessGreen,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Verified",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = VeyraSuccessGreen
                            )
                        }
                    }
                }

                // Sample live interactive canvas / mock webpage content inside the practice pad
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(vertical = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0A0E17))
                        .border(
                            1.dp,
                            if (isDragging) UbuntuOrange.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                            RoundedCornerShape(12.dp)
                        )
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Subtle practice cursor preview
                        val cx = size.width * cursorPos.x
                        val cy = size.height * cursorPos.y
                        drawDesktopArrowPointer(tip = Offset(cx, cy), cursorScale = 0.92f)
                    }
                    if (lesson == PcGestureTutorialLesson.COPY_PASTE_NATIVE ||
                        lesson == PcGestureTutorialLesson.LONG_PRESS_SELECT
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (showSampleSelection) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0xFF1E293B),
                                    border = BorderStroke(1.dp, Win12AccentBlue.copy(alpha = 0.55f))
                                ) {
                                    Text(
                                        text = "Copy   •   Paste   •   Select All",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(
                                text = "VEYRA desktop text selection",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (showSampleSelection) Win12AccentBlue.copy(alpha = 0.35f)
                                        else Color.Transparent
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isPracticed) VeyraSuccessGreen else Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.testTag("pc_tutorial_practice_status")
                )
            }
        }
    }
}

private fun DrawScope.drawAnimatedGestureLesson(
    lesson: PcGestureTutorialLesson,
    phase: Float,
    smoothPulse: Float
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.52f
    val fingerRadius = 11.dp.toPx()

    fun drawFingerTouch(center: Offset, highlight: Color = Win12AccentBlue, rippleProgress: Float = -1f) {
        if (rippleProgress in 0f..1f) {
            drawCircle(
                color = highlight.copy(alpha = (1f - rippleProgress) * 0.75f),
                radius = fingerRadius + 18.dp.toPx() * rippleProgress,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }
        drawCircle(color = highlight.copy(alpha = 0.24f), radius = fingerRadius * 1.45f, center = center)
        drawCircle(color = highlight, radius = fingerRadius, center = center)
        drawCircle(color = Color.White, radius = fingerRadius * 0.42f, center = center)
    }

    when (lesson) {
        PcGestureTutorialLesson.ONE_FINGER_MOVE -> {
            val angle = phase * 2f * PI.toFloat()
            val pos = Offset(
                x = cx + cos(angle) * (size.width * 0.24f),
                y = cy + sin(angle) * (size.height * 0.22f)
            )
            drawLine(
                color = Win12AccentBlue.copy(alpha = 0.25f),
                start = Offset(cx - size.width * 0.24f, cy),
                end = Offset(cx + size.width * 0.24f, cy),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )
            drawFingerTouch(pos)
            drawDesktopArrowPointer(tip = pos + Offset(18.dp.toPx(), -14.dp.toPx()), cursorScale = 0.85f)
        }

        PcGestureTutorialLesson.SINGLE_TAP_LEFT_CLICK -> {
            val ripple = if (phase < 0.55f) phase / 0.55f else 1f
            drawDesktopArrowPointer(tip = Offset(cx - 24.dp.toPx(), cy - 10.dp.toPx()), cursorScale = 0.95f)
            drawFingerTouch(Offset(cx + 12.dp.toPx(), cy + 6.dp.toPx()), rippleProgress = ripple)
        }

        PcGestureTutorialLesson.TWO_FINGER_RIGHT_CLICK -> {
            val ripple = if (phase < 0.55f) phase / 0.55f else 1f
            val left = Offset(cx - 18.dp.toPx(), cy + 4.dp.toPx())
            val right = Offset(cx + 18.dp.toPx(), cy + 4.dp.toPx())
            drawFingerTouch(left, highlight = Color(0xFFFFA726), rippleProgress = ripple)
            drawFingerTouch(right, highlight = Color(0xFFFFA726), rippleProgress = ripple)
        }

        PcGestureTutorialLesson.TWO_FINGER_SCROLL -> {
            val offsetY = (smoothPulse - 0.5f) * size.height * 0.46f
            val f1 = Offset(cx - 16.dp.toPx(), cy + offsetY)
            val f2 = Offset(cx + 16.dp.toPx(), cy + offsetY)
            drawLine(
                color = Win12AccentBlue.copy(alpha = 0.35f),
                start = Offset(cx, cy - size.height * 0.30f),
                end = Offset(cx, cy + size.height * 0.30f),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawFingerTouch(f1)
            drawFingerTouch(f2)
        }

        PcGestureTutorialLesson.DOUBLE_TAP_HOLD_DRAG -> {
            val startX = cx - size.width * 0.24f
            val endX = cx + size.width * 0.24f
            val curX = startX + (endX - startX) * smoothPulse
            drawRoundRect(
                color = UbuntuOrange.copy(alpha = 0.24f),
                topLeft = Offset(curX - 24.dp.toPx(), cy - 16.dp.toPx()),
                size = Size(48.dp.toPx(), 32.dp.toPx()),
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
            )
            drawRoundRect(
                color = UbuntuOrange,
                topLeft = Offset(curX - 24.dp.toPx(), cy - 16.dp.toPx()),
                size = Size(48.dp.toPx(), 32.dp.toPx()),
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawFingerTouch(Offset(curX, cy + 8.dp.toPx()), highlight = UbuntuOrange)
        }

        PcGestureTutorialLesson.LONG_PRESS_SELECT -> {
            val highlightWidth = size.width * (0.18f + 0.36f * smoothPulse)
            drawRoundRect(
                color = Win12AccentBlue.copy(alpha = 0.32f),
                topLeft = Offset(cx - highlightWidth * 0.5f, cy - 12.dp.toPx()),
                size = Size(highlightWidth, 24.dp.toPx()),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
            )
            drawFingerTouch(Offset(cx, cy), rippleProgress = phase)
        }

        PcGestureTutorialLesson.COPY_PASTE_NATIVE -> {
            val barW = size.width * 0.56f
            val barH = 22.dp.toPx()
            drawRoundRect(
                color = Color(0xFF1F2D46),
                topLeft = Offset(cx - barW * 0.5f, cy - 30.dp.toPx()),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(11.dp.toPx(), 11.dp.toPx())
            )
            drawRoundRect(
                color = Win12AccentBlue.copy(alpha = 0.65f),
                topLeft = Offset(cx - barW * 0.5f, cy - 30.dp.toPx()),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(11.dp.toPx(), 11.dp.toPx()),
                style = Stroke(width = 1.2.dp.toPx())
            )
            drawRoundRect(
                color = Win12AccentBlue.copy(alpha = 0.36f),
                topLeft = Offset(cx - size.width * 0.22f, cy + 4.dp.toPx()),
                size = Size(size.width * 0.44f, 18.dp.toPx()),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawFingerTouch(Offset(cx - size.width * 0.12f, cy - 19.dp.toPx()), rippleProgress = phase)
        }

        PcGestureTutorialLesson.PINCH_ZOOM -> {
            val spread = (16.dp.toPx() + 42.dp.toPx() * smoothPulse)
            val f1 = Offset(cx - spread, cy + spread * 0.45f)
            val f2 = Offset(cx + spread, cy - spread * 0.45f)
            drawLine(
                color = Win12AccentBlue.copy(alpha = 0.40f),
                start = f1,
                end = f2,
                strokeWidth = 2.dp.toPx()
            )
            drawFingerTouch(f1)
            drawFingerTouch(f2)
        }
    }
}
