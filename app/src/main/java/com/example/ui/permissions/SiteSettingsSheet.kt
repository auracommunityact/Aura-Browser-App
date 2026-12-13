package com.example.ui.permissions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pinch
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.adblock.WhitelistEntry
import com.example.permissions.AndroidPermissionStatus
import com.example.permissions.OriginNormalizer
import com.example.permissions.PermissionState
import com.example.permissions.SiteControllerState
import com.example.permissions.SitePermissionCategory
import com.example.permissions.SiteRule
import com.example.permissions.SiteRulesStore
import com.example.permissions.WebsitePermissionType
import com.example.security.SiteSecurityEvaluator
import com.example.security.SiteSecurityLevel
import com.example.tabs.BrowserTab
import com.example.ui.components.SiteFaviconAvatar
import com.example.ui.theme.AuraDangerRed
import com.example.ui.theme.AuraIncognitoAccent
import com.example.ui.theme.AuraSecureGreen
import com.example.ui.theme.AuraWarningAmber
import java.text.DateFormat
import java.util.Date

fun SitePermissionCategory.iconVector(): ImageVector = when (this) {
    SitePermissionCategory.COOKIES -> Icons.Filled.Cookie
    SitePermissionCategory.LOCATION -> Icons.Filled.LocationOn
    SitePermissionCategory.CAMERA -> Icons.Filled.CameraAlt
    SitePermissionCategory.MICROPHONE -> Icons.Filled.Mic
    SitePermissionCategory.NOTIFICATIONS -> Icons.Filled.Notifications
    SitePermissionCategory.JAVASCRIPT -> Icons.Filled.Code
    SitePermissionCategory.POPUPS -> Icons.Filled.OpenInNew
    SitePermissionCategory.INTRUSIVE_ADS -> Icons.Filled.Block
    SitePermissionCategory.AUTO_DOWNLOADS -> Icons.Filled.Download
    SitePermissionCategory.SOUND -> Icons.AutoMirrored.Filled.VolumeUp
    SitePermissionCategory.SITE_DATA -> Icons.Filled.Storage
}

