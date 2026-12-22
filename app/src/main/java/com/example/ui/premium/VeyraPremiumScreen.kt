package com.example.ui.premium

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.auth.AuthUserProfile
import com.example.premium.PremiumBillingConfig
import com.example.premium.PremiumPlanType
import com.example.premium.PremiumUiState
import com.example.premium.SubscriptionEntitlementStatus
import com.example.premium.TrustedPlanPricing
import com.example.settings.ThemeMode
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.resolveVeyraDarkState
import java.text.DateFormat
import java.util.Date

@Composable
fun VeyraPremiumScreen(
    uiState: PremiumUiState,
    signedInUser: AuthUserProfile?,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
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
    onClearNotice: () -> Unit,
    onUpgradeToYearly: () -> Unit = {},
    onManageSubscription: () -> Unit = {},
    onRequestCancelSubscription: () -> Unit = {},
    onConfirmCancelSubscription: () -> Unit = {},
    onDismissCancelSubscription: () -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val systemDark = isSystemInDarkTheme()
    val isDark = resolveVeyraDarkState(
        themeMode = themeMode,
        isPrivate = false,
        systemDark = systemDark
    )
    val palette = remember(isDark) {
        if (isDark) darkPaywallPalette() else lightPaywallPalette()
    }

    // Keep system status/navigation bar icons readable against the active paywall theme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("veyra_premium_screen")
            .semantics {
                contentDescription = if (isDark) "VEYRA Premium Dark Theme" else "VEYRA Premium Light Theme"
            }
    ) {
        // 1. Full-bleed Eggzy-inspired blue gradient & layered geometric backdrop
        PaywallGeometricBackground(
            palette = palette,
            modifier = Modifier.testTag(if (isDark) "premium_bg_dark" else "premium_bg_light")
        )

        // 2. Scrollable responsive paywall content safely inset for notches & nav bars
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Floating Navigation Row: Close (top-left), Theme Toggle + Restore Purchases (top-right)
            PaywallTopBar(
                isDark = isDark,
                isRefreshing = uiState.isRefreshingStatus,
                isBusy = uiState.isBusy,
                palette = palette,
                onBack = onBack,
                onToggleTheme = {
                    val nextMode = if (isDark) ThemeMode.LIGHT else ThemeMode.DARK
                    onThemeModeChange(nextMode)
                },
                onRestorePurchases = onCheckOrRestoreStatus
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .testTag("veyra_premium_list"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(6.dp))

                // 3. VEYRA Crown Branding near top
                VeyraCrownEmblem(
                    palette = palette,
                    isActive = isActive
                )

                Spacer(modifier = Modifier.height(14.dp))

                // 4. Large Centered "GO PREMIUM" Heading
                Text(
                    text = "GO PREMIUM",
                    style = MaterialTheme.typography.displayLarge,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 34.sp,
                    lineHeight = 38.sp,
                    letterSpacing = 0.8.sp,
                    color = palette.headingText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("premium_heading_go_premium")
                )

                // Compact verified status pill covering all 9 canonical lifecycle states
                if (isActive) {
                    Spacer(modifier = Modifier.height(10.dp))
                    PremiumStatusChip(
                        status = SubscriptionEntitlementStatus.ACTIVE,
                        activePlan = uiState.entitlement.activePlan,
                        expiryEpochMs = uiState.entitlement.currentPeriodEndEpochMs,
                        palette = palette
                    )
                } else if (uiState.entitlement.status != SubscriptionEntitlementStatus.FREE) {
                    Spacer(modifier = Modifier.height(10.dp))
                    PremiumStatusChip(
                        status = uiState.entitlement.status,
                        activePlan = uiState.entitlement.activePlan,
                        expiryEpochMs = uiState.entitlement.currentPeriodEndEpochMs,
                        palette = palette
                    )
                } else if (uiState.highlightedFeature != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = palette.topBarControlBg,
                        border = BorderStroke(1.dp, palette.yellowAccent.copy(alpha = 0.55f)),
                        modifier = Modifier.testTag("premium_highlighted_feature_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = palette.yellowBullet,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Unlock ${uiState.highlightedFeature.title}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.headingText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Non-intrusive verification/status notice banner
                AnimatedVisibility(
                    visible = uiState.statusNotice != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    uiState.statusNotice?.let { notice ->
                        Column {
                            Spacer(modifier = Modifier.height(12.dp))
                            PaywallStatusNoticeBanner(
                                notice = notice,
                                palette = palette,
                                onDismiss = onClearNotice
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // 5. Clean List of 6 VEYRA Premium Benefits with Yellow Bullets
                PaywallFeatureList(
                    features = VEYRA_PAYWALL_FEATURES,
                    palette = palette
                )

                Spacer(modifier = Modifier.height(26.dp))

                // 6. Two Selectable Plan Cards (Monthly default, Yearly with Best Value badge)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PaywallPlanCard(
                        pricing = monthlyPricing,
                        selected = selectedPlan == PremiumPlanType.MONTHLY,
                        isCurrentActivePlan = isActive && uiState.entitlement.activePlan == PremiumPlanType.MONTHLY,
                        showBestValueBadge = false,
                        palette = palette,
                        onClick = { onSelectPlan(PremiumPlanType.MONTHLY) },
                        testTagName = "plan_card_monthly"
                    )

                    PaywallPlanCard(
                        pricing = yearlyPricing,
                        selected = selectedPlan == PremiumPlanType.YEARLY,
                        isCurrentActivePlan = isActive && uiState.entitlement.activePlan == PremiumPlanType.YEARLY,
                        showBestValueBadge = true,
                        palette = palette,
                        onClick = { onSelectPlan(PremiumPlanType.YEARLY) },
                        testTagName = "plan_card_yearly"
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                // 7. Large Rounded Yellow Pill Subscribe CTA Button
                val ctaLabel = when {
                    uiState.isInitiatingPaymentLink && selectedPlan == PremiumPlanType.MONTHLY ->
                        "Opening Monthly Payment Link..."
                    uiState.isInitiatingPaymentLink && selectedPlan == PremiumPlanType.YEARLY ->
                        "Opening Yearly Payment Link..."
                    selectedPlan == PremiumPlanType.YEARLY -> "Subscribe Yearly"
                    else -> "Subscribe Monthly"
                }

                Button(
                    onClick = {
                        if (signedInUser == null) {
                            onOpenSignIn()
                        } else {
                            onRequestSubscribe(selectedPlan)
                        }
                    },
                    enabled = !uiState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .testTag("premium_subscribe_button"),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = 4.dp,
                        pressedElevation = 1.dp
                    ),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.ctaContainer,
                        contentColor = palette.ctaContent,
                        disabledContainerColor = palette.ctaContainer.copy(alpha = 0.55f),
                        disabledContentColor = palette.ctaContent.copy(alpha = 0.70f)
                    )
                ) {
                    if (uiState.isInitiatingPaymentLink) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.2.dp,
                            color = palette.ctaContent
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(
                        text = ctaLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        letterSpacing = 0.3.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Helpful compact secondary action below CTA
                Spacer(modifier = Modifier.height(6.dp))
                if (signedInUser == null) {
                    Text(
                        text = "Sign in with Google to link Premium to your account",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.mutedText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(vertical = 6.dp)
                            .testTag("premium_signin_hint")
                    )
                } else {
                    TextButton(
                        onClick = onOpenVerifyPaymentId,
                        enabled = !uiState.isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("premium_verify_payment_id_button")
                    ) {
                        if (uiState.isVerifyingPayment) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = palette.headingText
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Verifying Payment ID...",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.headingText
                            )
                        } else {
                            Text(
                                text = "Already paid? Verify Razorpay Payment ID",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.headingText.copy(alpha = 0.88f)
                            )
                        }
                    }
                }

                val showManagementCard = signedInUser != null && (
                    uiState.entitlement.status != SubscriptionEntitlementStatus.FREE ||
                        !uiState.entitlement.razorpaySubscriptionId.isNullOrBlank() ||
                        uiState.entitlement.paymentHistory.isNotEmpty()
                    )
                if (showManagementCard) {
                    Spacer(modifier = Modifier.height(12.dp))
                    VeyraPremiumAccountManagementCard(
                        entitlement = uiState.entitlement,
                        isBusy = uiState.isBusy,
                        isRefreshing = uiState.isRefreshingStatus,
                        isCancelling = uiState.isCancellingSubscription,
                        palette = palette,
                        onUpgradeToYearly = onUpgradeToYearly,
                        onManageSubscription = onManageSubscription,
                        onRequestCancelSubscription = onRequestCancelSubscription,
                        onRefreshStatus = onCheckOrRestoreStatus,
                        onRestoreSubscription = onCheckOrRestoreStatus
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                }

                // 8. Clean Subscription Terms at the Bottom
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .testTag("premium_subscription_terms"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val accountLine = signedInUser?.email?.takeIf { it.isNotBlank() }?.let { email ->
                        val activatedPart = formattedActivatedAt?.let { " • Activated $it" } ?: ""
                        "Account: $email$activatedPart"
                    }
                    if (accountLine != null) {
                        Text(
                            text = accountLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.mutedText,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = "Monthly (30 days) and Yearly (365 days) plans are one-time manual-renewal payments with no automatic recurring charges. Early renewals extend your active expiry date. Access unlocks only after server-side Razorpay verification by ${PremiumBillingConfig.PUBLISHER_NAME}.",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = palette.termsText,
                        textAlign = TextAlign.Center
                    )

                    if (!uiState.backendReadiness.verificationEndpointAvailable ||
                        !uiState.backendReadiness.statusEndpointAvailable
                    ) {
                        Text(
                            text = "Verification sync is temporarily unavailable. You can still browse plans and retry Restore Purchases once the server is ready.",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.highlightAccent,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("premium_backend_unavailable_note")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // Explicit LIVE Payment Link Confirmation Dialog (prevents wrong plan/link mapping)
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
            containerColor = palette.dialogContainer,
            titleContentColor = palette.dialogTitle,
            textContentColor = palette.dialogBody,
            title = {
                Text(
                    text = if (isActive) {
                        "Confirm Early Renewal"
                    } else {
                        "Confirm ${confirmationPlan.displayTitle}"
                    },
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (uiState.backendReadiness.createSubscriptionEndpointAvailable) {
                            if (uiState.pendingUpgradeConfirmation) {
                                "Upgrade to VEYRA ${confirmationPlan.displayTitle} via recurring Razorpay Checkout."
                            } else {
                                "Start VEYRA ${confirmationPlan.displayTitle} via recurring Razorpay Checkout."
                            }
                        } else {
                            "Open the official Razorpay Payment Link for VEYRA ${confirmationPlan.displayTitle}."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.dialogBody
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.dialogCardBg,
                        border = BorderStroke(1.dp, palette.dialogCardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Plan: ${confirmationPlan.displayTitle} (${confirmationPlan.validityDays} Days)",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.dialogTitle
                            )
                            Text(
                                text = if (uiState.backendReadiness.createSubscriptionEndpointAvailable) {
                                    "Billing: ${confirmationPlan.billingCycleSummary}"
                                } else {
                                    "Billing: One-time payment • Manual renewal only"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.highlightAccent
                            )
                            Text(
                                text = if (uiState.backendReadiness.createSubscriptionEndpointAvailable) {
                                    "Razorpay Plan ID: ${confirmPricing.razorpayPlanId}"
                                } else {
                                    "Razorpay Link: ${confirmPricing.paymentLinkUrl}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.dialogMuted
                            )
                            confirmPricing.formattedPrice?.let { trustedPrice ->
                                Text(
                                    text = "Verified Price: $trustedPrice ${confirmationPlan.intervalSuffix}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.dialogTitle
                                )
                            }
                            if (isActive && !uiState.pendingUpgradeConfirmation) {
                                Text(
                                    text = "Current cycle ends on $projectedExpiryLabel once renewed.",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.highlightAccent
                                )
                            }
                            signedInUser?.email?.takeIf { it.isNotBlank() }?.let { email ->
                                Text(
                                    text = "Account Email: $email",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.dialogBody
                                )
                            }
                        }
                    }
                    Text(
                        text = "Use the same Google account email on Razorpay. Returning from payment alone will not unlock Premium until server verification succeeds.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.dialogMuted
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmLivePaymentLink,
                    modifier = Modifier.testTag("premium_confirm_live_checkout_button"),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.ctaContainer,
                        contentColor = palette.ctaContent
                    )
                ) {
                    Text(
                        text = "Continue to Razorpay",
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissSubscribeConfirmation,
                    modifier = Modifier.testTag("premium_cancel_confirm_button")
                ) {
                    Text(text = "Cancel", color = palette.highlightAccent)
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
            containerColor = palette.dialogContainer,
            titleContentColor = palette.dialogTitle,
            textContentColor = palette.dialogBody,
            title = {
                Text(
                    text = "Verify Razorpay Payment ID",
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter the Razorpay Payment ID (starts with pay_) from your payment receipt so VEYRA servers can verify it via Razorpay APIs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.dialogBody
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
                            focusedBorderColor = palette.highlightAccent,
                            unfocusedBorderColor = palette.dialogCardBorder,
                            focusedTextColor = palette.dialogTitle,
                            unfocusedTextColor = palette.dialogTitle,
                            focusedLabelColor = palette.highlightAccent,
                            unfocusedLabelColor = palette.dialogMuted
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onSubmitVerifyPaymentId(paymentIdInput) },
                    enabled = paymentIdInput.trim().isNotEmpty(),
                    modifier = Modifier.testTag("premium_submit_payment_id_button"),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.ctaContainer,
                        contentColor = palette.ctaContent
                    )
                ) {
                    Text(text = "Verify on Server", fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissVerifyPaymentId,
                    modifier = Modifier.testTag("premium_cancel_verify_payment_id_button")
                ) {
                    Text(text = "Cancel", color = palette.highlightAccent)
                }
            }
        )
    }

    if (uiState.showCancelConfirmationDialog) {
        CancelSubscriptionConfirmDialog(
            planTitle = uiState.entitlement.activePlan?.displayTitle ?: "VEYRA Premium",
            expiryEpochMs = uiState.entitlement.currentPeriodEndEpochMs,
            palette = palette,
            onConfirmCancel = onConfirmCancelSubscription,
            onDismiss = onDismissCancelSubscription
        )
    }
}

@Composable
private fun PaywallTopBar(
    isDark: Boolean,
    isRefreshing: Boolean,
    isBusy: Boolean,
    palette: PremiumPaywallPalette,
    onBack: () -> Unit,
    onToggleTheme: () -> Unit,
    onRestorePurchases: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Top-left Close / Back button (48dp touch target)
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onBack)
                .testTag("premium_back_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(palette.topBarControlBg)
                    .border(1.dp, palette.topBarControlBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = palette.topBarContent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Top-right: Theme Switcher + Restore Purchases
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onToggleTheme)
                    .testTag("premium_theme_toggle_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.topBarControlBg)
                        .border(1.dp, palette.topBarControlBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = if (isDark) "Switch to Light Mode" else "Switch to Dark Mode",
                        tint = if (isDark) palette.yellowAccent else palette.topBarContent,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            TextButton(
                onClick = onRestorePurchases,
                enabled = !isBusy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("premium_restore_button"),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = palette.topBarContent
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = "Restore Purchases",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.topBarContent
                )
            }
        }
    }
}
