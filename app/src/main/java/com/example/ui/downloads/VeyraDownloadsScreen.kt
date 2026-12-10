package com.example.ui.downloads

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.database.DownloadEntity
import com.example.designsystem.VeyraEmptyState
import com.example.downloads.DownloadFileCategory
import com.example.downloads.DownloadFormatter
import com.example.downloads.DownloadProgressSnapshot
import com.example.downloads.DownloadSectionFilter
import com.example.downloads.DownloadSortOption
import com.example.downloads.DownloadStatus
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VeyraDownloadsContent(
    downloads: List<DownloadEntity>,
    liveProgress: Map<Long, DownloadProgressSnapshot>,
    highlightedDownloadId: Long? = null,
    onConsumeHighlightedDownload: () -> Unit = {},
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onRetry: (Long) -> Unit,
    onCancel: (DownloadEntity) -> Unit,
    onDelete: (DownloadEntity) -> Unit,
    onClearCompleted: () -> Unit,
    onOpen: (DownloadEntity) -> Unit,
    onShare: (DownloadEntity) -> Unit,
    onInstallApk: (DownloadEntity) -> Unit,
    onOpenSystemDownloads: () -> Unit,
    onSaveToPrivateStorage: ((DownloadEntity) -> Unit)? = null
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedSection by remember { mutableStateOf(DownloadSectionFilter.ALL) }
    var selectedCategory by remember { mutableStateOf(DownloadFileCategory.ALL) }
    var selectedSort by remember { mutableStateOf(DownloadSortOption.DATE_NEWEST) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedDetailsItem by remember { mutableStateOf<DownloadEntity?>(null) }

    // Open details modal automatically when user taps a download notification
    LaunchedEffect(highlightedDownloadId, downloads) {
        if (highlightedDownloadId != null && highlightedDownloadId > 0L) {
            val match = downloads.firstOrNull { it.id == highlightedDownloadId }
            if (match != null) {
                selectedDetailsItem = match
                onConsumeHighlightedDownload()
            }
        }
    }

    val effectiveStatus: (DownloadEntity) -> String = { item ->
        liveProgress[item.id]?.status ?: item.status
    }

    val activeCount = downloads.count {
        val st = effectiveStatus(it)
        DownloadStatus.isActive(st) || DownloadStatus.isPaused(st)
    }
    val queuedItems = remember(downloads, liveProgress) {
        downloads.filter { DownloadStatus.isQueued(effectiveStatus(it)) }
            .sortedBy { it.queueOrder }
    }
    val queuedPositions = remember(queuedItems) {
        queuedItems.mapIndexed { idx, entity -> entity.id to (idx + 1) }.toMap()
    }
    val completedCount = downloads.count { DownloadStatus.isCompleted(effectiveStatus(it)) }
    val failedCount = downloads.count {
        val st = effectiveStatus(it)
        DownloadStatus.isFailed(st) || DownloadStatus.isCancelled(st)
    }

    val filteredDownloads = remember(downloads, liveProgress, searchQuery, selectedSection, selectedCategory, selectedSort) {
        downloads.filter { item ->
            val st = liveProgress[item.id]?.status ?: item.status
            val sectionMatches = when (selectedSection) {
                DownloadSectionFilter.ALL -> true
                DownloadSectionFilter.ACTIVE -> DownloadStatus.isActive(st) || DownloadStatus.isPaused(st)
                DownloadSectionFilter.QUEUED -> DownloadStatus.isQueued(st)
                DownloadSectionFilter.COMPLETED -> DownloadStatus.isCompleted(st)
                DownloadSectionFilter.FAILED -> DownloadStatus.isFailed(st) || DownloadStatus.isCancelled(st)
            }
            val categoryMatches = selectedCategory == DownloadFileCategory.ALL ||
                DownloadFileCategory.classify(item.fileName, item.mimeType) == selectedCategory
            val queryMatches = searchQuery.isBlank() ||
                item.fileName.contains(searchQuery, ignoreCase = true) ||
                item.sourceHost.contains(searchQuery, ignoreCase = true) ||
                item.url.contains(searchQuery, ignoreCase = true)
            sectionMatches && categoryMatches && queryMatches
        }.let { list ->
            when (selectedSort) {
                DownloadSortOption.DATE_NEWEST -> list.sortedByDescending { it.createdAt }
                DownloadSortOption.DATE_OLDEST -> list.sortedBy { it.createdAt }
                DownloadSortOption.SIZE_LARGEST -> list.sortedByDescending {
                    val live = liveProgress[it.id]
                    maxOf(live?.totalBytes ?: it.totalBytes, live?.downloadedBytes ?: it.downloadedBytes)
                }
                DownloadSortOption.SIZE_SMALLEST -> list.sortedBy {
                    val live = liveProgress[it.id]
                    maxOf(live?.totalBytes ?: it.totalBytes, live?.downloadedBytes ?: it.downloadedBytes)
                }
                DownloadSortOption.NAME_ASC -> list.sortedBy { it.fileName.lowercase(Locale.US) }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Search + Sort & Clear bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear download search")
                        }
                    }
                } else {
                    null
                },
                placeholder = {
                    Text(
                        text = stringResource(R.string.downloads_search_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("downloads_search_input")
            )

            Box {
                IconButton(
                    onClick = { showSortMenu = true },
                    modifier = Modifier.testTag("downloads_sort_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Sort,
                        contentDescription = "Sort downloads",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false }
                ) {
                    DownloadSortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (option == selectedSort) "• ${option.label}" else option.label,
                                    fontWeight = if (option == selectedSort) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                selectedSort = option
                                showSortMenu = false
                            }
                        )
                    }
                }
            }

            if (completedCount > 0) {
                IconButton(
                    onClick = onClearCompleted,
                    modifier = Modifier.testTag("downloads_clear_completed_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = stringResource(R.string.downloads_clear_completed),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Section filter tabs: All, Active, Queued, Completed, Failed
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(DownloadSectionFilter.entries) { section ->
                val count = when (section) {
                    DownloadSectionFilter.ALL -> downloads.size
                    DownloadSectionFilter.ACTIVE -> activeCount
                    DownloadSectionFilter.QUEUED -> queuedItems.size
                    DownloadSectionFilter.COMPLETED -> completedCount
                    DownloadSectionFilter.FAILED -> failedCount
                }
                FilterChip(
                    selected = selectedSection == section,
                    onClick = { selectedSection = section },
                    label = {
                        Text(
                            text = if (count > 0) "${section.label} ($count)" else section.label,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    modifier = Modifier.testTag("downloads_section_${section.name.lowercase(Locale.US)}")
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // File-type filter chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(DownloadFileCategory.entries) { category ->
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category },
                    label = { Text(category.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (filteredDownloads.isEmpty()) {
            VeyraEmptyState(
                icon = Icons.Default.Download,
                title = if (downloads.isEmpty()) {
                    stringResource(R.string.downloads_empty_title)
                } else {
                    "No Matching Downloads"
                },
                message = if (downloads.isEmpty()) {
                    stringResource(R.string.downloads_empty_message)
                } else {
                    "Try switching sections or clearing your search and file-type filters."
                },
                actionLabel = if (downloads.isEmpty()) "Open Device Downloads" else "Reset Filters",
                onAction = {
                    if (downloads.isEmpty()) {
                        onOpenSystemDownloads()
                    } else {
                        searchQuery = ""
                        selectedSection = DownloadSectionFilter.ALL
                        selectedCategory = DownloadFileCategory.ALL
                    }
                }
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredDownloads, key = { it.id }) { item ->
                    val snapshot = liveProgress[item.id]
                    AdvancedDownloadCard(
                        item = item,
                        snapshot = snapshot,
                        queuePosition = queuedPositions[item.id],
                        onTapDetails = { selectedDetailsItem = item },
                        onPause = { onPause(item.id) },
                        onResume = { onResume(item.id) },
                        onRetry = { onRetry(item.id) },
                        onCancel = { onCancel(item) },
                        onDelete = { onDelete(item) },
                        onOpen = { onOpen(item) },
                        onShare = { onShare(item) },
                        onInstallApk = { onInstallApk(item) },
                        onSaveToPrivateStorage = onSaveToPrivateStorage?.let { cb -> { cb(item) } }
                    )
                }
            }
        }
    }

    selectedDetailsItem?.let { current ->
        val latestEntity = downloads.firstOrNull { it.id == current.id } ?: current
        DownloadDetailsDialog(
            item = latestEntity,
            liveSnapshot = liveProgress[latestEntity.id],
            onPause = { onPause(latestEntity.id) },
            onResume = { onResume(latestEntity.id) },
            onRetry = { onRetry(latestEntity.id) },
            onCancel = { onCancel(latestEntity) },
            onOpen = { onOpen(latestEntity) },
            onShare = { onShare(latestEntity) },
            onInstallApk = { onInstallApk(latestEntity) },
            onDelete = { onDelete(latestEntity) },
            onDismiss = { selectedDetailsItem = null }
        )
    }
}

@Composable
private fun AdvancedDownloadCard(
    item: DownloadEntity,
    snapshot: DownloadProgressSnapshot?,
    queuePosition: Int?,
    onTapDetails: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onInstallApk: () -> Unit,
    onSaveToPrivateStorage: (() -> Unit)? = null
) {
    val status = snapshot?.status ?: item.status
    val downloaded = snapshot?.downloadedBytes ?: item.downloadedBytes
    val total = snapshot?.totalBytes ?: item.totalBytes
    val pct = snapshot?.progressPercent ?: item.progressPercent
    val speed = snapshot?.speedBytesPerSec ?: item.speedBytesPerSec
    val eta = snapshot?.etaSeconds ?: item.etaSeconds
    val segments = snapshot?.segmentsCount ?: item.segmentsCount
    val errorMsg = snapshot?.errorMessage?.takeIf { it.isNotBlank() } ?: item.errorMessage.orEmpty()

    val isActive = DownloadStatus.isActive(status)
    val isPaused = DownloadStatus.isPaused(status)
    val isQueued = DownloadStatus.isQueued(status)
    val isCompleted = DownloadStatus.isCompleted(status)
    val isFailed = DownloadStatus.isFailed(status) || DownloadStatus.isCancelled(status)
    val isPackage = DownloadFileCategory.isInstallablePackage(item.fileName, item.mimeType)
    val category = DownloadFileCategory.classify(item.fileName, item.mimeType)
    val dateFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    Surface(
        onClick = onTapDetails,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                isFailed -> VeyraErrorRed.copy(alpha = 0.4f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_card_${item.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(category),
                        contentDescription = category.label,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = buildString {
                        append(DownloadFormatter.formatSizeSummary(downloaded, total, status))
                        val host = item.sourceHost.ifBlank { DownloadFormatter.extractHost(item.url) }
                        if (host.isNotBlank()) {
                            append(" • ")
                            append(host)
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                StatusPill(
                    status = when {
                        isQueued && queuePosition != null -> "Queue #$queuePosition"
                        isActive && pct in 0..100 -> "$pct%"
                        else -> DownloadStatus.displayLabel(status)
                    },
                    isActive = isActive,
                    isCompleted = isCompleted,
                    isFailed = isFailed
                )
            }

            // Live telemetry row for active / paused / queued transfers
            if (isActive || isPaused || isQueued) {
                val fraction = if (total > 0L) {
                    (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                } else {
                    null
                }
                if (fraction != null && !isQueued) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = if (isPaused) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                } else if (isActive || isQueued) {
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                }

                val telemetryText = when {
                    isQueued -> "Waiting in download queue…"
                    isPaused && errorMsg.isNotBlank() -> errorMsg
                    isPaused -> "Paused — tap Resume to continue from ${DownloadFormatter.formatBytes(downloaded)}"
                    else -> listOfNotNull(
                        DownloadFormatter.formatSpeed(speed).ifBlank { "Measuring speed…" },
                        DownloadFormatter.formatEta(eta).ifBlank { null },
                        if (segments > 1) "${segments}x accelerated" else null
                    ).joinToString(" • ")
                }
                Text(
                    text = telemetryText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (isFailed && errorMsg.isNotBlank()) {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.labelSmall,
                    color = VeyraErrorRed,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (isCompleted) {
                val savedTs = item.completedAt?.takeIf { it > 0L } ?: item.createdAt
                Text(
                    text = "Saved ${dateFmt.format(Date(savedTs))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Action bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isActive -> {
                        FilledTonalButton(
                            onClick = onPause,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("download_pause_${item.id}")
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pause")
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("download_cancel_${item.id}")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel")
                        }
                    }

                    isPaused -> {
                        FilledTonalButton(
                            onClick = onResume,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("download_resume_${item.id}")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Resume")
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Cancel")
                        }
                    }

                    isQueued -> {
                        OutlinedButton(
                            onClick = onCancel,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Cancel")
                        }
                    }

                    isFailed -> {
                        FilledTonalButton(
                            onClick = onRetry,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("download_retry_${item.id}")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Retry")
                        }
                        TextButton(onClick = onDelete) {
                            Text("Remove", color = VeyraErrorRed)
                        }
                    }

                    isCompleted -> {
                        if (isPackage) {
                            FilledTonalButton(
                                onClick = onInstallApk,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("download_install_${item.id}")
                            ) {
                                Icon(Icons.Default.Android, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Install")
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onOpen,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("download_open_${item.id}")
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Open")
                            }
                        }
                        IconButton(onClick = onShare) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share ${item.fileName}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (onSaveToPrivateStorage != null) {
                            IconButton(
                                onClick = onSaveToPrivateStorage,
                                modifier = Modifier.testTag("download_save_private_${item.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = "Save ${item.fileName} to VEYRA Private Storage",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = onDelete) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete ${item.fileName}",
                                tint = VeyraErrorRed
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    status: String,
    isActive: Boolean,
    isCompleted: Boolean,
    isFailed: Boolean
) {
    val tint = when {
        isCompleted -> VeyraSuccessGreen
        isFailed -> VeyraErrorRed
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f))
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

private fun categoryIcon(category: DownloadFileCategory): ImageVector {
    return when (category) {
        DownloadFileCategory.APPS -> Icons.Default.Android
        DownloadFileCategory.DOCUMENTS -> Icons.Default.Description
        DownloadFileCategory.IMAGES -> Icons.Default.Image
        DownloadFileCategory.VIDEO -> Icons.Default.VideoFile
        DownloadFileCategory.AUDIO -> Icons.Default.AudioFile
        DownloadFileCategory.ARCHIVES -> Icons.Default.FolderZip
        DownloadFileCategory.ALL, DownloadFileCategory.OTHER -> Icons.Default.InsertDriveFile
    }
}
