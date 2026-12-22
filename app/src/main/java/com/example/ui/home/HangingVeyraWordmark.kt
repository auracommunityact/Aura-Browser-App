package com.example.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class HangingLetterSpec(
    val char: Char,
    val stringLengthDp: Float,
    val initialSwingDegrees: Float,
    val startDelayMs: Long
)

private val VEYRA_HANGING_SPECS = listOf(
    HangingLetterSpec(char = 'V', stringLengthDp = 24f, initialSwingDegrees = 7.5f, startDelayMs = 0L),
    HangingLetterSpec(char = 'E', stringLengthDp = 30f, initialSwingDegrees = -6.5f, startDelayMs = 105L),
    HangingLetterSpec(char = 'Y', stringLengthDp = 22f, initialSwingDegrees = 6.0f, startDelayMs = 210L),
    HangingLetterSpec(char = 'R', stringLengthDp = 29f, initialSwingDegrees = -7.0f, startDelayMs = 315L),
    HangingLetterSpec(char = 'A', stringLengthDp = 25f, initialSwingDegrees = 6.8f, startDelayMs = 420L)
)

private val GravityFallEasing = CubicBezierEasing(0.55f, 0.0f, 0.90f, 0.48f)

/**
 * Pure text "VEYRA" branding where each letter hangs independently from a thin vertical string.
 * On first appearance, letters drop sequentially from above the visible top edge with a
 * gravity-like fall, then swing gently as attached pendulums before settling calmly into place.
 *
 * Uses [rememberSaveable] so the entrance sequence plays once and never restarts on ordinary
 * recompositions or screen rotations.
 */
@Composable
fun HangingVeyraWordmark(
    modifier: Modifier = Modifier
) {
    var hasPlayedEntrance by rememberSaveable { mutableStateOf(false) }

    val density = LocalDensity.current
    val initialOffsetPx = with(density) { -116.dp.toPx() }
    val letterTextColor = MaterialTheme.colorScheme.onSurface
    val stringColor = MaterialTheme.colorScheme.outlineVariant
    val pinColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)

    val dropOffsets = remember {
        VEYRA_HANGING_SPECS.map {
            Animatable(if (hasPlayedEntrance) 0f else initialOffsetPx)
        }
    }
    val swingAngles = remember {
        VEYRA_HANGING_SPECS.map { Animatable(0f) }
    }

    LaunchedEffect(Unit) {
        if (hasPlayedEntrance) {
            dropOffsets.forEach { it.snapTo(0f) }
            swingAngles.forEach { it.snapTo(0f) }
            return@LaunchedEffect
        }
        hasPlayedEntrance = true
        VEYRA_HANGING_SPECS.forEachIndexed { index, spec ->
            launch {
                if (spec.startDelayMs > 0L) {
                    delay(spec.startDelayMs)
                }
                // 1. Gravity-accelerated drop from above the clipped top edge
                dropOffsets[index].animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 420,
                        easing = GravityFallEasing
                    )
                )
                // 2. Subtle damped pendulum swing around the top anchor while string stays attached
                val peaks = listOf(
                    spec.initialSwingDegrees to 190,
                    -spec.initialSwingDegrees * 0.54f to 220,
                    spec.initialSwingDegrees * 0.28f to 210,
                    -spec.initialSwingDegrees * 0.11f to 180,
                    0f to 150
                )
                for ((targetAngle, duration) in peaks) {
                    swingAngles[index].animateTo(
                        targetValue = targetAngle,
                        animationSpec = tween(
                            durationMillis = duration,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .semantics(mergeDescendants = false) {
                contentDescription = "VEYRA"
                text = AnnotatedString("VEYRA")
            },
        contentAlignment = Alignment.TopCenter
    ) {
        val isCompact = maxWidth < 360.dp
        val letterFontSize = if (isCompact) 38.sp else 46.sp
        val letterSpacing = if (isCompact) 14.dp else 22.dp
        val slotWidth: Dp = if (isCompact) 38.dp else 46.dp
        val totalHeight: Dp = if (isCompact) 86.dp else 96.dp
        val stringScale = if (isCompact) 0.86f else 1f

        // Subtle horizontal ceiling rail anchoring all 5 vertical strings
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
        ) {
            drawLine(
                color = stringColor.copy(alpha = 0.55f),
                start = Offset(0f, 1f),
                end = Offset(size.width, 1f),
                strokeWidth = 1.dp.toPx()
            )
        }

        Row(
            modifier = Modifier
                .height(totalHeight)
                .clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(letterSpacing),
            verticalAlignment = Alignment.Top
        ) {
            VEYRA_HANGING_SPECS.forEachIndexed { index, spec ->
                val scaledStringHeight = (spec.stringLengthDp * stringScale).dp
                Box(
                    modifier = Modifier.width(slotWidth),
                    contentAlignment = Alignment.TopCenter
                ) {
                    // Fixed anchor dot on the top rail
                    Canvas(
                        modifier = Modifier
                            .width(8.dp)
                            .height(6.dp)
                    ) {
                        drawCircle(
                            color = pinColor,
                            radius = 2.dp.toPx(),
                            center = Offset(size.width / 2f, 2.dp.toPx())
                        )
                    }

                    // Pivoting string + letter unit so the string always stays physically attached
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.graphicsLayer {
                            transformOrigin = TransformOrigin(pivotFractionX = 0.5f, pivotFractionY = 0f)
                            translationY = dropOffsets[index].value
                            rotationZ = swingAngles[index].value
                        }
                    ) {
                        Canvas(
                            modifier = Modifier
                                .width(10.dp)
                                .height(scaledStringHeight)
                        ) {
                            val cx = size.width / 2f
                            drawLine(
                                color = stringColor,
                                start = Offset(cx, 0f),
                                end = Offset(cx, size.height),
                                strokeWidth = 1.25.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            // Tiny metallic eyelet where the string connects to the letter top
                            drawCircle(
                                color = pinColor,
                                radius = 1.7.dp.toPx(),
                                center = Offset(cx, size.height - 1.dp.toPx())
                            )
                        }
                        Text(
                            text = spec.char.toString(),
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontSize = letterFontSize,
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = letterFontSize,
                                letterSpacing = 0.sp
                            ),
                            color = letterTextColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
