package com.example.ui.premium

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.premium.PremiumNoticeSeverity
import com.example.premium.PremiumStatusNotice
import com.example.premium.TrustedPlanPricing
import com.example.ui.theme.SpaceGroteskFamily

@Immutable
internal data class PremiumPaywallPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgUpperMid: Color,
    val bgLowerMid: Color,
    val bgBottom: Color,
    val geoFacetPrimary: Color,
    val geoFacetSecondary: Color,
    val geoRingStroke: Color,
    val geoOrbGlow: Color,
    val topBarControlBg: Color,
    val topBarControlBorder: Color,
    val topBarContent: Color,
    val headingText: Color,
    val bodyText: Color,
    val mutedText: Color,
    val yellowAccent: Color,
    val yellowBullet: Color,
    val ctaContainer: Color,
    val ctaContent: Color,
    val highlightAccent: Color,
    val selectedCardBg: Color,
    val selectedCardBorder: Color,
    val selectedCardTitle: Color,
    val selectedCardSubtext: Color,
    val selectedCheckBg: Color,
    val selectedCheckIcon: Color,
    val unselectedCardBg: Color,
    val unselectedCardBorder: Color,
    val unselectedCardTitle: Color,
    val unselectedCardSubtext: Color,
    val unselectedRingBorder: Color,
    val bestValueBadgeBg: Color,
    val bestValueBadgeText: Color,
    val activeBadgeBg: Color,
    val activeBadgeText: Color,
    val crownHaloBg: Color,
    val crownStroke: Color,
    val crownFillTop: Color,
    val crownFillBottom: Color,
    val dialogContainer: Color,
    val dialogCardBg: Color,
    val dialogCardBorder: Color,
    val dialogTitle: Color,
    val dialogBody: Color,
    val dialogMuted: Color,
    val termsText: Color
)

internal fun darkPaywallPalette(): PremiumPaywallPalette = PremiumPaywallPalette(
    isDark = true,
    bgTop = Color(0xFF0A2463),
    bgUpperMid = Color(0xFF0F358C),
    bgLowerMid = Color(0xFF0A225C),
    bgBottom = Color(0xFF061336),
    geoFacetPrimary = Color(0xFF2B7FFF).copy(alpha = 0.16f),
    geoFacetSecondary = Color(0xFF00CFFF).copy(alpha = 0.10f),
    geoRingStroke = Color(0xFF6EC6FF).copy(alpha = 0.14f),
    geoOrbGlow = Color(0xFF1E88FF).copy(alpha = 0.22f),
    topBarControlBg = Color.White.copy(alpha = 0.12f),
    topBarControlBorder = Color.White.copy(alpha = 0.20f),
    topBarContent = Color.White,
    headingText = Color.White,
    bodyText = Color(0xFFF0F6FF),
    mutedText = Color(0xFFB7CEFA),
    yellowAccent = Color(0xFFFFD426),
    yellowBullet = Color(0xFFFFD426),
    ctaContainer = Color(0xFFFFD426),
    ctaContent = Color(0xFF0A1A3F),
    highlightAccent = Color(0xFF38CFFF),
    selectedCardBg = Color(0xFFF4F8FF),
    selectedCardBorder = Color(0xFFFFFFFF),
    selectedCardTitle = Color(0xFF0B1F4A),
    selectedCardSubtext = Color(0xFF3A5683),
    selectedCheckBg = Color(0xFF1A73E8),
    selectedCheckIcon = Color.White,
    unselectedCardBg = Color(0xFF0E2A6B).copy(alpha = 0.42f),
    unselectedCardBorder = Color.White.copy(alpha = 0.36f),
    unselectedCardTitle = Color.White,
    unselectedCardSubtext = Color(0xFFC2D7FF),
    unselectedRingBorder = Color.White.copy(alpha = 0.48f),
    bestValueBadgeBg = Color(0xFF1A73E8),
    bestValueBadgeText = Color.White,
    activeBadgeBg = Color(0xFF0D9488),
    activeBadgeText = Color.White,
    crownHaloBg = Color(0xFFFFD426).copy(alpha = 0.16f),
    crownStroke = Color(0xFFFFF3B0),
    crownFillTop = Color(0xFFFFE45E),
    crownFillBottom = Color(0xFFFFB703),
    dialogContainer = Color(0xFF0E1E44),
    dialogCardBg = Color(0xFF091633),
    dialogCardBorder = Color(0xFF264682),
    dialogTitle = Color.White,
    dialogBody = Color(0xFFE1EDFF),
    dialogMuted = Color(0xFFA9C3EB),
    termsText = Color(0xFFA9C3EB)
)

