package com.example.ui.pcmode

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.database.BookmarkEntity
import com.example.database.ClosedTabEntity
import com.example.database.DownloadEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraFaviconIcon
import com.example.designsystem.VeyraLogoMark
import com.example.downloads.DownloadProgressSnapshot
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.tabs.BrowserTab
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DesktopModalType {
    NONE,
    SETTINGS,
    MOUSE_SETTINGS,
    HISTORY,
    DOWNLOADS,
    SAVES,
    TABS
}

internal val DesktopModalSurface = Color(0xFA191C25)
internal val DesktopModalHeaderBg = Color(0xFF222634)
internal val DesktopModalCardBg = Color(0xFF232735)

/**
 * Centered Desktop-Style Floating Modal Window Container (`zIndex = 99800f`, strictly below
 * the virtual cursor at `2147483647f` and Classic trackpad at `99900f`).
 * Features a dimmed backdrop, crisp window chrome with Close `X`, and smooth open/close animations.
 */
@Composable
fun DesktopFloatingModalContainer(
    visible: Boolean,
    title: String,
    subtitle: String,
    icon: ImageVector,
    testTag: String,
    onDismiss: () -> Unit,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.95f, animationSpec = tween(170)),
        exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.96f, animationSpec = tween(120)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(99800f)
    ) {
        CompositionLocalProvider(LocalCursorUiLayer provides CursorUiLayer.MODAL) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable(onClick = onDismiss)
                .testTag("${testTag}_backdrop"),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DesktopModalSurface,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                shadowElevation = 24.dp,
                modifier = Modifier
                    .fillMaxWidth(0.78f)
                    .widthIn(min = 440.dp, max = 760.dp)
                    .fillMaxHeight(0.84f)
                    .clickable(enabled = false) {}
                    .testTag(testTag)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Window Title Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .background(DesktopModalHeaderBg)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(DesktopAccentBlue.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = DesktopAccentBlue,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = Color.White.copy(alpha = 0.58f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        headerAction?.invoke()
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .pcCursorHoverHighlight(Color(0xFFE53935).copy(alpha = 0.78f), CircleShape)
                                .clickable(onClick = onDismiss)
                                .testTag("${testTag}_close"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close $title",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        content()
                    }
                }
            }
        }
        }
    }
}

@Composable
internal fun ModalSearchField(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(DesktopOmniboxBg)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .pcCursorZone(PcCursorType.TEXT)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            tint = DesktopAccentBlue,
            modifier = Modifier.size(15.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.44f)
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White),
                cursorBrush = SolidColor(DesktopAccentBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Clear search",
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier
                    .size(15.dp)
                    .clickable { onQueryChange("") }
            )
        }
    }
}

@Composable
internal fun ModalActionPill(
    label: String,
    icon: ImageVector? = null,
    accent: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (accent) DesktopAccentBlue.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
        border = BorderStroke(
            1.dp,
            if (accent) DesktopAccentBlue.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.14f)
        ),
        modifier = Modifier
            .height(28.dp)
            .pcCursorHoverHighlight(
                hoverColor = if (accent) DesktopAccentBlue.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.16f),
                shape = shape
            )
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (accent) DesktopAccentBlue else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
        }
    }
}

