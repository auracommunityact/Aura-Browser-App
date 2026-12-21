package com.example.veyrasearch.ui.webmaster

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Https
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.auth.AuthUserProfile
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.veyrasearch.model.CrawlJobItem
import com.example.veyrasearch.model.CrawlLogItem
import com.example.veyrasearch.model.IndexedPageItem
import com.example.veyrasearch.model.RemovalRequestItem
import com.example.veyrasearch.model.SubmittedWebsiteRecord
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.model.WebmasterSitemapItem
import com.example.veyrasearch.model.WebmasterVerificationMethod
import com.example.veyrasearch.model.WebmasterVerificationStatus
import com.example.veyrasearch.model.WebsiteVerificationLogItem
import com.example.veyrasearch.ui.VeyraWrapRow

fun LazyListScope.webmasterUrlInspectionItems(
    palette: WebmasterPalette,
    uiState: VeyraSearchUiState,
    activeSite: SubmittedWebsiteRecord?,
    siteSitemaps: List<WebmasterSitemapItem>,
    onUpdateInspectionUrl: (String) -> Unit,
    onSubmitUrlInspection: () -> Unit,
    onRequestCrawl: () -> Unit
) {
    item(key = "url_inspection_heading") {
        WebmasterSectionHeading(
            palette = palette,
            title = "URL Inspection",
            subtitle = "Inspect crawl eligibility, canonical URL, robots.txt access, and index state on ${activeSite?.domain ?: "your property"}.",
            modifier = Modifier.widthIn(max = 980.dp)
        )
    }

    item(key = "url_inspection_card") {
        val inspection = uiState.urlInspection
        val targetInSitemaps = inspection.targetUrl.isNotBlank() &&
            siteSitemaps.any { it.sitemapUrl.contains(activeSite?.domain.orEmpty(), ignoreCase = true) }

        WebmasterCard(
            palette = palette,
            modifier = Modifier
                .widthIn(max = 980.dp)
                .testTag("veyra_webmaster_url_inspection_card")
        ) {
            OutlinedTextField(
                value = inspection.targetUrl,
                onValueChange = onUpdateInspectionUrl,
                label = { Text("Inspect any URL") },
                placeholder = { Text("https://example.com/page") },
                singleLine = true,
                enabled = !uiState.isUrlInspecting,
                isError = inspection.error != null,
                supportingText = inspection.error?.let { err ->
                    { Text(err, color = palette.error) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("veyra_webmaster_inspection_input")
            )
            VeyraWrapRow(horizontalSpacing = 10.dp, verticalSpacing = 8.dp) {
                Button(
                    onClick = onSubmitUrlInspection,
                    enabled = !uiState.isUrlInspecting,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = palette.onPrimary
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("veyra_webmaster_inspect_url_btn")
                ) {
                    if (uiState.isUrlInspecting) {
                        CircularProgressIndicator(color = palette.onPrimary, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("INSPECT")
                }
                OutlinedButton(
                    onClick = onRequestCrawl,
                    enabled = !uiState.isUrlInspecting && !uiState.isSitemapDiscovering,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("veyra_webmaster_request_indexing_btn")
                ) {
                    Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("REQUEST INDEXING")
                }
            }
            if (uiState.isUrlInspecting) {
                LoadingStateView(palette = palette, message = "Inspecting URL via VEYRA Webmaster Worker…")
            }
            inspection.statusNote?.takeIf { it.isNotBlank() }?.let { note ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary, modifier = Modifier.padding(10.dp))
                }
            }

            if (inspection.indexStatusLabel != null || inspection.robotsAllowed != null || inspection.httpStatus != null) {
                HorizontalDivider(color = palette.border)
                Text(
                    text = "Inspection Results",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
                val isIndexed = inspection.indexStatusLabel?.equals("INDEXED", ignoreCase = true) == true
                IndexingStatusCard(
                    palette = palette,
                    title = "URL availability",
                    statusLabel = inspection.httpStatus?.let { "HTTP $it" } ?: "Pending",
                    detail = if (inspection.httpStatus in 200..299) "Page responded normally to VEYRABot." else "Check server availability or run inspection again.",
                    tone = when (inspection.httpStatus) {
                        in 200..299 -> StatusTone.SUCCESS
                        in 400..599 -> StatusTone.ERROR
                        else -> StatusTone.NEUTRAL
                    }
                )
                IndexingStatusCard(
                    palette = palette,
                    title = "Indexing eligibility",
                    statusLabel = if (inspection.robotsAllowed == false) "Blocked" else if (inspection.robotsAllowed == true) "Eligible" else "Unknown",
                    detail = if (inspection.robotsAllowed == false) "Disallowed by robots.txt for VEYRABot." else "Allowed for indexing if no noindex tag is present.",
                    tone = when (inspection.robotsAllowed) {
                        true -> StatusTone.SUCCESS
                        false -> StatusTone.ERROR
                        null -> StatusTone.NEUTRAL
                    }
                )
                IndexingStatusCard(
                    palette = palette,
                    title = "Last crawl",
                    statusLabel = inspection.lastCheckedAt?.let(::formatWebmasterTimestamp) ?: "Not crawled",
                    detail = "Timestamp of the most recent inspection or crawl check.",
                    tone = if (inspection.lastCheckedAt != null) StatusTone.INFO else StatusTone.NEUTRAL
                )
                IndexingStatusCard(
                    palette = palette,
                    title = "Crawl status",
                    statusLabel = inspection.indexStatusLabel ?: "Not inspected",
                    detail = "Current status reported by the VEYRA Webmaster Worker.",
                    tone = statusToneForLabel(inspection.indexStatusLabel.orEmpty())
                )
                IndexingStatusCard(
                    palette = palette,
                    title = "Canonical URL",
                    statusLabel = if (!inspection.canonicalUrl.isNullOrBlank()) "Declared" else "None",
                    detail = inspection.canonicalUrl ?: "No canonical URL reported yet.",
                    tone = if (!inspection.canonicalUrl.isNullOrBlank()) StatusTone.INFO else StatusTone.NEUTRAL
                )
                IndexingStatusCard(
                    palette = palette,
                    title = "Robots.txt status",
                    statusLabel = when (inspection.robotsAllowed) {
                        true -> "Allowed"
                        false -> "Disallowed"
                        null -> "Unknown"
                    },
                    detail = activeSite?.robotsUrl ?: "https://<domain>/robots.txt",
                    tone = when (inspection.robotsAllowed) {
                        true -> StatusTone.SUCCESS
                        false -> StatusTone.ERROR
                        null -> StatusTone.NEUTRAL
                    }
                )
                IndexingStatusCard(
                    palette = palette,
                    title = "Sitemap discovery",
                    statusLabel = if (targetInSitemaps) "Property has sitemap" else if (siteSitemaps.isEmpty()) "None submitted" else "Checked",
                    detail = if (siteSitemaps.isEmpty()) "Submit a sitemap in the Sitemaps section for faster discovery." else "${siteSitemaps.size} sitemap(s) registered for ${activeSite?.domain.orEmpty()}.",
                    tone = if (siteSitemaps.isNotEmpty()) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
                IndexingStatusCard(
                    palette = palette,
                    title = "Indexing status",
                    statusLabel = inspection.indexStatusLabel ?: "Unknown",
                    detail = if (isIndexed) "URL is indexed in VEYRA Search." else "Submitting a request queues crawling — it does not guarantee indexing.",
                    tone = if (isIndexed) StatusTone.SUCCESS else StatusTone.INFO
                )
            }
        }
    }
}

fun LazyListScope.webmasterRequestIndexingItems(
    palette: WebmasterPalette,
    uiState: VeyraSearchUiState,
    activeSite: SubmittedWebsiteRecord?,
    siteCrawlJobs: List<CrawlJobItem>,
    siteCrawlLogs: List<CrawlLogItem>,
    onUpdateInspectionUrl: (String) -> Unit,
    onRequestCrawl: () -> Unit,
    onRunCrawler: () -> Unit,
    onRetryFailedJobs: () -> Unit,
    onRefreshIndexStatus: () -> Unit
) {
    val failedCount = siteCrawlJobs.count { it.status.equals("FAILED", ignoreCase = true) }

    item(key = "request_indexing_heading") {
        WebmasterSectionHeading(
            palette = palette,
            title = "Request Indexing",
            subtitle = "Submit URLs for crawling and clearly monitor queued, processing, indexed, and failed states.",
            modifier = Modifier.widthIn(max = 980.dp),
            trailing = {
                OutlinedButton(
                    onClick = onRefreshIndexStatus,
                    enabled = !uiState.isStatsRefreshing && activeSite != null,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, palette.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Refresh")
                }
            }
        )
    }

    item(key = "request_indexing_form") {
        WebmasterCard(palette = palette, modifier = Modifier.widthIn(max = 980.dp)) {
            Text(
                text = "Submit URL to crawl queue",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = palette.textPrimary
            )
            Text(
                text = "Acceptance means the request was queued for VEYRABot — it does not mean the URL is already indexed.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
            OutlinedTextField(
                value = uiState.urlInspection.targetUrl,
                onValueChange = onUpdateInspectionUrl,
                label = { Text("URL to queue for indexing") },
                placeholder = { Text("https://example.com/page") },
                singleLine = true,
                enabled = !uiState.isSitemapDiscovering,
                modifier = Modifier.fillMaxWidth()
            )
            VeyraWrapRow(horizontalSpacing = 10.dp, verticalSpacing = 8.dp) {
                Button(
                    onClick = onRequestCrawl,
                    enabled = !uiState.isSitemapDiscovering,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = palette.onPrimary
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Submit Request")
                }
                if (uiState.isWebmasterCloudConnected && activeSite?.isVerified == true && uiState.isWebmasterBackendWorkerConfigured) {
                    OutlinedButton(
                        onClick = onRunCrawler,
                        enabled = !uiState.isCrawlRunning,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(if (uiState.isCrawlRunning) "Running…" else "Run Crawler")
                    }
                    OutlinedButton(
                        onClick = onRetryFailedJobs,
                        enabled = !uiState.isRetryingFailed && failedCount > 0,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Retry Failed ($failedCount)")
                    }
                }
            }
            uiState.urlInspection.statusNote?.takeIf { it.isNotBlank() }?.let { note ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary, modifier = Modifier.padding(10.dp))
                }
            }
        }
    }

    item(key = "request_indexing_queue_list") {
        WebmasterCard(
            palette = palette,
            modifier = Modifier
                .widthIn(max = 980.dp)
                .testTag("veyra_webmaster_crawl_history_card")
        ) {
            Text(
                text = "Crawl queue & processing status (${siteCrawlJobs.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = palette.textPrimary
            )
            if (!uiState.isWebmasterCloudConnected) {
                if (uiState.pendingCrawlRequests.isEmpty()) {
                    Text(
                        text = "No crawl requests staged locally. Sign in to view Cloud Firestore crawl jobs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                } else {
                    uiState.pendingCrawlRequests.forEach { req ->
                        IndexingStatusCard(
                            palette = palette,
                            title = req,
                            statusLabel = "Request submitted",
                            detail = "Staged locally until Cloud Firestore sync is active.",
                            tone = StatusTone.INFO
                        )
                    }
                }
            } else if (siteCrawlJobs.isEmpty()) {
                Text(
                    text = "No indexing requests or crawl jobs recorded yet for this property.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            } else {
                siteCrawlJobs.take(25).forEach { job ->
                    val label = when (job.status.uppercase()) {
                        "CRAWL_PENDING" -> "Request submitted"
                        "CRAWLING" -> "Request processing"
                        "INDEXED" -> "URL indexed"
                        "BLOCKED_ROBOTS", "NOINDEX" -> "Request rejected"
                        "FAILED" -> "Request failed"
                        else -> job.status
                    }
                    IndexingStatusCard(
                        palette = palette,
                        title = job.targetUrl,
                        statusLabel = label,
                        detail = buildString {
                            append("Source: ${job.source}")
                            if (!job.note.isNullOrBlank()) append(" • ${job.note}")
                        },
                        tone = statusToneForLabel(job.status)
                    )
                }
            }

            if (siteCrawlLogs.isNotEmpty()) {
                HorizontalDivider(color = palette.border)
                Text(
                    text = "Recent backend responses",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
                siteCrawlLogs.take(10).forEach { log ->
                    Text(
                        text = "• [${log.status}] ${log.eventType}: ${log.message}" +
                            (log.createdAtEpochMs?.let { " (${formatWebmasterTimestamp(it)})" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
            }
        }
    }
}

fun LazyListScope.webmasterVerificationItems(
    palette: WebmasterPalette,
    uiState: VeyraSearchUiState,
    activeSite: SubmittedWebsiteRecord?,
    verifications: List<WebsiteVerificationLogItem>,
    onSelectSubmittedSite: (String) -> Unit,
    onSelectVerificationMethod: (String, WebmasterVerificationMethod) -> Unit,
    onCopyText: (String, String) -> Unit,
    onVerifyWebsite: () -> Unit,
    onRegenerateToken: () -> Unit
) {
    item(key = "verification_heading") {
        WebmasterSectionHeading(
            palette = palette,
            title = "Domain Verification",
            subtitle = "Verify property ownership using DNS TXT, HTML file upload, or HTML meta tag.",
            modifier = Modifier.widthIn(max = 980.dp)
        )
    }

    item(key = "verification_main_card") {
        VerificationCardContent(
            palette = palette,
            uiState = uiState,
            activeSite = activeSite,
            verifications = verifications,
            onSelectSubmittedSite = onSelectSubmittedSite,
            onSelectVerificationMethod = onSelectVerificationMethod,
            onCopyText = onCopyText,
            onVerifyWebsite = onVerifyWebsite,
            onRegenerateToken = onRegenerateToken,
            modifier = Modifier
                .widthIn(max = 980.dp)
                .testTag("veyra_webmaster_verification_card")
        )
    }
}

@Composable
fun VerificationCardContent(
    palette: WebmasterPalette,
    uiState: VeyraSearchUiState,
    activeSite: SubmittedWebsiteRecord?,
    verifications: List<WebsiteVerificationLogItem>,
    onSelectSubmittedSite: (String) -> Unit,
    onSelectVerificationMethod: (String, WebmasterVerificationMethod) -> Unit,
    onCopyText: (String, String) -> Unit,
    onVerifyWebsite: () -> Unit,
    onRegenerateToken: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewToken = activeSite?.verificationToken?.takeIf { it.isNotBlank() }
        ?: "veyra-verify-pending-domain-token"
    val previewDomain = activeSite?.domain ?: "your-domain.org"
    val selectedMethod = activeSite?.selectedMethod ?: WebmasterVerificationMethod.HTML_FILE
    val verificationStatus = activeSite?.verificationStatus ?: WebmasterVerificationStatus.PENDING_VERIFICATION

    WebmasterCard(palette = palette, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.Dns, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Domain Ownership Verification",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
                Text(
                    text = if (activeSite != null) {
                        "Property: ${activeSite.domain} • ${verificationStatus.displayLabel}"
                    } else {
                        "Add a website to generate your domain-specific verification token."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
        }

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
                                tint = when (site.verificationStatus) {
                                    WebmasterVerificationStatus.VERIFIED -> palette.success
                                    WebmasterVerificationStatus.VERIFICATION_FAILED -> palette.error
                                    WebmasterVerificationStatus.PENDING_VERIFICATION -> palette.warning
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(site.domain) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }

        if (activeSite != null) {
            val statusBg = when (verificationStatus) {
                WebmasterVerificationStatus.VERIFIED -> palette.successContainer
                WebmasterVerificationStatus.VERIFICATION_FAILED -> palette.errorContainer
                WebmasterVerificationStatus.PENDING_VERIFICATION -> palette.warningContainer
            }
            val statusFg = when (verificationStatus) {
                WebmasterVerificationStatus.VERIFIED -> palette.success
                WebmasterVerificationStatus.VERIFICATION_FAILED -> palette.error
                WebmasterVerificationStatus.PENDING_VERIFICATION -> palette.warning
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = statusBg,
                border = BorderStroke(1.dp, statusFg.copy(alpha = 0.25f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("veyra_webmaster_status_pill")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Verification Status: ${verificationStatus.displayLabel}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = statusFg
                    )
                    val detailLine = when {
                        activeSite.isVerified && activeSite.verifiedAtEpochMs != null ->
                            "Verified on ${formatWebmasterTimestamp(activeSite.verifiedAtEpochMs)} via ${activeSite.selectedMethod.title}"
                        verificationStatus == WebmasterVerificationStatus.VERIFICATION_FAILED &&
                            !activeSite.verificationFailureReason.isNullOrBlank() ->
                            activeSite.verificationFailureReason
                        !uiState.isWebmasterCloudConnected ->
                            "Local draft ready. Sign in to store and verify ownership in Cloud Firestore."
                        !uiState.isWebmasterBackendWorkerConfigured ->
                            "Stored in Cloud Firestore with SHA-256 token hash. Configure the Webmaster Worker URL for live DNS/HTML checks."
                        else ->
                            "Publish the verification snippet below on $previewDomain, then tap Verify Ownership."
                    }
                    Text(
                        text = detailLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textPrimary
                    )
                }
            }
        }

        VeyraWrapRow(horizontalSpacing = 8.dp, verticalSpacing = 8.dp) {
            WebmasterVerificationMethod.entries.forEach { method ->
                FilterChip(
                    selected = selectedMethod == method,
                    onClick = {
                        if (activeSite != null) onSelectVerificationMethod(activeSite.id, method)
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
                shape = RoundedCornerShape(8.dp),
                color = palette.cardSubtle,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Verification token is stored hashed (SHA-256) in Cloud Firestore for security, and the plaintext token was generated on another device/session. Regenerate a token to view and copy a fresh snippet on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    OutlinedButton(
                        onClick = onRegenerateToken,
                        enabled = !uiState.isWebmasterVerifying,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_webmaster_regenerate_token_btn")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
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
                color = palette.textSecondary
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.cardSubtle,
                border = BorderStroke(1.dp, palette.border),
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
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onCopyText("Verification snippet", snippetCode) }) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy verification snippet",
                            tint = palette.textSecondary,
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
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = palette.onPrimary
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("veyra_webmaster_verify_btn")
                ) {
                    if (uiState.isWebmasterVerifying) {
                        CircularProgressIndicator(color = palette.onPrimary, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(if (activeSite.isVerified) "Re-verify Ownership" else "Verify Ownership")
                }
                if (!activeSite.isVerified && activeSite.hasLocalRawToken) {
                    OutlinedButton(
                        onClick = onRegenerateToken,
                        enabled = !uiState.isWebmasterVerifying,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_webmaster_regenerate_token_btn")
                    ) {
                        Text("Regenerate Token")
                    }
                }
            }
        }

        if (verifications.isNotEmpty()) {
            HorizontalDivider(color = palette.border)
            Text(
                text = "Recent verification attempts",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = palette.textPrimary
            )
            verifications.take(5).forEach { log ->
                Text(
                    text = "• ${log.method.shortLabel}: ${log.status}" +
                        (log.reason?.let { " — $it" } ?: "") +
                        (log.checkedAtEpochMs?.let { " (${formatWebmasterTimestamp(it)})" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (log.status == "VERIFIED") palette.success else palette.textSecondary
                )
            }
        }
    }
}

@Composable
fun UrlRemovalRequestsCard(
    palette: WebmasterPalette,
    activeSite: SubmittedWebsiteRecord?,
    uiState: VeyraSearchUiState,
    requests: List<RemovalRequestItem>,
    onUpdateTargetUrl: (String) -> Unit,
    onUpdateReason: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    WebmasterCard(palette = palette, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
            Column {
                Text(
                    text = "URL Removal Requests",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
                Text(
                    text = "Request temporary or permanent de-indexing of a URL on your property.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
        }
        OutlinedTextField(
            value = uiState.removalTargetUrlInput,
            onValueChange = onUpdateTargetUrl,
            label = {
                Text(activeSite?.let { "URL inside ${it.domain} to remove" } ?: "URL to remove (https://...)")
            },
            singleLine = true,
            enabled = !uiState.isSubmittingRemoval && activeSite != null,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("veyra_webmaster_removal_url_input")
        )
        OutlinedTextField(
            value = uiState.removalReasonInput,
            onValueChange = onUpdateReason,
            label = { Text("Reason for removal") },
            singleLine = true,
            enabled = !uiState.isSubmittingRemoval && activeSite != null,
            isError = uiState.removalFormError != null,
            supportingText = uiState.removalFormError?.let { err ->
                { Text(err, color = palette.error) }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("veyra_webmaster_removal_reason_input")
        )
        Button(
            onClick = onSubmit,
            enabled = !uiState.isSubmittingRemoval && activeSite != null,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.primary,
                contentColor = palette.onPrimary
            ),
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("veyra_webmaster_removal_submit_btn")
        ) {
            if (uiState.isSubmittingRemoval) {
                CircularProgressIndicator(color = palette.onPrimary, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text("Submit Removal Request")
        }
        if (requests.isNotEmpty()) {
            HorizontalDivider(color = palette.border)
            requests.forEach { req ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.cardSubtle,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = req.targetUrl,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Status: ${req.status} • ${req.reason}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                }
            }
        }
    }
}

fun LazyListScope.webmasterPropertiesItems(
    palette: WebmasterPalette,
    uiState: VeyraSearchUiState,
    activeSite: SubmittedWebsiteRecord?,
    onSelectSiteAndOpenOverview: (String) -> Unit,
    onAddProperty: () -> Unit
) {
    item(key = "properties_heading") {
        WebmasterSectionHeading(
            palette = palette,
            title = "Manage Properties",
            subtitle = "All Domain and URL-prefix properties associated with your VEYRA account.",
            modifier = Modifier.widthIn(max = 980.dp),
            trailing = {
                Button(
                    onClick = onAddProperty,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = palette.onPrimary
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Property")
                }
            }
        )
    }

    item(key = "properties_table") {
        if (uiState.submittedSites.isEmpty()) {
            EmptyStateView(
                palette = palette,
                icon = Icons.Default.Public,
                title = "No properties registered",
                message = "Add a website domain (for example, veyra.auracommunityact.me) to begin ownership verification and indexing.",
                actionLabel = "Add Property",
                onAction = onAddProperty,
                modifier = Modifier.widthIn(max = 980.dp)
            )
        } else {
            WebmasterCard(palette = palette, modifier = Modifier.widthIn(max = 980.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    Row(
                        modifier = Modifier
                            .background(palette.cardSubtle)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Property", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textSecondary, modifier = Modifier.width(220.dp))
                        Text("Type", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textSecondary, modifier = Modifier.width(96.dp))
                        Text("Verification", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textSecondary, modifier = Modifier.width(150.dp))
                        Text("Sitemap", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textSecondary, modifier = Modifier.width(130.dp))
                        Text("Action", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textSecondary, modifier = Modifier.width(90.dp))
                    }
                    uiState.submittedSites.forEach { site ->
                        HorizontalDivider(color = palette.border)
                        val isCurrent = site.id == activeSite?.id
                        Row(
                            modifier = Modifier
                                .clickable { onSelectSiteAndOpenOverview(site.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = site.domain,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium),
                                color = if (isCurrent) palette.primary else palette.textPrimary,
                                modifier = Modifier.width(220.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(propertyTypeLabel(site.domain), style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, modifier = Modifier.width(96.dp))
                            Box(modifier = Modifier.width(150.dp)) {
                                WebmasterStatusPill(
                                    palette = palette,
                                    text = site.verificationStatus.displayLabel,
                                    tone = when (site.verificationStatus) {
                                        WebmasterVerificationStatus.VERIFIED -> StatusTone.SUCCESS
                                        WebmasterVerificationStatus.VERIFICATION_FAILED -> StatusTone.ERROR
                                        WebmasterVerificationStatus.PENDING_VERIFICATION -> StatusTone.WARNING
                                    }
                                )
                            }
                            Text(site.sitemapDiscoveryStatus, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, modifier = Modifier.width(130.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = if (isCurrent) "Active" else "Open",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.primary,
                                modifier = Modifier.width(90.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

fun LazyListScope.webmasterSecondaryItems(
    section: WebmasterSection,
    palette: WebmasterPalette,
    uiState: VeyraSearchUiState,
    activeSite: SubmittedWebsiteRecord?,
    authUser: AuthUserProfile?,
    siteIndexedPages: List<IndexedPageItem>,
    siteSitemaps: List<WebmasterSitemapItem>,
    siteCrawlJobs: List<CrawlJobItem>,
    siteRemovalRequests: List<RemovalRequestItem>,
    onUpdateRemovalTargetUrl: (String) -> Unit,
    onUpdateRemovalReason: (String) -> Unit,
    onSubmitRemovalRequest: () -> Unit,
    onNavigate: (WebmasterSection) -> Unit
) {
    item(key = "sec_heading_${section.name}") {
        WebmasterSectionHeading(
            palette = palette,
            title = section.label,
            subtitle = section.subtitle,
            modifier = Modifier.widthIn(max = 980.dp)
        )
    }

    when (section) {
        WebmasterSection.PERFORMANCE -> item(key = "perf_empty") {
            EmptyStateView(
                palette = palette,
                icon = Icons.AutoMirrored.Filled.TrendingUp,
                title = "Search performance telemetry unavailable",
                message = "Clicks, impressions, CTR, and average position require query-analytics logging on the VEYRA Search backend. No estimates are shown.",
                actionLabel = "View Indexed Pages",
                onAction = { onNavigate(WebmasterSection.PAGES) },
                modifier = Modifier.widthIn(max = 980.dp)
            )
        }

        WebmasterSection.CORE_WEB_VITALS -> item(key = "cwv_empty") {
            EmptyStateView(
                palette = palette,
                icon = Icons.Default.Speed,
                title = "Core Web Vitals not collected yet",
                message = "Real-user LCP, INP, and CLS metrics are not reported by the current VEYRA Webmaster Worker.",
                modifier = Modifier.widthIn(max = 980.dp)
            )
        }

        WebmasterSection.HTTPS_REPORT -> item(key = "https_report") {
            val allUrls = buildList {
                activeSite?.robotsUrl?.takeIf { it.isNotBlank() }?.let(::add)
                siteIndexedPages.forEach { add(it.url) }
                siteSitemaps.forEach { add(it.sitemapUrl) }
                siteCrawlJobs.forEach { add(it.targetUrl) }
            }.distinct()
            val httpsCount = allUrls.count { it.startsWith("https://", ignoreCase = true) }
            val httpCount = allUrls.count { it.startsWith("http://", ignoreCase = true) }

            if (allUrls.isEmpty()) {
                EmptyStateView(
                    palette = palette,
                    icon = Icons.Default.Https,
                    title = "No URLs available for HTTPS check",
                    message = "Add a property and submit a sitemap or crawl URLs to inspect HTTPS coverage from real backend records.",
                    modifier = Modifier.widthIn(max = 980.dp)
                )
            } else {
                WebmasterCard(palette = palette, modifier = Modifier.widthIn(max = 980.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OverviewStatCard(
                            palette = palette,
                            icon = Icons.Default.Https,
                            label = "HTTPS URLs",
                            value = "$httpsCount",
                            supportingText = "Served over encrypted HTTPS",
                            accentColor = palette.success,
                            modifier = Modifier.weight(1f)
                        )
                        OverviewStatCard(
                            palette = palette,
                            icon = Icons.Default.ErrorOutline,
                            label = "Non-HTTPS URLs",
                            value = "$httpCount",
                            supportingText = "Plain HTTP scheme detected",
                            accentColor = if (httpCount > 0) palette.warning else palette.textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = "Calculated strictly from known property records (robots.txt, sitemaps, crawl queue, and indexed pages).",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                }
            }
        }

        WebmasterSection.SECURITY_ISSUES -> item(key = "security_empty") {
            EmptyStateView(
                palette = palette,
                icon = Icons.Default.GppMaybe,
                title = "Security scanning backend not connected",
                message = "Malware, phishing, and compromised-content monitoring are not yet exposed by the VEYRA Webmaster Worker.",
                modifier = Modifier.widthIn(max = 980.dp)
            )
        }

        WebmasterSection.MANUAL_ACTIONS -> item(key = "manual_empty") {
            EmptyStateView(
                palette = palette,
                icon = Icons.Default.Policy,
                title = "Manual actions reporting unavailable",
                message = "Manual search-quality review notices require backend enforcement APIs that are not yet deployed.",
                modifier = Modifier.widthIn(max = 980.dp)
            )
        }

        WebmasterSection.USERS_PERMISSIONS -> item(key = "users_permissions") {
            WebmasterCard(palette = palette, modifier = Modifier.widthIn(max = 980.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                    Text(
                        text = "Current property owner",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary
                    )
                }
                if (authUser != null) {
                    IndexingStatusCard(
                        palette = palette,
                        title = authUser.email.ifBlank { authUser.displayName },
                        statusLabel = "Owner",
                        detail = "Access scope: ${activeSite?.domain ?: "All owned properties"}",
                        tone = StatusTone.SUCCESS
                    )
                } else {
                    Text(
                        text = "Sign in to view the authenticated owner account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
                HorizontalDivider(color = palette.border)
                Text(
                    text = "Adding or removing delegated administrators and multi-user permissions requires backend RBAC support, which is not yet implemented on the Webmaster Worker.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
        }

        WebmasterSection.PROPERTY_SETTINGS -> {
            item(key = "property_settings_info") {
                WebmasterCard(palette = palette, modifier = Modifier.widthIn(max = 980.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Crawler & property details",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.textPrimary
                        )
                    }
                    IndexingStatusCard(
                        palette = palette,
                        title = "Property",
                        statusLabel = activeSite?.let { propertyTypeLabel(it.domain) } ?: "None",
                        detail = activeSite?.domain ?: "No property selected",
                        tone = StatusTone.INFO
                    )
                    IndexingStatusCard(
                        palette = palette,
                        title = "Robots.txt URL",
                        statusLabel = activeSite?.robotsStatus ?: "Not fetched",
                        detail = activeSite?.robotsUrl ?: "—",
                        tone = statusToneForLabel(activeSite?.robotsStatus.orEmpty())
                    )
                    IndexingStatusCard(
                        palette = palette,
                        title = "Crawl-delay directive",
                        statusLabel = activeSite?.crawlDelaySeconds?.let { "${it}s" } ?: "Default",
                        detail = "Respects robots.txt Crawl-delay directives reported during discovery.",
                        tone = StatusTone.NEUTRAL
                    )
                    OutlinedButton(
                        onClick = { onNavigate(WebmasterSection.DOMAIN_VERIFICATION) },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Open Domain Verification")
                    }
                }
            }
            if (uiState.isWebmasterCloudConnected) {
                item(key = "property_settings_removals") {
                    UrlRemovalRequestsCard(
                        palette = palette,
                        activeSite = activeSite,
                        uiState = uiState,
                        requests = siteRemovalRequests,
                        onUpdateTargetUrl = onUpdateRemovalTargetUrl,
                        onUpdateReason = onUpdateRemovalReason,
                        onSubmit = onSubmitRemovalRequest,
                        modifier = Modifier
                            .widthIn(max = 980.dp)
                            .testTag("veyra_webmaster_removal_card")
                    )
                }
            }
        }

        else -> Unit
    }
}
