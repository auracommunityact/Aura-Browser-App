package com.example.ui.permissions

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.database.WebsitePermissionEntity
import com.example.permissions.AndroidPermissionStatus
import com.example.permissions.OriginNormalizer
import com.example.permissions.PermissionState
import com.example.permissions.WebsitePermissionType
import com.example.ui.components.SiteFaviconAvatar
import com.example.ui.theme.AuraDangerRed
import com.example.ui.theme.AuraPrimaryBlue
import com.example.ui.theme.AuraSecondaryBlue
import com.example.ui.theme.AuraSecureGreen
import com.example.ui.theme.AuraWarningAmber

/**
 * Settings > Privacy & Security > Website Permissions
 * Clearly separates Level A (Android App Runtime Permissions) from Level B (Per-Website Permissions).
 */
@Composable
fun WebsitePermissionsScreen(
    androidStatus: AndroidPermissionStatus,
    savedPermissions: List<WebsitePermissionEntity>,
    onRequestAndroidPermissions: (List<String>) -> Unit,
    onOpenAndroidAppSettings: () -> Unit,
    onUpdateWebsitePermission: (origin: String, type: WebsitePermissionType, state: PermissionState) -> Unit,
    onResetOriginPermissions: (origin: String) -> Unit,
    onResetAllPermissions: () -> Unit,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = All / Allowed, 1 = Blocked, 2 = Asking (Default)
    var selectedCategory by remember { mutableStateOf<WebsitePermissionType?>(null) }
    var showResetAllDialog by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    val filteredRecords = remember(savedPermissions, selectedTab, selectedCategory) {
        savedPermissions.filter { entity ->
            val type = WebsitePermissionType.fromRaw(entity.permissionType) ?: return@filter false
            val state = PermissionState.fromRaw(entity.permissionState)
            val matchesCategory = selectedCategory == null || type == selectedCategory
            val matchesTab = when (selectedTab) {
                0 -> state == PermissionState.ALLOW
                1 -> state == PermissionState.BLOCK
                else -> state == PermissionState.ASK
            }
            matchesCategory && matchesTab
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("website_permissions_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back_desc)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.website_permissions_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Two-level Android & per-website access control",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { showResetAllDialog = true },
                    modifier = Modifier.testTag("website_permissions_reset_all_icon")
                ) {
                    Icon(
                        imageVector = Icons.Filled.RestartAlt,
                        contentDescription = "Reset all website permissions",
                        tint = AuraDangerRed
                    )
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // LEVEL A: Android Application Permissions
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AdminPanelSettings,
                                    contentDescription = null,
                                    tint = AuraSecondaryBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Level A • Android App Permissions",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = AuraSecondaryBlue
                                )
                            }
                            Text(
                                text = "Websites can only access hardware or system notifications when both Android OS permission and the website's own permission are allowed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            AndroidPermissionRow(
                                icon = Icons.Filled.CameraAlt,
                                title = "Camera",
                                subtitle = "Required before any website can use your camera",
                                granted = androidStatus.cameraGranted,
                                onRequest = { onRequestAndroidPermissions(listOf(Manifest.permission.CAMERA)) },
                                onManage = onOpenAndroidAppSettings
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            AndroidPermissionRow(
                                icon = Icons.Filled.Mic,
                                title = "Microphone",
                                subtitle = "Required before any website can record audio",
                                granted = androidStatus.microphoneGranted,
                                onRequest = { onRequestAndroidPermissions(listOf(Manifest.permission.RECORD_AUDIO)) },
                                onManage = onOpenAndroidAppSettings
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            AndroidPermissionRow(
                                icon = Icons.Filled.LocationOn,
                                title = "Location",
                                subtitle = if (androidStatus.preciseLocationGranted) {
                                    "Precise location granted"
                                } else if (androidStatus.approximateLocationGranted) {
                                    "Approximate location granted"
                                } else {
                                    "Required before any website can access GPS location"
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
                                subtitle = if (androidStatus.notificationsRuntimeRequired) {
                                    "Required on Android 13+ to display website alerts"
                                } else {
                                    "Enabled by Android version"
                                },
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
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("open_android_app_settings_button")
                            ) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Open Android App Permission Settings")
                            }
                        }
                    }
                }

                // LEVEL B: Per-Website Permissions
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = AuraSecondaryBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Level B • Website Permissions",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = AuraSecondaryBlue
                            )
                        }

                        // Category Filter Chips
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedCategory == null,
                                    onClick = { selectedCategory = null },
                                    label = { Text("All Types") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AuraPrimaryBlue,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                            items(WebsitePermissionType.entries) { type ->
                                FilterChip(
                                    selected = selectedCategory == type,
                                    onClick = { selectedCategory = if (selectedCategory == type) null else type },
                                    label = { Text(type.displayName) },
                                    leadingIcon = {
                                        Icon(type.iconVector(), contentDescription = null, modifier = Modifier.size(15.dp))
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AuraPrimaryBlue,
                                        selectedLabelColor = Color.White,
                                        selectedLeadingIconColor = Color.White
                                    )
                                )
                            }
                        }

                        // State Tabs: Allowed / Blocked / Asking
                        val allowedCount = savedPermissions.count { PermissionState.fromRaw(it.permissionState) == PermissionState.ALLOW }
                        val blockedCount = savedPermissions.count { PermissionState.fromRaw(it.permissionState) == PermissionState.BLOCK }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            TabRow(
                                selectedTabIndex = selectedTab,
                                containerColor = Color.Transparent,
                                contentColor = AuraSecondaryBlue
                            ) {
                                Tab(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    text = { Text("Allowed ($allowedCount)", maxLines = 1) }
                                )
                                Tab(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    text = { Text("Blocked ($blockedCount)", maxLines = 1) }
                                )
                                Tab(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    text = { Text("Asking", maxLines = 1) }
                                )
                            }
                        }
                    }
                }

                if (filteredRecords.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = when (selectedTab) {
                                        0 -> "No allowed website permissions"
                                        1 -> "No blocked website permissions"
                                        else -> "Unlisted websites always ask before accessing sensitive permissions"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Tap the lock icon next to any website address bar to configure permissions per site.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filteredRecords, key = { "${it.origin}_${it.permissionType}" }) { record ->
                        val type = WebsitePermissionType.fromRaw(record.permissionType)
                        if (type != null) {
                            SavedWebsitePermissionCard(
                                entity = record,
                                type = type,
                                onChangeState = { newState ->
                                    onUpdateWebsitePermission(record.origin, type, newState)
                                },
                                onResetOrigin = { onResetOriginPermissions(record.origin) }
                            )
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick = { showResetAllDialog = true },
                        border = BorderStroke(1.dp, AuraDangerRed.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("website_permissions_reset_all_button")
                    ) {
                        Icon(
                            Icons.Filled.RestartAlt,
                            contentDescription = null,
                            tint = AuraDangerRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Reset All Website Permissions", color = AuraDangerRed)
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }

    if (showResetAllDialog) {
        AlertDialog(
            onDismissRequest = { showResetAllDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Reset all website permissions?") },
            text = {
                Text("All per-website Camera, Microphone, Location, Notification, and content overrides will return to Aura Browser defaults. Android OS permissions are unaffected.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetAllDialog = false
                        onResetAllPermissions()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed)
                ) {
                    Text("Reset All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetAllDialog = false }) {
                    Text("Cancel")
                }
            }
        )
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
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (granted) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = AuraSecureGreen.copy(alpha = 0.16f),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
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
                colors = ButtonDefaults.buttonColors(containerColor = AuraPrimaryBlue, contentColor = Color.White),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Grant", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun SavedWebsitePermissionCard(
    entity: WebsitePermissionEntity,
    type: WebsitePermissionType,
    onChangeState: (PermissionState) -> Unit,
    onResetOrigin: () -> Unit
) {
    val host = OriginNormalizer.extractDisplayHost(entity.origin)
    val state = PermissionState.fromRaw(entity.permissionState)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SiteFaviconAvatar(url = entity.origin, title = host, size = 36.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = host,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${type.displayName} • ${entity.origin}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onResetOrigin) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Reset $host",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val options = if (type.supportsAskState) {
                    listOf(PermissionState.ALLOW, PermissionState.ASK, PermissionState.BLOCK)
                } else {
                    listOf(PermissionState.ALLOW, PermissionState.BLOCK)
                }
                options.forEach { opt ->
                    val isSelected = state == opt
                    FilterChip(
                        selected = isSelected,
                        onClick = { onChangeState(opt) },
                        label = { Text(opt.displayName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = when (opt) {
                                PermissionState.ALLOW -> AuraPrimaryBlue
                                PermissionState.BLOCK -> AuraDangerRed
                                PermissionState.ASK -> AuraSecondaryBlue.copy(alpha = 0.25f)
                            },
                            selectedLabelColor = if (opt == PermissionState.ASK) AuraSecondaryBlue else Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
