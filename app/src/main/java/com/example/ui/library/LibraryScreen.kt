package com.example.ui.library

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.database.BookmarkEntity
import com.example.database.ClosedTabEntity
import com.example.database.DownloadEntity
import com.example.database.HistoryEntity
import com.example.navigation.LibrarySection
import com.example.search.SearchUrlResolver
import com.example.ui.components.SiteFaviconAvatar
import com.example.ui.theme.AuraDangerRed
import com.example.ui.theme.AuraPrimaryBlue
import com.example.ui.theme.AuraSecondaryBlue
import com.example.ui.theme.AuraSecureGreen
import com.example.ui.theme.AuraWarningAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(
    initialSection: LibrarySection,
    history: List<HistoryEntity>,
    bookmarks: List<BookmarkEntity>,
    downloads: List<DownloadEntity>,
    closedTabs: List<ClosedTabEntity>,
    onOpenUrl: (String) -> Unit,
    onDeleteHistory: (HistoryEntity) -> Unit,
    onClearHistory: () -> Unit,
    onAddBookmark: (String, String, String) -> Unit,
    onDeleteBookmark: (BookmarkEntity) -> Unit,
    onRefreshDownloads: () -> Unit,
    onOpenSystemDownloads: () -> Unit,
    onDeleteDownload: (DownloadEntity) -> Unit,
    onRestoreClosedTab: (ClosedTabEntity) -> Unit,
    onClearClosedTabs: () -> Unit,
    onBack: () -> Unit
) {
    var selectedSection by remember(initialSection) { mutableStateOf(initialSection) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("library_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back_desc)
                    )
                }
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                when (selectedSection) {
                    LibrarySection.HISTORY -> {
                        if (history.isNotEmpty()) {
                            IconButton(
                                onClick = onClearHistory,
                                modifier = Modifier.testTag("library_clear_history_button")
                            ) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear history")
                            }
                        }
                    }

                    LibrarySection.BOOKMARKS -> {
                        IconButton(
                            onClick = { showAddBookmarkDialog = true },
                            modifier = Modifier.testTag("library_add_bookmark_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add bookmark", tint = AuraSecondaryBlue)
                        }
                    }

                    LibrarySection.DOWNLOADS -> {
                        IconButton(onClick = onRefreshDownloads) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh downloads")
                        }
                        IconButton(
                            onClick = onOpenSystemDownloads,
                            modifier = Modifier.testTag("library_open_downloads_folder")
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = "Open Downloads folder", tint = AuraSecondaryBlue)
                        }
                    }

                    LibrarySection.CLOSED_TABS -> {
                        if (closedTabs.isNotEmpty()) {
                            IconButton(onClick = onClearClosedTabs) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear closed tabs")
                            }
                        }
                    }
                }
            }
        }

        // Section Tabs
        ScrollableTabRow(
            selectedTabIndex = LibrarySection.entries.indexOf(selectedSection),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = AuraSecondaryBlue,
            edgePadding = 12.dp
        ) {
            LibrarySection.entries.forEach { section ->
                Tab(
                    selected = selectedSection == section,
                    onClick = {
                        selectedSection = section
                        if (section == LibrarySection.DOWNLOADS) onRefreshDownloads()
                    },
                    text = {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.labelLarge
                        )
                    },
                    modifier = Modifier.testTag("library_tab_${section.name.lowercase()}")
                )
            }
        }

        // Search Bar for History / Bookmarks
        if (selectedSection == LibrarySection.HISTORY || selectedSection == LibrarySection.BOOKMARKS) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Filter ${selectedSection.title.lowercase()}...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("library_search_input")
            )
        }

        // Content List
        when (selectedSection) {
            LibrarySection.HISTORY -> {
                val filtered = remember(history, searchQuery) {
                    if (searchQuery.isBlank()) history
                    else history.filter {
                        it.title.contains(searchQuery, true) || it.url.contains(searchQuery, true)
                    }
                }
                if (filtered.isEmpty()) {
                    EmptyLibraryState(
                        icon = Icons.Filled.History,
                        title = "No Browsing History",
                        subtitle = "Websites visited in normal mode appear here and sync with your account."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { entry ->
                            LibraryItemRow(
                                url = entry.url,
                                title = entry.title,
                                subtitle = "${SearchUrlResolver.extractHost(entry.url)} • ${formatTime(entry.visitedAt)}",
                                onClick = { onOpenUrl(entry.url) },
                                onDelete = { onDeleteHistory(entry) }
                            )
                        }
                    }
                }
            }

            LibrarySection.BOOKMARKS -> {
                val filtered = remember(bookmarks, searchQuery) {
                    if (searchQuery.isBlank()) bookmarks
                    else bookmarks.filter {
                        it.title.contains(searchQuery, true) ||
                            it.url.contains(searchQuery, true) ||
                            it.folder.contains(searchQuery, true)
                    }
                }
                if (filtered.isEmpty()) {
                    EmptyLibraryState(
                        icon = Icons.Filled.Bookmark,
                        title = "No Bookmarks Yet",
                        subtitle = "Tap the star icon in the browser toolbar or press + above to save your favorite sites."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { bm ->
                            LibraryItemRow(
                                url = bm.url,
                                title = bm.title,
                                subtitle = "${bm.folder} • ${SearchUrlResolver.extractHost(bm.url)}",
                                onClick = { onOpenUrl(bm.url) },
                                onDelete = { onDeleteBookmark(bm) }
                            )
                        }
                    }
                }
            }

            LibrarySection.DOWNLOADS -> {
                if (downloads.isEmpty()) {
                    EmptyLibraryState(
                        icon = Icons.Filled.Download,
                        title = "No Downloads Yet",
                        subtitle = "Files downloaded via Aura Browser are managed securely through Android DownloadManager."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(downloads, key = { it.id }) { item ->
                            DownloadRow(
                                item = item,
                                onOpenFolder = onOpenSystemDownloads,
                                onDelete = { onDeleteDownload(item) }
                            )
                        }
                    }
                }
            }

            LibrarySection.CLOSED_TABS -> {
                if (closedTabs.isEmpty()) {
                    EmptyLibraryState(
                        icon = Icons.Filled.Restore,
                        title = "No Recently Closed Tabs",
                        subtitle = "Closed normal-mode tabs appear here so you can reopen them in one tap."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(closedTabs, key = { it.id }) { tab ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onRestoreClosedTab(tab) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    SiteFaviconAvatar(url = tab.url, title = tab.title, size = 38.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tab.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${SearchUrlResolver.extractHost(tab.url)} • ${formatTime(tab.closedAt)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.Restore,
                                        contentDescription = "Restore tab",
                                        tint = AuraSecondaryBlue
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddBookmarkDialog) {
        AddBookmarkDialog(
            onDismiss = { showAddBookmarkDialog = false },
            onSave = { title, url, folder ->
                showAddBookmarkDialog = false
                onAddBookmark(title, url, folder)
            }
        )
    }
}

@Composable
private fun LibraryItemRow(
    url: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SiteFaviconAvatar(url = url, title = title, size = 38.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Delete item",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadEntity,
    onOpenFolder: () -> Unit,
    onDelete: () -> Unit
) {
    val badgeColor = when (item.status) {
        "COMPLETED" -> AuraSecureGreen
        "FAILED" -> AuraDangerRed
        else -> AuraWarningAmber
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenFolder)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Download,
                contentDescription = null,
                tint = AuraSecondaryBlue,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = item.status,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = badgeColor
                    )
                    Text(
                        text = formatTime(item.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Delete download",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AuraSecondaryBlue,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AddBookmarkDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("General") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Add Bookmark") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Website URL") },
                    placeholder = { Text("https://example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    label = { Text("Folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        onSave(title.ifBlank { url }, url, folder.ifBlank { "General" })
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AuraPrimaryBlue)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun formatTime(timestamp: Long): String {
    val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    return formatter.format(Date(timestamp))
}