internal fun lightPaywallPalette(): PremiumPaywallPalette = PremiumPaywallPalette(
    isDark = false,
    bgTop = Color(0xFFE3F2FF),
    bgUpperMid = Color(0xFFCBE7FF),
    bgLowerMid = Color(0xFFB3DBFF),
    bgBottom = Color(0xFFDCEEFF),
    geoFacetPrimary = Color.White.copy(alpha = 0.46f),
    geoFacetSecondary = Color(0xFF2E86FF).copy(alpha = 0.11f),
    geoRingStroke = Color(0xFF1A73E8).copy(alpha = 0.13f),
    geoOrbGlow = Color(0xFF54AEFF).copy(alpha = 0.22f),
    topBarControlBg = Color.White.copy(alpha = 0.72f),
    topBarControlBorder = Color(0xFF1A73E8).copy(alpha = 0.18f),
    topBarContent = Color(0xFF0B1F4A),
    headingText = Color(0xFF091B42),
    bodyText = Color(0xFF102A5C),
    mutedText = Color(0xFF395885),
    yellowAccent = Color(0xFFFFD426),
    yellowBullet = Color(0xFFF4B400),
    ctaContainer = Color(0xFFFFD426),
    ctaContent = Color(0xFF091B42),
    highlightAccent = Color(0xFF1A73E8),
    selectedCardBg = Color.White,
    selectedCardBorder = Color(0xFF1A73E8),
    selectedCardTitle = Color(0xFF091B42),
    selectedCardSubtext = Color(0xFF3B5A87),
    selectedCheckBg = Color(0xFF1A73E8),
    selectedCheckIcon = Color.White,
    unselectedCardBg = Color.White.copy(alpha = 0.50f),
    unselectedCardBorder = Color.White.copy(alpha = 0.92f),
    unselectedCardTitle = Color(0xFF0B1F4A),
    unselectedCardSubtext = Color(0xFF3E5E8C),
    unselectedRingBorder = Color(0xFF1A73E8).copy(alpha = 0.36f),
    bestValueBadgeBg = Color(0xFF1A73E8),
    bestValueBadgeText = Color.White,
    activeBadgeBg = Color(0xFF0F766E),
    activeBadgeText = Color.White,
    crownHaloBg = Color.White.copy(alpha = 0.78f),
    crownStroke = Color(0xFFD98A00),
    crownFillTop = Color(0xFFFFDF4D),
    crownFillBottom = Color(0xFFF5A800),
    dialogContainer = Color(0xFFF7FBFF),
    dialogCardBg = Color(0xFFEAF3FF),
    dialogCardBorder = Color(0xFFC2DCFA),
    dialogTitle = Color(0xFF091B42),
    dialogBody = Color(0xFF1D3561),
    dialogMuted = Color(0xFF476694),
    termsText = Color(0xFF385785)
)

internal val VEYRA_PAYWALL_FEATURES: List<String> = listOf(
    "Ghost Mode Pro",
    "Permanent AES-256 Encrypted Private Storage",
    "Private DNS & Ad Blocker",
    "Advanced Privacy Protection",
    "Pro Customization",
    "Premium Browser Experience"
)

/**
 * Full-bleed blue gradient backdrop with layered geometric facets, curved sweeps,
 * and subtle architectural rings modeled on the Eggzy paywall composition.
 */
