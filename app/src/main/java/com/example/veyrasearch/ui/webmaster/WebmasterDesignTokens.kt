package com.example.veyrasearch.ui.webmaster

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Https
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector

enum class WebmasterSectionGroup(val title: String) {
    PROPERTY_MANAGEMENT("PROPERTY MANAGEMENT"),
    OVERVIEW("OVERVIEW"),
    INDEXING("INDEXING"),
    EXPERIENCE("EXPERIENCE"),
    SECURITY("SECURITY"),
    SETTINGS("SETTINGS")
}

enum class WebmasterSection(
    val label: String,
    val group: WebmasterSectionGroup,
    val icon: ImageVector,
    val subtitle: String
) {
    MANAGE_PROPERTIES(
        label = "Manage Properties",
        group = WebmasterSectionGroup.PROPERTY_MANAGEMENT,
        icon = Icons.Default.Public,
        subtitle = "View, switch, and organize verified websites connected to VEYRA Search."
    ),
    OVERVIEW(
        label = "Overview",
        group = WebmasterSectionGroup.OVERVIEW,
        icon = Icons.Default.Dashboard,
        subtitle = "Monitor your website's presence in VEYRA Search."
    ),
    PERFORMANCE(
        label = "Performance",
        group = WebmasterSectionGroup.OVERVIEW,
        icon = Icons.AutoMirrored.Filled.TrendingUp,
        subtitle = "Search impressions, clicks, CTR, and average position metrics."
    ),
    PAGES(
        label = "Pages",
        group = WebmasterSectionGroup.INDEXING,
        icon = Icons.Default.Layers,
        subtitle = "Review indexed URLs, crawl outcomes, and indexing exclusion reasons."
    ),
    SITEMAPS(
        label = "Sitemaps",
        group = WebmasterSectionGroup.INDEXING,
        icon = Icons.Default.AccountTree,
        subtitle = "Submit XML sitemaps, monitor read status, and review discovered URLs."
    ),
    URL_INSPECTION(
        label = "URL Inspection",
        group = WebmasterSectionGroup.INDEXING,
        icon = Icons.AutoMirrored.Filled.ManageSearch,
        subtitle = "Inspect crawl eligibility, canonical URL, robots.txt status, and index state."
    ),
    REQUEST_INDEXING(
        label = "Request Indexing",
        group = WebmasterSectionGroup.INDEXING,
        icon = Icons.Default.Send,
        subtitle = "Queue URLs for VEYRABot crawling and track live job processing states."
    ),
    CORE_WEB_VITALS(
        label = "Core Web Vitals",
        group = WebmasterSectionGroup.EXPERIENCE,
        icon = Icons.Default.Speed,
        subtitle = "Page speed and real-user responsiveness telemetry."
    ),
    HTTPS_REPORT(
        label = "HTTPS Report",
        group = WebmasterSectionGroup.EXPERIENCE,
        icon = Icons.Default.Https,
        subtitle = "Review HTTPS coverage across discovered and indexed URLs."
    ),
    SECURITY_ISSUES(
        label = "Security Issues",
        group = WebmasterSectionGroup.SECURITY,
        icon = Icons.Default.GppMaybe,
        subtitle = "Alerts for malware, phishing, or compromised content on your property."
    ),
    MANUAL_ACTIONS(
        label = "Manual Actions",
        group = WebmasterSectionGroup.SECURITY,
        icon = Icons.Default.Policy,
        subtitle = "Review search quality enforcement notices affecting your property."
    ),
    DOMAIN_VERIFICATION(
        label = "Domain Verification",
        group = WebmasterSectionGroup.SETTINGS,
        icon = Icons.Default.VerifiedUser,
        subtitle = "Verify property ownership via DNS TXT, HTML file, or HTML meta tag."
    ),
    USERS_PERMISSIONS(
        label = "Users and Permissions",
        group = WebmasterSectionGroup.SETTINGS,
        icon = Icons.Default.AdminPanelSettings,
        subtitle = "Manage owners and administrators for this property."
    ),
    PROPERTY_SETTINGS(
        label = "Property Settings",
        group = WebmasterSectionGroup.SETTINGS,
        icon = Icons.Default.Settings,
        subtitle = "Configure crawler directives, robots.txt visibility, and URL removals."
    )
}

@Immutable
data class WebmasterPalette(
    val isDark: Boolean,
    val background: Color,
    val sidebar: Color,
    val card: Color,
    val cardSubtle: Color,
    val primary: Color,
    val primaryContainer: Color,
    val onPrimary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val border: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val error: Color,
    val errorContainer: Color
)

@Composable
fun rememberWebmasterPalette(): WebmasterPalette {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) {
        WebmasterPalette(
            isDark = true,
            background = Color(0xFF171717),
            sidebar = Color(0xFF202124),
            card = Color(0xFF292A2D),
            cardSubtle = Color(0xFF303134),
            primary = Color(0xFF8AB4F8),
            primaryContainer = Color(0xFF1E3A5F),
            onPrimary = Color(0xFF062E6F),
            textPrimary = Color(0xFFE8EAED),
            textSecondary = Color(0xFFBDC1C6),
            border = Color(0xFF3C4043),
            success = Color(0xFF81C995),
            successContainer = Color(0xFF1E3A2A),
            warning = Color(0xFFFDD663),
            warningContainer = Color(0xFF3E331A),
            error = Color(0xFFF28B82),
            errorContainer = Color(0xFF442220)
        )
    } else {
        WebmasterPalette(
            isDark = false,
            background = Color(0xFFF8F9FA),
            sidebar = Color(0xFFFFFFFF),
            card = Color(0xFFFFFFFF),
            cardSubtle = Color(0xFFF1F3F4),
            primary = Color(0xFF1A73E8),
            primaryContainer = Color(0xFFE8F0FE),
            onPrimary = Color.White,
            textPrimary = Color(0xFF202124),
            textSecondary = Color(0xFF5F6368),
            border = Color(0xFFDADCE0),
            success = Color(0xFF188038),
            successContainer = Color(0xFFE6F4EA),
            warning = Color(0xFFB06000),
            warningContainer = Color(0xFFFEF7E0),
            error = Color(0xFFD93025),
            errorContainer = Color(0xFFFCE8E6)
        )
    }
}

val WebmasterAddIcon: ImageVector = Icons.Default.AddCircleOutline
val WebmasterRobotsIcon: ImageVector = Icons.AutoMirrored.Filled.Rule
val WebmasterAuditIcon: ImageVector = Icons.AutoMirrored.Filled.FactCheck
