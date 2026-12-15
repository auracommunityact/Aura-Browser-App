package com.example.ui.premium

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.auth.AuthUserProfile
import com.example.premium.PremiumBillingConfig
import com.example.premium.PremiumFeature
import com.example.premium.PremiumNoticeSeverity
import com.example.premium.PremiumPlanType
import com.example.premium.PremiumStatusNotice
import com.example.premium.PremiumUiState
import com.example.premium.SubscriptionEntitlementStatus
import com.example.premium.TrustedPlanPricing
import java.text.DateFormat
import java.util.Date

private val SpaceBg = Color(0xFF060B17)
private val CardNavy = Color(0xFF0E172B)
private val CardNavyElevated = Color(0xFF13203A)
private val CyanAccent = Color(0xFF00CFFF)
private val GoldAccent = Color(0xFFFFC94D)
private val GoldSoft = Color(0xFFFFE18C)
private val SubtleInk = Color(0xFFA9BDD8)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VeyraPremiumScreen(
    uiState: PremiumUiState,
    signedInUser: AuthUserProfile?,
    onBack: () -> Unit,
    onSelectPlan: (PremiumPlanType) -> Unit,
    onRequestSubscribe: (PremiumPlanType) -> Unit,
    onConfirmLivePaymentLink: () -> Unit,
    onDismissSubscribeConfirmation: () -> Unit,
    onCheckOrRestoreStatus: () -> Unit,
    onOpenVerifyPaymentId: () -> Unit,
    onDismissVerifyPaymentId: () -> Unit,
    onSubmitVerifyPaymentId: (String) -> Unit,
    onOpenSignIn: () -> Unit,
    onClearNotice: () -> Unit
) {
    BackHandler(onBack = onBack)

    val isActive = uiState.isPremiumActive
    val selectedPlan = uiState.selectedPlan
    val monthlyPricing = uiState.plans[PremiumPlanType.MONTHLY] ?: TrustedPlanPricing(PremiumPlanType.MONTHLY)
    val yearlyPricing = uiState.plans[PremiumPlanType.YEARLY] ?: TrustedPlanPricing(PremiumPlanType.YEARLY)
    val selectedPricing = uiState.plans[selectedPlan] ?: TrustedPlanPricing(selectedPlan)

    val formattedActivatedAt = remember(uiState.entitlement.activatedAtEpochMs) {
        uiState.entitlement.activatedAtEpochMs?.let { epochMs ->
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))
        }
    }
    val formattedExpiry = remember(uiState.entitlement.currentPeriodEndEpochMs) {
        uiState.entitlement.currentPeriodEndEpochMs?.let { epochMs ->
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("veyra_premium_screen"),
        containerColor = SpaceBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = "👑", fontSize = 18.sp)
                        Text(
                            text = stringResource(R.string.premium_screen_title),
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("premium_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onCheckOrRestoreStatus,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.testTag("premium_refresh_action")
                    ) {
                        if (uiState.isRefreshingStatus) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = CyanAccent
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Check premium status",
                                tint = CyanAccent
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SpaceBg,
                    titleContentColor = Color.White
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            SpaceBg,
                            Color(0xFF0A1428),
                            SpaceBg
                        )
                    )
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .testTag("veyra_premium_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Futuristic Hero Header (preserved design)
                item {
                    PremiumHeroBanner(
                        isActive = isActive,
                        entitlementStatus = uiState.entitlement.status,
                        activePlan = uiState.entitlement.activePlan,
                        formattedExpiry = formattedExpiry,
                        signedInUser = signedInUser
                    )
                }

                // 2. Highlighted locked feature context banner
                if (uiState.highlightedFeature != null && !isActive) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("premium_highlighted_feature_banner"),
                            shape = RoundedCornerShape(16.dp),
                            color = GoldAccent.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = GoldAccent,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Unlock ${uiState.highlightedFeature.title}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = GoldSoft
                                    )
                                    Text(
                                        text = uiState.highlightedFeature.shortBenefit,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFE2EBF7)
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Payment / Verification Status Notice Banner
                item {
                    AnimatedVisibility(visible = uiState.statusNotice != null) {
                        uiState.statusNotice?.let { notice ->
                            PremiumNoticeCard(
                                notice = notice,
                                onDismiss = onClearNotice
                            )
                        }
                    }
                }

                // 4. Current Premium Status Details (when signed in)
                if (signedInUser != null) {
                    item {
                        SubscriptionStatusCard(
                            status = uiState.entitlement.status,
                            activePlan = uiState.entitlement.activePlan,
                            lastPaymentId = uiState.entitlement.lastPaymentId,
                            formattedActivatedAt = formattedActivatedAt,
                            formattedExpiry = formattedExpiry,
                            verifiedByServer = uiState.entitlement.verifiedByServer,
                            accountEmail = signedInUser.email
                        )
                    }
                }

                // 5. Manual Renewal Plans Section (Monthly 30 Days & Yearly 365 Days)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Choose Your Plan",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = CyanAccent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = "MANUAL RENEWAL",
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = CyanAccent,
                                    letterSpacing = 0.6.sp
                                )
                            }
                        }

                        PlanSelectionCard(
                            pricing = monthlyPricing,
                            selected = selectedPlan == PremiumPlanType.MONTHLY,
                            isCurrentActivePlan = isActive && uiState.entitlement.activePlan == PremiumPlanType.MONTHLY,
                            badgeLabel = "30 DAYS",
                            onClick = { onSelectPlan(PremiumPlanType.MONTHLY) },
                            testTagName = "plan_card_monthly"
                        )

                        PlanSelectionCard(
                            pricing = yearlyPricing,
                            selected = selectedPlan == PremiumPlanType.YEARLY,
                            isCurrentActivePlan = isActive && uiState.entitlement.activePlan == PremiumPlanType.YEARLY,
                            badgeLabel = "365 DAYS",
                            onClick = { onSelectPlan(PremiumPlanType.YEARLY) },
                            testTagName = "plan_card_yearly"
                        )

                        if (isActive) {
                            Text(
                                text = "Renewing early automatically extends your existing expiry date by 30 or 365 days once verified.",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldSoft,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }

                // 6. Separate Subscribe Monthly & Subscribe Yearly Buttons + Verification Controls
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (signedInUser == null) {
                            Button(
                                onClick = onOpenSignIn,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .testTag("premium_signin_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanAccent,
                                    contentColor = Color(0xFF041322)
                                )
                            ) {
                                Text(
                                    text = "Sign In with Google to Purchase Premium",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        } else {
                            // Separate Subscribe Monthly Button (https://rzp.io/rzp/r4S9hTKY)
                            Button(
                                onClick = { onRequestSubscribe(PremiumPlanType.MONTHLY) },
                                enabled = !uiState.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("premium_subscribe_monthly_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanAccent,
                                    contentColor = Color(0xFF041322),
                                    disabledContainerColor = CyanAccent.copy(alpha = 0.35f),
                                    disabledContentColor = Color(0xFF041322).copy(alpha = 0.7f)
                                )
                            ) {
                                if (uiState.isInitiatingPaymentLink && uiState.selectedPlan == PremiumPlanType.MONTHLY) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF041322)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Opening Monthly Payment Link...",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Text(
                                        text = "👑 Subscribe Monthly",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            // Separate Subscribe Yearly Button (https://rzp.io/rzp/dQdoEXA)
                            Button(
                                onClick = { onRequestSubscribe(PremiumPlanType.YEARLY) },
                                enabled = !uiState.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .testTag("premium_subscribe_yearly_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GoldAccent,
                                    contentColor = Color(0xFF141106),
                                    disabledContainerColor = GoldAccent.copy(alpha = 0.35f),
                                    disabledContentColor = Color(0xFF141106).copy(alpha = 0.7f)
                                )
                            ) {
                                if (uiState.isInitiatingPaymentLink && uiState.selectedPlan == PremiumPlanType.YEARLY) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF141106)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Opening Yearly Payment Link...",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Text(
                                        text = "👑 Subscribe Yearly",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onCheckOrRestoreStatus,
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("premium_restore_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = CyanAccent
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Check / Restore Premium Status",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (signedInUser != null) {
                            OutlinedButton(
                                onClick = onOpenVerifyPaymentId,
                                enabled = !uiState.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("premium_verify_payment_id_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = GoldSoft
                                )
                            ) {
                                if (uiState.isVerifyingPayment) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = GoldSoft
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Verifying Payment ID...",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.ReceiptLong,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Verify with Razorpay Payment ID",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // 7. Premium Features List
                item {
                    Text(
                        text = "Included with VEYRA Premium",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(PremiumFeature.entries, key = { it.id }) { feature ->
                    PremiumFeatureCard(
                        feature = feature,
                        isUnlocked = isActive,
                        isHighlighted = uiState.highlightedFeature == feature && !isActive
                    )
                }

                // 8. Core Free Promise & Zero-Trust Verification Footer
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = CardNavy,
                        border = BorderStroke(1.dp, Color(0xFF1F3052))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = CyanAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Manual Renewal & Server-Verified Activation",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Text(
                                text = "Both Monthly (30 days) and Yearly (365 days) plans are one-time manual renewals with no automatic recurring charges. Returning from Razorpay never unlocks Premium on its own — access activates strictly after backend Razorpay API and signed webhook verification by ${PremiumBillingConfig.PUBLISHER_NAME}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SubtleInk
                            )
                            if (!uiState.backendReadiness.verificationEndpointAvailable ||
                                !uiState.backendReadiness.statusEndpointAvailable
                            ) {
                                Text(
                                    text = "Backend sync notice: Deploy the updated Cloudflare Worker payment-link & webhook routes so verified entitlements can sync live.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GoldSoft
                                )
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    // Explicit LIVE Payment Link Confirmation Dialog
    val confirmationPlan = uiState.pendingConfirmationPlan
    if (confirmationPlan != null) {
        val confirmPricing = uiState.plans[confirmationPlan] ?: selectedPricing
        val projectedExpiryLabel = remember(confirmationPlan, uiState.entitlement) {
            val projectedMs = uiState.entitlement.projectedExpiryAfterRenewal(confirmationPlan)
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(projectedMs))
        }
        AlertDialog(
            onDismissRequest = onDismissSubscribeConfirmation,
            modifier = Modifier.testTag("premium_live_confirm_dialog"),
            containerColor = CardNavyElevated,
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD5E2F2),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(text = "👑", fontSize = 18.sp)
                    Text(
                        text = if (isActive) "Confirm Early Renewal" else "Confirm ${confirmationPlan.displayTitle}",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "You are about to open the official Razorpay Payment Link for VEYRA ${confirmationPlan.displayTitle}."
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CardNavy,
                        border = BorderStroke(1.dp, Color(0xFF233960))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Plan: ${confirmationPlan.displayTitle} (${confirmationPlan.validityDays} days)",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                            Text(
                                text = "Billing: Manual renewal only • No automatic recurring billing",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanAccent
                            )
                            Text(
                                text = "Payment Link: ${confirmPricing.paymentLinkUrl}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SubtleInk
                            )
                            confirmPricing.formattedPrice?.let { trustedPrice ->
                                Text(
                                    text = "Verified Price: $trustedPrice ${confirmationPlan.intervalSuffix}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = GoldSoft
                                )
                            }
                            if (isActive) {
                                Text(
                                    text = "Early Renewal: Extends your active expiry to $projectedExpiryLabel once verified.",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GoldSoft
                                )
                            }
                            signedInUser?.email?.takeIf { it.isNotBlank() }?.let { email ->
                                Text(
                                    text = "Account Email: $email",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFD5E4F7)
                                )
                            }
                        }
                    }
                    Text(
                        text = "Important: Enter your same Google account email on Razorpay. Premium activates strictly after our backend verifies your payment via Razorpay APIs and webhooks.",
                        style = MaterialTheme.typography.labelSmall,
                        color = SubtleInk
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmLivePaymentLink,
                    modifier = Modifier.testTag("premium_confirm_live_checkout_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoldAccent,
                        contentColor = Color(0xFF141106)
                    )
                ) {
                    Text(
                        text = "Open Razorpay Payment Link",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissSubscribeConfirmation,
                    modifier = Modifier.testTag("premium_cancel_confirm_button")
                ) {
                    Text(text = "Cancel", color = CyanAccent)
                }
            }
        )
    }

    // Optional Backend Payment ID Verification Dialog (`pay_...`)
    if (uiState.showVerifyPaymentIdDialog) {
        var paymentIdInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismissVerifyPaymentId,
            modifier = Modifier.testTag("premium_verify_payment_id_dialog"),
            containerColor = CardNavyElevated,
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD5E2F2),
            title = {
                Text(
                    text = "Verify Razorpay Payment ID",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Completed payment on Razorpay? Enter your Razorpay Payment ID (starts with pay_) from your payment receipt so VEYRA servers can verify it directly via Razorpay APIs.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = paymentIdInput,
                        onValueChange = { paymentIdInput = it },
                        singleLine = true,
                        label = { Text("Razorpay Payment ID") },
                        placeholder = { Text("pay_...") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("premium_payment_id_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = Color(0xFF2B436E),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedLabelColor = CyanAccent,
                            unfocusedLabelColor = SubtleInk
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onSubmitVerifyPaymentId(paymentIdInput) },
                    enabled = paymentIdInput.trim().isNotEmpty(),
                    modifier = Modifier.testTag("premium_submit_payment_id_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoldAccent,
                        contentColor = Color(0xFF141106)
                    )
                ) {
                    Text(text = "Verify on Server", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissVerifyPaymentId,
                    modifier = Modifier.testTag("premium_cancel_verify_payment_id_button")
                ) {
                    Text(text = "Cancel", color = CyanAccent)
                }
            }
        )
    }
}

@Composable
private fun PremiumHeroBanner(
    isActive: Boolean,
    entitlementStatus: SubscriptionEntitlementStatus,
    activePlan: PremiumPlanType?,
    formattedExpiry: String?,
    signedInUser: AuthUserProfile?
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(
            1.dp,
            if (isActive) GoldAccent.copy(alpha = 0.65f) else CyanAccent.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF0E1B36),
                            Color(0xFF13264A),
                            Color(0xFF1F1D14)
                        )
                    )
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(GoldAccent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "👑", fontSize = 26.sp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isActive) "VEYRA Premium Unlocked" else "Upgrade to VEYRA Premium",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = "By ${PremiumBillingConfig.PUBLISHER_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = GoldSoft
                    )
                }
            }

            Text(
                text = if (isActive) {
                    val planSummary = activePlan?.displayTitle ?: "Premium"
                    val expirySuffix = formattedExpiry?.let { " • Valid until $it (manual renewal)" } ?: ""
                    "Your verified $planSummary is active$expirySuffix."
                } else {
                    "Unlock next-generation privacy with Ghost Mode Pro, permanent AES-256 Encrypted Private Storage, Private DNS & Ad Blocker, and Pro customization."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFD7E4F5)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isActive) GoldAccent.copy(alpha = 0.22f) else CyanAccent.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = entitlementStatus.label,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isActive) GoldSoft else CyanAccent
                    )
                }
                if (signedInUser != null) {
                    Text(
                        text = signedInUser.email.ifBlank { signedInUser.displayName },
                        style = MaterialTheme.typography.labelSmall,
                        color = SubtleInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SubscriptionStatusCard(
    status: SubscriptionEntitlementStatus,
    activePlan: PremiumPlanType?,
    lastPaymentId: String?,
    formattedActivatedAt: String?,
    formattedExpiry: String?,
    verifiedByServer: Boolean,
    accountEmail: String
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("premium_status_card"),
        shape = RoundedCornerShape(18.dp),
        color = CardNavy,
        border = BorderStroke(1.dp, Color(0xFF213458))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Premium Status",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = status.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = when (status) {
                        SubscriptionEntitlementStatus.ACTIVE -> GoldAccent
                        SubscriptionEntitlementStatus.PENDING_VERIFICATION -> CyanAccent
                        SubscriptionEntitlementStatus.FREE -> SubtleInk
                        else -> Color(0xFFFF8A80)
                    }
                )
            }

            if (accountEmail.isNotBlank()) {
                Text(
                    text = "Account: $accountEmail",
                    style = MaterialTheme.typography.bodySmall,
                    color = SubtleInk
                )
            }
            activePlan?.let { plan ->
                Text(
                    text = "Plan: ${plan.displayTitle} (${plan.validityDays} days • Manual renewal)",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFD5E4F7)
                )
            }
            if (formattedActivatedAt != null) {
                Text(
                    text = "Activated On: $formattedActivatedAt",
                    style = MaterialTheme.typography.bodySmall,
                    color = SubtleInk
                )
            }
            if (formattedExpiry != null) {
                Text(
                    text = "Expires On: $formattedExpiry",
                    style = MaterialTheme.typography.bodySmall,
                    color = GoldSoft
                )
            }
            if (!lastPaymentId.isNullOrBlank()) {
                Text(
                    text = "Verified Payment ID: $lastPaymentId",
                    style = MaterialTheme.typography.labelSmall,
                    color = SubtleInk
                )
            }
            Text(
                text = if (verifiedByServer) {
                    "Verified by VEYRA Payments Server • No automatic recurring billing"
                } else {
                    "Not yet server-verified for active Premium access"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (verifiedByServer) CyanAccent else SubtleInk
            )
        }
    }
}

