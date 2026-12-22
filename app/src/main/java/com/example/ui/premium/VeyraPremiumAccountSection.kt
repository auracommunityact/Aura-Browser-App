package com.example.ui.premium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upgrade
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.premium.PaymentHistoryEntry
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumPlanType
import com.example.premium.SubscriptionEntitlementStatus
import com.example.ui.theme.SpaceGroteskFamily
import java.text.DateFormat
import java.util.Date
import java.util.Locale

internal fun statusAccentColor(
    status: SubscriptionEntitlementStatus,
    palette: PremiumPaywallPalette
): Color = when (status) {
    SubscriptionEntitlementStatus.ACTIVE -> if (palette.isDark) Color(0xFF2DD4BF) else Color(0xFF0F766E)
    SubscriptionEntitlementStatus.PENDING,
    SubscriptionEntitlementStatus.PENDING_VERIFICATION -> palette.highlightAccent
    SubscriptionEntitlementStatus.AUTHENTICATION_REQUIRED,
    SubscriptionEntitlementStatus.PAST_DUE -> Color(0xFFD97706)
    SubscriptionEntitlementStatus.PAYMENT_FAILED,
    SubscriptionEntitlementStatus.HALTED -> Color(0xFFDC2626)
    SubscriptionEntitlementStatus.CANCELLED,
    SubscriptionEntitlementStatus.EXPIRED -> if (palette.isDark) Color(0xFFFCA5A5) else Color(0xFFB91C1C)
    SubscriptionEntitlementStatus.FREE -> palette.mutedText
}

internal fun formatDateOrDash(epochMs: Long?): String {
    if (epochMs == null || epochMs <= 0L) return "—"
    return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))
}

