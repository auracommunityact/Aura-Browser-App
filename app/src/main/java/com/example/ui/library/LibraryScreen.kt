package com.example.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.database.BookmarkEntity
import com.example.database.ClosedTabEntity
import com.example.database.DownloadEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraBookmarkCard
import com.example.designsystem.VeyraEmptyState
import com.example.designsystem.VeyraHistoryItem
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraPrimaryButton
import com.example.designsystem.VeyraTabCountButton
import com.example.designsystem.VeyraTopBar
import com.example.downloads.DownloadProgressSnapshot
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.navigation.LibrarySection
import com.example.ui.downloads.VeyraDownloadsContent
import com.example.ui.theme.VeyraChromeBlue
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal fun formatHistoryDateGroupHeader(
    timestampMillis: Long,
    nowMillis: Long = System.currentTimeMillis()
): String {
    val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val itemCal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
    val sameYear = nowCal.get(Calendar.YEAR) == itemCal.get(Calendar.YEAR)
    val dayDiff = nowCal.get(Calendar.DAY_OF_YEAR) - itemCal.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> "Today"
        sameYear && dayDiff == 1 -> "Yesterday"
        else -> SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(Date(timestampMillis))
    }
}

internal fun groupHistoryByDate(
    entries: List<HistoryEntity>,
    nowMillis: Long = System.currentTimeMillis()
): List<Pair<String, List<HistoryEntity>>> {
    if (entries.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<HistoryEntity>>()
    entries.sortedByDescending { it.visitedAt }.forEach { entry ->
        val header = formatHistoryDateGroupHeader(entry.visitedAt, nowMillis)
        grouped.getOrPut(header) { mutableListOf() }.add(entry)
    }
    return grouped.entries.map { it.key to it.value }
}

@Composable
fun LibraryScreen(
    initialSection: LibrarySection,
    tabCount: Int,
    history: List<HistoryEntity>,
    bookmarks: List<BookmarkEntity>,
    downloads: List<DownloadEntity>,
    downloadProgress: Map<Long, DownloadProgressSnapshot>,
    highlightedDownloadId: Long? = null,
    onConsumeHighlightedDownload: () -> Unit = {},
    closedTabs: List<ClosedTabEntity>,
    faviconStates: Map<String, FaviconState> = emptyMap(),
    onOpenUrl: (String) -> Unit,
    onDeleteHistory: (HistoryEntity) -> Unit,
    onClearHistory: () -> Unit,
    onAddBookmark: (String, String, String) -> Unit,
    onUpdateBookmark: (Long, String, String, String) -> Unit,
    onDeleteBookmark: (BookmarkEntity) -> Unit,
    onPauseDownload: (Long) -> Unit,
    onResumeDownload: (Long) -> Unit,
    onRetryDownload: (Long) -> Unit,
    onCancelDownload: (DownloadEntity) -> Unit,
    onDeleteDownload: (DownloadEntity) -> Unit,
    onClearCompletedDownloads: () -> Unit,
    onOpenDownload: (DownloadEntity) -> Unit,
    onShareDownload: (DownloadEntity) -> Unit,
    onInstallApkDownload: (DownloadEntity) -> Unit,
    onOpenSystemDownloads: () -> Unit,
    onRestoreClosedTab: (ClosedTabEntity) -> Unit,
    onClearClosedTabs: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    onSaveDownloadToPrivateStorage: ((DownloadEntity) -> Unit)? = null
) {
    BackHandler(onBack = onBack)

    var selectedSection by remember(initialSection) { mutableStateOf(initialSection) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf("All") }
    var editingBookmark by remember { mutableStateOf<BookmarkEntity?>(null) }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }

    val dateFormatter = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    val sections = LibrarySection.entries

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            VeyraTopBar(
                title = when (selectedSection) {
                    LibrarySection.BOOKMARKS -> "Bookmarks"
                    LibrarySection.HISTORY -> "History"
                    LibrarySection.DOWNLOADS -> "Downloads"
                    LibrarySection.CLOSED_TABS -> "Recent tabs"
                },
                onBack = onBack,
                actions = {
                    when (selectedSection) {
                        LibrarySection.HISTORY -> if (history.isNotEmpty()) {
                            VeyraIconButton(
                                icon = Icons.Default.DeleteSweep,
                                contentDescription = "Clear all history",
                                onClick = onClearHistory,
                                testTag = "library_clear_history_button"
                            )
                        }
                        LibrarySection.DOWNLOADS -> {
                            VeyraIconButton(
                                icon = Icons.Default.FolderOpen,
                                contentDescription = "Open device downloads",
                                onClick = onOpenSystemDownloads
                            )
                        }
                        LibrarySection.CLOSED_TABS -> if (closedTabs.isNotEmpty()) {
                            VeyraIconButton(
                                icon = Icons.Default.DeleteSweep,
                                contentDescription = "Clear closed tabs",
                                onClick = onClearClosedTabs
                            )
                        }
                        else -> Unit
                    }
                    VeyraTabCountButton(
                        tabCount = tabCount,
                        onClick = onOpenTabs,
                        contentDescription = "Open tabs",
                        testTag = "library_tabs_button"
                    )
                    VeyraIconButton(
                        icon = Icons.Default.Home,
                        contentDescription = "Home screen",
                        onClick = onOpenHome,
                        testTag = "library_home_button"
                    )
                }
            )
        },
        floatingActionButton = {
            if (selectedSection == LibrarySection.BOOKMARKS) {
                FloatingActionButton(
                    onClick = { showAddBookmarkDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("library_add_bookmark_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add bookmark")
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter)
            ) {
                ScrollableTabRow(
                    selectedTabIndex = sections.indexOf(selectedSection),
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                    edgePadding = 12.dp
                ) {
                    sections.forEach { sec ->
                        Tab(
                            selected = sec == selectedSection,
                            onClick = {
                                selectedSection = sec
                                searchQuery = ""
                            },
                            text = {
                                Text(
                                    text = when (sec) {
                                        LibrarySection.BOOKMARKS -> "Bookmarks"
                                        LibrarySection.HISTORY -> "History"
                                        LibrarySection.DOWNLOADS -> "Downloads"
                                        LibrarySection.CLOSED_TABS -> "Recent tabs"
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        )
                    }
                }

                // Search bar for Bookmarks & History
                if (selectedSection == LibrarySection.BOOKMARKS || selectedSection == LibrarySection.HISTORY) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                                }
                            }
                        } else {
                            null
                        },
                        placeholder = {
                            Text(
                                if (selectedSection == LibrarySection.BOOKMARKS) "Search bookmarks…" else "Search history…"
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }

                when (selectedSection) {
                    LibrarySection.BOOKMARKS -> {
                        val folders = remember(bookmarks) {
                            listOf("All") + bookmarks.map { it.folder.ifBlank { "General" } }.distinct().sorted()
                        }
                        if (folders.size > 1) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                items(folders) { folder ->
                                    FilterChip(
                                        selected = selectedFolder == folder,
                                        onClick = { selectedFolder = folder },
                                        label = { Text(folder) }
                                    )
                                }
                            }
                        }

                        val filtered = remember(bookmarks, searchQuery, selectedFolder) {
                            bookmarks.filter { bm ->
                                val folderMatch = selectedFolder == "All" || bm.folder.equals(selectedFolder, ignoreCase = true)
                                val queryMatch = searchQuery.isBlank() ||
                                    bm.title.contains(searchQuery, ignoreCase = true) ||
                                    bm.url.contains(searchQuery, ignoreCase = true)
                                folderMatch && queryMatch
                            }
                        }

                        if (filtered.isEmpty()) {
                            VeyraEmptyState(
                                icon = Icons.Default.Bookmark,
                                title = "No Bookmarks Yet",
                                message = "Save favorite websites while browsing or tap + to add one manually.",
                                actionLabel = "Add Bookmark",
                                onAction = { showAddBookmarkDialog = true }
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(filtered, key = { it.id }) { bm ->
                                    val domainKey = FaviconDomainKey.normalize(bm.url)
                                    VeyraBookmarkCard(
                                        title = bm.title,
                                        url = bm.url,
                                        folder = bm.folder.ifBlank { "General" },
                                        onOpen = { onOpenUrl(bm.url) },
                                        onEdit = { editingBookmark = bm },
                                        onDelete = { onDeleteBookmark(bm) },
                                        faviconState = domainKey?.let { faviconStates[it] },
                                        fallbackIconUrl = bm.faviconUrl
                                    )
                                }
                            }
                        }
                    }

                    LibrarySection.HISTORY -> {
                        val filtered = remember(history, searchQuery) {
                            history.filter { item ->
                                searchQuery.isBlank() ||
                                    item.title.contains(searchQuery, ignoreCase = true) ||
                                    item.url.contains(searchQuery, ignoreCase = true)
                            }
                        }
                        val groupedHistory = remember(filtered) {
                            groupHistoryByDate(filtered)
                        }
                        val timeOnlyFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

                        if (filtered.isEmpty()) {
                            VeyraEmptyState(
                                icon = Icons.Default.History,
                                title = "No history yet",
                                message = "Pages you visit in Veyra appear here grouped by date."
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.testTag("history_grouped_list")
                            ) {
                                // Prominent Chrome-style "Clear browsing data..." header action
                                item(key = "clear_browsing_data_header") {
                                    Surface(
                                        onClick = onClearHistory,
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("history_clear_browsing_data_button")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteSweep,
                                                contentDescription = null,
                                                tint = VeyraChromeBlue,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Text(
                                                text = "Clear browsing data…",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = VeyraChromeBlue
                                            )
                                        }
                                    }
                                }

                                groupedHistory.forEach { (dateHeader, dayEntries) ->
                                    item(key = "date_header_$dateHeader") {
                                        Text(
                                            text = dateHeader,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .padding(top = 10.dp, bottom = 2.dp, start = 4.dp)
                                                .testTag("history_date_header_$dateHeader")
                                        )
                                    }
                                    items(dayEntries, key = { it.id }) { entry ->
                                        val domainKey = FaviconDomainKey.normalize(entry.url)
                                        VeyraHistoryItem(
                                            title = entry.title,
                                            url = entry.url,
                                            formattedDate = timeOnlyFormatter.format(Date(entry.visitedAt)),
                                            onOpen = { onOpenUrl(entry.url) },
                                            onDelete = { onDeleteHistory(entry) },
                                            faviconState = domainKey?.let { faviconStates[it] },
                                            fallbackIconUrl = entry.faviconUrl
                                        )
                                    }
                                }
                            }
                        }
                    }

                    LibrarySection.DOWNLOADS -> {
                        VeyraDownloadsContent(
                            downloads = downloads,
                            liveProgress = downloadProgress,
                            highlightedDownloadId = highlightedDownloadId,
                            onConsumeHighlightedDownload = onConsumeHighlightedDownload,
                            onPause = onPauseDownload,
                            onResume = onResumeDownload,
                            onRetry = onRetryDownload,
                            onCancel = onCancelDownload,
                            onDelete = onDeleteDownload,
                            onClearCompleted = onClearCompletedDownloads,
                            onOpen = onOpenDownload,
                            onShare = onShareDownload,
                            onInstallApk = onInstallApkDownload,
                            onOpenSystemDownloads = onOpenSystemDownloads,
                            onSaveToPrivateStorage = onSaveDownloadToPrivateStorage
                        )
                    }

                    LibrarySection.CLOSED_TABS -> {
                        if (closedTabs.isEmpty()) {
                            VeyraEmptyState(
                                icon = Icons.Default.Restore,
                                title = "No Recently Closed Tabs",
                                message = "Tabs you close in Standard mode can be restored here with one tap."
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(closedTabs, key = { it.id }) { closed ->
                                    Surface(
                                        onClick = { onRestoreClosedTab(closed) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Restore,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = closed.title.ifBlank { closed.url },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = closed.url,
                                                    style = MaterialTheme.typography.bodySmall,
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
                }
            }
        }
    }

    if (showAddBookmarkDialog) {
        BookmarkEditorDialog(
            dialogTitle = "Add Bookmark",
            initialTitle = "",
            initialUrl = "",
            initialFolder = "General",
            onDismiss = { showAddBookmarkDialog = false },
            onSave = { title, url, folder ->
                onAddBookmark(title, url, folder)
                showAddBookmarkDialog = false
            }
        )
    }

    editingBookmark?.let { bm ->
        BookmarkEditorDialog(
            dialogTitle = "Edit Bookmark",
            initialTitle = bm.title,
            initialUrl = bm.url,
            initialFolder = bm.folder.ifBlank { "General" },
            onDismiss = { editingBookmark = null },
            onSave = { title, url, folder ->
                onUpdateBookmark(bm.id, title, url, folder)
                editingBookmark = null
            }
        )
    }
}

@Composable
private fun BookmarkEditorDialog(
    dialogTitle: String,
    initialTitle: String,
    initialUrl: String,
    initialFolder: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }
    var folder by remember { mutableStateOf(initialFolder) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle, style = MaterialTheme.typography.titleLarge) },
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
                    label = { Text("URL") },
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
            VeyraPrimaryButton(
                text = "Save",
                onClick = {
                    if (url.isNotBlank()) {
                        onSave(title.ifBlank { url }, url.trim(), folder.ifBlank { "General" })
                    }
                }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