/**
 * Ultra-fast Chrome-style Quick Site Control Sheet (1-Tap Page Info Overlay).
 *
 * - Renders as a snappy Material 3 [ModalBottomSheet] on portrait/compact viewports,
 *   and as a crisp compact anchored popover card on landscape / wide / PC Mode viewports.
 * - Uses 0ms optimistic local state mirroring while persisting asynchronously via [SiteRulesStore].
 * - Never force-reloads on permission changes; slides in a slim "Reload to apply updated settings"
 *   banner when JavaScript, Cookies, Desktop Mode, Ad Block, or Site Data changes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SiteSettingsSheet(
    tab: BrowserTab,
    sitePermissions: Map<WebsitePermissionType, PermissionState>,
    androidStatus: AndroidPermissionStatus,
    siteControllerState: SiteControllerState = SiteControllerState(),
    globalZoomPercent: Int = 100,
    onChangePermission: (WebsitePermissionType, PermissionState) -> Unit,
    onChangeSiteCategory: (SitePermissionCategory, PermissionState) -> Unit = { cat, state ->
        cat.mappedWebsitePermission?.let { onChangePermission(it, state) }
    },
    onToggleSiteDesktopMode: (Boolean) -> Unit = {},
    onChangeSiteZoom: (Int?) -> Unit = {},
    onTogglePinchZoomLock: (Boolean) -> Unit = {},
    onReloadPage: () -> Unit = {},
    onResetSitePermissions: () -> Unit,
    onBlockAllSitePermissions: () -> Unit,
    onClearSiteCookies: () -> Unit,
    onClearSiteData: () -> Unit,
    onOpenGlobalPermissions: () -> Unit,
    onOpenSiteSettingsForDomain: (String) -> Unit = { onOpenGlobalPermissions() },
    isAdBlockerEnabled: Boolean = true,
    siteWhitelistEntry: WhitelistEntry? = null,
    onPauseAdBlockForSite: () -> Unit = {},
    onAllowlistSite: () -> Unit = {},
    onRestoreAdBlockForSite: () -> Unit = {},
    onOpenPrivateDnsSettings: () -> Unit = {},
    cookiePolicySummary: String = "",
    onDismiss: () -> Unit
) {
    val origin = OriginNormalizer.normalizeOrigin(tab.url) ?: tab.url
    val host = SiteRulesStore.normalizeHostname(origin) ?: OriginNormalizer.extractDisplayHost(origin)

    val securityState = remember(tab.url, tab.securityState) {
        if (tab.securityState.domain.isNotBlank() || tab.securityState.level != SiteSecurityLevel.INTERNAL_PAGE) {
            tab.securityState
        } else {
            SiteSecurityEvaluator.initialStateForNavigation(tab.url)
        }
    }
    val isVerifiedSecure = securityState.isVerifiedHttps
    val rule = remember(siteControllerState, host, tab.isIncognito) {
        siteControllerState.ruleFor(host, tab.isIncognito)
    }

    // Optimistic 0ms UI states so every tap responds instantaneously on pointer down
    var optimisticDesktop by remember(host, rule?.desktopMode, tab.isDesktopMode) {
        mutableStateOf(rule?.desktopMode ?: tab.isDesktopMode)
    }
    var optimisticZoom by remember(host, rule?.zoomPercent, globalZoomPercent) {
        mutableIntStateOf((rule?.zoomPercent ?: globalZoomPercent).coerceIn(SiteRule.MIN_ZOOM, SiteRule.MAX_ZOOM))
    }
    var optimisticPinchLock by remember(host, rule?.pinchZoomLocked) {
        mutableStateOf(rule?.pinchZoomLocked == true)
    }
    var needsReload by remember(host) { mutableStateOf(false) }
    var showSecurityDetails by remember(host) { mutableStateOf(false) }
    var showInlineClearConfirm by remember(host) { mutableStateOf(false) }
    var dataClearedThisOpen by remember(host) { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val usePopoverLayout = maxWidth >= 600.dp && maxWidth > maxHeight

        val sheetContent: @Composable () -> Unit = {
            QuickSiteControlContent(
                tab = tab,
                origin = origin,
                host = host,
                securityState = securityState,
                isVerifiedSecure = isVerifiedSecure,
                sitePermissions = sitePermissions,
                siteControllerState = siteControllerState,
                androidStatus = androidStatus,
                optimisticDesktop = optimisticDesktop,
                optimisticZoom = optimisticZoom,
                optimisticPinchLock = optimisticPinchLock,
                showSecurityDetails = showSecurityDetails,
                showInlineClearConfirm = showInlineClearConfirm,
                dataClearedThisOpen = dataClearedThisOpen,
                needsReload = needsReload,
                isAdBlockerEnabled = isAdBlockerEnabled,
                siteWhitelistEntry = siteWhitelistEntry,
                cookiePolicySummary = cookiePolicySummary,
                onToggleSecurityDetails = { showSecurityDetails = !showSecurityDetails },
                onChangeCategory = { cat, newState ->
                    onChangeSiteCategory(cat, newState)
                    if (cat.requiresReloadOnChange) {
                        needsReload = true
                    }
                },
                onToggleDesktopMode = { enabled ->
                    optimisticDesktop = enabled
                    needsReload = true
                    onToggleSiteDesktopMode(enabled)
                },
                onAdjustZoom = { nextZoom ->
                    val clamped = nextZoom.coerceIn(SiteRule.MIN_ZOOM, SiteRule.MAX_ZOOM)
                    optimisticZoom = clamped
                    onChangeSiteZoom(if (clamped == SiteRule.DEFAULT_ZOOM) null else clamped)
                },
                onResetZoom = {
                    optimisticZoom = SiteRule.DEFAULT_ZOOM
                    onChangeSiteZoom(null)
                },
                onTogglePinchLock = { locked ->
                    optimisticPinchLock = locked
                    onTogglePinchZoomLock(locked)
                },
                onRequestInlineClear = { showInlineClearConfirm = true },
                onCancelInlineClear = { showInlineClearConfirm = false },
                onConfirmInlineClear = {
                    showInlineClearConfirm = false
                    dataClearedThisOpen = true
                    needsReload = true
                    onClearSiteCookies()
                    onClearSiteData()
                },
                onToggleAdBlockForSite = {
                    needsReload = true
                    if (siteWhitelistEntry != null) onRestoreAdBlockForSite() else onAllowlistSite()
                },
                onOpenPrivateDns = {
                    onDismiss()
                    onOpenPrivateDnsSettings()
                },
                onResetPermissions = {
                    optimisticDesktop = false
                    optimisticZoom = globalZoomPercent.coerceIn(SiteRule.MIN_ZOOM, SiteRule.MAX_ZOOM)
                    optimisticPinchLock = false
                    needsReload = true
                    onResetSitePermissions()
                },
                onOpenDomainSiteSettings = {
                    onDismiss()
                    onOpenSiteSettingsForDomain(host)
                },
                onReloadNow = {
                    needsReload = false
                    onDismiss()
                    onReloadPage()
                }
            )
        }

        if (usePopoverLayout) {
            // Compact anchored popover for landscape / tablet / PC Mode (zero heavy backdrop blur!)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.24f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 56.dp, start = 16.dp, end = 16.dp, bottom = 16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 3.dp,
                    shadowElevation = 10.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .widthIn(min = 340.dp, max = 420.dp)
                        .heightIn(max = (this@BoxWithConstraints.maxHeight - 88.dp).coerceAtLeast(240.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("site_settings_sheet")
                ) {
                    sheetContent()
                }
            }
        } else {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = onDismiss,
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
                scrimColor = Color.Black.copy(alpha = 0.36f),
                modifier = Modifier.testTag("site_settings_sheet")
            ) {
                sheetContent()
            }
        }
    }
}

@Composable
private fun QuickSiteControlContent(
    tab: BrowserTab,
    origin: String,
    host: String,
    securityState: com.example.security.SiteSecurityState,
    isVerifiedSecure: Boolean,
    sitePermissions: Map<WebsitePermissionType, PermissionState>,
    siteControllerState: SiteControllerState,
    androidStatus: AndroidPermissionStatus,
    optimisticDesktop: Boolean,
    optimisticZoom: Int,
    optimisticPinchLock: Boolean,
    showSecurityDetails: Boolean,
    showInlineClearConfirm: Boolean,
    dataClearedThisOpen: Boolean,
    needsReload: Boolean,
    isAdBlockerEnabled: Boolean,
    siteWhitelistEntry: WhitelistEntry?,
    cookiePolicySummary: String,
    onToggleSecurityDetails: () -> Unit,
    onChangeCategory: (SitePermissionCategory, PermissionState) -> Unit,
    onToggleDesktopMode: (Boolean) -> Unit,
    onAdjustZoom: (Int) -> Unit,
    onResetZoom: () -> Unit,
    onTogglePinchLock: (Boolean) -> Unit,
    onRequestInlineClear: () -> Unit,
    onCancelInlineClear: () -> Unit,
    onConfirmInlineClear: () -> Unit,
    onToggleAdBlockForSite: () -> Unit,
    onOpenPrivateDns: () -> Unit,
    onResetPermissions: () -> Unit,
    onOpenDomainSiteSettings: () -> Unit,
    onReloadNow: () -> Unit
) {
    val securityAccent = when (securityState.level) {
        SiteSecurityLevel.VERIFIED_HTTPS -> AuraSecureGreen
        SiteSecurityLevel.SSL_ERROR_UNTRUSTED,
        SiteSecurityLevel.SAFE_BROWSING_THREAT,
        SiteSecurityLevel.MIXED_CONTENT_ACTIVE -> AuraDangerRed
        SiteSecurityLevel.INSECURE_HTTP,
        SiteSecurityLevel.MIXED_CONTENT_PASSIVE -> AuraWarningAmber
        SiteSecurityLevel.VERIFYING,
        SiteSecurityLevel.INTERNAL_PAGE -> MaterialTheme.colorScheme.primary
    }
    val securityIcon = when (securityState.level) {
        SiteSecurityLevel.VERIFIED_HTTPS -> Icons.Filled.Lock
        SiteSecurityLevel.SSL_ERROR_UNTRUSTED,
        SiteSecurityLevel.SAFE_BROWSING_THREAT -> Icons.Filled.GppBad
        SiteSecurityLevel.MIXED_CONTENT_ACTIVE,
        SiteSecurityLevel.MIXED_CONTENT_PASSIVE -> Icons.Filled.Warning
        SiteSecurityLevel.INSECURE_HTTP -> Icons.Filled.LockOpen
        SiteSecurityLevel.VERIFYING,
        SiteSecurityLevel.INTERNAL_PAGE -> Icons.Filled.Language
    }
    val securityHeadline = when (securityState.level) {
        SiteSecurityLevel.VERIFIED_HTTPS -> "Connection is secure"
        SiteSecurityLevel.INSECURE_HTTP -> "Not secure"
        else -> securityState.statusTitle
    }
    val dateFormatter = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Site Identity Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SiteFaviconAvatar(url = origin, title = host, size = 38.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = host.ifBlank { tab.title.ifBlank { origin } },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = origin,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (tab.isIncognito) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AuraIncognitoAccent.copy(alpha = 0.18f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = AuraIncognitoAccent,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Incognito",
                                style = MaterialTheme.typography.labelSmall,
                                color = AuraIncognitoAccent
                            )
                        }
                    }
                }
            }

            // 2. Connection Security Badge (tap to expand real TLS certificate & Safe Browsing facts)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = securityAccent.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, securityAccent.copy(alpha = 0.34f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onToggleSecurityDetails)
                    .testTag("site_sheet_security_card")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = securityIcon,
                            contentDescription = securityHeadline,
                            tint = securityAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = securityHeadline,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = securityState.statusSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (showSecurityDetails) 4 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = if (showSecurityDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = "Certificate details",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = showSecurityDetails,
                        enter = expandVertically(tween(160)) + fadeIn(tween(160)),
                        exit = shrinkVertically(tween(150)) + fadeOut(tween(150))
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HorizontalDivider(color = securityAccent.copy(alpha = 0.2f))
                            SecurityFactRow(
                                label = "Protocol & Host",
                                value = "${securityState.protocol.ifBlank { "—" }} • ${securityState.domain.ifBlank { host }}"
                            )
                            SecurityFactRow(label = "Safe Browsing", value = securityState.safeBrowsingStatus)
                            securityState.certificate?.let { cert ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("site_sheet_certificate_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.VerifiedUser,
                                                contentDescription = null,
                                                tint = securityAccent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "TLS Certificate (X.509)",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        SecurityFactRow("Issued To", cert.subjectCommonName)
                                        SecurityFactRow("Issued By", cert.issuerCommonName)
                                        SecurityFactRow(
                                            "Valid",
                                            "${dateFormatter.format(Date(cert.validFromMs))} – ${dateFormatter.format(Date(cert.validUntilMs))}"
                                        )
                                        Text(
                                            text = "SHA-256: ${cert.sha256Fingerprint.take(40)}…",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Per-Site Display & Zoom Controls (Desktop Mode Override + Zoom Stepper + Pinch Lock)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    // Per-Site Desktop / PC Mode Override
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onToggleDesktopMode(!optimisticDesktop) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DesktopWindows,
                            contentDescription = "Desktop / PC mode",
                            tint = if (optimisticDesktop) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Desktop / PC mode",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (optimisticDesktop) "Remembered as desktop site for $host" else "Mobile site (per-site override)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = optimisticDesktop,
                            onCheckedChange = onToggleDesktopMode,
                            modifier = Modifier.testTag("site_sheet_desktop_mode_toggle")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    // Inline Page Zoom Stepper (- | 100% (Reset) | +) + Pinch Lock
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Zoom",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = { onAdjustZoom(optimisticZoom - SiteRule.ZOOM_STEP) },
                                    enabled = optimisticZoom > SiteRule.MIN_ZOOM,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("site_sheet_zoom_minus")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Remove,
                                        contentDescription = "Zoom out",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(onClick = onResetZoom)
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("site_sheet_zoom_reset"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (optimisticZoom == 100) "100%" else "${optimisticZoom}%",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (optimisticZoom == 100) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = { onAdjustZoom(optimisticZoom + SiteRule.ZOOM_STEP) },
                                    enabled = optimisticZoom < SiteRule.MAX_ZOOM,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("site_sheet_zoom_plus")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = "Zoom in",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .clickable { onTogglePinchLock(!optimisticPinchLock) }
                            .padding(bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Pinch,
                            contentDescription = "Pinch-zoom lock",
                            tint = if (optimisticPinchLock) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Lock pinch-to-zoom",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (optimisticPinchLock) "Prevents accidental zoom gestures on $host" else "Pinch-to-zoom enabled",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = optimisticPinchLock,
                            onCheckedChange = onTogglePinchLock,
                            modifier = Modifier.testTag("site_sheet_pinch_lock_toggle")
                        )
                    }
                }
            }

            // 4. Per-Site Instant Permission Toggles (Camera, Mic, Location, Notifications, Pop-ups, JS, Sound)
            Text(
                text = "Permissions",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)) {
                    SitePermissionCategory.quickSheetCategories.forEachIndexed { index, category ->
                        val mappedType = category.mappedWebsitePermission
                        val persistedState = siteControllerState.ruleFor(host, tab.isIncognito)?.getCategoryState(category)
                            ?: mappedType?.let { sitePermissions[it] }
                            ?: siteControllerState.globalDefaultFor(category)
                        val blockedByInsecure = category.requiresSecureOrigin &&
                            !isVerifiedSecure &&
                            !OriginNormalizer.isSecureOrigin(origin)
                        val osSatisfied = mappedType?.let { androidStatus.isSatisfiedFor(it) } ?: true

                        var optimisticState by remember(host, category, persistedState) {
                            mutableStateOf(if (blockedByInsecure) PermissionState.BLOCK else persistedState)
                        }

                        QuickPermissionToggleRow(
                            category = category,
                            state = optimisticState,
                            blockedByInsecure = blockedByInsecure,
                            osSatisfied = osSatisfied,
                            onToggle = { checked ->
                                val next = if (checked) PermissionState.ALLOW else PermissionState.BLOCK
                                optimisticState = next
                                onChangeCategory(category, next)
                            }
                        )
                        if (index < SitePermissionCategory.quickSheetCategories.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        }
                    }
                }
            }

            // 5. Cookies & Site Data Row (with 1-tap inline confirmation — no jarring dialog!)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Cookie,
                            contentDescription = "Cookies and site data",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cookies & site data",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val resolvedSummary = when {
                                dataClearedThisOpen -> "Cookies & cached site data cleared for $host"
                                cookiePolicySummary.isNotBlank() -> cookiePolicySummary
                                tab.isIncognito -> "Isolated Incognito storage • Cleared on close"
                                else -> "Cookies & local cache active for $host"
                            }
                            Text(
                                text = resolvedSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("site_sheet_cookie_policy")
                            )
                        }
                        if (!showInlineClearConfirm) {
                            TextButton(
                                onClick = onRequestInlineClear,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("site_clear_data_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = null,
                                    tint = AuraDangerRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Clear site data",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = AuraDangerRed
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showInlineClearConfirm,
                        enter = expandVertically(tween(150)) + fadeIn(tween(150)),
                        exit = shrinkVertically(tween(150)) + fadeOut(tween(150))
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AuraDangerRed.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, AuraDangerRed.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("site_sheet_clear_inline_confirm")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Clear cookies & cache for $host?",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = onCancelInlineClear,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("Cancel")
                                    }
                                    Button(
                                        onClick = onConfirmInlineClear,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = AuraDangerRed,
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("site_clear_data_confirm_button")
                                    ) {
                                        Text("Clear", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }

                    // Compact Private DNS & Ad Blocker site row (preserves existing VEYRA capability)
                    if (isAdBlockerEnabled && host.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("site_sheet_adblock_card"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Dns,
                                contentDescription = "Ad blocker",
                                tint = if (siteWhitelistEntry != null) AuraWarningAmber else AuraSecureGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Ad & tracker shield",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (siteWhitelistEntry != null) "Paused on $host" else "Active on $host",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = onOpenPrivateDns,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("site_sheet_private_dns_settings_button")
                            ) {
                                Text("DNS", style = MaterialTheme.typography.labelSmall)
                            }
                            Switch(
                                checked = siteWhitelistEntry == null,
                                onCheckedChange = { onToggleAdBlockForSite() },
                                modifier = Modifier.testTag("site_sheet_adblock_toggle")
                            )
                        }
                    }
                }
            }

            // 6. Footer Actions: "Reset permissions" & "Site settings >"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onResetPermissions,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("site_reset_permissions_button")
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset permissions", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onOpenDomainSiteSettings,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("site_sheet_all_permissions_button")
                ) {
                    Text("Site settings", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 7. Smart Reload Banner (slides in smoothly at 160ms whenever a reload-dependent setting changed)
        AnimatedVisibility(
            visible = needsReload,
            enter = slideInVertically(tween(160)) { it } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(150)) { it } + fadeOut(tween(150))
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("site_sheet_reload_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Reload to apply updated settings",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onReloadNow,
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("site_sheet_reload_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reload", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickPermissionToggleRow(
    category: SitePermissionCategory,
    state: PermissionState,
    blockedByInsecure: Boolean,
    osSatisfied: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val isSound = category == SitePermissionCategory.SOUND
    val isAllowed = state == PermissionState.ALLOW
    val effectiveIcon = if (isSound && !isAllowed) {
        Icons.AutoMirrored.Filled.VolumeOff
    } else {
        category.iconVector()
    }
    val label = if (isSound) "Sound" else category.displayName
    val subtitle = when {
        blockedByInsecure -> "Blocked • Requires HTTPS"
        isAllowed && !osSatisfied -> "Allowed • Android OS permission needed"
        isSound && !isAllowed -> "Muted for this site"
        isSound -> "Allowed to play sound"
        state == PermissionState.ALLOW -> "Allowed"
        state == PermissionState.BLOCK -> "Blocked"
        else -> "Ask first (default)"
    }
    val subtitleColor = when {
        blockedByInsecure || (isAllowed && !osSatisfied) -> AuraWarningAmber
        state == PermissionState.ALLOW -> AuraSecureGreen
        state == PermissionState.BLOCK -> AuraDangerRed
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(enabled = !blockedByInsecure) { onToggle(!isAllowed) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(
                    if (isAllowed && !blockedByInsecure) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = effectiveIcon,
                contentDescription = label,
                tint = if (isAllowed && !blockedByInsecure) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(17.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = isAllowed && !blockedByInsecure,
            enabled = !blockedByInsecure,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(),
            modifier = Modifier.testTag("site_sheet_cat_${category.name.lowercase()}")
        )
    }
}

@Composable
private fun SecurityFactRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
