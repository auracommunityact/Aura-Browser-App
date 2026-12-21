package com.example.veyrasearch.ui.webmaster

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.auth.AuthUserProfile
import com.example.designsystem.VeyraLogoMark
import com.example.veyrasearch.model.SubmittedWebsiteRecord
import com.example.veyrasearch.model.WebmasterVerificationStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WebmasterTopBar(
    palette: WebmasterPalette,
    isExpandedLayout: Boolean,
    isSidebarExpanded: Boolean,
    globalInspectQuery: String,
    onGlobalInspectQueryChange: (String) -> Unit,
    onSubmitGlobalInspect: () -> Unit,
    notificationCount: Int,
    authUser: AuthUserProfile?,
    onToggleSidebar: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = palette.sidebar,
        border = BorderStroke(0.dp, Color.Transparent),
        modifier = modifier
            .fillMaxWidth()
            .testTag("webmaster_top_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onToggleSidebar,
                    modifier = Modifier.testTag("webmaster_sidebar_toggle_btn")
                ) {
                    Icon(
                        imageVector = if (isExpandedLayout && isSidebarExpanded) {
                            Icons.Default.ChevronLeft
                        } else {
                            Icons.Default.Menu
                        },
                        contentDescription = if (isExpandedLayout) {
                            if (isSidebarExpanded) "Collapse navigation sidebar" else "Expand navigation sidebar"
                        } else {
                            "Open Webmaster navigation menu"
                        },
                        tint = palette.textSecondary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    VeyraLogoMark(size = 28.dp, cornerRadius = 7.dp, showBorder = false)
                    Column {
                        Text(
                            text = "VEYRA Webmaster",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (isExpandedLayout) 16.sp else 14.sp
                            ),
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isExpandedLayout) {
                            Text(
                                text = "AURA COMMUNITY ACT",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    letterSpacing = 0.6.sp
                                ),
                                color = palette.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (isExpandedLayout) {
                    Spacer(modifier = Modifier.width(8.dp))
                    GlobalInspectSearchField(
                        palette = palette,
                        value = globalInspectQuery,
                        onValueChange = onGlobalInspectQueryChange,
                        onSubmit = onSubmitGlobalInspect,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                IconButton(
                    onClick = onOpenHelp,
                    modifier = Modifier.testTag("webmaster_help_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = "Help",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = onOpenNotifications,
                        modifier = Modifier.testTag("webmaster_notifications_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsNone,
                            contentDescription = "Notifications",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    if (notificationCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(palette.primary)
                        )
                    }
                }

                if (isExpandedLayout) {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("webmaster_top_settings_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Property settings",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onOpenProfile,
                    modifier = Modifier.testTag("webmaster_top_profile_btn")
                ) {
                    val initials = authUser?.let {
                        (it.displayName.ifBlank { it.email }).firstOrNull()?.uppercaseChar()?.toString()
                    }
                    if (initials != null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(palette.primary)
                        ) {
                            Text(
                                text = initials,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = palette.onPrimary
                            )
                        }
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(palette.cardSubtle)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = "Account profile",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (!isExpandedLayout) {
                GlobalInspectSearchField(
                    palette = palette,
                    value = globalInspectQuery,
                    onValueChange = onGlobalInspectQueryChange,
                    onSubmit = onSubmitGlobalInspect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                )
            }

            HorizontalDivider(color = palette.border)
        }
    }
}

@Composable
private fun GlobalInspectSearchField(
    palette: WebmasterPalette,
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = palette.cardSubtle,
        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.6f)),
        modifier = modifier
            .defaultMinSize(minHeight = 42.dp)
            .clickable { }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Inspect URL",
                tint = palette.textSecondary,
                modifier = Modifier.size(19.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (value.isBlank()) {
                    Text(
                        text = "Inspect any URL in VEYRA",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                    cursorBrush = SolidColor(palette.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webmaster_global_inspect_input")
                )
            }
        }
    }
}

@Composable
fun PropertySelector(
    palette: WebmasterPalette,
    sites: List<SubmittedWebsiteRecord>,
    activeSite: SubmittedWebsiteRecord?,
    onSelectSite: (String) -> Unit,
    onAddProperty: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(8.dp),
            color = palette.card,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("webmaster_property_selector")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = null,
                    tint = when (activeSite?.verificationStatus) {
                        WebmasterVerificationStatus.VERIFIED -> palette.success
                        WebmasterVerificationStatus.VERIFICATION_FAILED -> palette.error
                        else -> palette.textSecondary
                    },
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeSite?.domain ?: "Select property",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (activeSite != null) {
                            "${propertyTypeLabel(activeSite.domain)} • ${activeSite.verificationStatus.displayLabel}"
                        } else {
                            "No property added yet"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Switch property",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = palette.card,
            modifier = Modifier.width(260.dp)
        ) {
            if (sites.isEmpty()) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "No properties registered",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    },
                    onClick = { expanded = false },
                    enabled = false
                )
            } else {
                sites.forEach { site ->
                    val isCurrent = site.id == activeSite?.id
                    DropdownMenuItem(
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
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        text = {
                            Column {
                                Text(
                                    text = site.domain,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (isCurrent) palette.primary else palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${propertyTypeLabel(site.domain)} • ${site.verificationStatus.displayLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                        },
                        onClick = {
                            expanded = false
                            onSelectSite(site.id)
                        }
                    )
                }
            }
            HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 4.dp))
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = palette.primary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                text = {
                    Text(
                        text = "Add property",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = palette.primary
                    )
                },
                onClick = {
                    expanded = false
                    onAddProperty()
                }
            )
        }
    }
}

