package com.example.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val VeyraAiBlue = Color(0xFF2563EB)
private val VeyraAiIndigo = Color(0xFF6366F1)
private val VeyraAiViolet = Color(0xFF8B5CF6)
private val VeyraAiCyanAccent = Color(0xFF38BDF8)

/**
 * Original VEYRA V-shaped AI identity symbol:
 * - Precision geometric dual-wing "V" ribbon converging at a clean base vertex.
 * - Inner neural facet accent + luminous AI core node nestled within the V crest.
 * - Uses VEYRA's signature blue-indigo-violet gradient unless a monochrome [tint] is supplied.
 */
@Composable
fun VeyraAIIcon(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color? = null,
    contentDescription: String? = null
) {
    val semanticMod = if (!contentDescription.isNullOrBlank()) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .size(size)
            .then(semanticMod)
    ) {
        val w = this.size.width
        val h = this.size.height

        val primaryBrush = if (tint != null) {
            Brush.linearGradient(listOf(tint, tint))
        } else {
            Brush.linearGradient(
                colors = listOf(VeyraAiBlue, VeyraAiIndigo, VeyraAiViolet),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            )
        }

        val secondaryBrush = if (tint != null) {
            Brush.linearGradient(listOf(tint.copy(alpha = 0.78f), tint.copy(alpha = 0.78f)))
        } else {
            Brush.linearGradient(
                colors = listOf(VeyraAiCyanAccent, VeyraAiIndigo),
                start = Offset(w * 0.25f, 0f),
                end = Offset(w * 0.85f, h * 0.85f)
            )
        }

        // Outer sculptural V wing path (left arm descending cleanly to vertex, rising up right arm)
        val vOuterPath = Path().apply {
            moveTo(w * 0.14f, h * 0.18f)
            lineTo(w * 0.44f, h * 0.84f)
            quadraticTo(w * 0.50f, h * 0.94f, w * 0.56f, h * 0.84f)
            lineTo(w * 0.86f, h * 0.18f)
            lineTo(w * 0.69f, h * 0.18f)
            lineTo(w * 0.50f, h * 0.62f)
            lineTo(w * 0.31f, h * 0.18f)
            close()
        }
        drawPath(path = vOuterPath, brush = primaryBrush)

        // Inner kinetic ribbon facet along the right slope of the V for depth
        val innerFacetPath = Path().apply {
            moveTo(w * 0.69f, h * 0.18f)
            lineTo(w * 0.50f, h * 0.62f)
            lineTo(w * 0.54f, h * 0.72f)
            lineTo(w * 0.78f, h * 0.18f)
            close()
        }
        drawPath(path = innerFacetPath, brush = secondaryBrush)

        // Geometric AI core diamond/node floating cleanly inside the upper V crest
        val nodeCenterX = w * 0.50f
        val nodeCenterY = h * 0.24f
        val nodeRadiusX = w * 0.085f
        val nodeRadiusY = h * 0.085f
        val nodeDiamond = Path().apply {
            moveTo(nodeCenterX, nodeCenterY - nodeRadiusY)
            lineTo(nodeCenterX + nodeRadiusX, nodeCenterY)
            lineTo(nodeCenterX, nodeCenterY + nodeRadiusY)
            lineTo(nodeCenterX - nodeRadiusX, nodeCenterY)
            close()
        }
        drawPath(path = nodeDiamond, brush = secondaryBrush)
    }
}

/**
 * Framed tonal badge containing [VeyraAIIcon] for prominent surfaces such as the
 * Home Page AI Helper button, AI Helper header, empty state, and settings entries.
 */
@Composable
fun VeyraAIIconBadge(
    modifier: Modifier = Modifier,
    containerSize: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    cornerRadius: Dp = 11.dp,
    tint: Color? = null,
    contentDescription: String? = null
) {
    Surface(
        modifier = modifier.size(containerSize),
        shape = RoundedCornerShape(cornerRadius),
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            color = (tint ?: VeyraAiIndigo).copy(alpha = 0.28f)
        )
    ) {
        Box(
            modifier = Modifier.background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        (tint ?: VeyraAiBlue).copy(alpha = 0.14f),
                        (tint ?: VeyraAiViolet).copy(alpha = 0.16f)
                    )
                )
            ),
            contentAlignment = Alignment.Center
        ) {
            VeyraAIIcon(
                size = iconSize,
                tint = tint,
                contentDescription = contentDescription
            )
        }
    }
}

/**
 * Animated pulsing/breathing VEYRA V-AI symbol for streaming responses and active AI indicators.
 */
@Composable
fun VeyraAILoadingIcon(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color? = null,
    contentDescription: String? = null
) {
    val transition = rememberInfiniteTransition(label = "veyra_ai_loading_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "veyra_ai_loading_scale"
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.62f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "veyra_ai_loading_alpha"
    )

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = pulseScale
                scaleY = pulseScale
                alpha = pulseAlpha
            },
        contentAlignment = Alignment.Center
    ) {
        val ringColor = tint ?: VeyraAiIndigo
        Canvas(modifier = Modifier.size(size)) {
            drawCircle(
                color = ringColor.copy(alpha = 0.18f),
                style = Stroke(width = this.size.minDimension * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        VeyraAIIcon(
            size = size * 0.84f,
            tint = tint,
            contentDescription = contentDescription
        )
    }
}
