package com.example.ui.tabs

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.designsystem.VeyraBottomNavItem
import com.example.designsystem.VeyraBottomNavigation
import com.example.designsystem.VeyraEmptyState
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraTabCard
import com.example.designsystem.VeyraTopBar
import com.example.navigation.LibrarySection
import com.example.tabs.BrowserTab

@Composable
fun TabManagerScreen(
    tabs: List<BrowserTab>,
    activeTabId: String?,
    hasClosedTabs: Boolean,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseAllTabs: (Boolean) -> Unit,
    onCreateNewTab: (Boolean) -> Unit,
    onRestoreLastClosedTab: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenLibrary: (LibrarySection) -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val activeIsPrivate = tabs.firstOrNull { it.id == activeTabId }?.isIncognito == true
    var viewingPrivate by remember(activeIsPrivate) { mutableStateOf(activeIsPrivate) }
    var confirmCloseAll by remember { mutableStateOf(false) }

    val normalTabs = remember(tabs) { tabs.filter { !it.isIncognito } }
    val privateTabs = remember(tabs) { tabs.filter { it.isIncognito } }
    val displayedTabs = if (viewingPrivate) privateTabs else normalTabs

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            VeyraTopBar(
                title = if (viewingPrivate) "Private Tabs" else "Tabs",
                subtitle = "${displayedTabs.size} open",
                onBack = onBack,
                actions = {
                    if (hasClosedTabs && !viewingPrivate) {
                        VeyraIconButton(
                            icon = Icons.Default.History,
                            contentDescription = stringResource(R.string.restore_closed_tab),
                            onClick = onRestoreLastClosedTab,
                            testTag = "tabs_restore_closed_button"
                        )
                    }
                    if (displayedTabs.isNotEmpty()) {
                        VeyraIconButton(
                            icon = Icons.Default.DeleteSweep,
                            contentDescription = stringResource(R.string.close_all_tabs),
                            onClick = { confirmCloseAll = true },
                            testTag = "tabs_close_all_button"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onCreateNewTab(viewingPrivate) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("tabs_new_tab_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (viewingPrivate) "New Private Tab" else "New Tab",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        },
        bottomBar = {
            VeyraBottomNavigation(
                selected = VeyraBottomNavItem.TABS,
                tabCount = tabs.size,
                onSelect = { item ->
                    when (item) {
                        VeyraBottomNavItem.HOME -> onOpenHome()
                        VeyraBottomNavItem.BOOKMARKS -> onOpenLibrary(LibrarySection.BOOKMARKS)
                        VeyraBottomNavItem.TABS -> Unit
                        VeyraBottomNavItem.DOWNLOADS -> onOpenLibrary(LibrarySection.DOWNLOADS)
                        VeyraBottomNavItem.MENU -> onOpenSettings()
                    }
                }
            )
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
                    .widthIn(max = 760.dp)
                    .align(Alignment.TopCenter)
            ) {
                // Normal vs Private mode selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TabGroupChip(
                        icon = Icons.Default.Tab,
                        label = "Standard (${normalTabs.size})",
                        selected = !viewingPrivate,
                        onClick = { viewingPrivate = false },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tabs_standard_segment")
                    )
                    TabGroupChip(
                        icon = Icons.Default.Shield,
                        label = "Private (${privateTabs.size})",
                        selected = viewingPrivate,
                        onClick = { viewingPrivate = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tabs_private_segment")
                    )
                }

                if (displayedTabs.isEmpty()) {
                    VeyraEmptyState(
                        icon = if (viewingPrivate) Icons.Default.Shield else Icons.Default.Tab,
                        title = if (viewingPrivate) "No Private Tabs Open" else "No Open Tabs",
                        message = if (viewingPrivate) {
                            stringResource(R.string.private_mode_honest_notice)
                        } else {
                            "Start a new browsing session powered by Mozilla GeckoView."
                        },
                        actionLabel = if (viewingPrivate) "Open Private Tab" else "New Tab",
                        onAction = { onCreateNewTab(viewingPrivate) }
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 92.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (viewingPrivate) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = stringResource(R.string.private_mode_honest_notice),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }

                        items(displayedTabs, key = { it.id }) { tab ->
                            VeyraTabCard(
                                title = if (tab.isHomePage) "VEYRA Start Page" else tab.title,
                                url = if (tab.isHomePage) "" else tab.url,
                                isActive = tab.id == activeTabId,
                                isPrivate = tab.isIncognito,
                                thumbnail = tab.previewBitmap,
                                onClick = { onSelectTab(tab.id) },
                                onClose = { onCloseTab(tab.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmCloseAll) {
        AlertDialog(
            onDismissRequest = { confirmCloseAll = false },
            title = { Text(if (viewingPrivate) "Close all Private tabs?" else "Close all tabs?") },
            text = {
                Text(
                    if (viewingPrivate) {
                        "All Private tabs will be closed and private session cookies will be cleared."
                    } else {
                        "All standard tabs will be closed. You can restore recently closed tabs from Library."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCloseAll = false
                        onCloseAllTabs(viewingPrivate)
                    }
                ) {
                    Text("Close All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCloseAll = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun TabGroupChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