@Composable
internal fun PaywallGeometricBackground(
    palette: PremiumPaywallPalette,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to palette.bgTop,
                    0.35f to palette.bgUpperMid,
                    0.72f to palette.bgLowerMid,
                    1.0f to palette.bgBottom
                )
            )
        )

        // Soft upper radial glow behind crown & GO PREMIUM heading
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(palette.geoOrbGlow, Color.Transparent),
                center = Offset(w * 0.5f, h * 0.16f),
                radius = w * 0.78f
            ),
            radius = w * 0.78f,
            center = Offset(w * 0.5f, h * 0.16f)
        )

        // Layered diagonal facet sweeping from top-right to mid-left
        val upperFacet = Path().apply {
            moveTo(w * 0.34f, 0f)
            lineTo(w, 0f)
            lineTo(w, h * 0.30f)
            quadraticTo(w * 0.62f, h * 0.22f, w * 0.34f, 0f)
            close()
        }
        drawPath(path = upperFacet, color = palette.geoFacetPrimary)

        // Secondary crisp curved wave across mid-screen behind the feature list
        val midWave = Path().apply {
            moveTo(0f, h * 0.28f)
            cubicTo(
                w * 0.30f, h * 0.22f,
                w * 0.70f, h * 0.40f,
                w, h * 0.32f
            )
            lineTo(w, h * 0.54f)
            cubicTo(
                w * 0.68f, h * 0.60f,
                w * 0.28f, h * 0.44f,
                0f, h * 0.50f
            )
            close()
        }
        drawPath(path = midWave, color = palette.geoFacetSecondary)

        // Lower geometric corner sweep framing the plan cards and yellow CTA
        val lowerFacet = Path().apply {
            moveTo(0f, h * 0.68f)
            quadraticTo(w * 0.54f, h * 0.60f, w, h * 0.78f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(path = lowerFacet, color = palette.geoFacetPrimary)

        // Subtle overlapping architectural circles for Eggzy-style layered depth
        drawCircle(
            color = palette.geoRingStroke,
            radius = w * 0.48f,
            center = Offset(w * 0.92f, h * 0.14f),
            style = Stroke(width = 1.5.dp.toPx())
        )
        drawCircle(
            color = palette.geoRingStroke,
            radius = w * 0.36f,
            center = Offset(w * 0.06f, h * 0.44f),
            style = Stroke(width = 1.25.dp.toPx())
        )
        drawCircle(
            color = palette.geoRingStroke,
            radius = w * 0.56f,
            center = Offset(w * 0.86f, h * 0.88f),
            style = Stroke(width = 1.5.dp.toPx())
        )
    }
}

/**
 * Custom vector-drawn VEYRA Crown branding emblem displayed near the top of the paywall.
 */
@Composable
internal fun VeyraCrownEmblem(
    palette: PremiumPaywallPalette,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.testTag("premium_crown_branding"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(70.dp)
                .clip(CircleShape)
                .background(palette.crownHaloBg)
                .border(
                    width = 1.5.dp,
                    color = palette.yellowAccent.copy(alpha = if (palette.isDark) 0.55f else 0.72f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(38.dp)) {
                val w = size.width
                val h = size.height
                val crownPath = Path().apply {
                    moveTo(w * 0.12f, h * 0.76f)
                    lineTo(w * 0.08f, h * 0.34f)
                    lineTo(w * 0.32f, h * 0.54f)
                    lineTo(w * 0.50f, h * 0.20f)
                    lineTo(w * 0.68f, h * 0.54f)
                    lineTo(w * 0.92f, h * 0.34f)
                    lineTo(w * 0.88f, h * 0.76f)
                    close()
                }
                drawPath(
                    path = crownPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(palette.crownFillTop, palette.crownFillBottom)
                    )
                )
                drawPath(
                    path = crownPath,
                    color = palette.crownStroke,
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
                // Base crown band
                drawLine(
                    color = palette.crownFillBottom,
                    start = Offset(w * 0.14f, h * 0.85f),
                    end = Offset(w * 0.86f, h * 0.85f),
                    strokeWidth = 3.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // Three small jewel tips above peaks
                val jewelRadius = w * 0.055f
                drawCircle(color = palette.crownFillTop, radius = jewelRadius, center = Offset(w * 0.09f, h * 0.28f))
                drawCircle(color = palette.crownFillTop, radius = jewelRadius * 1.15f, center = Offset(w * 0.50f, h * 0.14f))
                drawCircle(color = palette.crownFillTop, radius = jewelRadius, center = Offset(w * 0.91f, h * 0.28f))
            }
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (isActive) palette.activeBadgeBg else palette.topBarControlBg,
            border = BorderStroke(1.dp, palette.topBarControlBorder)
        ) {
            Text(
                text = if (isActive) "VEYRA PREMIUM ACTIVE" else "VEYRA BROWSER",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                color = if (isActive) palette.activeBadgeText else palette.topBarContent
            )
        }
    }
}

/**
 * Clean vertical benefit list with crisp yellow bullet dots matching the Eggzy paywall layout.
 */
@Composable
internal fun PaywallFeatureList(
    features: List<String>,
    palette: PremiumPaywallPalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .testTag("premium_features_list"),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        features.forEachIndexed { index, label ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("premium_feature_item_$index"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(palette.yellowBullet)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = palette.bodyText,
                    lineHeight = 21.sp
                )
            }
        }
    }
}