@Composable
internal fun PremiumStatusChip(
    status: SubscriptionEntitlementStatus,
    activePlan: PremiumPlanType?,
    expiryEpochMs: Long?,
    palette: PremiumPaywallPalette,
    modifier: Modifier = Modifier
) {
    val accent = statusAccentColor(status, palette)
    val label = remember(status, activePlan, expiryEpochMs) {
        when (status) {
            SubscriptionEntitlementStatus.ACTIVE -> {
                val planText = activePlan?.displayTitle ?: "Premium"
                val expText = expiryEpochMs?.let { " • Valid until ${formatDateOrDash(it)}" }.orEmpty()
                "$planText$expText"
            }
            else -> status.label
        }
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = if (palette.isDark) 0.22f else 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = modifier.testTag(
            if (status == SubscriptionEntitlementStatus.ACTIVE) "premium_active_status_pill"
            else "premium_status_pill_${status.name.lowercase(Locale.US)}"
        )
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = palette.headingText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun VeyraPremiumAccountManagementCard(
    entitlement: PremiumEntitlementSnapshot,
    isBusy: Boolean,
    isRefreshing: Boolean,
    isCancelling: Boolean,
    palette: PremiumPaywallPalette,
    onUpgradeToYearly: () -> Unit,
    onManageSubscription: () -> Unit,
    onRequestCancelSubscription: () -> Unit,
    onRefreshStatus: () -> Unit,
    onRestoreSubscription: () -> Unit
) {
    val cardBg = if (palette.isDark) {
        palette.dialogContainer.copy(alpha = 0.88f)
    } else {
        Color.White.copy(alpha = 0.90f)
    }
    val statusAccent = statusAccentColor(entitlement.status, palette)
    val canUpgradeToYearly =
        entitlement.isPremiumUnlocked() && entitlement.activePlan == PremiumPlanType.MONTHLY
    val canCancel =
        entitlement.isRecurringSubscription &&
            (entitlement.status == SubscriptionEntitlementStatus.ACTIVE ||
                entitlement.status == SubscriptionEntitlementStatus.PAST_DUE ||
                entitlement.status == SubscriptionEntitlementStatus.AUTHENTICATION_REQUIRED) &&
            !entitlement.cancelAtCycleEnd

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("premium_account_management_card"),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, palette.dialogCardBorder)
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreditCard,
                        contentDescription = null,
                        tint = palette.highlightAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Subscription Management",
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        color = palette.dialogTitle
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusAccent.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = entitlement.status.label,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusAccent,
                        fontSize = 10.sp
                    )
                }
            }

            HorizontalDivider(color = palette.dialogCardBorder.copy(alpha = 0.6f))

            AccountDetailRow("Current Plan", entitlement.activePlan?.displayTitle ?: "Free Plan", palette)
            AccountDetailRow("Activation Date", formatDateOrDash(entitlement.activatedAtEpochMs), palette)
            AccountDetailRow("Next Billing Date", formatDateOrDash(entitlement.nextBillingAtEpochMs), palette)
            AccountDetailRow("Expiration Date", formatDateOrDash(entitlement.currentPeriodEndEpochMs), palette)
            AccountDetailRow(
                "Auto-Renewal",
                if (entitlement.autoRenewEnabled) "Enabled" else "Off",
                palette
            )
            AccountDetailRow(
                "Last Payment Status",
                entitlement.lastPaymentStatus?.replaceFirstChar { it.titlecase(Locale.US) } ?: "—",
                palette
            )
            AccountDetailRow(
                "Cancellation Status",
                when (entitlement.cancellationStatus.lowercase(Locale.US)) {
                    "scheduled_at_cycle_end" -> "Ends at period end"
                    "cancelled" -> "Cancelled"
                    else -> "Active / None"
                },
                palette
            )
            entitlement.razorpaySubscriptionId?.let { subId ->
                AccountDetailRow("Razorpay Sub ID", subId, palette)
            }

            // Action Buttons
            Spacer(modifier = Modifier.height(2.dp))
            if (canUpgradeToYearly) {
                Button(
                    onClick = onUpgradeToYearly,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("premium_upgrade_to_yearly_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.ctaContainer,
                        contentColor = palette.ctaContent
                    )
                ) {
                    Icon(Icons.Rounded.Upgrade, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Upgrade to Yearly", fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRefreshStatus,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("premium_refresh_status_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.dialogCardBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = palette.highlightAccent
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = palette.highlightAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Refresh Status", color = palette.dialogTitle, fontSize = 12.sp, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onManageSubscription,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("premium_manage_subscription_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.dialogCardBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        Icons.Rounded.Autorenew,
                        contentDescription = null,
                        tint = palette.highlightAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Manage", color = palette.dialogTitle, fontSize = 12.sp, maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onRestoreSubscription,
                    enabled = !isBusy,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("premium_restore_subscription_button")
                ) {
                    Text(
                        "Restore Subscription",
                        color = palette.highlightAccent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp
                    )
                }

                if (canCancel) {
                    TextButton(
                        onClick = onRequestCancelSubscription,
                        enabled = !isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("premium_cancel_subscription_button")
                    ) {
                        if (isCancelling) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFFDC2626)
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Cancel,
                                contentDescription = null,
                                tint = Color(0xFFDC2626),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "Cancel Subscription",
                            color = Color(0xFFDC2626),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }

            // Verified Payment History
            if (entitlement.paymentHistory.isNotEmpty()) {
                HorizontalDivider(color = palette.dialogCardBorder.copy(alpha = 0.6f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = palette.highlightAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Payment History",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = palette.dialogTitle
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("premium_payment_history_list"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    entitlement.paymentHistory.take(10).forEach { entry ->
                        PaymentHistoryRow(entry = entry, palette = palette)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountDetailRow(
    label: String,
    value: String,
    palette: PremiumPaywallPalette
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = palette.dialogMuted
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = palette.dialogTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PaymentHistoryRow(
    entry: PaymentHistoryEntry,
    palette: PremiumPaywallPalette
) {
    val isFailed = entry.status.equals("failed", ignoreCase = true)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.dialogCardBg,
        border = BorderStroke(1.dp, palette.dialogCardBorder.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${entry.plan?.displayTitle ?: "Premium"} • ${formatDateOrDash(entry.paidAtEpochMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.dialogTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.paymentId,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.dialogMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                entry.formattedAmount?.let { amt ->
                    Text(
                        text = amt,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.dialogTitle
                    )
                }
                Text(
                    text = entry.status.replaceFirstChar { it.titlecase(Locale.US) },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isFailed) Color(0xFFDC2626) else Color(0xFF16A34A),
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
internal fun CancelSubscriptionConfirmDialog(
    planTitle: String,
    expiryEpochMs: Long?,
    palette: PremiumPaywallPalette,
    onConfirmCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("premium_cancel_subscription_dialog"),
        containerColor = palette.dialogContainer,
        titleContentColor = palette.dialogTitle,
        textContentColor = palette.dialogBody,
        title = {
            Text(
                text = "Cancel $planTitle?",
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            val endText = expiryEpochMs?.let { formatDateOrDash(it) } ?: "the end of your billing cycle"
            Text(
                text = "This cancels recurring billing directly on Razorpay. Auto-renewal will stop immediately and your Premium access stays active until $endText.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.dialogBody
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmCancel,
                modifier = Modifier.testTag("premium_confirm_cancel_subscription_button"),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFDC2626),
                    contentColor = Color.White
                )
            ) {
                Text("Confirm Cancel", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("premium_keep_subscription_button")
            ) {
                Text("Keep Plan", color = palette.highlightAccent)
            }
        }
    )
}
