package com.example.veyrasearch.ui.webmaster

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Schedule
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

fun LazyListScope.webmasterOverviewItems(
    palette: WebmasterPalette,
    isExpandedLayout: Boolean,
    uiState: VeyraSearchUiState,
    activeSite: SubmittedWebsiteRecord?,
    siteSitemaps: List<WebmasterSitemapItem>,
    siteIndexedPages: List<IndexedPageItem>,
    siteCrawlJobs: List<CrawlJobItem>,
    siteCrawlLogs: List<CrawlLogItem>,
    siteVerifications: List<WebsiteVerificationLogItem>,
    siteRemovalRequests: List<RemovalRequestItem>,
    onNavigate: (WebmasterSection) -> Unit,
    onSelectSubmittedSite: (String) -> Unit,
    onSelectVerificationMethod: (String, WebmasterVerificationMethod) -> Unit,
    onCopyText: (String, String) -> Unit,
    onVerifyWebsite: () -> Unit,
    onRegenerateToken: () -> Unit,
    onRefreshIndexStatus: () -> Unit,
    onRunCrawler: () -> Unit,
    onRetryFailedJobs: () -> Unit,
    onUpdateRemovalTargetUrl: (String) -> Unit,
    onUpdateRemovalReason: (String) -> Unit,
    onSubmitRemovalRequest: () -> Unit
) {
    val indexedCount = siteIndexedPages.count { it.status.equals("INDEXED", ignoreCase = true) }
    val pendingJobs = siteCrawlJobs.count { it.status.equals("CRAWL_PENDING", ignoreCase = true) }
    val crawlingJobs = siteCrawlJobs.count { it.status.equals("CRAWLING", ignoreCase = true) }
    val failedJobs = siteCrawlJobs.count { it.status.equals("FAILED", ignoreCase = true) }
    val blockedJobs = siteCrawlJobs.count { it.status.equals("BLOCKED_ROBOTS", ignoreCase = true) }
    val noindexJobs = siteCrawlJobs.count { it.status.equals("NOINDEX", ignoreCase = true) }
    val notIndexedCount = (siteIndexedPages.size - indexedCount).coerceAtLeast(0) +
        failedJobs + blockedJobs + noindexJobs + pendingJobs + crawlingJobs
    val verifiedPropertiesCount = uiState.submittedSites.count { it.isVerified }
    val lastUpdatedLabel = activeSite?.lastCrawledAtEpochMs?.let { "Last crawl ${formatWebmasterTimestamp(it)}" }
        ?: "Not crawled yet"

    item(key = "overview_heading") {
        WebmasterSectionHeading(
            palette = palette,
            title = "Overview",
            subtitle = "Monitor your website's presence in VEYRA Search.",
            modifier = Modifier.widthIn(max = 980.dp),
            trailing = {
                OutlinedButton(
                    onClick = onRefreshIndexStatus,
                    enabled = !uiState.isStatsRefreshing && activeSite != null,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, palette.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("veyra_webmaster_refresh_stats_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (uiState.isStatsRefreshing) "Refreshing…" else "Refresh")
                }
            }
        )
    }

    item(key = "overview_kpi_grid") {
        val cards = listOf(
            OverviewMetricSpec(
                icon = Icons.Default.Layers,
                label = "Total Indexed Pages",
                value = if (uiState.isWebmasterCloudConnected) "$indexedCount" else "—",
                supporting = if (uiState.isWebmasterCloudConnected) lastUpdatedLabel else "Sign in for live index data",
                accent = palette.success,
                target = WebmasterSection.PAGES
            ),
            OverviewMetricSpec(
                icon = Icons.Default.ReportProblem,
                label = "Not Indexed Pages",
                value = if (uiState.isWebmasterCloudConnected) "$notIndexedCount" else "—",
                supporting = if (uiState.isWebmasterCloudConnected) "$failedJobs failed • ${blockedJobs + noindexJobs} excluded" else "From crawl queue & index",
                accent = if (failedJobs > 0) palette.error else palette.warning,
                target = WebmasterSection.PAGES
            ),
            OverviewMetricSpec(
                icon = Icons.Default.AccountTree,
                label = "Submitted Sitemaps",
                value = if (uiState.isWebmasterCloudConnected) "${siteSitemaps.size}" else "—",
                supporting = activeSite?.sitemapDiscoveryStatus ?: "No sitemap submitted",
                accent = palette.primary,
                target = WebmasterSection.SITEMAPS
            ),
            OverviewMetricSpec(
                icon = Icons.Default.PendingActions,
                label = "Pending Requests",
                value = if (uiState.isWebmasterCloudConnected) "${pendingJobs + crawlingJobs}" else "${uiState.pendingCrawlRequests.size}",
                supporting = if (uiState.isWebmasterCloudConnected) "$pendingJobs queued • $crawlingJobs crawling" else "Staged locally",
                accent = palette.primary,
                target = WebmasterSection.REQUEST_INDEXING
            ),
            OverviewMetricSpec(
                icon = Icons.Default.VerifiedUser,
                label = "Verified Properties",
                value = "$verifiedPropertiesCount / ${uiState.submittedSites.size}",
                supporting = if (uiState.submittedSites.isEmpty()) "Add your first property" else "Owned & verified domains",
                accent = palette.success,
                target = WebmasterSection.MANAGE_PROPERTIES
            ),
            OverviewMetricSpec(
                icon = Icons.AutoMirrored.Filled.TrendingUp,
                label = "Search Impressions",
                value = "Unavailable",
                supporting = "Search telemetry backend pending",
                accent = palette.textSecondary,
                target = WebmasterSection.PERFORMANCE
            )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 980.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val cols = if (isExpandedLayout) 3 else 2
            cards.chunked(cols).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { spec ->
                        OverviewStatCard(
                            palette = palette,
                            icon = spec.icon,
                            label = spec.label,
                            value = spec.value,
                            supportingText = spec.supporting,
                            accentColor = spec.accent,
                            onClick = { onNavigate(spec.target) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(cols - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    item(key = "overview_indexing_chart") {
        WebmasterCard(
            palette = palette,
            modifier = Modifier
                .widthIn(max = 980.dp)
                .testTag("veyra_webmaster_indexed_stats_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Indexing Status",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Pipeline breakdown from Cloud Firestore: Discovered → Queued → Crawling → Indexed",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
                OutlinedButton(
                    onClick = { onNavigate(WebmasterSection.PAGES) },
                    border = BorderStroke(1.dp, palette.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Open report")
                }
            }

            if (!uiState.isWebmasterCloudConnected) {
                Text(
                    text = "Sign in to load live indexing status charts from Cloud Firestore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            } else if (indexedCount == 0 && pendingJobs == 0 && crawlingJobs == 0 && failedJobs == 0 && blockedJobs == 0 && noindexJobs == 0) {
                Text(
                    text = "No crawl jobs or indexed pages recorded yet for ${activeSite?.domain ?: "this property"}. Submit a sitemap or inspect a URL to start indexing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            } else {
                IndexingBreakdownChart(
                    palette = palette,
                    indexed = indexedCount,
                    pending = pendingJobs + crawlingJobs,
                    blockedOrNoindex = blockedJobs + noindexJobs,
                    failed = failedJobs
                )
            }

            if (uiState.isWebmasterCloudConnected && activeSite != null && activeSite.isVerified && uiState.isWebmasterBackendWorkerConfigured) {
                HorizontalDivider(color = palette.border)
                VeyraWrapRow(horizontalSpacing = 10.dp, verticalSpacing = 8.dp) {
                    Button(
                        onClick = onRunCrawler,
                        enabled = !uiState.isCrawlRunning,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = palette.onPrimary
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_webmaster_run_crawl_btn")
                    ) {
                        if (uiState.isCrawlRunning) {
                            CircularProgressIndicator(
                                color = palette.onPrimary,
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Run Crawler")
                    }
                    OutlinedButton(
                        onClick = onRetryFailedJobs,
                        enabled = !uiState.isRetryingFailed && failedJobs > 0,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_webmaster_retry_failed_btn")
                    ) {
                        Text(if (uiState.isRetryingFailed) "Retrying…" else "Retry Failed ($failedJobs)")
                    }
                }
            }
        }
    }

    item(key = "overview_activity_and_sitemaps") {
        if (isExpandedLayout) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 980.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                RecentActivitySummaryCard(
                    palette = palette,
                    isCloudConnected = uiState.isWebmasterCloudConnected,
                    crawlLogs = siteCrawlLogs,
                    crawlJobs = siteCrawlJobs,
                    pendingLocal = uiState.pendingCrawlRequests,
                    onOpenRequests = { onNavigate(WebmasterSection.REQUEST_INDEXING) },
                    modifier = Modifier.weight(1f)
                )
                SitemapSummaryCard(
                    palette = palette,
                    sitemaps = siteSitemaps,
                    robotsStatus = activeSite?.robotsStatus ?: "Not fetched yet",
                    onOpenSitemaps = { onNavigate(WebmasterSection.SITEMAPS) },
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 980.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RecentActivitySummaryCard(
                    palette = palette,
                    isCloudConnected = uiState.isWebmasterCloudConnected,
                    crawlLogs = siteCrawlLogs,
                    crawlJobs = siteCrawlJobs,
                    pendingLocal = uiState.pendingCrawlRequests,
                    onOpenRequests = { onNavigate(WebmasterSection.REQUEST_INDEXING) }
                )
                SitemapSummaryCard(
                    palette = palette,
                    sitemaps = siteSitemaps,
                    robotsStatus = activeSite?.robotsStatus ?: "Not fetched yet",
                    onOpenSitemaps = { onNavigate(WebmasterSection.SITEMAPS) }
                )
            }
        }
    }

    // Domain Verification summary card (preserves veyra_webmaster_verification_card & status pill on Overview)
    item(key = "webmaster_verification") {
        VerificationCardContent(
            palette = palette,
            uiState = uiState,
            activeSite = activeSite,
            verifications = siteVerifications,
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

    if (uiState.isWebmasterCloudConnected) {
        item(key = "webmaster_removal_requests") {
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

private data class OverviewMetricSpec(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String,
    val value: String,
    val supporting: String,
    val accent: Color,
    val target: WebmasterSection
)

@Composable
private fun IndexingBreakdownChart(
    palette: WebmasterPalette,
    indexed: Int,
    pending: Int,
    blockedOrNoindex: Int,
    failed: Int
) {
    val total = (indexed + pending + blockedOrNoindex + failed).coerceAtLeast(1)
    val segments = listOf(
        Triple("Indexed", indexed, palette.success),
        Triple("Pending / Crawling", pending, palette.primary),
        Triple("Blocked / Noindex", blockedOrNoindex, palette.warning),
        Triple("Failed / Errors", failed, palette.error)
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.cardSubtle)
        ) {
            var x = 0f
            segments.forEach { (_, count, color) ->
                if (count > 0) {
                    val segWidth = (count.toFloat() / total.toFloat()) * size.width
                    drawRect(
                        color = color,
                        topLeft = Offset(x, 0f),
                        size = Size(segWidth, size.height)
                    )
                    x += segWidth
                }
            }
        }

        VeyraWrapRow(horizontalSpacing = 14.dp, verticalSpacing = 6.dp) {
            segments.forEach { (label, count, color) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Text(
                        text = "$label ($count)",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentActivitySummaryCard(
    palette: WebmasterPalette,
    isCloudConnected: Boolean,
    crawlLogs: List<CrawlLogItem>,
    crawlJobs: List<CrawlJobItem>,
    pendingLocal: List<String>,
    onOpenRequests: () -> Unit,
    modifier: Modifier = Modifier
) {
    WebmasterCard(palette = palette, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.History, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                Text(
                    text = "Recent Indexing Activity",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
            }
            Text(
                text = "View all",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = palette.primary,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = onOpenRequests)
                    .padding(horizontal = 8.dp, vertical = 14.dp)
            )
        }
        if (!isCloudConnected) {
            if (pendingLocal.isEmpty()) {
                Text(
                    text = "No recent crawl activity. Sign in to sync live VEYRABot logs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            } else {
                pendingLocal.take(4).forEach { req ->
                    Text("• $req", style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                }
            }
        } else if (crawlLogs.isEmpty() && crawlJobs.isEmpty()) {
            Text(
                text = "No crawl events recorded yet for this property.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        } else {
            crawlLogs.take(4).forEach { log ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = log.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${log.eventType}${log.createdAtEpochMs?.let { " • ${formatWebmasterTimestamp(it)}" } ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    WebmasterStatusPill(
                        palette = palette,
                        text = log.status,
                        tone = statusToneForLabel(log.status)
                    )
                }
            }
            if (crawlLogs.isEmpty()) {
                crawlJobs.take(4).forEach { job ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = job.targetUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        WebmasterStatusPill(
                            palette = palette,
                            text = job.status,
                            tone = statusToneForLabel(job.status)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SitemapSummaryCard(
    palette: WebmasterPalette,
    sitemaps: List<WebmasterSitemapItem>,
    robotsStatus: String,
    onOpenSitemaps: () -> Unit,
    modifier: Modifier = Modifier
) {
    WebmasterCard(palette = palette, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.AccountTree, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                Text(
                    text = "Sitemap Submission Summary",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
            }
            Text(
                text = "Manage",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = palette.primary,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = onOpenSitemaps)
                    .padding(horizontal = 8.dp, vertical = 14.dp)
            )
        }
        Text(
            text = "robots.txt: $robotsStatus",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )
        if (sitemaps.isEmpty()) {
            Text(
                text = "No XML sitemaps submitted yet for this property.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        } else {
            sitemaps.take(3).forEach { sm ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = sm.sitemapUrl,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${sm.kind} • ${sm.discoveredUrlCount} discovered URLs",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    WebmasterStatusPill(
                        palette = palette,
                        text = sm.discoveryStatus,
                        tone = statusToneForLabel(sm.discoveryStatus)
                    )
                }
            }
        }
    }
}

fun LazyListScope.webmasterPagesItems(
    palette: WebmasterPalette,
    uiState: VeyraSearchUiState,
    activeSite: SubmittedWebsiteRecord?,
    siteIndexedPages: List<IndexedPageItem>,
    siteCrawlJobs: List<CrawlJobItem>,
    onInspectUrl: (String) -> Unit
) {
    item(key = "pages_heading") {
        WebmasterSectionHeading(
            palette = palette,
            title = "Pages",
            subtitle = "Real indexing report for ${activeSite?.domain ?: "selected property"} from VEYRA Search.",
            modifier = Modifier.widthIn(max = 980.dp)
        )
    }

    if (!uiState.isWebmasterCloudConnected) {
        item(key = "pages_auth_empty") {
            EmptyStateView(
                palette = palette,
                icon = Icons.Default.Layers,
                title = "Sign in to view indexing report",
                message = "Connect your account to inspect indexed pages, crawl queue issues, and robots.txt exclusions from Cloud Firestore.",
                modifier = Modifier.widthIn(max = 980.dp)
            )
        }
        return
    }

    val indexedPages = siteIndexedPages.filter { it.status.equals("INDEXED", ignoreCase = true) }
    val blockedJobs = siteCrawlJobs.filter { it.status.equals("BLOCKED_ROBOTS", ignoreCase = true) }
    val noindexJobs = siteCrawlJobs.filter { it.status.equals("NOINDEX", ignoreCase = true) }
    val failedJobs = siteCrawlJobs.filter { it.status.equals("FAILED", ignoreCase = true) }
    val pendingJobs = siteCrawlJobs.filter {
        it.status.equals("CRAWL_PENDING", ignoreCase = true) ||
            it.status.equals("CRAWLING", ignoreCase = true)
    }
    val otherNotIndexed = siteIndexedPages.filter { !it.status.equals("INDEXED", ignoreCase = true) }

    item(key = "pages_summary_bar") {
        val totalNotIndexed = blockedJobs.size + noindexJobs.size + failedJobs.size + pendingJobs.size + otherNotIndexed.size
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 980.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OverviewStatCard(
                    palette = palette,
                    icon = Icons.Default.CheckCircle,
                    label = "Indexed",
                    value = "${indexedPages.size}",
                    supportingText = "Eligible & searchable in VEYRA",
                    accentColor = palette.success,
                    modifier = Modifier.weight(1f)
                )
                OverviewStatCard(
                    palette = palette,
                    icon = Icons.Default.ReportProblem,
                    label = "Not indexed",
                    value = "$totalNotIndexed",
                    supportingText = "Excluded, queued, or failed",
                    accentColor = if (totalNotIndexed > 0) palette.warning else palette.textSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
            if (indexedPages.isNotEmpty() || totalNotIndexed > 0) {
                WebmasterCard(palette = palette) {
                    IndexingBreakdownChart(
                        palette = palette,
                        indexed = indexedPages.size,
                        pending = pendingJobs.size,
                        blockedOrNoindex = blockedJobs.size + noindexJobs.size,
                        failed = failedJobs.size + otherNotIndexed.size
                    )
                }
            }
        }
    }

    item(key = "pages_issue_categories") {
        val categories = buildList {
            if (indexedPages.isNotEmpty()) {
                add(
                    PageIssueCategory(
                        title = "Indexed pages",
                        reason = "Successfully crawled and stored in VEYRA Search",
                        status = "INDEXED",
                        tone = StatusTone.SUCCESS,
                        urls = indexedPages.map { it.url to (it.title ?: it.canonicalUrl ?: "HTTP ${it.httpStatus ?: "—"}") }
                    )
                )
            }
            if (pendingJobs.isNotEmpty()) {
                add(
                    PageIssueCategory(
                        title = "Discovered – currently not indexed",
                        reason = "Queued for VEYRABot crawling",
                        status = "PENDING",
                        tone = StatusTone.INFO,
                        urls = pendingJobs.map { it.targetUrl to (it.note ?: it.status) }
                    )
                )
            }
            if (blockedJobs.isNotEmpty()) {
                add(
                    PageIssueCategory(
                        title = "Blocked by robots.txt",
                        reason = "Disallowed by site robots.txt rules for VEYRABot",
                        status = "BLOCKED",
                        tone = StatusTone.WARNING,
                        urls = blockedJobs.map { it.targetUrl to (it.note ?: "Disallowed by robots.txt") }
                    )
                )
            }
            if (noindexJobs.isNotEmpty()) {
                add(
                    PageIssueCategory(
                        title = "Excluded by 'noindex' tag",
                        reason = "Page returned a noindex meta tag or X-Robots-Tag header",
                        status = "NOINDEX",
                        tone = StatusTone.WARNING,
                        urls = noindexJobs.map { it.targetUrl to (it.note ?: "Noindex directive") }
                    )
                )
            }
            if (failedJobs.isNotEmpty()) {
                add(
                    PageIssueCategory(
                        title = "Server or fetch errors",
                        reason = "Crawler could not fetch or process the URL",
                        status = "FAILED",
                        tone = StatusTone.ERROR,
                        urls = failedJobs.map { it.targetUrl to (it.note ?: "Crawl failed") }
                    )
                )
            }
            if (otherNotIndexed.isNotEmpty()) {
                add(
                    PageIssueCategory(
                        title = "Crawled – currently not indexed",
                        reason = "Page was fetched but excluded from active search results",
                        status = "NOT_INDEXED",
                        tone = StatusTone.NEUTRAL,
                        urls = otherNotIndexed.map { it.url to (it.reason ?: it.status) }
                    )
                )
            }
        }

        if (categories.isEmpty()) {
            EmptyStateView(
                palette = palette,
                icon = Icons.Default.Layers,
                title = "No page data yet",
                message = "No indexed URLs or crawl issues have been recorded for ${activeSite?.domain ?: "this property"} yet.",
                modifier = Modifier.widthIn(max = 980.dp)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 980.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                categories.forEach { cat ->
                    ExpandablePageIssueCard(
                        palette = palette,
                        category = cat,
                        lastUpdated = activeSite?.lastCrawledAtEpochMs?.let(::formatWebmasterTimestamp) ?: "—",
                        onInspectUrl = onInspectUrl
                    )
                }
            }
        }
    }
}

private data class PageIssueCategory(
    val title: String,
    val reason: String,
    val status: String,
    val tone: StatusTone,
    val urls: List<Pair<String, String>>
)

@Composable
private fun ExpandablePageIssueCard(
    palette: WebmasterPalette,
    category: PageIssueCategory,
    lastUpdated: String,
    onInspectUrl: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    WebmasterCard(palette = palette) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = category.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
                Text(
                    text = "${category.reason} • Last updated: $lastUpdated",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
            WebmasterStatusPill(palette = palette, text = "${category.urls.size} URLs", tone = category.tone)
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse details" else "Expand details",
                tint = palette.textSecondary
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider(color = palette.border)
                category.urls.take(25).forEach { (url, detail) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onInspectUrl(url) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = url,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = palette.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Inspect",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.primary
                        )
                    }
                }
            }
        }
    }
}

fun LazyListScope.webmasterSitemapsItems(
    palette: WebmasterPalette,
    uiState: VeyraSearchUiState,
    activeSite: SubmittedWebsiteRecord?,
    siteSitemaps: List<WebmasterSitemapItem>,
    onUpdateSitemapInput: (String) -> Unit,
    onSubmitSitemapDraft: () -> Unit,
    onRefreshIndexStatus: () -> Unit,
    onRequestCrawl: () -> Unit
) {
    item(key = "sitemaps_heading") {
        WebmasterSectionHeading(
            palette = palette,
            title = "Sitemaps",
            subtitle = "Add XML sitemaps and inspect robots.txt discovery status for ${activeSite?.domain ?: "your property"}.",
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

    item(key = "sitemaps_submit_card") {
        WebmasterCard(
            palette = palette,
            modifier = Modifier
                .widthIn(max = 980.dp)
                .testTag("veyra_webmaster_sitemap_card")
        ) {
            Text(
                text = "Add a new sitemap",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = palette.textPrimary
            )
            OutlinedTextField(
                value = uiState.sitemapInput,
                onValueChange = onUpdateSitemapInput,
                label = { Text("Enter sitemap URL") },
                placeholder = { Text("https://example.com/sitemap.xml") },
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
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = palette.onPrimary
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("veyra_webmaster_submit_sitemap_btn")
                ) {
                    if (uiState.isSitemapDiscovering) {
                        CircularProgressIndicator(color = palette.onPrimary, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("SUBMIT")
                }
                OutlinedButton(
                    onClick = onRequestCrawl,
                    enabled = !uiState.isSitemapDiscovering,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, palette.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("veyra_webmaster_request_crawl_btn")
                ) {
                    Text("Request Crawl")
                }
            }
            uiState.sitemapFeedback?.takeIf { it.isNotBlank() }?.let { feedback ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = feedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            Text(
                text = "robots.txt status: ${activeSite?.robotsStatus ?: "Not fetched yet"}" +
                    (activeSite?.crawlDelaySeconds?.let { " • Crawl-delay: ${it}s" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary
            )
        }
    }

    item(key = "sitemaps_table") {
        SitemapTable(
            palette = palette,
            sitemaps = siteSitemaps,
            onRefresh = onRefreshIndexStatus,
            modifier = Modifier.widthIn(max = 980.dp)
        )
    }
}

@Composable
fun SitemapTable(
    palette: WebmasterPalette,
    sitemaps: List<WebmasterSitemapItem>,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    WebmasterCard(palette = palette, modifier = modifier) {
        Text(
            text = "Submitted sitemaps (${sitemaps.size})",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = palette.textPrimary
        )
        if (sitemaps.isEmpty()) {
            Text(
                text = "No sitemaps submitted yet for this property.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        } else {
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
                    Text("Sitemap", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textSecondary, modifier = Modifier.width(240.dp))
                    Text("Type", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textSecondary, modifier = Modifier.width(96.dp))
                    Text("Status", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textSecondary, modifier = Modifier.width(120.dp))
                    Text("Discovered URLs", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textSecondary, modifier = Modifier.width(115.dp))
                    Text("Actions", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textSecondary, modifier = Modifier.width(80.dp))
                }
                sitemaps.forEach { sm ->
                    HorizontalDivider(color = palette.border)
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.width(240.dp).padding(end = 8.dp)) {
                            Text(
                                text = sm.sitemapUrl,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = palette.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            sm.errorMessage?.let { err ->
                                Text(err, style = MaterialTheme.typography.labelSmall, color = palette.error, maxLines = 2)
                            }
                        }
                        Text(sm.kind, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, modifier = Modifier.width(96.dp))
                        Box(modifier = Modifier.width(120.dp)) {
                            WebmasterStatusPill(palette = palette, text = sm.discoveryStatus, tone = statusToneForLabel(sm.discoveryStatus))
                        }
                        Text(
                            text = if (sm.childSitemapCount > 0) "${sm.discoveredUrlCount} (${sm.childSitemapCount} child)" else "${sm.discoveredUrlCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textPrimary,
                            modifier = Modifier.width(115.dp)
                        )
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.width(48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh sitemap status", tint = palette.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

fun statusToneForLabel(raw: String): StatusTone {
    val upper = raw.uppercase()
    return when {
        upper.contains("INDEXED") || upper.contains("VERIFIED") || upper.contains("SUCCESS") || upper.contains("OK") || upper.contains("DISCOVERED") -> StatusTone.SUCCESS
        upper.contains("FAIL") || upper.contains("ERROR") || upper.contains("REJECT") -> StatusTone.ERROR
        upper.contains("BLOCK") || upper.contains("NOINDEX") || upper.contains("WARN") -> StatusTone.WARNING
        upper.contains("PENDING") || upper.contains("CRAWLING") || upper.contains("QUEUE") -> StatusTone.INFO
        else -> StatusTone.NEUTRAL
    }
}
