package com.example.ui.permissions

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.database.WebsitePermissionEntity
import com.example.permissions.AndroidPermissionStatus
import com.example.permissions.PermissionState
import com.example.permissions.SiteControllerState
import com.example.permissions.SitePermissionCategory
import com.example.permissions.SiteRule
import com.example.permissions.SiteRulesStore
import com.example.permissions.WebsitePermissionType
import com.example.ui.components.SiteFaviconAvatar
import com.example.ui.theme.AuraDangerRed
import com.example.ui.theme.AuraSecureGreen
import com.example.ui.theme.AuraWarningAmber

private sealed interface SiteSettingsPane {
    data object Overview : SiteSettingsPane
    data object AllSites : SiteSettingsPane
    data class CategoryDetail(val category: SitePermissionCategory) : SiteSettingsPane
    data class DomainDetail(val hostname: String) : SiteSettingsPane
    data object AndroidPermissions : SiteSettingsPane
}

private data class DomainSummaryItem(
    val hostname: String,
    val overrideCount: Int,
    val desktopMode: Boolean?,
    val zoomPercent: Int?
)

/**
 * Full Chrome-Style Site Settings Manager (All Sites + 11 Permission Categories + 3-State Global/Exceptions + Android OS).
 *
 * - Supports deep-linking straight to a specific domain via [initialHostname].
 * - Responsive two-pane layout on wide/landscape viewports (>= 720.dp) and fast 160ms
 *   lazy-mounted sub-page navigation on portrait mobile screens.
 */
