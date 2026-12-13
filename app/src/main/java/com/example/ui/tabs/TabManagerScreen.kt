package com.example.ui.tabs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.designsystem.VeyraEmptyState
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraTabCard
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.navigation.LibrarySection
import com.example.tabs.BrowserTab
import com.example.ui.theme.VeyraBrowserTheme
import com.example.ui.theme.VeyraChromeBlue
import kotlinx.coroutines.launch

/**
 * Exact Material 3 Tab Switcher Grid View:
 * - Top bar: "+" (New Tab) on left, centered toggle pills for Standard Tabs vs Incognito Tabs,
 *   and 3-dot overflow menu on right ("Select tabs", "Close all tabs").
 * - 2-column rounded-corner card grid (adaptive on wide tablets) with favicon, title, X close,
 *   and live visual preview thumbnail.
 * - Swipe left or right on any card to close immediately with an "Undo" snackbar at bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    onBack: () -> Unit,
    faviconStates: Map<String, FaviconState> = emptyMap(),
    onCloseMultipleTabs: (Set<String>) -> Unit = { ids -> ids.forEach(onCloseTab) }
) {
    val activeIsPrivate = tabs.firstOrNull { it.id == activeTabId }?.isIncognito == true
    var viewingPrivate by remember(activeIsPrivate) { mutableStateOf(activeIsPrivate) }
    var isOverflowMenuOpen by remember { mutableStateOf(false) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedTabIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmCloseAll by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    BackHandler {
        when {
            isSelectionMode -> {
                isSelectionMode = false
                selectedTabIds = emptySet()
            }
            isOverflowMenuOpen -> isOverflowMenuOpen = false
            else -> onBack()
        }
    }

    val normalTabs = remember(tabs) { tabs.filter { !it.isIncognito } }
    val privateTabs = remember(tabs) { tabs.filter { it.isIncognito } }
    val displayedTabs = if (viewingPrivate) privateTabs else normalTabs

    fun handleCloseTabWithUndo(tab: BrowserTab) {
        onCloseTab(tab.id)
        if (!tab.isIncognito && !tab.isHomePage && tab.url.isNotBlank()) {
            coroutineScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val label = tab.title.ifBlank { "Tab" }.take(28)
                val result = snackbarHostState.showSnackbar(
                    message = "Closed \"$label\"",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed) {
                    onRestoreLastClosedTab()
                }
            }
        }
    }

    val renderContent: @Composable () -> Unit = {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .testTag("tabs_undo_snackbar_host")
                )
            },
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .testTag("tabs_top_bar")
                ) {
                    Column {
                        if (isSelectionMode) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VeyraIconButton(
                                    icon = Icons.Default.Close,
                                    contentDescription = "Exit tab selection",
                                    onClick = {
                                        isSelectionMode = false
                                        selectedTabIds = emptySet()
                                    },
                                    testTag = "tabs_selection_cancel"
                                )
                                Text(
                                    text = "${selectedTabIds.size} selected",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 8.dp)
                                )
                                TextButton(
                                    enabled = selectedTabIds.isNotEmpty(),
                                    onClick = {
                                        val toClose = selectedTabIds
                                        isSelectionMode = false
                                        selectedTabIds = emptySet()
                                        onCloseMultipleTabs(toClose)
                                    },
                                    modifier = Modifier.testTag("tabs_selection_close_button")
                                ) {
                                    Text(
                                        text = "Close",
                                        color = if (selectedTabIds.isNotEmpty()) {
                                            VeyraChromeBlue
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        },
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Left: "+" New Tab button
                                VeyraIconButton(
                                    icon = Icons.Default.Add,
                                    contentDescription = if (viewingPrivate) "New Incognito tab" else "New tab",
                                    onClick = { onCreateNewTab(viewingPrivate) },
                                    testTag = "tabs_new_tab_button"
                                )

                                // Center: Toggle pills for Standard Tabs vs Incognito Tabs
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.height(40.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            TabModeTogglePill(
                                                icon = Icons.Default.Tab,
                                                count = normalTabs.size,
                                                contentDescription = "Standard tabs (${normalTabs.size})",
                                                selected = !viewingPrivate,
                                                onClick = { viewingPrivate = false },
                                                testTag = "tabs_standard_segment"
                                            )
                                            TabModeTogglePill(
                                                icon = Icons.Default.Shield,
                                                count = privateTabs.size,
                                                contentDescription = "Incognito tabs (${privateTabs.size})",
                                                selected = viewingPrivate,
                                                onClick = { viewingPrivate = true },
                                                testTag = "tabs_private_segment"
                                            )
                                        }
                                    }
                                }

                                // Right: 3-dot Menu ("Close all tabs", "Select tabs")
                                Box {
                                    VeyraIconButton(
                                        icon = Icons.Default.MoreVert,
                                        contentDescription = "Tab options",
                                        onClick = { isOverflowMenuOpen = true },
                                        testTag = "tabs_overflow_menu_button"
                                    )
                                    DropdownMenu(
                                        expanded = isOverflowMenuOpen,
                                        onDismissRequest = { isOverflowMenuOpen = false },
                                        shape = RoundedCornerShape(14.dp),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.testTag("tabs_overflow_menu")
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Select tabs") },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.CheckBox,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            enabled = displayedTabs.isNotEmpty(),
                                            onClick = {
                                                isOverflowMenuOpen = false
                                                isSelectionMode = true
                                                selectedTabIds = emptySet()
                                            },
                                            modifier = Modifier.testTag("tabs_menu_select_tabs")
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (viewingPrivate) "Close all Incognito tabs" else "Close all tabs"
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteSweep,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            enabled = displayedTabs.isNotEmpty(),
                                            onClick = {
                                                isOverflowMenuOpen = false
                                                confirmCloseAll = true
                                            },
                                            modifier = Modifier.testTag("tabs_menu_close_all")
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding)
            ) {
                val columns = if (maxWidth >= 600.dp) GridCells.Adaptive(minSize = 180.dp) else GridCells.Fixed(2)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp)
                        .align(Alignment.TopCenter)
                ) {
                    if (displayedTabs.isEmpty()) {
                        VeyraEmptyState(
                            icon = if (viewingPrivate) Icons.Default.Shield else Icons.Default.Tab,
                            title = if (viewingPrivate) "No Incognito tabs" else "No open tabs",
                            message = if (viewingPrivate) {
                                "Open an Incognito tab to browse privately without saving history."
                            } else {
                                "Tap + to start a new Veyra tab."
                            },
                            actionLabel = if (viewingPrivate) "New Incognito tab" else "New tab",
                            onAction = { onCreateNewTab(viewingPrivate) }
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = columns,
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 12.dp,
                                bottom = 32.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("tabs_grid")
                        ) {
                            items(displayedTabs, key = { it.id }) { tab ->
                                val isSelected = tab.id in selectedTabIds
                                val domainKey = FaviconDomainKey.normalize(tab.url)
                                val dismissState = rememberSwipeToDismissBoxState()

                                LaunchedEffect(dismissState.currentValue) {
                                    if (!isSelectionMode &&
                                        (dismissState.currentValue == SwipeToDismissBoxValue.StartToEnd ||
                                            dismissState.currentValue == SwipeToDismissBoxValue.EndToStart)
                                    ) {
                                        handleCloseTabWithUndo(tab)
                                    }
                                }

                                SwipeToDismissBox(
                                    state = dismissState,
                                    enableDismissFromStartToEnd = !isSelectionMode,
                                    enableDismissFromEndToStart = !isSelectionMode,
                                    backgroundContent = {},
                                    modifier = Modifier.testTag("tab_card_swipe_${tab.id}")
                                ) {
                                    VeyraTabCard(
                                        title = if (tab.isHomePage) "New tab" else tab.title,
                                        url = if (tab.isHomePage) "" else tab.url,
                                        isActive = tab.id == activeTabId,
                                        isPrivate = tab.isIncognito,
                                        thumbnail = tab.previewBitmap,
                                        faviconState = domainKey?.let { faviconStates[it] },
                                        isSelectionMode = isSelectionMode,
                                        isSelected = isSelected,
                                        onClick = {
                                            if (isSelectionMode) {
                                                selectedTabIds = if (isSelected) {
                                                    selectedTabIds - tab.id
                                                } else {
                                                    selectedTabIds + tab.id
                                                }
                                            } else {
                                                onSelectTab(tab.id)
                                            }
                                        },
                                        onClose = { handleCloseTabWithUndo(tab) },
                                        modifier = Modifier.testTag("tab_card_${tab.id}")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (confirmCloseAll) {
            AlertDialog(
                onDismissRequest = { confirmCloseAll = false },
                title = { Text(if (viewingPrivate) "Close all Incognito tabs?" else "Close all tabs?") },
                text = {
                    Text(
                        if (viewingPrivate) {
                            "All Incognito tabs will be closed and private session cookies and site data will be cleared."
                        } else {
                            "All open standard tabs will be closed. You can restore them from Recent tabs."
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
                        Text("Close all", color = MaterialTheme.colorScheme.error)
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

    if (viewingPrivate) {
        VeyraBrowserTheme(isPrivate = true) {
            renderContent()
        }
    } else {
        renderContent()
    }
}

@Composable
private fun TabModeTogglePill(
    icon: ImageVector,
    count: Int,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val fgColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .defaultMinSize(minWidth = 68.dp, minHeight = 34.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fgColor,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            ),
            color = fgColor
        )
    }
}
