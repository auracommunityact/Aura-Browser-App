package com.example.ui.pcmode

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.designsystem.VeyraLogoMark
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

internal val UbuntuAubergineDark = Color(0xFF2C001E)
internal val UbuntuAubergineDeep = Color(0xFF190011)
internal val UbuntuOrange = Color(0xFFE95420)
internal val UbuntuPanelDark = Color(0xFF1E1E1E)

/**
 * Smooth 1.5-second Ubuntu / Xfce desktop boot splash shown when relaunching into PC Mode
 * so landscape orientation, fullscreen insets, and GeckoView desktop viewports initialize cleanly.
 */
@Composable
fun UbuntuBootSplashScreen(
    onFinished: () -> Unit
) {
    val contentAlpha = remember { Animatable(0f) }
    val bootProgress = remember { Animatable(0f) }
    var stageIndex by remember { mutableIntStateOf(0) }

    val bootStages = remember {
        listOf(
            "Starting Xfce4 Desktop Session…",
            "Locking Landscape Fullscreen & 1280px Viewport…",
            "Initializing Virtual Mouse & Trackpad Driver…"
        )
    }

    val spinTransition = rememberInfiniteTransition(label = "ubuntu_boot_spin")
    val orbitAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ubuntu_orbit_angle"
    )

    LaunchedEffect(Unit) {
        contentAlpha.animateTo(1f, animationSpec = tween(250, easing = FastOutSlowInEasing))
        bootProgress.animateTo(0.45f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        stageIndex = 1
        bootProgress.animateTo(0.82f, animationSpec = tween(430, easing = FastOutSlowInEasing))
        stageIndex = 2
        bootProgress.animateTo(1f, animationSpec = tween(350, easing = FastOutSlowInEasing))
        delay(60L)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(UbuntuAubergineDark, UbuntuAubergineDeep, Color(0xFF11070E))
                )
            )
            .testTag("ubuntu_boot_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .alpha(contentAlpha.value)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier.size(104.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = size.minDimension / 2f - 6.dp.toPx()
                    drawCircle(
                        color = Color.White.copy(alpha = 0.10f),
                        radius = radius,
                        style = Stroke(width = 3.dp.toPx())
                    )
                    val sweep = 115f
                    drawArc(
                        color = UbuntuOrange,
                        startAngle = orbitAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                    // Three Ubuntu-inspired orbital nodes
                    for (i in 0..2) {
                        val angleRad = Math.toRadians((orbitAngle + i * 120f).toDouble())
                        val cx = center.x + (radius * cos(angleRad)).toFloat()
                        val cy = center.y + (radius * sin(angleRad)).toFloat()
                        drawCircle(
                            color = Color.White,
                            radius = 4.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                    }
                }
                VeyraLogoMark(size = 56.dp, cornerRadius = 16.dp, showBorder = true)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "VEYRA",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp
                    ),
                    color = Color.White
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(UbuntuOrange.copy(alpha = 0.22f))
                        .border(1.dp, UbuntuOrange.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Ubuntu Xfce PC Mode",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFFFFD8C8)
                    )
                }
            }

            // Boot progress bar
            Box(
                modifier = Modifier
                    .width(280.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(bootProgress.value.coerceIn(0.05f, 1f))
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(UbuntuOrange)
                )
            }

            Text(
                text = bootStages.getOrElse(stageIndex) { bootStages.last() },
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.5.sp
                ),
                color = Color.White.copy(alpha = 0.78f)
            )
        }
    }
}

/**
 * Confirmation dialog shown when turning PC Mode ON or exiting PC Mode so the browser
 * relaunches cleanly into landscape fullscreen desktop mode (or back to mobile mode).
 */
@Composable
fun PcModeRelaunchDialog(
    enablingPcMode: Boolean,
    onConfirmRelaunch: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Computer,
                contentDescription = null,
                tint = UbuntuOrange
            )
        },
        title = {
            Text(
                text = if (enablingPcMode) {
                    stringResource(R.string.pc_mode_relaunch_title)
                } else {
                    stringResource(R.string.pc_mode_exit_title)
                },
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = if (enablingPcMode) {
                    stringResource(R.string.pc_mode_relaunch_message)
                } else {
                    stringResource(R.string.pc_mode_exit_message)
                },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmRelaunch,
                colors = ButtonDefaults.buttonColors(
                    containerColor = UbuntuOrange,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("pc_mode_relaunch_confirm_button")
            ) {
                Text(stringResource(R.string.pc_mode_relaunch_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.js_dialog_cancel))
            }
        }
    )
}
