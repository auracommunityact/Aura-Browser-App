package com.example.veyrasearch.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.auth.AuthSessionState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.model.WebmasterVerificationMethod
import com.example.veyrasearch.model.WebmasterVerificationStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VeyraWebmasterTab(
    uiState: VeyraSearchUiState,
    authSessionState: AuthSessionState,
    isDesktopLayout: Boolean,
    onSetAddFormVisible: (Boolean) -> Unit,
    onUpdateDomainInput: (String) -> Unit,
    onSubmitWebsiteDraft: (WebmasterVerificationMethod) -> Unit,
    onSelectSubmittedSite: (String) -> Unit,
    onSelectVerificationMethod: (String, WebmasterVerificationMethod) -> Unit,
    onUpdateSitemapInput: (String) -> Unit,
    onSubmitSitemapDraft: () -> Unit,
    onUpdateInspectionUrl: (String) -> Unit,
    onSubmitUrlInspection: () -> Unit,
    onRequestCrawl: () -> Unit,
    onCopyText: (String, String) -> Unit,
    onOpenProfileForAuth: () -> Unit,
    onVerifyWebsite: () -> Unit = {},
    onRegenerateToken: () -> Unit = {},
    onRetrySync: () -> Unit = {},
    onDismissBanner: () -> Unit = {},
    onUpdateRemovalTargetUrl: (String) -> Unit = {},
    onUpdateRemovalReason: (String) -> Unit = {},
    onSubmitRemovalRequest: () -> Unit = {},
    onRunCrawler: () -> Unit = {},
    onRetryFailedJobs: () -> Unit = {},
    onRefreshIndexStatus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeSite = uiState.submittedSites.firstOrNull { it.id == uiState.selectedSiteId }
        ?: uiState.submittedSites.firstOrNull()

    val siteSitemaps = activeSite?.let { site ->
        uiState.webmasterSitemaps.filter { it.websiteId == site.id }
    } ?: emptyList()
    val siteIndexedPages = activeSite?.let { site ->
        uiState.webmasterIndexedPages.filter { it.websiteId == site.id }
    } ?: emptyList()
    val siteCrawlJobs = activeSite?.let { site ->
        uiState.webmasterCrawlJobs.filter { it.websiteId == site.id }
    } ?: emptyList()
    val siteCrawlLogs = activeSite?.let { site ->
        uiState.webmasterCrawlLogs.filter { it.websiteId == site.id }
    } ?: emptyList()
    val siteVerifications = activeSite?.let { site ->
        uiState.webmasterVerifications.filter { it.websiteId == site.id }
    } ?: emptyList()
    val siteRemovalRequests = activeSite?.let { site ->
        uiState.webmasterRemovalRequests.filter { it.websiteId == site.id }
    } ?: emptyList()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("veyra_search_webmaster_tab"),
        contentPadding = PaddingValues(
            horizontal = if (isDesktopLayout) 32.dp else 16.dp,
            vertical = 16.dp
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header, Auth & Cloud Firestore Sync Status
        item(key = "webmaster_header") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "VEYRA Webmaster Console",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Submit properties, verify ownership, discover sitemaps & robots.txt, and inspect URLs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onSetAddFormVisible(!uiState.webmasterAddFormVisible) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("veyra_webmaster_add_site_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Add Website")
                        }
                    }

                    val authedUser = (authSessionState as? AuthSessionState.Authenticated)?.user
                    val isAuthed = authedUser != null
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = when {
                                    authedUser != null && uiState.isWebmasterCloudConnected -> {
                                        val workerState = if (uiState.isWebmasterBackendWorkerConfigured) {
                                            "Verification worker active."
                                        } else {
                                            "Firestore synced; verification worker URL pending configuration."
                                        }
                                        "Cloud Firestore active (${authedUser.email.ifBlank { authedUser.displayName }}). $workerState"
                                    }
                                    authedUser != null -> {
                                        "Firebase Auth active (${authedUser.email.ifBlank { authedUser.displayName }})."
                                    }
                                    else -> {
                                        "Sign in on the Profile tab to save websites to Cloud Firestore and run ownership verification."
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.isWebmasterLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                            if (!isAuthed) {
                                OutlinedButton(
                                    onClick = onOpenProfileForAuth,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Sign In")
                                }
                            }
                        }
                    }

                    // Action Banner
                    uiState.webmasterActionBanner?.let { banner ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("veyra_webmaster_action_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = banner,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = onDismissBanner,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Dismiss notification",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }

                    // Sync Error Banner with Retry
                    uiState.webmasterError?.let { errorMsg ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("veyra_webmaster_error_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = onRetrySync,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("veyra_webmaster_retry_sync_btn")
                                ) {
                                    Text("Retry")
                                }
                            }
                        }
                    }

                    // Inline Website Submission Form
                    AnimatedVisibility(visible = uiState.webmasterAddFormVisible) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = uiState.webmasterDomainInput,
                                onValueChange = onUpdateDomainInput,
                                label = { Text("Website Domain (e.g. example.org)") },
                                singleLine = true,
                                enabled = !uiState.isWebmasterSubmitting,
                                isError = uiState.webmasterDomainError != null,
                                supportingText = uiState.webmasterDomainError?.let { err ->
                                    {
                                        Text(
                                            text = err,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.testTag("veyra_webmaster_domain_error")
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("veyra_webmaster_domain_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onSubmitWebsiteDraft(WebmasterVerificationMethod.HTML_META_TAG) },
                                    enabled = !uiState.isWebmasterSubmitting,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("veyra_webmaster_submit_site_btn")
                                ) {
                                    if (uiState.isWebmasterSubmitting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.size(8.dp))
                                    }
                                    Text("Submit Website")
                                }
                                OutlinedButton(
                                    onClick = { onSetAddFormVisible(false) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Domain Ownership Verification Section
        item(key = "webmaster_verification") {
            val previewToken = activeSite?.verificationToken?.takeIf { it.isNotBlank() }
                ?: "veyra-verify-pending-domain-token"
            val previewDomain = activeSite?.domain ?: "your-domain.org"
            val selectedMethod = activeSite?.selectedMethod ?: WebmasterVerificationMethod.HTML_FILE
            val verificationStatus = activeSite?.verificationStatus ?: WebmasterVerificationStatus.PENDING_VERIFICATION

            WebmasterSectionCard(
                icon = Icons.Default.Dns,
                title = "Domain Ownership Verification",
                subtitle = if (activeSite != null) {
                    "Property: ${activeSite.domain} • ${verificationStatus.displayLabel}"
                } else {
                    "Add a website above to generate your domain-specific verification token."
                },
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .testTag("veyra_webmaster_verification_card")
            ) {
                if (uiState.submittedSites.isNotEmpty()) {
                    VeyraWrapRow(horizontalSpacing = 8.dp, verticalSpacing = 8.dp) {
                        uiState.submittedSites.forEach { site ->
                            FilterChip(
                                selected = site.id == activeSite?.id,
                                onClick = { onSelectSubmittedSite(site.id) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = when (site.verificationStatus) {
                                            WebmasterVerificationStatus.VERIFIED -> Icons.Default.CheckCircle
                                            WebmasterVerificationStatus.VERIFICATION_FAILED -> Icons.Default.ErrorOutline
                                            WebmasterVerificationStatus.PENDING_VERIFICATION -> Icons.Default.Schedule
                                        },
                                        contentDescription = site.verificationStatus.displayLabel,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(site.domain) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }

                // Live status badge pill
                if (activeSite != null) {
                    val statusBg = when (verificationStatus) {
                        WebmasterVerificationStatus.VERIFIED -> MaterialTheme.colorScheme.primaryContainer
                        WebmasterVerificationStatus.VERIFICATION_FAILED -> MaterialTheme.colorScheme.errorContainer
                        WebmasterVerificationStatus.PENDING_VERIFICATION -> MaterialTheme.colorScheme.secondaryContainer
                    }
                    val statusFg = when (verificationStatus) {
                        WebmasterVerificationStatus.VERIFIED -> MaterialTheme.colorScheme.onPrimaryContainer
                        WebmasterVerificationStatus.VERIFICATION_FAILED -> MaterialTheme.colorScheme.onErrorContainer
                        WebmasterVerificationStatus.PENDING_VERIFICATION -> MaterialTheme.colorScheme.onSecondaryContainer
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = statusBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("veyra_webmaster_status_pill")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Verification Status: ${verificationStatus.displayLabel}",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = statusFg
                            )
                            val detailLine = when {
                                activeSite.isVerified && activeSite.verifiedAtEpochMs != null ->
                                    "Verified on ${formatTimestamp(activeSite.verifiedAtEpochMs)} via ${activeSite.selectedMethod.title}"
                                verificationStatus == WebmasterVerificationStatus.VERIFICATION_FAILED &&
                                    !activeSite.verificationFailureReason.isNullOrBlank() ->
                                    activeSite.verificationFailureReason
                                !uiState.isWebmasterCloudConnected ->
                                    "Local draft ready. Sign in with Firebase Auth to store and verify ownership in Cloud Firestore."
                                !uiState.isWebmasterBackendWorkerConfigured ->
                                    "Stored in Cloud Firestore with SHA-256 token hash. Deploy the VEYRA Webmaster Worker and set VEYRA_WEBMASTER_API_URL for live DNS/HTML checks."
                                else ->
                                    "Publish the verification snippet below on $previewDomain, then tap Verify Ownership."
                            }
                            Text(
                                text = detailLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = statusFg
                            )
                        }
                    }
                }

                VeyraWrapRow(horizontalSpacing = 8.dp, verticalSpacing = 8.dp) {
                    WebmasterVerificationMethod.entries.forEach { method ->
                        FilterChip(
                            selected = selectedMethod == method,
                            onClick = {
                                if (activeSite != null) {
                                    onSelectVerificationMethod(activeSite.id, method)
                                }
                            },
                            label = { Text(method.shortLabel) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("veyra_webmaster_method_${method.name.lowercase()}")
                        )
                    }
                }

                if (activeSite != null && !activeSite.hasLocalRawToken && !activeSite.isVerified) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Verification token is stored hashed (SHA-256) in Cloud Firestore for security, and the plaintext token was generated on another device/session. Regenerate a token to view and copy a fresh snippet on this device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onRegenerateToken,
                                enabled = !uiState.isWebmasterVerifying,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("veyra_webmaster_regenerate_token_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("Regenerate Token")
                            }
                        }
                    }
                } else {
                    val snippetTitle = when (selectedMethod) {
                        WebmasterVerificationMethod.HTML_FILE ->
                            "Upload file to https://$previewDomain/veyra-site-verification.html"
                        WebmasterVerificationMethod.HTML_META_TAG ->
                            "Place inside <head> on https://$previewDomain/"
                        WebmasterVerificationMethod.DNS_TXT ->
                            "Add TXT record on root host (@) for $previewDomain"
                    }
                    val snippetCode = when (selectedMethod) {
                        WebmasterVerificationMethod.HTML_FILE -> "veyra-site-verification: $previewToken"
                        WebmasterVerificationMethod.HTML_META_TAG ->
                            "<meta name=\"veyra-site-verification\" content=\"$previewToken\" />"
                        WebmasterVerificationMethod.DNS_TXT -> "veyra-verification=$previewToken"
                    }

                    Text(
                        text = snippetTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = snippetCode,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onCopyText("Verification snippet", snippetCode) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "Copy verification snippet",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (activeSite != null && uiState.isWebmasterCloudConnected) {
                    VeyraWrapRow(horizontalSpacing = 10.dp, verticalSpacing = 8.dp) {
                        Button(
                            onClick = onVerifyWebsite,
                            enabled = !uiState.isWebmasterVerifying,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("veyra_webmaster_verify_btn")
                        ) {
                            if (uiState.isWebmasterVerifying) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                            }
                            Text(if (activeSite.isVerified) "Re-verify Ownership" else "Verify Ownership")
                        }
                        if (!activeSite.isVerified && activeSite.hasLocalRawToken) {
                            OutlinedButton(
                                onClick = onRegenerateToken,
                                enabled = !uiState.isWebmasterVerifying,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("veyra_webmaster_regenerate_token_btn")
                            ) {
                                Text("Regenerate Token")
                            }
                        }
                    }
                }
            }
        }

        // 3. Sitemap Submission & Robots.txt Discovery Status
        item(key = "webmaster_sitemap_robots") {
            WebmasterSectionCard(
                icon = Icons.AutoMirrored.Filled.Rule,
                title = "Sitemap Submission & Robots.txt Discovery",
                subtitle = "Validate XML sitemaps, inspect robots.txt rules, and queue verified crawl jobs.",
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .testTag("veyra_webmaster_sitemap_card")
            ) {
                OutlinedTextField(
                    value = uiState.sitemapInput,
                    onValueChange = onUpdateSitemapInput,
                    label = { Text("Sitemap URL (e.g. https://example.org/sitemap.xml)") },
                    singleLine = true,
                    enabled = !uiState.isSitemapDiscovering,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("veyra_webmaster_sitemap_input")
                )
                VeyraWrapRow(horizontalSpacing = 10.dp, verticalSpacing = 8.dp) {
                    Button(
                        onClick = onSubmitSitemapDraft,
                        enabled = !uiState.isSitemapDiscovering,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_webmaster_submit_sitemap_btn")
                    ) {
                        if (uiState.isSitemapDiscovering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                        }
                        Text("Submit Sitemap")
                    }
                    OutlinedButton(
                        onClick = onRequestCrawl,
                        enabled = !uiState.isSitemapDiscovering,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_webmaster_request_crawl_btn")
                    ) {
                        Text("Request Crawl")
                    }
                }
                if (!uiState.sitemapFeedback.isNullOrBlank()) {
                    Text(
                        text = uiState.sitemapFeedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Robots.txt Discovery Status",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = activeSite?.robotsStatus ?: "Not fetched yet",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                activeSite?.crawlDelaySeconds?.let { delaySec ->
                    Text(
                        text = "Crawl-delay directive: ${delaySec}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (siteSitemaps.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Discovered Sitemaps (${siteSitemaps.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    siteSitemaps.forEach { sm ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = sm.sitemapUrl,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val detail = buildString {
                                    append("${sm.kind} • ${sm.discoveryStatus}")
                                    if (sm.discoveredUrlCount > 0) append(" • ${sm.discoveredUrlCount} URLs")
                                    if (sm.childSitemapCount > 0) append(" • ${sm.childSitemapCount} child sitemaps")
                                }
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                sm.errorMessage?.let { err ->
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. URL Inspection Interface
        item(key = "webmaster_url_inspection") {
            WebmasterSectionCard(
                icon = Icons.AutoMirrored.Filled.ManageSearch,
                title = "URL Inspection",
                subtitle = "Inspect canonical status, HTTP response, robots.txt eligibility, and index status.",
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .testTag("veyra_webmaster_url_inspection_card")
            ) {
                OutlinedTextField(
                    value = uiState.urlInspection.targetUrl,
                    onValueChange = onUpdateInspectionUrl,
                    label = { Text("Enter URL to inspect (https://...)") },
                    singleLine = true,
                    enabled = !uiState.isUrlInspecting,
                    isError = uiState.urlInspection.error != null,
                    supportingText = uiState.urlInspection.error?.let { err ->
                        { Text(err, color = MaterialTheme.colorScheme.error) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("veyra_webmaster_inspection_input")
                )
                Button(
                    onClick = onSubmitUrlInspection,
                    enabled = !uiState.isUrlInspecting,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("veyra_webmaster_inspect_url_btn")
                ) {
                    if (uiState.isUrlInspecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                    }
                    Text("Inspect URL")
                }
                if (uiState.urlInspection.indexStatusLabel != null || uiState.urlInspection.robotsAllowed != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            uiState.urlInspection.indexStatusLabel?.let { statusLabel ->
                                Text(
                                    text = "Index Status: $statusLabel",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            uiState.urlInspection.robotsAllowed?.let { allowed ->
                                Text(
                                    text = if (allowed) "Robots.txt: Allowed for VEYRABot" else "Robots.txt: Blocked for VEYRABot",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (allowed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                            }
                            uiState.urlInspection.httpStatus?.let { code ->
                                Text(
                                    text = "HTTP Status: $code",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            uiState.urlInspection.canonicalUrl?.let { canonical ->
                                Text(
                                    text = "Canonical: $canonical",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                uiState.urlInspection.statusNote?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // 5. Indexed Pages Statistics, Crawl Jobs & Audit History
        item(key = "webmaster_stats_and_crawl") {
            val indexedCount = siteIndexedPages.count { it.status.equals("INDEXED", ignoreCase = true) }
            val discoveredCount = siteCrawlJobs.size
            val pendingCount = siteCrawlJobs.count { it.status.equals("CRAWL_PENDING", ignoreCase = true) }
            val crawlingCount = siteCrawlJobs.count { it.status.equals("CRAWLING", ignoreCase = true) }
            val failedCount = siteCrawlJobs.count { it.status.equals("FAILED", ignoreCase = true) }
            val blockedCount = siteCrawlJobs.count {
                it.status.equals("BLOCKED_ROBOTS", ignoreCase = true) ||
                    it.status.equals("NOINDEX", ignoreCase = true)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                WebmasterSectionCard(
                    icon = Icons.Default.Assessment,
                    title = "Indexed Pages Statistics",
                    subtitle = "Pipeline counts from Cloud Firestore: Discovered → Queued → Crawling → Indexed (never inferred from sitemaps).",
                    modifier = Modifier.testTag("veyra_webmaster_indexed_stats_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatMetricTile(
                            label = "Discovered",
                            value = if (uiState.isWebmasterCloudConnected) "$discoveredCount" else "${uiState.pendingCrawlRequests.size}",
                            modifier = Modifier.weight(1f)
                        )
                        StatMetricTile(
                            label = "Pending / Active",
                            value = if (uiState.isWebmasterCloudConnected) "$pendingCount / $crawlingCount" else "Pending API",
                            modifier = Modifier.weight(1f)
                        )
                        StatMetricTile(
                            label = "Indexed",
                            value = if (uiState.isWebmasterCloudConnected) "$indexedCount" else "Pending API",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatMetricTile(
                            label = "Failed",
                            value = if (uiState.isWebmasterCloudConnected) "$failedCount" else "0",
                            modifier = Modifier.weight(1f)
                        )
                        StatMetricTile(
                            label = "Blocked / Noindex",
                            value = if (uiState.isWebmasterCloudConnected) "$blockedCount" else "0",
                            modifier = Modifier.weight(1f)
                        )
                        StatMetricTile(
                            label = "Sitemaps",
                            value = if (uiState.isWebmasterCloudConnected) "${siteSitemaps.size}" else "${uiState.submittedSites.size} draft(s)",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = buildString {
                            append("Last crawl: ")
                            append(activeSite?.lastCrawledAtEpochMs?.let(::formatTimestamp) ?: "Not crawled yet")
                            append(" • Sitemap: ")
                            append(activeSite?.sitemapDiscoveryStatus ?: "Not submitted")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (uiState.isWebmasterCloudConnected && activeSite != null) {
                        VeyraWrapRow(horizontalSpacing = 10.dp, verticalSpacing = 8.dp) {
                            OutlinedButton(
                                onClick = onRefreshIndexStatus,
                                enabled = !uiState.isStatsRefreshing,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("veyra_webmaster_refresh_stats_btn")
                            ) {
                                Text(if (uiState.isStatsRefreshing) "Refreshing…" else "Refresh Index Status")
                            }
                            if (activeSite.isVerified && uiState.isWebmasterBackendWorkerConfigured) {
                                Button(
                                    onClick = onRunCrawler,
                                    enabled = !uiState.isCrawlRunning,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("veyra_webmaster_run_crawl_btn")
                                ) {
                                    if (uiState.isCrawlRunning) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.size(8.dp))
                                    }
                                    Text("Run Crawler")
                                }
                                OutlinedButton(
                                    onClick = onRetryFailedJobs,
                                    enabled = !uiState.isRetryingFailed && failedCount > 0,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("veyra_webmaster_retry_failed_btn")
                                ) {
                                    Text(if (uiState.isRetryingFailed) "Retrying…" else "Retry Failed URLs")
                                }
                            }
                        }
                    }
                }

                WebmasterSectionCard(
                    icon = Icons.Default.History,
                    title = "Crawl Queue, Verification Logs & History",
                    subtitle = if (uiState.isWebmasterCloudConnected) {
                        "Live Firestore audit records for ${activeSite?.domain ?: "selected property"}."
                    } else {
                        "Requests staged locally until Cloud Firestore sync is active."
                    },
                    modifier = Modifier.testTag("veyra_webmaster_crawl_history_card")
                ) {
                    if (uiState.isWebmasterCloudConnected) {
                        if (siteCrawlJobs.isEmpty() && siteCrawlLogs.isEmpty() && siteVerifications.isEmpty()) {
                            Text(
                                text = "No verification attempts, crawl jobs, or crawler logs recorded yet for this property.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            if (siteVerifications.isNotEmpty()) {
                                Text(
                                    text = "Verification Attempts",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                siteVerifications.take(5).forEach { log ->
                                    Text(
                                        text = "• ${log.method.shortLabel}: ${log.status}" +
                                            (log.reason?.let { " — $it" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (log.status == "VERIFIED") {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                            if (siteCrawlJobs.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text(
                                    text = "Crawl Jobs (${siteCrawlJobs.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                siteCrawlJobs.take(8).forEach { job ->
                                    Text(
                                        text = "• [${job.status}] ${job.targetUrl}" +
                                            (job.note?.let { " ($it)" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            if (siteCrawlLogs.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text(
                                    text = "Recent Crawl Logs",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                siteCrawlLogs.take(8).forEach { log ->
                                    Text(
                                        text = "• ${log.eventType} [${log.status}]: ${log.message}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        if (uiState.pendingCrawlRequests.isEmpty()) {
                            Text(
                                text = "No crawl requests queued yet. Add a website or submit a crawl request above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            uiState.pendingCrawlRequests.forEach { req ->
                                Text(
                                    text = "• $req",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "Crawl History: Sign in and connect Cloud Firestore to view verified crawl cycles.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 6. URL Removal Requests (Firestore-backed per-property)
        if (uiState.isWebmasterCloudConnected) {
            item(key = "webmaster_removal_requests") {
                WebmasterSectionCard(
                    icon = Icons.Default.DeleteSweep,
                    title = "URL Removal Requests",
                    subtitle = "Request temporary or permanent de-indexing of a URL on your property.",
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .testTag("veyra_webmaster_removal_card")
                ) {
                    OutlinedTextField(
                        value = uiState.removalTargetUrlInput,
                        onValueChange = onUpdateRemovalTargetUrl,
                        label = {
                            Text(
                                activeSite?.let { "URL inside ${it.domain} to remove" }
                                    ?: "URL to remove (https://...)"
                            )
                        },
                        singleLine = true,
                        enabled = !uiState.isSubmittingRemoval && activeSite != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("veyra_webmaster_removal_url_input")
                    )
                    OutlinedTextField(
                        value = uiState.removalReasonInput,
                        onValueChange = onUpdateRemovalReason,
                        label = { Text("Reason for removal") },
                        singleLine = true,
                        enabled = !uiState.isSubmittingRemoval && activeSite != null,
                        isError = uiState.removalFormError != null,
                        supportingText = uiState.removalFormError?.let { err ->
                            { Text(err, color = MaterialTheme.colorScheme.error) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("veyra_webmaster_removal_reason_input")
                    )
                    Button(
                        onClick = onSubmitRemovalRequest,
                        enabled = !uiState.isSubmittingRemoval && activeSite != null,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_webmaster_removal_submit_btn")
                    ) {
                        if (uiState.isSubmittingRemoval) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                        }
                        Text("Submit Removal Request")
                    }
                    if (siteRemovalRequests.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        siteRemovalRequests.forEach { req ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = req.targetUrl,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Status: ${req.status} • ${req.reason}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatTimestamp(epochMs: Long): String {
    return runCatching {
        SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMs))
    }.getOrDefault("Recently")
}

@Composable
private fun WebmasterSectionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun StatMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