/**
 * Selectable plan card designed after Eggzy.jpeg:
 * - Selected: bright light/white card with dark navy text and vivid blue circular checkmark.
 * - Unselected: translucent card with subtle crisp border and hollow circular indicator.
 */
@Composable
internal fun PaywallPlanCard(
    pricing: TrustedPlanPricing,
    selected: Boolean,
    isCurrentActivePlan: Boolean,
    showBestValueBadge: Boolean,
    palette: PremiumPaywallPalette,
    onClick: () -> Unit,
    testTagName: String
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) palette.selectedCardBg else palette.unselectedCardBg,
        animationSpec = tween(durationMillis = 180),
        label = "planCardBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) palette.selectedCardBorder else palette.unselectedCardBorder,
        animationSpec = tween(durationMillis = 180),
        label = "planCardBorder"
    )
    val titleColor = if (selected) palette.selectedCardTitle else palette.unselectedCardTitle
    val subtextColor = if (selected) palette.selectedCardSubtext else palette.unselectedCardSubtext

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .clip(RoundedCornerShape(20.dp))
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .testTag(testTagName),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        shadowElevation = if (selected) 6.dp else 0.dp,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.25.dp,
            color = borderColor
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = pricing.planType.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isCurrentActivePlan) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.activeBadgeBg
                        ) {
                            Text(
                                text = "ACTIVE",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = palette.activeBadgeText,
                                fontSize = 10.sp
                            )
                        }
                    } else if (showBestValueBadge) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.bestValueBadgeBg,
                            modifier = Modifier.testTag("premium_best_value_badge")
                        ) {
                            Text(
                                text = "Best Value",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.bestValueBadgeText,
                                fontSize = 10.sp
                            )
                        }
                    }
                }

                Text(
                    text = "${pricing.validityDays} Days • One-time payment",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor.copy(alpha = 0.88f)
                )

                Text(
                    text = "Manual renewal • No auto-billing",
                    style = MaterialTheme.typography.labelMedium,
                    color = subtextColor
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pricing.formattedPrice?.let { trustedPrice ->
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = trustedPrice,
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp,
                            color = titleColor
                        )
                        Text(
                            text = pricing.planType.intervalSuffix,
                            style = MaterialTheme.typography.labelSmall,
                            color = subtextColor
                        )
                    }
                }

                // Blue circular checkmark when selected; subtle hollow ring when unselected
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (selected) palette.selectedCheckBg else Color.Transparent)
                        .border(
                            width = if (selected) 0.dp else 1.75.dp,
                            color = if (selected) Color.Transparent else palette.unselectedRingBorder,
                            shape = CircleShape
                        )
                        .testTag(if (selected) "${testTagName}_selected_check" else "${testTagName}_unselected_ring"),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected plan",
                            tint = palette.selectedCheckIcon,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean, non-intrusive notice banner for server verification messages or offline states.
 */
@Composable
internal fun PaywallStatusNoticeBanner(
    notice: PremiumStatusNotice,
    palette: PremiumPaywallPalette,
    onDismiss: () -> Unit
) {
    val (accent, icon) = when (notice.severity) {
        PremiumNoticeSeverity.SUCCESS -> Color(0xFF16A34A) to Icons.Rounded.CheckCircle
        PremiumNoticeSeverity.INFO -> palette.highlightAccent to Icons.Rounded.Info
        PremiumNoticeSeverity.WARNING -> Color(0xFFD97706) to Icons.Rounded.Warning
        PremiumNoticeSeverity.ERROR -> Color(0xFFDC2626) to Icons.Rounded.ErrorOutline
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("premium_status_notice"),
        shape = RoundedCornerShape(16.dp),
        color = if (palette.isDark) {
            palette.dialogContainer.copy(alpha = 0.90f)
        } else {
            Color.White.copy(alpha = 0.92f)
        },
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(19.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = notice.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.dialogTitle
                )
                Text(
                    text = notice.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.dialogBody
                )
            }
            TextButton(onClick = onDismiss) {
                Text(
                    text = "OK",
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
