package com.example.ui.permissions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.adblock.WhitelistEntry
import com.example.permissions.AndroidPermissionStatus
import com.example.permissions.OriginNormalizer
import com.example.permissions.PermissionState
import com.example.permissions.WebsitePermissionType
import com.example.security.SiteSecurityEvaluator
import com.example.security.SiteSecurityLevel
import com.example.tabs.BrowserTab
import com.example.ui.components.SiteFaviconAvatar
import com.example.ui.theme.AuraDangerRed
import com.example.ui.theme.AuraIncognitoAccent
import com.example.ui.theme.AuraPrimaryBlue
import com.example.ui.theme.AuraSecondaryBlue
import com.example.ui.theme.AuraSecureGreen
import com.example.ui.theme.AuraWarningAmber
import java.text.DateFormat
import java.util.Date

/**
 * Chrome-style Website Settings Dashboard (Site Information Sheet) accessible
 * from the security icon next to the Aura Browser address bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SiteSettingsSheet(
    tab: BrowserTab,
    sitePermissions: Map<WebsitePermissionType, PermissionState>,
    androidStatus: AndroidPermissionStatus,
    onChangePermission: (WebsitePermissionType, PermissionState) -> Unit,
    onResetSitePermissions: () -> Unit,
    onBlockAllSitePermissions: () -> Unit,
    onClearSiteCookies: () -> Unit,
    onClearSiteData: () -> Unit,
    onOpenGlobalPermissions: () -> Unit,
    isAdBlockerEnabled: Boolean = true,
    siteWhitelistEntry: WhitelistEntry? = null,
    onPauseAdBlockForSite: () -> Unit = {},
    onAllowlistSite: () -> Unit = {},
    onRestoreAdBlockForSite: () -> Unit = {},
    onOpenPrivateDnsSettings: () -> Unit = {},
    cookiePolicySummary: String = "",
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val origin = OriginNormalizer.normalizeOrigin(tab.url) ?: tab.url
    val host = OriginNormalizer.extractDisplayHost(origin)
    // Use real GeckoView security state — NEVER trust url.startsWith("https://") alone!
    val securityState = remember(tab.url, tab.securityState) {
        if (tab.securityState.domain.isNotBlank() || tab.securityState.level != SiteSecurityLevel.INTERNAL_PAGE) {
            tab.securityState
        } else {
            SiteSecurityEvaluator.initialStateForNavigation(tab.url)
        }
    }
    val isVerifiedSecure = securityState.isVerifiedHttps
    val securityAccent = when (securityState.level) {
        SiteSecurityLevel.VERIFIED_HTTPS -> AuraSecureGreen
        SiteSecurityLevel.SSL_ERROR_UNTRUSTED,
        SiteSecurityLevel.SAFE_BROWSING_THREAT,
        SiteSecurityLevel.MIXED_CONTENT_ACTIVE -> AuraDangerRed
        SiteSecurityLevel.INSECURE_HTTP,
        SiteSecurityLevel.MIXED_CONTENT_PASSIVE -> AuraWarningAmber
        SiteSecurityLevel.VERIFYING,
        SiteSecurityLevel.INTERNAL_PAGE -> AuraSecondaryBlue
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
    val dateFormatter = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("site_settings_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Website Identity Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SiteFaviconAvatar(url = origin, title = host, size = 44.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tab.title.ifBlank { host },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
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
                        color = AuraIncognitoAccent.copy(alpha = 0.2f)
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
                            Text("Incognito", style = MaterialTheme.typography.labelSmall, color = AuraIncognitoAccent)
                        }
                    }
                }
            }

            // Real Connection Security, TLS Certificate & Safe Browsing Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = securityAccent.copy(alpha = 0.11f),
                border = BorderStroke(1.dp, securityAccent.copy(alpha = 0.42f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("site_sheet_security_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = securityIcon,
                            contentDescription = securityState.statusTitle,
                            tint = securityAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = securityState.statusTitle,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = securityState.statusSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = securityAccent.copy(alpha = 0.22f))

                    // Real Protocol, Domain, Mixed-Content, and Safe Browsing facts
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SecurityFactRow(
                            label = "Protocol & Host",
                            value = "${securityState.protocol.ifBlank { "—" }} • ${securityState.domain.ifBlank { host }}"
                        )
                        SecurityFactRow(
                            label = "Safe Browsing",
                            value = securityState.safeBrowsingStatus
                        )
                        val mixedStatus = when {
                            securityState.mixedContentActiveLoaded -> "Active HTTP mixed content detected"
                            securityState.mixedContentPassiveLoaded -> "Passive HTTP elements loaded"
                            securityState.mixedContentActiveBlocked -> "Insecure active scripts/frames blocked"
                            securityState.level == SiteSecurityLevel.VERIFIED_HTTPS -> "No mixed content"
                            else -> "N/A"
                        }
                        SecurityFactRow(label = "Mixed Content", value = mixedStatus)
                    }

                    // Genuine X.509 Certificate details (ONLY shown when GeckoView provided a real cert)
                    securityState.certificate?.let { cert ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("site_sheet_certificate_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.VerifiedUser,
                                        contentDescription = null,
                                        tint = securityAccent,
                                        modifier = Modifier.size(15.dp)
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
                                    "Valid Dates",
                                    "${dateFormatter.format(Date(cert.validFromMs))} – ${dateFormatter.format(Date(cert.validUntilMs))}"
                                )
                                Text(
                                    text = "SHA-256: ${cert.sha256Fingerprint.take(47)}...",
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

            // Per-Site VEYRA Private DNS & Ad Blocker Protection Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("site_sheet_adblock_card")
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
                            imageVector = Icons.Filled.Dns,
                            contentDescription = null,
                            tint = when {
                                !isAdBlockerEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                                siteWhitelistEntry != null -> AuraWarningAmber
                                else -> AuraSecureGreen
                            },
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.private_dns_screen_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    !isAdBlockerEnabled -> "Built-in Ad Blocker is turned off"
                                    siteWhitelistEntry?.isTemporary == true ->
                                        "Paused for $host (${siteWhitelistEntry.remainingMinutes()}m left)"
                                    siteWhitelistEntry != null ->
                                        "Allowlisted for $host"
                                    else -> "Blocking ads, trackers & threats on $host"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = {
                                onDismiss()
                                onOpenPrivateDnsSettings()
                            },
                            modifier = Modifier.testTag("site_sheet_private_dns_settings_button")
                        ) {
                            Text("DNS", color = AuraSecondaryBlue)
                        }
                    }

                    if (isAdBlockerEnabled && host.isNotBlank()) {
                        if (siteWhitelistEntry != null) {
                            OutlinedButton(
                                onClick = onRestoreAdBlockForSite,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("site_sheet_restore_adblock_button")
                            ) {
                                Text("Restore Ad & Tracker Protection")
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onPauseAdBlockForSite,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("site_sheet_pause_adblock_button")
                                ) {
                                    Text("Pause 30m", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = onAllowlistSite,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("site_sheet_allowlist_adblock_button")
                                ) {
                                    Text("Allowlist Site", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            // Permissions Section Title
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.site_permissions_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = AuraSecondaryBlue
                )
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenGlobalPermissions()
                    },
                    modifier = Modifier.testTag("site_sheet_all_permissions_button")
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("All Sites", color = AuraSecondaryBlue)
                }
            }

            // Per-Site Permission Rows
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    WebsitePermissionType.entries.forEachIndexed { index, type ->
                        val currentState = sitePermissions[type] ?: type.defaultState
                        val osSatisfied = androidStatus.isSatisfiedFor(type)
                        val blockedByInsecure = type.requiresSecureOrigin && !isVerifiedSecure && !OriginNormalizer.isSecureOrigin(origin)

                        SitePermissionControlRow(
                            type = type,
                            currentState = if (blockedByInsecure) PermissionState.BLOCK else currentState,
                            osSatisfied = osSatisfied,
                            blockedByInsecure = blockedByInsecure,
                            onSelectState = { newState -> onChangePermission(type, newState) }
                        )
                        if (index < WebsitePermissionType.entries.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }

            // Quick Site Actions & Cookie Session Policy
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Cookies & Site Data",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                val resolvedCookieSummary = cookiePolicySummary.ifBlank {
                    if (tab.isIncognito) {
                        "Isolated private session • Cookies & storage auto-wiped when private tabs close"
                    } else {
                        "First-party logins saved • Cross-site trackers isolated"
                    }
                }
                Text(
                    text = resolvedCookieSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("site_sheet_cookie_policy")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onClearSiteCookies,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("site_clear_cookies_button")
                ) {
                    Icon(Icons.Filled.Cookie, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Cookies", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onClearSiteData,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("site_clear_data_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Data", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onResetSitePermissions,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("site_reset_permissions_button")
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset Site", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onBlockAllSitePermissions,
                    border = BorderStroke(1.dp, AuraDangerRed.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("site_block_all_button")
                ) {
                    Icon(
                        Icons.Filled.Block,
                        contentDescription = null,
                        tint = AuraDangerRed,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Block All", color = AuraDangerRed, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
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

@Composable
private fun SitePermissionControlRow(
    type: WebsitePermissionType,
    currentState: PermissionState,
    osSatisfied: Boolean,
    blockedByInsecure: Boolean,
    onSelectState: (PermissionState) -> Unit
) {
    val options = if (type.supportsAskState) {
        listOf(PermissionState.ALLOW, PermissionState.ASK, PermissionState.BLOCK)
    } else {
        listOf(PermissionState.ALLOW, PermissionState.BLOCK)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(AuraPrimaryBlue.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = type.iconVector(),
                    contentDescription = type.displayName,
                    tint = AuraSecondaryBlue,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = type.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val statusHint = when {
                    blockedByInsecure -> "Requires HTTPS"
                    currentState == PermissionState.ALLOW && !osSatisfied -> "Blocked by Android OS permission"
                    else -> currentState.displayName
                }
                Text(
                    text = statusHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        blockedByInsecure || (currentState == PermissionState.ALLOW && !osSatisfied) -> AuraWarningAmber
                        currentState == PermissionState.ALLOW -> AuraSecureGreen
                        currentState == PermissionState.BLOCK -> AuraDangerRed
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { option ->
                val selected = currentState == option
                val enabled = !(blockedByInsecure && option != PermissionState.BLOCK)
                val activeBg = when (option) {
                    PermissionState.ALLOW -> AuraPrimaryBlue
                    PermissionState.ASK -> AuraSecondaryBlue.copy(alpha = 0.25f)
                    PermissionState.BLOCK -> AuraDangerRed
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) activeBg else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (selected) activeBg else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = enabled) { onSelectState(option) }
                        .testTag("site_perm_${type.name.lowercase()}_${option.name.lowercase()}")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = option.displayName,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = when {
                                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                selected && option != PermissionState.ASK -> Color.White
                                selected -> AuraSecondaryBlue
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}