@Composable
fun WebmasterSidebarContent(
    palette: WebmasterPalette,
    selectedSection: WebmasterSection,
    sites: List<SubmittedWebsiteRecord>,
    activeSite: SubmittedWebsiteRecord?,
    onSelectSection: (WebmasterSection) -> Unit,
    onSelectSite: (String) -> Unit,
    onAddProperty: () -> Unit,
    isDrawer: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(palette.sidebar)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp)
            .testTag(if (isDrawer) "webmaster_drawer_content" else "webmaster_sidebar_content")
    ) {
        if (isDrawer) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VeyraLogoMark(size = 28.dp, cornerRadius = 7.dp, showBorder = false)
                Column {
                    Text(
                        text = "VEYRA Webmaster",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Text(
                        text = "A PRODUCT BY AURA COMMUNITY ACT",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = palette.textSecondary
                    )
                }
            }
            HorizontalDivider(
                color = palette.border,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        Column(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "PROPERTY MANAGEMENT",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp
                ),
                color = palette.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            PropertySelector(
                palette = palette,
                sites = sites,
                activeSite = activeSite,
                onSelectSite = onSelectSite,
                onAddProperty = onAddProperty
            )
            OutlinedButton(
                onClick = onAddProperty,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, palette.border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp)
                    .testTag("webmaster_sidebar_add_property_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Add Property",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        WebmasterSectionGroup.entries.forEach { group ->
            val groupItems = WebmasterSection.entries.filter { it.group == group }
            if (group != WebmasterSectionGroup.PROPERTY_MANAGEMENT) {
                HorizontalDivider(
                    color = palette.border.copy(alpha = 0.7f),
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp)
                )
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp
                    ),
                    color = palette.textSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            groupItems.forEach { section ->
                val isSelected = section == selectedSection
                Surface(
                    onClick = { onSelectSection(section) },
                    shape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                    color = if (isSelected) palette.primaryContainer else Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 10.dp)
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("webmaster_nav_${section.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = section.icon,
                            contentDescription = section.label,
                            tint = if (isSelected) palette.primary else palette.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 13.5.sp
                            ),
                            color = if (isSelected) palette.primary else palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(
            color = palette.border.copy(alpha = 0.7f),
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "VEYRA Webmaster",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.textSecondary
            )
            Text(
                text = "A PRODUCT BY AURA COMMUNITY ACT",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = palette.textSecondary
            )
        }
    }
}

@Composable
fun WebmasterCard(
    palette: WebmasterPalette,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
fun WebmasterSectionHeading(
    palette: WebmasterPalette,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = if (trailing != null) 12.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 22.sp
                ),
                color = palette.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        }
        trailing?.invoke()
    }
}

@Composable
fun OverviewStatCard(
    palette: WebmasterPalette,
    icon: ImageVector,
    label: String,
    value: String,
    supportingText: String,
    accentColor: Color = palette.primary,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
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
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp
                ),
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = supportingText,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun IndexingStatusCard(
    palette: WebmasterPalette,
    title: String,
    statusLabel: String,
    detail: String,
    tone: StatusTone,
    modifier: Modifier = Modifier
) {
    val bg = when (tone) {
        StatusTone.SUCCESS -> palette.successContainer
        StatusTone.WARNING -> palette.warningContainer
        StatusTone.ERROR -> palette.errorContainer
        StatusTone.INFO -> palette.primaryContainer
        StatusTone.NEUTRAL -> palette.cardSubtle
    }
    val fg = when (tone) {
        StatusTone.SUCCESS -> palette.success
        StatusTone.WARNING -> palette.warning
        StatusTone.ERROR -> palette.error
        StatusTone.INFO -> palette.primary
        StatusTone.NEUTRAL -> palette.textSecondary
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(fg)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = bg
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = fg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

enum class StatusTone { SUCCESS, WARNING, ERROR, INFO, NEUTRAL }

@Composable
fun WebmasterStatusPill(
    palette: WebmasterPalette,
    text: String,
    tone: StatusTone,
    modifier: Modifier = Modifier
) {
    val bg = when (tone) {
        StatusTone.SUCCESS -> palette.successContainer
        StatusTone.WARNING -> palette.warningContainer
        StatusTone.ERROR -> palette.errorContainer
        StatusTone.INFO -> palette.primaryContainer
        StatusTone.NEUTRAL -> palette.cardSubtle
    }
    val fg = when (tone) {
        StatusTone.SUCCESS -> palette.success
        StatusTone.WARNING -> palette.warning
        StatusTone.ERROR -> palette.error
        StatusTone.INFO -> palette.primary
        StatusTone.NEUTRAL -> palette.textSecondary
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun EmptyStateView(
    palette: WebmasterPalette,
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    WebmasterCard(palette = palette, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(palette.cardSubtle)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = palette.textPrimary
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = palette.onPrimary
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun LoadingStateView(
    palette: WebmasterPalette,
    message: String,
    modifier: Modifier = Modifier
) {
    WebmasterCard(palette = palette, modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                color = palette.primary,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
        }
    }
}

@Composable
fun ErrorStateView(
    palette: WebmasterPalette,
    message: String,
    retryLabel: String? = "Retry",
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.errorContainer,
        border = BorderStroke(1.dp, palette.error.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = palette.error,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f)
            )
            if (retryLabel != null && onRetry != null) {
                OutlinedButton(
                    onClick = onRetry,
                    border = BorderStroke(1.dp, palette.error.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.error),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(retryLabel)
                }
            }
        }
    }
}

fun propertyTypeLabel(domain: String): String {
    return if (domain.startsWith("http://", ignoreCase = true) || domain.startsWith("https://", ignoreCase = true)) {
        "URL-prefix"
    } else {
        "Domain"
    }
}

fun formatWebmasterTimestamp(epochMs: Long): String {
    return runCatching {
        SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMs))
    }.getOrDefault("Recently")
}
