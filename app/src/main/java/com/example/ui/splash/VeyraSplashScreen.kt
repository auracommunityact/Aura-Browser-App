package com.example.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.designsystem.VeyraLogoMark
import com.example.ui.theme.VeyraDeepBlue
import com.example.ui.theme.VeyraElectricCyan
import com.example.ui.theme.VeyraIceMuted
import com.example.ui.theme.VeyraIceWhite
import com.example.ui.theme.VeyraMidnightNavy
import kotlinx.coroutines.delay

/**
 * Brief, refined VEYRA Browser splash screen with Midnight Navy canvas,
 * subtle Electric Cyan halo pulse, official logo, and tagline.
 */
@Composable
fun VeyraSplashScreen(
    onFinished: () -> Unit
) {
    val contentAlpha = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.88f) }

    val pulseTransition = rememberInfiniteTransition(label = "veyra_splash_pulse")
    val ringScale by pulseTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_scale"
    )
    val ringAlpha by pulseTransition.animateFloat(
        initialValue = 0.32f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_alpha"
    )

    LaunchedEffect(Unit) {
        contentAlpha.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        logoScale.animateTo(1f, animationSpec = tween(360, easing = FastOutSlowInEasing))
        delay(650L)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(VeyraMidnightNavy, VeyraDeepBlue.copy(alpha = 0.55f), VeyraMidnightNavy)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("veyra_splash_screen")
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .alpha(contentAlpha.value),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(134.dp)
                        .scale(ringScale)
                        .border(
                            width = 1.5.dp,
                            color = VeyraElectricCyan.copy(alpha = ringAlpha),
                            shape = CircleShape
                        )
                )
                VeyraLogoMark(
                    size = 96.dp,
                    cornerRadius = 26.dp,
                    showBorder = true,
                    modifier = Modifier.scale(logoScale.value)
                )
            }

            Spacer(Modifier.height(26.dp))

            Text(
                text = "VEYRA",
                style = MaterialTheme.typography.displaySmall.copy(
                    letterSpacing = 5.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = VeyraIceWhite
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = VeyraElectricCyan
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 28.dp)
                .alpha(contentAlpha.value),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.developer_name),
                style = MaterialTheme.typography.labelMedium,
                color = VeyraIceMuted
            )
        }
    }
}