@Composable
fun DesktopHistoryModalContent(
    history: List<HistoryEntity>,
    faviconStates: Map<String, FaviconState>,
    onOpenUrl: (String) -> Unit,
    onDeleteHistory: (HistoryEntity) -> Unit,
    onClearAllHistory: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(history, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) history else history.filter {
            it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                ModalSearchField(
                    query = search,
                    placeholder = "Search browsing history…",
                    onQueryChange = { search = it },
                    testTag = "pc_modal_history_search"
                )
            }
            if (history.isNotEmpty()) {
                ModalActionPill(
                    label = "Clear All",
                    icon = Icons.Default.DeleteSweep,
                    onClick = onClearAllHistory,
                    testTag = "pc_modal_history_clear_all"
                )
            }
        }

        if (filtered.isEmpty()) {
            ModalEmptyState(Icons.Default.History, "No browsing history found")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.id }) { item ->
                    val domainKey = FaviconDomainKey.normalize(item.url)
                    val shape = RoundedCornerShape(10.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(DesktopModalCardBg)
                            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.12f), shape)
                            .clickable { onOpenUrl(item.url) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        VeyraFaviconIcon(
                            siteUrl = item.url,
                            siteTitle = item.title,
                            faviconState = domainKey?.let { faviconStates[it] },
                            fallbackIconUrl = item.faviconUrl,
                            size = 24.dp,
                            iconPadding = 3.dp,
                            cornerRadius = 6.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title.ifBlank { item.url },
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.url,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontFamily = JetBrainsMonoFamily
                                ),
                                color = Color.White.copy(alpha = 0.52f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = formatModalTimestamp(item.visitedAt),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = Color.White.copy(alpha = 0.42f)
                        )
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .pcCursorHoverHighlight(Color.White.copy(alpha = 0.16f), CircleShape)
                                .clickable { onDeleteHistory(item) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Remove history item",
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopDownloadsModalContent(
    downloads: List<DownloadEntity>,
    downloadProgress: Map<Long, DownloadProgressSnapshot>,
    onOpenDownload: (DownloadEntity) -> Unit,
    onShareDownload: (DownloadEntity) -> Unit,
    onPauseDownload: (DownloadEntity) -> Unit,
    onResumeDownload: (DownloadEntity) -> Unit,
    onRetryDownload: (DownloadEntity) -> Unit,
    onDeleteDownload: (DownloadEntity) -> Unit,
    onOpenSystemDownloads: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${downloads.size} file${if (downloads.size == 1) "" else "s"} in VEYRA Downloads",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.68f)
            )
            ModalActionPill(
                label = "Device Folder",
                icon = Icons.Default.FolderOpen,
                accent = true,
                onClick = onOpenSystemDownloads,
                testTag = "pc_modal_downloads_folder"
            )
        }

        if (downloads.isEmpty()) {
            ModalEmptyState(Icons.Default.Download, "No downloads yet")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(downloads, key = { it.id }) { dl ->
                    val snap = downloadProgress[dl.id]
                    val statusUpper = dl.status.uppercase(Locale.US)
                    val isDownloading = statusUpper == "DOWNLOADING" || statusUpper == "QUEUED"
                    val isPaused = statusUpper == "PAUSED"
                    val isFailed = statusUpper == "FAILED" || statusUpper == "CANCELED"
                    val isDone = statusUpper == "COMPLETED"
                    val pct = (snap?.progressPercent ?: dl.progressPercent).coerceIn(0, 100)
                    val shape = RoundedCornerShape(10.dp)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(DesktopModalCardBg)
                            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.10f), shape)
                            .clickable(enabled = isDone) { onOpenDownload(dl) }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                tint = when {
                                    isDone -> VeyraSuccessGreen
                                    isFailed -> Color(0xFFFF8A80)
                                    else -> DesktopAccentBlue
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dl.fileName,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$statusUpper • ${formatFileBytes(dl.totalBytes.takeIf { it > 0 } ?: dl.downloadedBytes)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = Color.White.copy(alpha = 0.56f)
                                )
                            }
                            if (isDownloading) {
                                ModalSmallIconBtn(Icons.Default.Pause, "Pause") { onPauseDownload(dl) }
                            } else if (isPaused) {
                                ModalSmallIconBtn(Icons.Default.PlayArrow, "Resume") { onResumeDownload(dl) }
                            } else if (isFailed) {
                                ModalSmallIconBtn(Icons.Default.Refresh, "Retry") { onRetryDownload(dl) }
                            } else if (isDone) {
                                ModalSmallIconBtn(Icons.Default.OpenInNew, "Open") { onOpenDownload(dl) }
                                ModalSmallIconBtn(Icons.Default.Share, "Share") { onShareDownload(dl) }
                            }
                            ModalSmallIconBtn(Icons.Default.Delete, "Delete") { onDeleteDownload(dl) }
                        }
                        if (isDownloading || isPaused) {
                            LinearProgressIndicator(
                                progress = { pct / 100f },
                                color = if (isPaused) VeyraWarningAmber else DesktopAccentBlue,
                                trackColor = Color.White.copy(alpha = 0.12f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopSavesModalContent(
    bookmarks: List<BookmarkEntity>,
    activeTab: BrowserTab?,
    isCurrentBookmarked: Boolean,
    faviconStates: Map<String, FaviconState>,
    onToggleCurrentBookmark: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onDeleteBookmark: (BookmarkEntity) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(bookmarks, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) bookmarks else bookmarks.filter {
            it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                ModalSearchField(
                    query = search,
                    placeholder = "Search saved bookmarks…",
                    onQueryChange = { search = it },
                    testTag = "pc_modal_saves_search"
                )
            }
            if (activeTab != null && !activeTab.isHomePage && activeTab.url.isNotBlank()) {
                ModalActionPill(
                    label = if (isCurrentBookmarked) "Saved" else "Save Page",
                    icon = Icons.Default.Bookmark,
                    accent = !isCurrentBookmarked,
                    onClick = onToggleCurrentBookmark,
                    testTag = "pc_modal_saves_toggle_current"
                )
            }
        }

        if (filtered.isEmpty()) {
            ModalEmptyState(Icons.Default.Bookmark, "No saved pages or bookmarks yet")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.id }) { bm ->
                    val domainKey = FaviconDomainKey.normalize(bm.url)
                    val shape = RoundedCornerShape(10.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(DesktopModalCardBg)
                            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.12f), shape)
                            .clickable { onOpenUrl(bm.url) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        VeyraFaviconIcon(
                            siteUrl = bm.url,
                            siteTitle = bm.title,
                            faviconState = domainKey?.let { faviconStates[it] },
                            fallbackIconUrl = bm.faviconUrl,
                            size = 24.dp,
                            iconPadding = 3.dp,
                            cornerRadius = 6.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bm.title.ifBlank { bm.url },
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = bm.url,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontFamily = JetBrainsMonoFamily
                                ),
                                color = Color.White.copy(alpha = 0.52f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        ModalSmallIconBtn(Icons.Default.Delete, "Delete bookmark") { onDeleteBookmark(bm) }
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopTabSwitcherModalContent(
    tabs: List<BrowserTab>,
    activeTabId: String?,
    closedTabs: List<ClosedTabEntity>,
    faviconStates: Map<String, FaviconState>,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onRestoreLastClosedTab: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ModalActionPill(
                label = "New Tab",
                icon = Icons.Default.Add,
                accent = true,
                onClick = { onNewTab(false) },
                testTag = "pc_modal_tabs_new"
            )
            ModalActionPill(
                label = "Private Tab",
                icon = Icons.Default.Shield,
                onClick = { onNewTab(true) },
                testTag = "pc_modal_tabs_private"
            )
            Spacer(Modifier.weight(1f))
            if (closedTabs.isNotEmpty()) {
                ModalActionPill(
                    label = "Reopen Closed",
                    icon = Icons.Default.Restore,
                    onClick = onRestoreLastClosedTab,
                    testTag = "pc_modal_tabs_restore"
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 180.dp),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(tabs, key = { it.id }) { tab ->
                val isSelected = tab.id == activeTabId
                val domainKey = FaviconDomainKey.normalize(tab.url)
                val shape = RoundedCornerShape(12.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp)
                        .clip(shape)
                        .background(
                            if (isSelected) DesktopAccentBlue.copy(alpha = 0.16f) else DesktopModalCardBg
                        )
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) DesktopAccentBlue else Color.White.copy(alpha = 0.10f),
                            shape = shape
                        )
                        .pcCursorHoverHighlight(Color.White.copy(alpha = 0.10f), shape)
                        .clickable { onSelectTab(tab.id) }
                        .padding(10.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (tab.url.isNotBlank() && !tab.isHomePage) {
                            VeyraFaviconIcon(
                                siteUrl = tab.url,
                                siteTitle = tab.title,
                                faviconState = domainKey?.let { faviconStates[it] },
                                size = 18.dp,
                                iconPadding = 2.dp,
                                cornerRadius = 5.dp
                            )
                        } else {
                            VeyraLogoMark(size = 18.dp, cornerRadius = 5.dp, showBorder = false)
                        }
                        Text(
                            text = tab.title.ifBlank { "New Tab" },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .pcCursorHoverHighlight(Color.White.copy(alpha = 0.18f), CircleShape)
                                .clickable { onCloseTab(tab.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close tab",
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = tab.url.ifBlank { "VEYRA Start Page" },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontFamily = JetBrainsMonoFamily
                            ),
                            color = Color.White.copy(alpha = 0.50f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (tab.isIncognito) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "PRIVATE",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color(0xFFCE93D8)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModalSmallIconBtn(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.16f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = 0.78f),
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun ModalEmptyState(icon: ImageVector, label: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.30f),
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.56f)
            )
        }
    }
}

private fun formatModalTimestamp(ts: Long): String {
    return runCatching {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(ts))
    }.getOrDefault("")
}

private fun formatFileBytes(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}