@Composable
fun WebsitePermissionsScreen(
    androidStatus: AndroidPermissionStatus,
    savedPermissions: List<WebsitePermissionEntity>,
    siteControllerState: SiteControllerState = SiteControllerState(),
    initialHostname: String? = null,
    onRequestAndroidPermissions: (List<String>) -> Unit,
    onOpenAndroidAppSettings: () -> Unit,
    onUpdateWebsitePermission: (origin: String, type: WebsitePermissionType, state: PermissionState) -> Unit,
    onSetSiteCategoryPermission: (origin: String, category: SitePermissionCategory, state: PermissionState) -> Unit = { origin, cat, state ->
        cat.mappedWebsitePermission?.let { onUpdateWebsitePermission(origin, it, state) }
    },
    onSetSiteDesktopMode: (origin: String, desktopMode: Boolean) -> Unit = { _, _ -> },
    onSetSiteZoom: (origin: String, zoomPercent: Int?) -> Unit = { _, _ -> },
    onClearSiteData: (origin: String) -> Unit = {},
    onSetGlobalCategoryDefault: (SitePermissionCategory, PermissionState) -> Unit = { _, _ -> },
    onAddSiteException: (SitePermissionCategory, String, PermissionState) -> Unit = { _, _, _ -> },
    onRemoveSiteException: (SitePermissionCategory, String) -> Unit = { _, _ -> },
    onResetOriginPermissions: (origin: String) -> Unit,
    onResetAllPermissions: () -> Unit,
    onBack: () -> Unit
) {
    val normalizedInitialHost = remember(initialHostname) {
        SiteRulesStore.normalizeHostname(initialHostname)
    }
    var activePane by remember(normalizedInitialHost) {
        mutableStateOf<SiteSettingsPane>(
            if (normalizedInitialHost != null) {
                SiteSettingsPane.DomainDetail(normalizedInitialHost)
            } else {
                SiteSettingsPane.Overview
            }
        )
    }
    var siteSearchQuery by remember { mutableStateOf("") }
    var showResetAllDialog by remember { mutableStateOf(false) }

    // Merge SiteRulesStore O(1) entries with legacy Room WebsitePermissionEntity rows
    val allDomains: List<DomainSummaryItem> = remember(siteControllerState.siteRules, savedPermissions, normalizedInitialHost) {
        val merged = LinkedHashMap<String, DomainSummaryItem>()
        siteControllerState.siteRules.values.forEach { rule ->
            if (!rule.isEmpty()) {
                merged[rule.hostname] = DomainSummaryItem(
                    hostname = rule.hostname,
                    overrideCount = rule.overrideCount(),
                    desktopMode = rule.desktopMode,
                    zoomPercent = rule.zoomPercent
                )
            }
        }
        savedPermissions.groupBy { SiteRulesStore.normalizeHostname(it.origin) }.forEach { (host, rows) ->
            if (host != null && host !in merged) {
                merged[host] = DomainSummaryItem(
                    hostname = host,
                    overrideCount = rows.size,
                    desktopMode = null,
                    zoomPercent = null
                )
            }
        }
        if (normalizedInitialHost != null && normalizedInitialHost !in merged) {
            merged[normalizedInitialHost] = DomainSummaryItem(
                hostname = normalizedInitialHost,
                overrideCount = 0,
                desktopMode = null,
                zoomPercent = null
            )
        }
        merged.values.sortedBy { it.hostname }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("site_settings_manager_screen")
    ) {
        val isTwoPane = maxWidth >= 720.dp

        LaunchedEffect(isTwoPane) {
            if (isTwoPane && activePane == SiteSettingsPane.Overview) {
                activePane = SiteSettingsPane.AllSites
            }
        }

        val handleBack: () -> Unit = {
            if (!isTwoPane && activePane != SiteSettingsPane.Overview && normalizedInitialHost == null) {
                activePane = SiteSettingsPane.Overview
            } else {
                onBack()
            }
        }
        BackHandler(onBack = handleBack)

        val headerTitle = when (val pane = activePane) {
            SiteSettingsPane.Overview -> "Site settings"
            SiteSettingsPane.AllSites -> if (isTwoPane) "Site settings" else "All sites"
            is SiteSettingsPane.CategoryDetail -> if (isTwoPane) "Site settings" else pane.category.displayName
            is SiteSettingsPane.DomainDetail -> if (isTwoPane) "Site settings" else pane.hostname
            SiteSettingsPane.AndroidPermissions -> if (isTwoPane) "Site settings" else "Android OS permissions"
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Sticky Chrome-style Top Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = handleBack,
                            modifier = Modifier.testTag("website_permissions_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc)
                            )
                        }
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { showResetAllDialog = true },
                            modifier = Modifier.testTag("website_permissions_reset_all_icon")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RestartAlt,
                                contentDescription = "Reset all site settings",
                                tint = AuraDangerRed
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }

            if (isTwoPane) {
                Row(modifier = Modifier.fillMaxSize()) {
                    SiteSettingsSidebar(
                        activePane = activePane,
                        siteControllerState = siteControllerState,
                        domainCount = allDomains.size,
                        onSelectPane = { activePane = it },
                        modifier = Modifier
                            .width(280.dp)
                            .fillMaxHeight()
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        SiteSettingsDetailHost(
                            pane = activePane,
                            allDomains = allDomains,
                            siteSearchQuery = siteSearchQuery,
                            onSiteSearchQueryChange = { siteSearchQuery = it },
                            siteControllerState = siteControllerState,
                            androidStatus = androidStatus,
                            onSelectDomain = { activePane = SiteSettingsPane.DomainDetail(it) },
                            onSelectCategory = { activePane = SiteSettingsPane.CategoryDetail(it) },
                            onOpenAllSites = { activePane = SiteSettingsPane.AllSites },
                            onOpenAndroidPermissions = { activePane = SiteSettingsPane.AndroidPermissions },
                            onSetGlobalDefault = onSetGlobalCategoryDefault,
                            onAddException = onAddSiteException,
                            onRemoveException = onRemoveSiteException,
                            onSetSiteCategory = onSetSiteCategoryPermission,
                            onSetSiteDesktopMode = onSetSiteDesktopMode,
                            onSetSiteZoom = onSetSiteZoom,
                            onClearSiteData = onClearSiteData,
                            onResetDomain = { host -> onResetOriginPermissions("https://$host") },
                            onRequestAndroidPermissions = onRequestAndroidPermissions,
                            onOpenAndroidAppSettings = onOpenAndroidAppSettings,
                            onRequestResetAll = { showResetAllDialog = true }
                        )
                    }
                }
            } else {
                // Lazy sub-page mounting with snappy 160ms GPU slide + fade
                AnimatedContent(
                    targetState = activePane,
                    transitionSpec = {
                        val goingDeeper = targetState != SiteSettingsPane.Overview
                        if (goingDeeper) {
                            (slideInHorizontally(tween(165)) { it / 5 } + fadeIn(tween(155)))
                                .togetherWith(slideOutHorizontally(tween(150)) { -it / 6 } + fadeOut(tween(140)))
                        } else {
                            (slideInHorizontally(tween(165)) { -it / 5 } + fadeIn(tween(155)))
                                .togetherWith(slideOutHorizontally(tween(150)) { it / 6 } + fadeOut(tween(140)))
                        }
                    },
                    label = "site_settings_pane_transition",
                    modifier = Modifier.fillMaxSize()
                ) { pane ->
                    SiteSettingsDetailHost(
                        pane = pane,
                        allDomains = allDomains,
                        siteSearchQuery = siteSearchQuery,
                        onSiteSearchQueryChange = { siteSearchQuery = it },
                        siteControllerState = siteControllerState,
                        androidStatus = androidStatus,
                        onSelectDomain = { activePane = SiteSettingsPane.DomainDetail(it) },
                        onSelectCategory = { activePane = SiteSettingsPane.CategoryDetail(it) },
                        onOpenAllSites = { activePane = SiteSettingsPane.AllSites },
                        onOpenAndroidPermissions = { activePane = SiteSettingsPane.AndroidPermissions },
                        onSetGlobalDefault = onSetGlobalCategoryDefault,
                        onAddException = onAddSiteException,
                        onRemoveException = onRemoveSiteException,
                        onSetSiteCategory = onSetSiteCategoryPermission,
                        onSetSiteDesktopMode = onSetSiteDesktopMode,
                        onSetSiteZoom = onSetSiteZoom,
                        onClearSiteData = onClearSiteData,
                        onResetDomain = { host -> onResetOriginPermissions("https://$host") },
                        onRequestAndroidPermissions = onRequestAndroidPermissions,
                        onOpenAndroidAppSettings = onOpenAndroidAppSettings,
                        onRequestResetAll = { showResetAllDialog = true }
                    )
                }
            }
        }
    }

    if (showResetAllDialog) {
        AlertDialog(
            onDismissRequest = { showResetAllDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Reset all site settings?") },
            text = {
                Text("All per-site permissions, desktop mode overrides, zoom levels, and global category defaults will return to Veyra defaults. Android OS permissions are unaffected.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetAllDialog = false
                        onResetAllPermissions()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed)
                ) {
                    Text("Reset all")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetAllDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SiteSettingsSidebar(
    activePane: SiteSettingsPane,
    siteControllerState: SiteControllerState,
    domainCount: Int,
    onSelectPane: (SiteSettingsPane) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.padding(vertical = 8.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item {
            SidebarNavItem(
                icon = Icons.Filled.Language,
                title = "All sites",
                subtitle = "$domainCount customized",
                selected = activePane == SiteSettingsPane.AllSites || activePane is SiteSettingsPane.DomainDetail,
                onClick = { onSelectPane(SiteSettingsPane.AllSites) },
                testTag = "site_settings_all_sites_row"
            )
        }
        item {
            Text(
                text = "Permissions",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
        items(SitePermissionCategory.entries) { category ->
            val globalState = siteControllerState.globalDefaultFor(category)
            SidebarNavItem(
                icon = category.iconVector(),
                title = category.displayName,
                subtitle = globalState.displayName,
                selected = activePane == SiteSettingsPane.CategoryDetail(category),
                onClick = { onSelectPane(SiteSettingsPane.CategoryDetail(category)) },
                testTag = "site_settings_cat_${category.name.lowercase()}"
            )
        }
        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SidebarNavItem(
                icon = Icons.Filled.AdminPanelSettings,
                title = "Android OS permissions",
                subtitle = "Hardware access",
                selected = activePane == SiteSettingsPane.AndroidPermissions,
                onClick = { onSelectPane(SiteSettingsPane.AndroidPermissions) },
                testTag = "site_settings_android_os_row"
            )
        }
    }
}

@Composable
private fun SidebarNavItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(19.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) fg.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SiteSettingsDetailHost(
    pane: SiteSettingsPane,
    allDomains: List<DomainSummaryItem>,
    siteSearchQuery: String,
    onSiteSearchQueryChange: (String) -> Unit,
    siteControllerState: SiteControllerState,
    androidStatus: AndroidPermissionStatus,
    onSelectDomain: (String) -> Unit,
    onSelectCategory: (SitePermissionCategory) -> Unit,
    onOpenAllSites: () -> Unit,
    onOpenAndroidPermissions: () -> Unit,
    onSetGlobalDefault: (SitePermissionCategory, PermissionState) -> Unit,
    onAddException: (SitePermissionCategory, String, PermissionState) -> Unit,
    onRemoveException: (SitePermissionCategory, String) -> Unit,
    onSetSiteCategory: (String, SitePermissionCategory, PermissionState) -> Unit,
    onSetSiteDesktopMode: (String, Boolean) -> Unit,
    onSetSiteZoom: (String, Int?) -> Unit,
    onClearSiteData: (String) -> Unit,
    onResetDomain: (String) -> Unit,
    onRequestAndroidPermissions: (List<String>) -> Unit,
    onOpenAndroidAppSettings: () -> Unit,
    onRequestResetAll: () -> Unit
) {
    when (pane) {
        SiteSettingsPane.Overview -> {
            SiteSettingsOverviewList(
                domainCount = allDomains.size,
                siteControllerState = siteControllerState,
                onOpenAllSites = onOpenAllSites,
                onSelectCategory = onSelectCategory,
                onOpenAndroidPermissions = onOpenAndroidPermissions,
                onRequestResetAll = onRequestResetAll
            )
        }
        SiteSettingsPane.AllSites -> {
            AllSitesListView(
                domains = allDomains,
                searchQuery = siteSearchQuery,
                onSearchQueryChange = onSiteSearchQueryChange,
                onSelectDomain = onSelectDomain,
                onResetDomain = onResetDomain
            )
        }
        is SiteSettingsPane.CategoryDetail -> {
            CategoryPermissionDetailView(
                category = pane.category,
                siteControllerState = siteControllerState,
                onSetGlobalDefault = { onSetGlobalDefault(pane.category, it) },
                onAddException = { domain, state -> onAddException(pane.category, domain, state) },
                onRemoveException = { domain -> onRemoveException(pane.category, domain) }
            )
        }
        is SiteSettingsPane.DomainDetail -> {
            DomainPermissionDetailView(
                hostname = pane.hostname,
                siteControllerState = siteControllerState,
                onSetCategory = { cat, state -> onSetSiteCategory("https://${pane.hostname}", cat, state) },
                onSetDesktopMode = { onSetSiteDesktopMode("https://${pane.hostname}", it) },
                onSetZoom = { onSetSiteZoom("https://${pane.hostname}", it) },
                onClearSiteData = { onClearSiteData("https://${pane.hostname}") },
                onResetDomain = { onResetDomain(pane.hostname) }
            )
        }
        SiteSettingsPane.AndroidPermissions -> {
            AndroidOsPermissionsPane(
                androidStatus = androidStatus,
                onRequestAndroidPermissions = onRequestAndroidPermissions,
                onOpenAndroidAppSettings = onOpenAndroidAppSettings
            )
        }
    }
}

@Composable
private fun SiteSettingsOverviewList(
    domainCount: Int,
    siteControllerState: SiteControllerState,
    onOpenAllSites: () -> Unit,
    onSelectCategory: (SitePermissionCategory) -> Unit,
    onOpenAndroidPermissions: () -> Unit,
    onRequestResetAll: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        item {
            OverviewRow(
                icon = Icons.Filled.Language,
                title = "All sites",
                subtitle = if (domainCount == 0) "No customized sites yet" else "$domainCount site${if (domainCount == 1) "" else "s"} with custom overrides",
                onClick = onOpenAllSites,
                testTag = "site_settings_all_sites_row"
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 6.dp)
            )
            Text(
                text = "Permissions",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }
        items(SitePermissionCategory.entries) { category ->
            val globalState = siteControllerState.globalDefaultFor(category)
            val allowedCount = siteControllerState.exceptionsFor(category, PermissionState.ALLOW).size
            val blockedCount = siteControllerState.exceptionsFor(category, PermissionState.BLOCK).size
            val exceptionsNote = buildString {
                append(
                    when (globalState) {
                        PermissionState.ASK -> "Ask first"
                        PermissionState.ALLOW -> "Allowed"
                        PermissionState.BLOCK -> "Blocked"
                    }
                )
                val totalExceptions = allowedCount + blockedCount
                if (totalExceptions > 0) {
                    append(" • $totalExceptions exception${if (totalExceptions == 1) "" else "s"}")
                }
            }
            OverviewRow(
                icon = category.iconVector(),
                title = category.displayName,
                subtitle = exceptionsNote,
                onClick = { onSelectCategory(category) },
                testTag = "site_settings_cat_${category.name.lowercase()}"
            )
        }
        item {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 8.dp)
            )
            OverviewRow(
                icon = Icons.Filled.AdminPanelSettings,
                title = "Android OS permissions",
                subtitle = "Camera, Microphone, Location & Notification system access",
                onClick = onOpenAndroidPermissions,
                testTag = "site_settings_android_os_row"
            )
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                OutlinedButton(
                    onClick = onRequestResetAll,
                    border = BorderStroke(1.dp, AuraDangerRed.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("website_permissions_reset_all_button")
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = null, tint = AuraDangerRed, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Reset all site settings", color = AuraDangerRed)
                }
            }
        }
    }
}

@Composable
private fun OverviewRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun AllSitesListView(
    domains: List<DomainSummaryItem>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSelectDomain: (String) -> Unit,
    onResetDomain: (String) -> Unit
) {
    val filtered = remember(domains, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) domains else domains.filter { it.hostname.lowercase().contains(q) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Instant Search Bar for All Sites
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 46.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search sites…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("site_settings_all_sites_search")
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = if (searchQuery.isBlank()) "No sites with custom overrides" else "No matching sites",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Tap the Tune / Lock icon in the URL bar on any website to customize permissions, zoom, or desktop mode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filtered, key = { it.hostname }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 62.dp)
                            .clickable { onSelectDomain(item.hostname) }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("all_sites_row_${item.hostname}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SiteFaviconAvatar(url = "https://${item.hostname}", title = item.hostname, size = 36.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.hostname,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val badges = buildList {
                                add("${item.overrideCount} setting${if (item.overrideCount == 1) "" else "s"}")
                                if (item.desktopMode == true) add("Desktop")
                                if (item.zoomPercent != null && item.zoomPercent != 100) add("${item.zoomPercent}%")
                            }.joinToString(" • ")
                            Text(
                                text = badges,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onResetDomain(item.hostname) },
                            modifier = Modifier.testTag("all_sites_delete_${item.hostname}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Reset ${item.hostname}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(start = 64.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryPermissionDetailView(
    category: SitePermissionCategory,
    siteControllerState: SiteControllerState,
    onSetGlobalDefault: (PermissionState) -> Unit,
    onAddException: (String, PermissionState) -> Unit,
    onRemoveException: (String) -> Unit
) {
    val persistedGlobal = siteControllerState.globalDefaultFor(category)
    var optimisticGlobal by remember(category, persistedGlobal) { mutableStateOf(persistedGlobal) }
    val allowedDomains = remember(siteControllerState.siteRules, category) {
        siteControllerState.exceptionsFor(category, PermissionState.ALLOW)
    }
    val blockedDomains = remember(siteControllerState.siteRules, category) {
        siteControllerState.exceptionsFor(category, PermissionState.BLOCK)
    }

    var allowedExpanded by remember(category) { mutableStateOf(true) }
    var blockedExpanded by remember(category) { mutableStateOf(true) }
    var newExceptionDomain by remember(category) { mutableStateOf("") }

    val defaultChoices = if (category.supportsAskState) {
        listOf(PermissionState.ASK, PermissionState.ALLOW, PermissionState.BLOCK)
    } else {
        listOf(PermissionState.ALLOW, PermissionState.BLOCK)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 3-State Global Default Selector
        item {
            Text(
                text = "Default behavior",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = category.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    defaultChoices.forEachIndexed { idx, stateOption ->
                        val label = when (stateOption) {
                            PermissionState.ASK -> "Ask first (recommended)"
                            PermissionState.ALLOW -> "Allow for all sites"
                            PermissionState.BLOCK -> "Block for all sites"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    optimisticGlobal = stateOption
                                    onSetGlobalDefault(stateOption)
                                }
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .testTag("site_cat_global_${stateOption.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = optimisticGlobal == stateOption,
                                onClick = {
                                    optimisticGlobal = stateOption
                                    onSetGlobalDefault(stateOption)
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (idx < defaultChoices.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Add Site Exception Input
        item {
            Text(
                text = "Add site exception",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = newExceptionDomain,
                        onValueChange = { newExceptionDomain = it },
                        placeholder = { Text("example.com") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (newExceptionDomain.isNotBlank()) {
                                    onAddException(newExceptionDomain, PermissionState.ALLOW)
                                    newExceptionDomain = ""
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("site_cat_add_exception_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (newExceptionDomain.isNotBlank()) {
                                    onAddException(newExceptionDomain, PermissionState.ALLOW)
                                    newExceptionDomain = ""
                                }
                            },
                            enabled = newExceptionDomain.isNotBlank(),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("site_cat_add_allow_button")
                        ) {
                            Text("Allow site")
                        }
                        OutlinedButton(
                            onClick = {
                                if (newExceptionDomain.isNotBlank()) {
                                    onAddException(newExceptionDomain, PermissionState.BLOCK)
                                    newExceptionDomain = ""
                                }
                            },
                            enabled = newExceptionDomain.isNotBlank(),
                            border = BorderStroke(1.dp, AuraDangerRed.copy(alpha = 0.55f)),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("site_cat_add_block_button")
                        ) {
                            Text("Block site", color = AuraDangerRed)
                        }
                    }
                }
            }
        }

        // Collapsible Allowed Exceptions
        item {
            CollapsibleExceptionListCard(
                title = "Allowed (${allowedDomains.size})",
                accentColor = AuraSecureGreen,
                domains = allowedDomains,
                expanded = allowedExpanded,
                onToggleExpand = { allowedExpanded = !allowedExpanded },
                onRemoveDomain = onRemoveException,
                testTag = "site_cat_allowed_section"
            )
        }

        // Collapsible Blocked Exceptions
        item {
            CollapsibleExceptionListCard(
                title = "Blocked (${blockedDomains.size})",
                accentColor = AuraDangerRed,
                domains = blockedDomains,
                expanded = blockedExpanded,
                onToggleExpand = { blockedExpanded = !blockedExpanded },
                onRemoveDomain = onRemoveException,
                testTag = "site_cat_blocked_section"
            )
        }
    }
}

@Composable
private fun CollapsibleExceptionListCard(
    title: String,
    accentColor: Color,
    domains: List<String>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onRemoveDomain: (String) -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accentColor
                )
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = "Toggle $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(155)) + fadeIn(tween(155)),
                exit = shrinkVertically(tween(145)) + fadeOut(tween(145))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    if (domains.isEmpty()) {
                        Text(
                            text = "No site exceptions added",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    } else {
                        domains.forEachIndexed { idx, domain ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SiteFaviconAvatar(url = "https://$domain", title = domain, size = 26.dp)
                                Text(
                                    text = domain,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onRemoveDomain(domain) },
                                    modifier = Modifier.testTag("remove_exception_$domain")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Remove $domain",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (idx < domains.lastIndex) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DomainPermissionDetailView(
    hostname: String,
    siteControllerState: SiteControllerState,
    onSetCategory: (SitePermissionCategory, PermissionState) -> Unit,
    onSetDesktopMode: (Boolean) -> Unit,
    onSetZoom: (Int?) -> Unit,
    onClearSiteData: () -> Unit,
    onResetDomain: () -> Unit
) {
    val rule = siteControllerState.siteRules[hostname]
    val zoomPercent = rule?.zoomPercent ?: SiteRule.DEFAULT_ZOOM
    val desktopEnabled = rule?.desktopMode == true

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("domain_detail_view_$hostname"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SiteFaviconAvatar(url = "https://$hostname", title = hostname, size = 42.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hostname,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${rule?.overrideCount() ?: 0} custom override(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Desktop & Zoom controls for this domain
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onSetDesktopMode(!desktopEnabled) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Filled.DesktopWindows, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text("Desktop / PC mode", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = desktopEnabled, onCheckedChange = onSetDesktopMode)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Page zoom", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { onSetZoom((zoomPercent - SiteRule.ZOOM_STEP).coerceAtLeast(SiteRule.MIN_ZOOM)) },
                            enabled = zoomPercent > SiteRule.MIN_ZOOM
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "Zoom out")
                        }
                        TextButton(onClick = { onSetZoom(null) }) {
                            Text("${zoomPercent}%", fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(
                            onClick = { onSetZoom((zoomPercent + SiteRule.ZOOM_STEP).coerceAtMost(SiteRule.MAX_ZOOM)) },
                            enabled = zoomPercent < SiteRule.MAX_ZOOM
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Zoom in")
                        }
                    }
                }
            }
        }

        // All 11 Permission Categories for this domain
        item {
            Text(
                text = "Permissions",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
        }
        items(SitePermissionCategory.entries) { category ->
            val current = siteControllerState.effectiveState(hostname, category, isIncognito = false)
            val isAllowed = current == PermissionState.ALLOW
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .clickable {
                            onSetCategory(category, if (isAllowed) PermissionState.BLOCK else PermissionState.ALLOW)
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(category.iconVector(), contentDescription = null, modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(category.displayName, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = current.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (current) {
                                PermissionState.ALLOW -> AuraSecureGreen
                                PermissionState.BLOCK -> AuraDangerRed
                                PermissionState.ASK -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Switch(
                        checked = isAllowed,
                        onCheckedChange = { checked ->
                            onSetCategory(category, if (checked) PermissionState.ALLOW else PermissionState.BLOCK)
                        }
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onClearSiteData,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Clear site data")
                }
                OutlinedButton(
                    onClick = onResetDomain,
                    border = BorderStroke(1.dp, AuraDangerRed.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reset site", color = AuraDangerRed)
                }
            }
        }
    }
}

@Composable
private fun AndroidOsPermissionsPane(
    androidStatus: AndroidPermissionStatus,
    onRequestAndroidPermissions: (List<String>) -> Unit,
    onOpenAndroidAppSettings: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Android OS runtime permissions",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Websites can only access hardware or system notifications when both Android OS permission and the site's permission are allowed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AndroidPermissionRow(
                        icon = Icons.Filled.CameraAlt,
                        title = "Camera",
                        subtitle = "Required before any site can use your camera",
                        granted = androidStatus.cameraGranted,
                        onRequest = { onRequestAndroidPermissions(listOf(Manifest.permission.CAMERA)) },
                        onManage = onOpenAndroidAppSettings
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AndroidPermissionRow(
                        icon = Icons.Filled.Mic,
                        title = "Microphone",
                        subtitle = "Required before any site can record audio",
                        granted = androidStatus.microphoneGranted,
                        onRequest = { onRequestAndroidPermissions(listOf(Manifest.permission.RECORD_AUDIO)) },
                        onManage = onOpenAndroidAppSettings
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AndroidPermissionRow(
                        icon = Icons.Filled.LocationOn,
                        title = "Location",
                        subtitle = when {
                            androidStatus.preciseLocationGranted -> "Precise location granted"
                            androidStatus.approximateLocationGranted -> "Approximate location granted"
                            else -> "Required before any site can access location"
                        },
                        granted = androidStatus.anyLocationGranted,
                        onRequest = {
                            onRequestAndroidPermissions(
                                listOf(
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                    Manifest.permission.ACCESS_FINE_LOCATION
                                )
                            )
                        },
                        onManage = onOpenAndroidAppSettings
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    AndroidPermissionRow(
                        icon = Icons.Filled.Notifications,
                        title = "Notifications",
                        subtitle = if (androidStatus.notificationsRuntimeRequired) "Required on Android 13+" else "Enabled",
                        granted = androidStatus.notificationsGranted,
                        onRequest = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                onRequestAndroidPermissions(listOf(Manifest.permission.POST_NOTIFICATIONS))
                            } else {
                                onOpenAndroidAppSettings()
                            }
                        },
                        onManage = onOpenAndroidAppSettings
                    )
                    OutlinedButton(
                        onClick = onOpenAndroidAppSettings,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_android_app_settings_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Android App Permission Settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidPermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onRequest: () -> Unit,
    onManage: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background((if (granted) AuraSecureGreen else AuraWarningAmber).copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (granted) AuraSecureGreen else AuraWarningAmber,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = AuraSecureGreen.copy(alpha = 0.16f),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onManage)
            ) {
                Text(
                    text = "Granted",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = AuraSecureGreen,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        } else {
            Button(
                onClick = onRequest,
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text("Grant", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
