package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.privacy.ClearDataOptions
import com.example.search.SearchEngineType
import com.example.settings.BrowserPreferences
import com.example.settings.HomeBackground
import com.example.settings.ThemeMode
import com.example.ui.components.AuraBrandEmblem
import com.example.ui.theme.AuraBackgroundDark
import com.example.ui.theme.AuraDangerRed
import com.example.ui.theme.AuraPrimaryBlue
import com.example.ui.theme.AuraSecondaryBlue
import com.example.ui.theme.AuraSecureGreen
import com.google.firebase.auth.FirebaseUser

@Composable
fun SettingsScreen(
    preferences: BrowserPreferences,
    currentUser: FirebaseUser?,
    cloudSyncError: String?,
    onSearchEngineSelected: (SearchEngineType) -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onHomeBackgroundSelected: (HomeBackground) -> Unit,
    onHttpsOnlyChanged: (Boolean) -> Unit,
    onAcceptCookiesChanged: (Boolean) -> Unit,
    onBlockThirdPartyCookiesChanged: (Boolean) -> Unit,
    onDesktopModeDefaultChanged: (Boolean) -> Unit,
    onRestoreSessionChanged: (Boolean) -> Unit,
    onShowShortcutsChanged: (Boolean) -> Unit,
    onShowBookmarksOnHomeChanged: (Boolean) -> Unit,
    onClearBrowsingData: (ClearDataOptions) -> Unit,
    onOpenSystemDownloads: () -> Unit,
    onOpenWebsitePermissions: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenNotificationCenter: () -> Unit,
    unreadNotificationCount: Int,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    var showClearDataDialog by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back_desc)
                    )
                }
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Account & Cloud Sync Card
                item {
                    SettingsSectionCard(title = "Aura Account & Cloud Sync") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val photoUrl = currentUser?.photoUrl?.toString()
                            if (!photoUrl.isNullOrBlank()) {
                                SubcomposeAsyncImage(
                                    model = photoUrl,
                                    contentDescription = "Account photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(AuraPrimaryBlue),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = (currentUser?.displayName?.firstOrNull() ?: 'A').uppercase(),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Aura User",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = currentUser?.email ?: "Signed in with Google",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudDone,
                                        contentDescription = null,
                                        tint = if (cloudSyncError == null) AuraSecureGreen else AuraDangerRed,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = cloudSyncError ?: "Bookmarks, history & settings synced",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (cloudSyncError == null) AuraSecureGreen else AuraDangerRed,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onSignOut,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AuraDangerRed.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = null,
                                tint = AuraDangerRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.sign_out), color = AuraDangerRed)
                        }
                    }
                }

                // Default Search Engine
                item {
                    SettingsSectionCard(title = "Default Search Engine") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SearchEngineType.entries.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { engine ->
                                        val selected = preferences.searchEngine == engine
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onSearchEngineSelected(engine) },
                                            label = { Text(engine.displayName) },
                                            leadingIcon = if (selected) {
                                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                            } else null,
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = AuraPrimaryBlue,
                                                selectedLabelColor = Color.White,
                                                selectedLeadingIconColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("engine_${engine.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Theme & Homepage Customization
                item {
                    SettingsSectionCard(title = "Appearance & Home Background") {
                        Text(
                            text = "Theme Mode",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val selected = preferences.themeMode == mode
                                FilterChip(
                                    selected = selected,
                                    onClick = { onThemeModeSelected(mode) },
                                    label = { Text(mode.displayName) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AuraPrimaryBlue,
                                        selectedLabelColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("theme_${mode.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Homepage Wallpaper",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HomeBackground.entries.forEach { bg ->
                                WallpaperOptionCard(
                                    background = bg,
                                    selected = preferences.homeBackground == bg,
                                    onClick = { onHomeBackgroundSelected(bg) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        SettingsSwitchRow(
                            title = "Show Quick Shortcuts",
                            subtitle = "Display shortcut grid on the Aura home screen",
                            checked = preferences.showShortcutsOnHome,
                            onCheckedChange = onShowShortcutsChanged
                        )
                        SettingsSwitchRow(
                            title = "Show Bookmarks on Home",
                            subtitle = "Display saved bookmarks section on start page",
                            checked = preferences.showBookmarksOnHome,
                            onCheckedChange = onShowBookmarksOnHomeChanged
                        )
                        SettingsSwitchRow(
                            title = "Restore Normal Session",
                            subtitle = "Reopen previous normal tabs when launching Aura Browser",
                            checked = preferences.restoreSessionOnStart,
                            onCheckedChange = onRestoreSessionChanged
                        )
                    }
                }

                // Privacy & Security
                item {
                    SettingsSectionCard(title = "Privacy & Security") {
                        SettingsSwitchRow(
                            title = "HTTPS-First Mode",
                            subtitle = "Upgrade HTTP websites to HTTPS and block mixed content",
                            checked = preferences.httpsOnly,
                            onCheckedChange = onHttpsOnlyChanged
                        )
                        SettingsSwitchRow(
                            title = "Allow Site Cookies",
                            subtitle = "Permits normal-mode login sessions (disabled in Incognito)",
                            checked = preferences.acceptCookies,
                            onCheckedChange = onAcceptCookiesChanged
                        )
                        SettingsSwitchRow(
                            title = "Block Third-Party Cookies",
                            subtitle = "Prevent cross-site tracking cookies across websites",
                            checked = preferences.blockThirdPartyCookies,
                            onCheckedChange = onBlockThirdPartyCookiesChanged
                        )
                        SettingsSwitchRow(
                            title = "Desktop Site by Default",
                            subtitle = "Request desktop layouts for newly opened tabs",
                            checked = preferences.desktopModeDefault,
                            onCheckedChange = onDesktopModeDefaultChanged
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingsNavRow(
                            icon = Icons.Filled.AdminPanelSettings,
                            title = stringResource(R.string.website_permissions_title),
                            subtitle = "Camera, microphone, location, JavaScript & Android OS access",
                            onClick = onOpenWebsitePermissions,
                            testTagName = "settings_website_permissions_row"
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { showClearDataDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_clear_data_button")
                        ) {
                            Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.clear_browsing_data))
                        }
                    }
                }

                // Notifications
                item {
                    SettingsSectionCard(title = "Notifications") {
                        SettingsNavRow(
                            icon = Icons.Filled.NotificationsActive,
                            title = stringResource(R.string.website_notifications_title),
                            subtitle = if (preferences.websiteNotificationsEnabled) {
                                "Enabled • Sound, vibration, lock screen & per-site rules"
                            } else {
                                "Disabled • Manage notification channels & website rules"
                            },
                            onClick = onOpenNotificationSettings,
                            testTagName = "settings_website_notifications_row"
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingsNavRow(
                            icon = Icons.Filled.Notifications,
                            title = "Aura Notification Center",
                            subtitle = if (unreadNotificationCount > 0) {
                                "$unreadNotificationCount unread website notifications"
                            } else {
                                "View and manage website notification history"
                            },
                            onClick = onOpenNotificationCenter,
                            testTagName = "settings_notification_center_row"
                        )
                    }
                }

                // Downloads
                item {
                    SettingsSectionCard(title = "Downloads") {
                        Text(
                            text = "Download Location",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Internal Storage / ${preferences.downloadSubfolder}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onOpenSystemDownloads,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open Device Downloads")
                        }
                    }
                }

                // About Aura Browser & Developer Info
                item {
                    SettingsSectionCard(title = "About Aura Browser") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            AuraBrandEmblem(size = 54.dp)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${stringResource(R.string.app_name)} v1.0.0",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.app_tagline),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = AuraSecondaryBlue
                                )
                                Text(
                                    text = "Developer: ${stringResource(R.string.developer_name)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.about_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }

    if (showClearDataDialog) {
        ClearBrowsingDataDialog(
            onDismiss = { showClearDataDialog = false },
            onConfirm = { options ->
                showClearDataDialog = false
                onClearBrowsingData(options)
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = AuraSecondaryBlue
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AuraPrimaryBlue
            )
        )
    }
}

@Composable
private fun SettingsNavRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTagName: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTagName)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AuraSecondaryBlue,
                modifier = Modifier.size(22.dp)
            )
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
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}



@Composable
private fun WallpaperOptionCard(
    background: HomeBackground,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("wallpaper_${background.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                width = if (selected) 2.2.dp else 1.dp,
                color = if (selected) AuraSecondaryBlue else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                when (background) {
                    HomeBackground.AURORA_MESH -> Image(
                        painter = painterResource(R.drawable.img_bg_aurora_mesh_1796478196764),
                        contentDescription = background.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    HomeBackground.ORBITAL_HORIZON -> Image(
                        painter = painterResource(R.drawable.img_bg_orbital_horizon_1796478196707),
                        contentDescription = background.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    HomeBackground.MIDNIGHT -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(AuraBackgroundDark)
                    )

                    HomeBackground.OBSIDIAN_GRADIENT -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(listOf(AuraPrimaryBlue, AuraBackgroundDark))
                            )
                    )
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(AuraPrimaryBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
        Text(
            text = background.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) AuraSecondaryBlue else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ClearBrowsingDataDialog(
    onDismiss: () -> Unit,
    onConfirm: (ClearDataOptions) -> Unit
) {
    var clearHistory by remember { mutableStateOf(true) }
    var clearCookies by remember { mutableStateOf(true) }
    var clearCache by remember { mutableStateOf(true) }
    var clearStorage by remember { mutableStateOf(true) }
    var clearClosedTabs by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.clear_browsing_data)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ClearOptionCheckbox("Browsing History (Local & Synced)", clearHistory) { clearHistory = it }
                ClearOptionCheckbox("Cookies & Active Logins", clearCookies) { clearCookies = it }
                ClearOptionCheckbox("Cached Images & Files", clearCache) { clearCache = it }
                ClearOptionCheckbox("Website Storage & Form Data", clearStorage) { clearStorage = it }
                ClearOptionCheckbox("Recently Closed Tabs", clearClosedTabs) { clearClosedTabs = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        ClearDataOptions(
                            clearHistory = clearHistory,
                            clearCookies = clearCookies,
                            clearCache = clearCache,
                            clearSiteStorage = clearStorage,
                            clearClosedTabs = clearClosedTabs
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed)
            ) {
                Text("Clear Data")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ClearOptionCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(6.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}