@Composable
private fun PlanSelectionCard(
    pricing: TrustedPlanPricing,
    selected: Boolean,
    isCurrentActivePlan: Boolean,
    badgeLabel: String,
    onClick: () -> Unit,
    testTagName: String
) {
    val borderColor = when {
        isCurrentActivePlan -> GoldAccent
        selected -> CyanAccent
        else -> Color(0xFF23375A)
    }
    val containerColor = when {
        selected -> CardNavyElevated
        else -> CardNavy
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTagName),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(if (selected || isCurrentActivePlan) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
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
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isCurrentActivePlan) {
                            GoldAccent.copy(alpha = 0.22f)
                        } else {
                            CyanAccent.copy(alpha = 0.16f)
                        }
                    ) {
                        Text(
                            text = if (isCurrentActivePlan) "ACTIVE" else badgeLabel,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isCurrentActivePlan) GoldSoft else CyanAccent,
                            fontSize = 10.sp
                        )
                    }
                }
                Text(
                    text = pricing.planType.billingCycleSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = SubtleInk
                )
                Text(
                    text = "Razorpay Link: ${pricing.paymentLinkUrl}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF7FA2CC),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(horizontalAlignment = Alignment.End) {
                val trustedPrice = pricing.formattedPrice
                if (trustedPrice != null) {
                    Text(
                        text = trustedPrice,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = GoldSoft
                    )
                    Text(
                        text = pricing.planType.intervalSuffix,
                        style = MaterialTheme.typography.labelSmall,
                        color = SubtleInk
                    )
                } else {
                    Text(
                        text = "${pricing.validityDays} Days",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = GoldSoft
                    )
                    Text(
                        text = "One-time",
                        style = MaterialTheme.typography.labelSmall,
                        color = SubtleInk
                    )
                }
            }
        }
    }
}

