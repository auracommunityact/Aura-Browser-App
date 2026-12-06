package com.example.ui.home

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.database.BookmarkEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraBottomNavItem
import com.example.designsystem.VeyraBottomNavigation
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraLogoMark
import com.example.designsystem.VeyraPrimaryButton
import com.example.designsystem.VeyraSearchBar
import com.example.navigation.LibrarySection
import com.example.search.SearchEngineType
import com.example.search.SearchUrlResolver
import com.example.settings.BrowserPreferences
import com.example.settings.HomeShortcut
import com.example.settings.HomeWallpaper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    preferences: BrowserPreferences,
    isPrivate: Boolean,
    tabCount: Int,
    recentHistory: List<HistoryEntity>,
    bookmarks: List<BookmarkEntity>,
    unreadNotificationCount: Int,
    isSearchSubmitting: Boolean = false,
    searchError: String? = null,
    accountTitle: String? = null,
    accountInitials: String? = null,
    onClearSearchError: () -> Unit = {},
    onSearchEngineSelected: (SearchEngineType) -> Unit = {},
    onOpenAccount: () -> Unit = {},
    onSearchSubmit: (String) -> Boolean,
    onVoiceSearchClick: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onOpenTabs: () -> Unit,
    onOpenLibrary: (LibrarySection) -> Unit,
    onOpenNotificationCenter: () -> Unit,
    onOpenWebsitePermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddCustomShortcut: (String, String) -> Unit,
    onRemoveCustomShortcut: (HomeShortcut) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isMenuOpen by remember { mutableStateOf(false) }
    var isAddShortcutOpen by remember { mutableStateOf(false) }
    var isSearchEnginePickerOpen by remember { mutableStateOf(false) }
    var editShortcutsMode by remember { mutableStateOf(false) }

    val bgBrush = when {
        isPrivate -> Brush.verticalGradient(
            listOf(
                MaterialTheme.colorScheme.background,
                MaterialTheme.colorScheme.surfaceContainerLow,
                MaterialTheme.colorScheme.background
            )
        )
        preferences.homeWallpaper == HomeWallpaper.DEEP_OCEAN -> Brush.verticalGradient(
            listOf(
                MaterialTheme.colorScheme.background,
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                MaterialTheme.colorScheme.background
            )
        )
        preferences.homeWallpaper == HomeWallpaper.MIDNIGHT_GRID -> Brush.verticalGradient(
            listOf(
                MaterialTheme.colorScheme.background,
                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f),
                MaterialTheme.colorScheme.background
            )
        )
        else -> Brush.verticalGradient(
            listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background)
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            VeyraBottomNavigation(
                selected = VeyraBottomNavItem.HOME,
                tabCount = tabCount,
                onSelect = { item ->
                    when (item) {
                        VeyraBottomNavItem.HOME -> Unit
                        VeyraBottomNavItem.BOOKMARKS -> onOpenLibrary(LibrarySection.BOOKMARKS)
                        VeyraBottomNavItem.TABS -> onOpenTabs()
                        VeyraBottomNavItem.DOWNLOADS -> onOpenLibrary(LibrarySection.DOWNLOADS)
                        VeyraBottomNavItem.MENU -> isMenuOpen = true
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .padding(innerPadding)
                .statusBarsPadding()
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Top action strip
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isPrivate) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Shield,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Private Browsing",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    Text(
                                        text = if (preferences.trackingProtectionEnabled) {
                                            "Protection Active"
                                        } else {
                                            "Standard Mode"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VeyraIconButton(
                                icon = Icons.Default.Add,
                                contentDescription = "Open new tab",
                                onClick = { onNewTab(isPrivate) },
                                testTag = "home_new_tab_button"
                            )
                            VeyraIconButton(
                                icon = Icons.Default.Shield,
                                contentDescription = "Open Private tab",
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = { onNewTab(true) },
                                testTag = "home_private_tab_button"
                            )
                            if (!accountInitials.isNullOrBlank()) {
                                Surface(
                                    onClick = onOpenAccount,
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .padding(horizontal = 4.dp)
                                        .size(36.dp)
                                        .testTag("home_account_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = accountInitials,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            } else {
                                VeyraIconButton(
                                    icon = Icons.Default.AccountCircle,
                                    contentDescription = stringResource(R.string.account_desc),
                                    onClick = onOpenAccount,
                                    testTag = "home_account_button"
                                )
                            }
                            VeyraIconButton(
                                icon = Icons.Default.Settings,
                                contentDescription = stringResource(R.string.settings_desc),
                                onClick = onOpenSettings,
                                testTag = "home_settings_button"
                            )
                        }
                    }
                }

                // VEYRA Brand Header + Search Bar
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        VeyraLogoMark(size = 64.dp, cornerRadius = 18.dp)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = if (isPrivate) "VEYRA Private" else stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (isPrivate) {
                                "History and new bookmarks are not saved on this device."
                            } else {
                                stringResource(R.string.app_tagline)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(Modifier.height(20.dp))

                        VeyraSearchBar(
                            query = searchQuery,
                            onQueryChange = {
                                searchQuery = it
                                if (searchError != null) onClearSearchError()
                            },
                            onSubmit = {
                                focusManager.clearFocus()
                                val submitted = onSearchSubmit(searchQuery)
                                if (submitted) {
                                    searchQuery = ""
                                }
                            },
                            onVoiceSearch = onVoiceSearchClick,
                            placeholder = if (isPrivate) {
                                stringResource(R.string.incognito_search_placeholder)
                            } else {
                                "Search ${preferences.searchEngine.displayName} or enter URL"
                            },
                            isPrivate = isPrivate,
                            isSubmitting = isSearchSubmitting
                        )

                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { isSearchEnginePickerOpen = true },
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.testTag("home_search_engine_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Engine: ${preferences.searchEngine.displayName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ExpandMore,
                                        contentDescription = "Change search engine",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            if (searchQuery.isNotEmpty()) {
                                TextButton(
                                    onClick = onVoiceSearchClick,
                                    modifier = Modifier.testTag("home_voice_search_secondary")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Mic,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Voice", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        if (!searchError.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = searchError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Start,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp)
                                    .testTag("home_search_error")
                            )
                        }
                    }
                }

                // Honest Private Mode notice when active
                if (isPrivate) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "About Private Browsing",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = stringResource(R.string.private_mode_honest_notice),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Customizable Website Shortcuts
                if (preferences.showShortcutsOnHome) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Shortcuts",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (preferences.customShortcuts.isNotEmpty()) {
                                        TextButton(onClick = { editShortcutsMode = !editShortcutsMode }) {
                                            Text(
                                                text = if (editShortcutsMode) "Done" else "Edit",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = { isAddShortcutOpen = true },
                                        modifier = Modifier.testTag("home_add_shortcut_button")
                                    ) {
                                        Text(
                                            text = "+ Add",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }

                            val rows = preferences.customShortcuts.chunked(3)
                            if (rows.isEmpty()) {
                                Surface(
                                    onClick = { isAddShortcutOpen = true },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Add your favorite websites for one-tap access",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    rows.forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            rowItems.forEach { shortcut ->
                                                ShortcutTile(
                                                    shortcut = shortcut,
                                                    editMode = editShortcutsMode,
                                                    onClick = { onOpenUrl(shortcut.url) },
                                                    onRemove = { onRemoveCustomShortcut(shortcut) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            repeat(3 - rowItems.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Recently Visited Websites (Normal mode only)
                if (!isPrivate && recentHistory.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recently Visited",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                TextButton(onClick = { onOpenLibrary(LibrarySection.HISTORY) }) {
                                    Text("See all", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(recentHistory.take(8), key = { it.id }) { item ->
                                    Surface(
                                        onClick = { onOpenUrl(item.url) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.width(156.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Language,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = item.title.ifBlank { SearchUrlResolver.extractHost(item.url) },
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = SearchUrlResolver.extractHost(item.url),
                                                style = MaterialTheme.typography.labelSmall,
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

                // Bookmarks Quick Access
                if (preferences.showBookmarksOnHome && bookmarks.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Bookmarks",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                TextButton(onClick = { onOpenLibrary(LibrarySection.BOOKMARKS) }) {
                                    Text("Manage", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(bookmarks.take(8), key = { it.id }) { bookmark ->
                                    Surface(
                                        onClick = { onOpenUrl(bookmark.url) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Bookmark,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = bookmark.title.ifBlank { SearchUrlResolver.extractHost(bookmark.url) },
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.widthIn(max = 140.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Browsing Overview Card (real live counts)
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            BrowsingStatColumn(
                                value = tabCount.toString(),
                                label = "Open Tabs",
                                onClick = onOpenTabs
                            )
                            BrowsingStatColumn(
                                value = bookmarks.size.toString(),
                                label = "Bookmarks",
                                onClick = { onOpenLibrary(LibrarySection.BOOKMARKS) }
                            )
                            BrowsingStatColumn(
                                value = recentHistory.size.toString(),
                                label = "Recent Sites",
                                onClick = { onOpenLibrary(LibrarySection.HISTORY) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Add Custom Shortcut Dialog
    if (isAddShortcutOpen) {
        var titleInput by remember { mutableStateOf("") }
        var urlInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { isAddShortcutOpen = false },
            title = { Text("Add Website Shortcut", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Name") },
                        placeholder = { Text("e.g. Mozilla") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Website URL") },
                        placeholder = { Text("https://mozilla.org") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                VeyraPrimaryButton(
                    text = "Save",
                    onClick = {
                        if (urlInput.isNotBlank()) {
                            onAddCustomShortcut(
                                titleInput.ifBlank { SearchUrlResolver.extractHost(urlInput) },
                                urlInput
                            )
                            isAddShortcutOpen = false
                        }
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { isAddShortcutOpen = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Browser Menu Sheet
    if (isMenuOpen) {
        ModalBottomSheet(
            onDismissRequest = { isMenuOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "VEYRA Menu",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                HomeMenuRow(Icons.Default.Tab, "New Tab") {
                    isMenuOpen = false
                    onNewTab(false)
                }
                HomeMenuRow(Icons.Default.Shield, "New Private Tab") {
                    isMenuOpen = false
                    onNewTab(true)
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                HomeMenuRow(Icons.Default.History, "Browsing History") {
                    isMenuOpen = false
                    onOpenLibrary(LibrarySection.HISTORY)
                }
                HomeMenuRow(Icons.Default.Bookmark, "Bookmarks") {
                    isMenuOpen = false
                    onOpenLibrary(LibrarySection.BOOKMARKS)
                }
                HomeMenuRow(Icons.Default.Download, "Downloads") {
                    isMenuOpen = false
                    onOpenLibrary(LibrarySection.DOWNLOADS)
                }
                HomeMenuRow(
                    Icons.Default.Notifications,
                    if (unreadNotificationCount > 0) "Notifications ($unreadNotificationCount)" else "Notifications"
                ) {
                    isMenuOpen = false
                    onOpenNotificationCenter()
                }
                HomeMenuRow(Icons.Default.Security, "Website Permissions") {
                    isMenuOpen = false
                    onOpenWebsitePermissions()
                }
                HomeMenuRow(
                    Icons.Default.AccountCircle,
                    if (!accountTitle.isNullOrBlank()) "Account ($accountTitle)" else "Sign In / VEYRA Account"
                ) {
                    isMenuOpen = false
                    onOpenAccount()
                }
                HomeMenuRow(Icons.Default.Settings, "Settings") {
                    isMenuOpen = false
                    onOpenSettings()
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Quick Search Engine Picker Dialog
    if (isSearchEnginePickerOpen) {
        AlertDialog(
            onDismissRequest = { isSearchEnginePickerOpen = false },
            title = { Text("Choose Search Engine", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    SearchEngineType.entries.forEach { engine ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSearchEngineSelected(engine)
                                    isSearchEnginePickerOpen = false
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                                .testTag("search_engine_option_${engine.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = engine == preferences.searchEngine,
                                onClick = {
                                    onSearchEngineSelected(engine)
                                    isSearchEnginePickerOpen = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = engine.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = engine.config.authority,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { isSearchEnginePickerOpen = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun ShortcutTile(
    shortcut: HomeShortcut,
    editMode: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = { if (!editMode) onClick() },
        modifier = modifier.height(92.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = shortcut.badge,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = shortcut.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            if (editMode) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove ${shortcut.title}",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowsingStatColumn(
    value: String,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HomeMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
