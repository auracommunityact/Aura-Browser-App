package com.example.ui.premium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.SubscriptionEntitlementStatus

private val CrownGold = Color(0xFFFFC94D)
private val CrownGoldSoft = Color(0xFFFFE08A)
private val PremiumDeepNavy = Color(0xFF0D162C)
private val PremiumCyanGlow = Color(0xFF00CFFF)

/**
 * Compact visual indicator for VEYRA Premium features.
 * - Locked Premium feature: displays `👑` crown + lock icon (`Icons.Default.Lock`).
 * - Active verified Premium feature: displays `👑` crown (and optional compact "PRO" pill).
 * - Free features MUST NOT render this badge.
 */
@Composable
fun PremiumCrownBadge(
    isLocked: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = true,
    testTagName: String? = null
) {
    val accessibilityDesc = if (isLocked) {
        stringResource(R.string.premium_badge_locked_desc)
    } else {
        stringResource(R.string.premium_badge_unlocked_desc)
    }

    val badgeBg = if (isLocked) {
        CrownGold.copy(alpha = 0.14f)
    } else {
        CrownGold.copy(alpha = 0.20f)
    }
    val borderColor = if (isLocked) {
        CrownGold.copy(alpha = 0.45f)
    } else {
        CrownGold.copy(alpha = 0.72f)
    }

    Surface(
        modifier = modifier
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .semantics { contentDescription = accessibilityDesc },
        shape = RoundedCornerShape(999.dp),
        color = badgeBg,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 7.dp else 10.dp,
                vertical = if (compact) 3.dp else 4.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "👑",
                fontSize = if (compact) 11.sp else 13.sp
            )
            if (isLocked) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(if (compact) 12.dp else 14.dp),
                    tint = CrownGold
                )
            } else if (!compact) {
                Text(
                    text = "PRO",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = CrownGoldSoft,
                    letterSpacing = 0.6.sp
                )
            }
        }
    }
}

/**
 * High-visibility futuristic entry card for opening the VEYRA Premium subscription hub
 * from the browser menu, Home menu, Settings, or Account Profile.
 */
@Composable
fun VeyraPremiumEntryCard(
    entitlement: PremiumEntitlementSnapshot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTagName: String = "veyra_premium_entry_card"
) {
    val isActive = entitlement.isPremiumUnlocked()
    val statusText = when {
        isActive -> {
            val planLabel = entitlement.activePlan?.displayTitle?.let { "$it Active" } ?: "Active"
            "Verified $planLabel • All Pro tools unlocked"
        }
        entitlement.status == SubscriptionEntitlementStatus.PENDING_VERIFICATION ->
            "Verification pending • Tap to check status"
        entitlement.status == SubscriptionEntitlementStatus.EXPIRED ->
            "Subscription expired • Renew to unlock Pro tools"
        entitlement.status == SubscriptionEntitlementStatus.CANCELLED ->
            "Subscription cancelled • Resubscribe anytime"
        else ->
            "Unlock Ghost Mode Pro, Encrypted Vault & Private DNS"
    }

    val cardBrush = if (isActive) {
        Brush.horizontalGradient(
            colors = listOf(
                Color(0xFF14213D),
                Color(0xFF1D2A4A),
                Color(0xFF282414)
            )
        )
    } else {
        Brush.horizontalGradient(
            colors = listOf(
                PremiumDeepNavy,
                Color(0xFF122342),
                Color(0xFF0E2B3D)
            )
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTagName),
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) CrownGold.copy(alpha = 0.65f) else PremiumCyanGlow.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBrush)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CrownGold.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "👑",
                    fontSize = 18.sp
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isActive) "VEYRA Premium Active" else "VEYRA Premium",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isActive) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Verified active subscription",
                            modifier = Modifier.size(15.dp),
                            tint = CrownGold
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = CrownGold.copy(alpha = 0.22f)
                        ) {
                            Text(
                                text = "PRO",
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = CrownGoldSoft,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB8CCE4),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open VEYRA Premium",
                tint = if (isActive) CrownGold else PremiumCyanGlow,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