@Composable
private fun PremiumFeatureCard(
    feature: PremiumFeature,
    isUnlocked: Boolean,
    isHighlighted: Boolean
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("premium_feature_card_${feature.id}"),
        shape = RoundedCornerShape(16.dp),
        color = if (isHighlighted) Color(0xFF18243E) else CardNavy,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isHighlighted -> GoldAccent.copy(alpha = 0.7f)
                isUnlocked -> GoldAccent.copy(alpha = 0.35f)
                else -> Color(0xFF1E3050)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isUnlocked) GoldAccent.copy(alpha = 0.16f)
                        else CyanAccent.copy(alpha = 0.12f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isUnlocked) Icons.Default.CheckCircle else Icons.Default.Shield,
                    contentDescription = null,
                    tint = if (isUnlocked) GoldAccent else CyanAccent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = feature.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = feature.shortBenefit,
                    style = MaterialTheme.typography.bodySmall,
                    color = SubtleInk
                )
            }

            PremiumCrownBadge(
                isLocked = !isUnlocked,
                compact = true,
                testTagName = "premium_feature_badge_${feature.id}"
            )
        }
    }
}

@Composable
private fun PremiumNoticeCard(
    notice: PremiumStatusNotice,
    onDismiss: () -> Unit
) {
    val (accent, icon) = when (notice.severity) {
        PremiumNoticeSeverity.SUCCESS -> GoldAccent to Icons.Default.CheckCircle
        PremiumNoticeSeverity.INFO -> CyanAccent to Icons.Default.Info
        PremiumNoticeSeverity.WARNING -> Color(0xFFFFB74D) to Icons.Default.Warning
        PremiumNoticeSeverity.ERROR -> Color(0xFFFF6E6E) to Icons.Default.ErrorOutline
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("premium_status_notice"),
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = notice.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = notice.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFE0ECF9)
                )
            }
            TextButton(onClick = onDismiss) {
                Text(text = "OK", color = accent, fontWeight = FontWeight.Bold)
            }
        }
    }
}
