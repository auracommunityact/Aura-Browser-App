package com.example.veyrasearch.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.auth.AuthSessionState
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.model.WebmasterVerificationMethod
import com.example.ui.navigation.LocalVeyraBottomChromePadding
import com.example.veyrasearch.ui.webmaster.ErrorStateView
import com.example.veyrasearch.ui.webmaster.WebmasterCard
import com.example.veyrasearch.ui.webmaster.WebmasterSection
import com.example.veyrasearch.ui.webmaster.WebmasterSidebarContent
import com.example.veyrasearch.ui.webmaster.WebmasterTopBar
import com.example.veyrasearch.ui.webmaster.formatWebmasterTimestamp
import com.example.veyrasearch.ui.webmaster.rememberWebmasterPalette
import com.example.veyrasearch.ui.webmaster.webmasterOverviewItems
import com.example.veyrasearch.ui.webmaster.webmasterPagesItems
import com.example.veyrasearch.ui.webmaster.webmasterPropertiesItems
import com.example.veyrasearch.ui.webmaster.webmasterRequestIndexingItems
import com.example.veyrasearch.ui.webmaster.webmasterSecondaryItems
import com.example.veyrasearch.ui.webmaster.webmasterSitemapsItems
import com.example.veyrasearch.ui.webmaster.webmasterUrlInspectionItems
import com.example.veyrasearch.ui.webmaster.webmasterVerificationItems
import kotlinx.coroutines.launch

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
    val palette = rememberWebmasterPalette()
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    var selectedSection by rememberSaveable { mutableStateOf(WebmasterSection.OVERVIEW) }
    var isSidebarExpanded by rememberSaveable { mutableStateOf(true) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showNotificationsDialog by remember { mutableStateOf(false) }
    var globalInspectQuery by rememberSaveable { mutableStateOf("") }

    val authedUser = (authSessionState as? AuthSessionState.Authenticated)?.user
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

    val navigateTo: (WebmasterSection) -> Unit = { section ->
        selectedSection = section
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        }
    }

    val openAddProperty: () -> Unit = {
        onSetAddFormVisible(true)
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        }
    }

    val triggerInspectUrl: (String) -> Unit = { url ->
        val trimmed = url.trim()
        if (trimmed.isNotEmpty()) {
            globalInspectQuery = trimmed
            onUpdateInspectionUrl(trimmed)
            selectedSection = WebmasterSection.URL_INSPECTION
            onSubmitUrlInspection()
        } else {
            selectedSection = WebmasterSection.URL_INSPECTION
        }
    }

    val notificationCount = siteCrawlLogs.size + siteVerifications.size

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            containerColor = palette.card,
            title = { Text("VEYRA Webmaster Help", color = palette.textPrimary) },
            text = {
                Text(
                    text = "Add a domain or URL-prefix property, verify ownership using DNS TXT, HTML file, or HTML meta tag, then submit XML sitemaps and inspect URLs for indexing in VEYRA Search.\n\nA PRODUCT BY AURA COMMUNITY ACT",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { showHelpDialog = false }) {
                    Text("Close", color = palette.primary)
                }
            }
        )
    }

    if (showNotificationsDialog) {
        AlertDialog(
            onDismissRequest = { showNotificationsDialog = false },
            containerColor = palette.card,
            title = { Text("Recent Alerts & Activity", color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (siteCrawlLogs.isEmpty() && siteVerifications.isEmpty()) {
                        Text(
                            text = "No verification attempts or crawl alerts recorded yet for ${activeSite?.domain ?: "your properties"}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    } else {
                        siteVerifications.take(3).forEach { v ->
                            Text(
                                text = "• Verification (${v.method.shortLabel}): ${v.status}" +
                                    (v.checkedAtEpochMs?.let { " — ${formatWebmasterTimestamp(it)}" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textPrimary
                            )
                        }
                        siteCrawlLogs.take(5).forEach { log ->
                            Text(
                                text = "• [${log.status}] ${log.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNotificationsDialog = false }) {
                    Text("Done", color = palette.primary)
                }
            }
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        val usePersistentSidebar = isDesktopLayout || maxWidth >= 840.dp

        val mainDashboard: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background)
            ) {
                Surface(
                    color = palette.sidebar,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    WebmasterTopBar(
                        palette = palette,
                        isExpandedLayout = usePersistentSidebar,
                        isSidebarExpanded = isSidebarExpanded,
                        globalInspectQuery = globalInspectQuery,
                        onGlobalInspectQueryChange = { globalInspectQuery = it },
                        onSubmitGlobalInspect = { triggerInspectUrl(globalInspectQuery) },
                        notificationCount = notificationCount,
                        authUser = authedUser,
                        onToggleSidebar = {
                            if (usePersistentSidebar) {
                                isSidebarExpanded = !isSidebarExpanded
                            } else {
                                scope.launch {
                                    if (drawerState.isClosed) drawerState.open() else drawerState.close()
                                }
                            }
                        },
                        onOpenHelp = { showHelpDialog = true },
                        onOpenNotifications = { showNotificationsDialog = true },
                        onOpenSettings = { navigateTo(WebmasterSection.PROPERTY_SETTINGS) },
                        onOpenProfile = onOpenProfileForAuth,
                        modifier = if (!isDesktopLayout) Modifier.statusBarsPadding() else Modifier
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (usePersistentSidebar) {
                        AnimatedVisibility(visible = isSidebarExpanded) {
                            Row(modifier = Modifier.fillMaxHeight()) {
                                WebmasterSidebarContent(
                                    palette = palette,
                                    selectedSection = selectedSection,
                                    sites = uiState.submittedSites,
                                    activeSite = activeSite,
                                    onSelectSection = navigateTo,
                                    onSelectSite = onSelectSubmittedSite,
                                    onAddProperty = openAddProperty,
                                    isDrawer = false,
                                    modifier = Modifier
                                        .width(268.dp)
                                        .fillMaxHeight()
                                )
                                VerticalDivider(color = palette.border)
                            }
                        }
                    }

                    val bottomChromePadding = LocalVeyraBottomChromePadding.current
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("veyra_search_webmaster_tab"),
                        contentPadding = PaddingValues(
                            start = if (usePersistentSidebar) 28.dp else 14.dp,
                            end = if (usePersistentSidebar) 28.dp else 14.dp,
                            top = 16.dp,
                            bottom = 16.dp + bottomChromePadding
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Global Status Strip + Add Property Toggle + Action / Error Banners
                        item(key = "webmaster_header") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 980.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.card,
                                    border = BorderStroke(1.dp, palette.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.VerifiedUser,
                                            contentDescription = null,
                                            tint = if (uiState.isWebmasterCloudConnected) palette.success else palette.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = when {
                                                authedUser != null && uiState.isWebmasterCloudConnected -> {
                                                    val workerState = if (uiState.isWebmasterBackendWorkerConfigured) {
                                                        "Worker active"
                                                    } else {
                                                        "Worker URL pending"
                                                    }
                                                    "Connected (${authedUser.email.ifBlank { authedUser.displayName }}) • $workerState"
                                                }
                                                authedUser != null ->
                                                    "Signed in (${authedUser.email.ifBlank { authedUser.displayName }})"
                                                else ->
                                                    "Sign in to sync properties, verify ownership, and crawl URLs."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (uiState.isWebmasterLoading) {
                                            CircularProgressIndicator(
                                                color = palette.primary,
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                        }
                                        if (authedUser == null) {
                                            OutlinedButton(
                                                onClick = onOpenProfileForAuth,
                                                border = BorderStroke(1.dp, palette.border),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Text("Sign In")
                                            }
                                        } else {
                                            Button(
                                                onClick = { onSetAddFormVisible(!uiState.webmasterAddFormVisible) },
                                                shape = RoundedCornerShape(8.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = palette.primary,
                                                    contentColor = palette.onPrimary
                                                ),
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .testTag("veyra_webmaster_add_site_btn")
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Add Property")
                                            }
                                        }
                                    }
                                }

                                // Ensure unauthenticated callers can still open Add Property form for drafts/tests
                                if (authedUser == null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Button(
                                            onClick = { onSetAddFormVisible(!uiState.webmasterAddFormVisible) },
                                            shape = RoundedCornerShape(8.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.primary,
                                                contentColor = palette.onPrimary
                                            ),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("veyra_webmaster_add_site_btn")
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Add Property")
                                        }
                                    }
                                }

                                // Action Banner
                                uiState.webmasterActionBanner?.let { banner ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = palette.primaryContainer,
                                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.25f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("veyra_webmaster_action_banner")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = banner,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = palette.textPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(onClick = onDismissBanner) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Dismiss notification",
                                                    tint = palette.textSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Sync Error Banner
                                uiState.webmasterError?.let { errorMsg ->
                                    ErrorStateView(
                                        palette = palette,
                                        message = errorMsg,
                                        retryLabel = "Retry",
                                        onRetry = onRetrySync,
                                        modifier = Modifier.testTag("veyra_webmaster_error_banner")
                                    )
                                }

                                // Inline Add Property Form (Domain or URL-prefix)
                                AnimatedVisibility(visible = uiState.webmasterAddFormVisible) {
                                    WebmasterCard(palette = palette) {
                                        Text(
                                            text = "Add property",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "Enter a domain (e.g. example.org) or URL-prefix property (e.g. https://example.org).",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textSecondary
                                        )
                                        OutlinedTextField(
                                            value = uiState.webmasterDomainInput,
                                            onValueChange = onUpdateDomainInput,
                                            label = { Text("Domain or URL-prefix property") },
                                            singleLine = true,
                                            enabled = !uiState.isWebmasterSubmitting,
                                            isError = uiState.webmasterDomainError != null,
                                            supportingText = uiState.webmasterDomainError?.let { err ->
                                                {
                                                    Text(
                                                        text = err,
                                                        color = palette.error,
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
                                                shape = RoundedCornerShape(8.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = palette.primary,
                                                    contentColor = palette.onPrimary
                                                ),
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .testTag("veyra_webmaster_submit_site_btn")
                                            ) {
                                                if (uiState.isWebmasterSubmitting) {
                                                    CircularProgressIndicator(
                                                        color = palette.onPrimary,
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                }
                                                Text("Submit Website")
                                            }
                                            OutlinedButton(
                                                onClick = { onSetAddFormVisible(false) },
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, palette.border),
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Text("Cancel", color = palette.textSecondary)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Active GSC Section Content
                        when (selectedSection) {
                            WebmasterSection.OVERVIEW -> webmasterOverviewItems(
                                palette = palette,
                                isExpandedLayout = usePersistentSidebar,
                                uiState = uiState,
                                activeSite = activeSite,
                                siteSitemaps = siteSitemaps,
                                siteIndexedPages = siteIndexedPages,
                                siteCrawlJobs = siteCrawlJobs,
                                siteCrawlLogs = siteCrawlLogs,
                                siteVerifications = siteVerifications,
                                siteRemovalRequests = siteRemovalRequests,
                                onNavigate = navigateTo,
                                onSelectSubmittedSite = onSelectSubmittedSite,
                                onSelectVerificationMethod = onSelectVerificationMethod,
                                onCopyText = onCopyText,
                                onVerifyWebsite = onVerifyWebsite,
                                onRegenerateToken = onRegenerateToken,
                                onRefreshIndexStatus = onRefreshIndexStatus,
                                onRunCrawler = onRunCrawler,
                                onRetryFailedJobs = onRetryFailedJobs,
                                onUpdateRemovalTargetUrl = onUpdateRemovalTargetUrl,
                                onUpdateRemovalReason = onUpdateRemovalReason,
                                onSubmitRemovalRequest = onSubmitRemovalRequest
                            )

                            WebmasterSection.PAGES -> webmasterPagesItems(
                                palette = palette,
                                uiState = uiState,
                                activeSite = activeSite,
                                siteIndexedPages = siteIndexedPages,
                                siteCrawlJobs = siteCrawlJobs,
                                onInspectUrl = triggerInspectUrl
                            )

                            WebmasterSection.SITEMAPS -> webmasterSitemapsItems(
                                palette = palette,
                                uiState = uiState,
                                activeSite = activeSite,
                                siteSitemaps = siteSitemaps,
                                onUpdateSitemapInput = onUpdateSitemapInput,
                                onSubmitSitemapDraft = onSubmitSitemapDraft,
                                onRefreshIndexStatus = onRefreshIndexStatus,
                                onRequestCrawl = onRequestCrawl
                            )

                            WebmasterSection.URL_INSPECTION -> webmasterUrlInspectionItems(
                                palette = palette,
                                uiState = uiState,
                                activeSite = activeSite,
                                siteSitemaps = siteSitemaps,
                                onUpdateInspectionUrl = onUpdateInspectionUrl,
                                onSubmitUrlInspection = onSubmitUrlInspection,
                                onRequestCrawl = onRequestCrawl
                            )

                            WebmasterSection.REQUEST_INDEXING -> webmasterRequestIndexingItems(
                                palette = palette,
                                uiState = uiState,
                                activeSite = activeSite,
                                siteCrawlJobs = siteCrawlJobs,
                                siteCrawlLogs = siteCrawlLogs,
                                onUpdateInspectionUrl = onUpdateInspectionUrl,
                                onRequestCrawl = onRequestCrawl,
                                onRunCrawler = onRunCrawler,
                                onRetryFailedJobs = onRetryFailedJobs,
                                onRefreshIndexStatus = onRefreshIndexStatus
                            )

                            WebmasterSection.DOMAIN_VERIFICATION -> webmasterVerificationItems(
                                palette = palette,
                                uiState = uiState,
                                activeSite = activeSite,
                                verifications = siteVerifications,
                                onSelectSubmittedSite = onSelectSubmittedSite,
                                onSelectVerificationMethod = onSelectVerificationMethod,
                                onCopyText = onCopyText,
                                onVerifyWebsite = onVerifyWebsite,
                                onRegenerateToken = onRegenerateToken
                            )

                            WebmasterSection.MANAGE_PROPERTIES -> webmasterPropertiesItems(
                                palette = palette,
                                uiState = uiState,
                                activeSite = activeSite,
                                onSelectSiteAndOpenOverview = { siteId ->
                                    onSelectSubmittedSite(siteId)
                                    selectedSection = WebmasterSection.OVERVIEW
                                },
                                onAddProperty = openAddProperty
                            )

                            WebmasterSection.PERFORMANCE,
                            WebmasterSection.CORE_WEB_VITALS,
                            WebmasterSection.HTTPS_REPORT,
                            WebmasterSection.SECURITY_ISSUES,
                            WebmasterSection.MANUAL_ACTIONS,
                            WebmasterSection.USERS_PERMISSIONS,
                            WebmasterSection.PROPERTY_SETTINGS -> webmasterSecondaryItems(
                                section = selectedSection,
                                palette = palette,
                                uiState = uiState,
                                activeSite = activeSite,
                                authUser = authedUser,
                                siteIndexedPages = siteIndexedPages,
                                siteSitemaps = siteSitemaps,
                                siteCrawlJobs = siteCrawlJobs,
                                siteRemovalRequests = siteRemovalRequests,
                                onUpdateRemovalTargetUrl = onUpdateRemovalTargetUrl,
                                onUpdateRemovalReason = onUpdateRemovalReason,
                                onSubmitRemovalRequest = onSubmitRemovalRequest,
                                onNavigate = navigateTo
                            )
                        }
                    }
                }
            }
        }

        if (usePersistentSidebar) {
            mainDashboard()
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = palette.sidebar,
                        modifier = Modifier.width(300.dp)
                    ) {
                        WebmasterSidebarContent(
                            palette = palette,
                            selectedSection = selectedSection,
                            sites = uiState.submittedSites,
                            activeSite = activeSite,
                            onSelectSection = navigateTo,
                            onSelectSite = { id ->
                                onSelectSubmittedSite(id)
                                scope.launch { drawerState.close() }
                            },
                            onAddProperty = openAddProperty,
                            isDrawer = true,
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding()
                        )
                    }
                },
                content = mainDashboard
            )
        }
    }
}
