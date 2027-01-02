package com.example.ui.tabs

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DragIndicator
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
 * Persistent Visual Material 3 Tab Switcher Grid View:
 * - Top bar: "+" (New Tab) on left, centered toggle pills for Standard Tabs vs Incognito Tabs,
 *   and 3-dot overflow menu on right ("Select tabs", "Close all tabs").
 * - Adaptive rounded-corner card grid (2-column on phone, responsive on tablets) displaying
 *   persisted private webpage screenshot thumbnails, favicons, titles, and close buttons.
 * - Long-press any tab card to drag and drop horizontally or vertically with smooth animations,
 *   haptic feedback, edge auto-scrolling, and immediate Room persistence.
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
    onCloseMultipleTabs: (Set<String>) -> Unit = { ids -> ids.forEach(onCloseTab) },
    onReorderTabs: (orderedIds: List<String>, isIncognito: Boolean) -> Unit = { _, _ -> },
    getCachedTabPreview: (String) -> Bitmap? = { null },
    loadTabPreview: suspend (String) -> Bitmap? = { null }
) {
    val activeIsPrivate = tabs.firstOrNull { it.id == activeTabId }?.isIncognito == true
    var viewingPrivate by remember(activeIsPrivate) { mutableStateOf(activeIsPrivate) }
    var isOverflowMenuOpen by remember { mutableStateOf(false) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedTabIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmCloseAll by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val gridState = rememberLazyGridState()
    val density = LocalDensity.current

    val normalTabs = remember(tabs) { tabs.filter { !it.isIncognito } }
    val privateTabs = remember(tabs) { tabs.filter { it.isIncognito } }
    val sourceDisplayedTabs = if (viewingPrivate) privateTabs else normalTabs

    // Local working order during active drag-and-drop so cards animate smoothly around the slot
    var localTabs by remember { mutableStateOf(sourceDisplayedTabs) }
    var draggingTabId by remember { mutableStateOf<String?>(null) }
    var dragOriginIndex by remember { mutableStateOf(-1) }
    var dragVisualOffset by remember { mutableStateOf(Offset.Zero) }
    var draggedItemStartGridOffset by remember { mutableStateOf<IntOffset?>(null) }
    var currentDropTargetId by remember { mutableStateOf<String?>(null) }
    var lastPointerInGrid by remember { mutableStateOf(Offset.Zero) }

    val currentViewingPrivate by rememberUpdatedState(viewingPrivate)
    val currentSelectionMode by rememberUpdatedState(isSelectionMode)
    val currentSourceTabs by rememberUpdatedState(sourceDisplayedTabs)
    val currentLocalTabs by rememberUpdatedState(localTabs)
    val currentOnReorderTabs by rememberUpdatedState(onReorderTabs)

    LaunchedEffect(sourceDisplayedTabs, draggingTabId) {
        if (draggingTabId == null) {
            localTabs = sourceDisplayedTabs
        }
    }

    // Cancel any in-flight drag when switching between Standard and Incognito or entering selection mode
    LaunchedEffect(viewingPrivate, isSelectionMode) {
        if (draggingTabId != null) {
            draggingTabId = null
            currentDropTargetId = null
            dragVisualOffset = Offset.Zero
            draggedItemStartGridOffset = null
            dragOriginIndex = -1
            localTabs = sourceDisplayedTabs
        }
    }

    // Smooth edge auto-scrolling when dragging a tab near top or bottom of the grid
    val autoScrollEdgePx = with(density) { 64.dp.toPx() }
    val autoScrollMaxStepPx = with(density) { 18.dp.toPx() }
    LaunchedEffect(draggingTabId) {
        while (draggingTabId != null) {
            val viewportHeight = gridState.layoutInfo.viewportSize.height.toFloat()
            val pointerY = lastPointerInGrid.y
            val delta = when {
                viewportHeight <= 0f -> 0f
                pointerY < autoScrollEdgePx -> {
                    val ratio = ((autoScrollEdgePx - pointerY) / autoScrollEdgePx).coerceIn(0f, 1f)
                    -autoScrollMaxStepPx * ratio
                }
                pointerY > viewportHeight - autoScrollEdgePx -> {
                    val ratio = ((pointerY - (viewportHeight - autoScrollEdgePx)) / autoScrollEdgePx).coerceIn(0f, 1f)
                    autoScrollMaxStepPx * ratio
                }
                else -> 0f
            }
            if (delta != 0f) {
                gridState.scrollBy(delta)
            }
            kotlinx.coroutines.delay(16L)
        }
    }

    BackHandler {
        when {
            draggingTabId != null -> {
                draggingTabId = null
                currentDropTargetId = null
                dragVisualOffset = Offset.Zero
                draggedItemStartGridOffset = null
                dragOriginIndex = -1
                localTabs = sourceDisplayedTabs
            }
            isSelectionMode -> {
                isSelectionMode = false
                selectedTabIds = emptySet()
            }
            isOverflowMenuOpen -> isOverflowMenuOpen = false
            else -> onBack()
        }
    }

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

    fun moveTabByStep(tabId: String, delta: Int) {
        val list = localTabs.toMutableList()
        val fromIdx = list.indexOfFirst { it.id == tabId }
        val toIdx = (fromIdx + delta).coerceIn(0, list.lastIndex)
        if (fromIdx == -1 || fromIdx == toIdx) return
        val moved = list.removeAt(fromIdx)
        list.add(toIdx, moved)
        localTabs = list
        currentOnReorderTabs(list.map { it.id }, currentViewingPrivate)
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
                                            enabled = sourceDisplayedTabs.isNotEmpty(),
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
                                            enabled = sourceDisplayedTabs.isNotEmpty(),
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
                    if (localTabs.isEmpty()) {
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
                        AnimatedVisibility(
                            visible = draggingTabId != null || (!isSelectionMode && localTabs.size > 1),
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragIndicator,
                                    contentDescription = null,
                                    tint = if (draggingTabId != null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (draggingTabId != null) {
                                        "Release to place tab"
                                    } else {
                                        "Long-press and drag tabs to reorder"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (draggingTabId != null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }

                        LazyVerticalGrid(
                            state = gridState,
                            columns = columns,
                            userScrollEnabled = draggingTabId == null,
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 8.dp,
                                bottom = 32.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("tabs_grid")
                                .pointerInput(Unit) {
                                    var lastSwapMs = 0L
                                    var lastSwappedId: String? = null
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { startOffset ->
                                            val latestTabs = currentLocalTabs
                                            if (currentSelectionMode || latestTabs.size <= 1) return@detectDragGesturesAfterLongPress
                                            val hitItem = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                                val left = info.offset.x.toFloat()
                                                val top = info.offset.y.toFloat()
                                                val right = left + info.size.width.toFloat()
                                                val bottom = top + info.size.height.toFloat()
                                                startOffset.x in left..right && startOffset.y in top..bottom
                                            } ?: return@detectDragGesturesAfterLongPress
                                            val hitId = hitItem.key as? String ?: return@detectDragGesturesAfterLongPress
                                            if (latestTabs.none { it.id == hitId }) return@detectDragGesturesAfterLongPress

                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            draggingTabId = hitId
                                            dragOriginIndex = latestTabs.indexOfFirst { it.id == hitId }
                                            draggedItemStartGridOffset = hitItem.offset
                                            dragVisualOffset = Offset.Zero
                                            currentDropTargetId = hitId
                                            lastPointerInGrid = startOffset
                                            lastSwapMs = 0L
                                            lastSwappedId = null
                                        },
                                        onDrag = { change, dragAmount ->
                                            val activeId = draggingTabId ?: return@detectDragGesturesAfterLongPress
                                            val latestTabs = currentLocalTabs
                                            change.consume()
                                            dragVisualOffset += dragAmount
                                            lastPointerInGrid = change.position

                                            val currentPointer = change.position
                                            val targetItem = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                                val insetX = info.size.width * 0.08f
                                                val insetY = info.size.height * 0.08f
                                                val left = info.offset.x.toFloat() + insetX
                                                val top = info.offset.y.toFloat() + insetY
                                                val right = info.offset.x.toFloat() + info.size.width.toFloat() - insetX
                                                val bottom = info.offset.y.toFloat() + info.size.height.toFloat() - insetY
                                                currentPointer.x in left..right && currentPointer.y in top..bottom
                                            }
                                            val targetId = targetItem?.key as? String
                                            val nowMs = System.currentTimeMillis()
                                            if (targetId != null &&
                                                targetId != activeId &&
                                                !(targetId == lastSwappedId && nowMs - lastSwapMs < 140L)
                                            ) {
                                                val fromIdx = latestTabs.indexOfFirst { it.id == activeId }
                                                val toIdx = latestTabs.indexOfFirst { it.id == targetId }
                                                if (fromIdx != -1 && toIdx != -1 && fromIdx != toIdx) {
                                                    val updated = latestTabs.toMutableList()
                                                    val moved = updated.removeAt(fromIdx)
                                                    updated.add(toIdx, moved)
                                                    localTabs = updated
                                                    currentDropTargetId = targetId
                                                    lastSwapMs = nowMs
                                                    lastSwappedId = targetId
                                                    // Keep dragged card anchored visually under the finger across slot reflow
                                                    val newOrigin = targetItem.offset
                                                    val oldOrigin = draggedItemStartGridOffset
                                                    if (oldOrigin != null) {
                                                        dragVisualOffset -= Offset(
                                                            x = (newOrigin.x - oldOrigin.x).toFloat(),
                                                            y = (newOrigin.y - oldOrigin.y).toFloat()
                                                        )
                                                        draggedItemStartGridOffset = newOrigin
                                                    }
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            val activeId = draggingTabId
                                            if (activeId != null) {
                                                val finalOrder = currentLocalTabs.map { it.id }
                                                val originalOrder = currentSourceTabs.map { it.id }
                                                draggingTabId = null
                                                currentDropTargetId = null
                                                dragVisualOffset = Offset.Zero
                                                draggedItemStartGridOffset = null
                                                dragOriginIndex = -1
                                                if (finalOrder != originalOrder) {
                                                    currentOnReorderTabs(finalOrder, currentViewingPrivate)
                                                }
                                            }
                                        },
                                        onDragCancel = {
                                            draggingTabId = null
                                            currentDropTargetId = null
                                            dragVisualOffset = Offset.Zero
                                            draggedItemStartGridOffset = null
                                            dragOriginIndex = -1
                                            localTabs = currentSourceTabs
                                        }
                                    )
                                }
                        ) {
                            items(localTabs, key = { it.id }) { tab ->
                                val isSelected = tab.id in selectedTabIds
                                val isDragging = tab.id == draggingTabId
                                val isDropTarget = draggingTabId != null && tab.id == currentDropTargetId && !isDragging
                                val domainKey = FaviconDomainKey.normalize(tab.url)
                                val dismissState = rememberSwipeToDismissBoxState()

                                // Seed synchronously from LRU cache or live bitmap, then lazily load compressed disk thumbnail
                                var loadedThumbnail by remember(tab.id, tab.previewUpdatedAt, tab.isIncognito) {
                                    mutableStateOf(
                                        if (tab.isIncognito || tab.isHomePage) {
                                            null
                                        } else {
                                            getCachedTabPreview(tab.id) ?: tab.previewBitmap
                                        }
                                    )
                                }
                                LaunchedEffect(tab.id, tab.previewUpdatedAt, tab.isIncognito, tab.isHomePage) {
                                    if (!tab.isIncognito && !tab.isHomePage) {
                                        val cached = getCachedTabPreview(tab.id)
                                        if (cached != null && !cached.isRecycled) {
                                            loadedThumbnail = cached
                                        } else {
                                            val fromDisk = loadTabPreview(tab.id)
                                            if (fromDisk != null && !fromDisk.isRecycled) {
                                                loadedThumbnail = fromDisk
                                            } else if (tab.previewBitmap != null && !tab.previewBitmap.isRecycled) {
                                                loadedThumbnail = tab.previewBitmap
                                            } else {
                                                loadedThumbnail = null
                                            }
                                        }
                                    } else {
                                        loadedThumbnail = null
                                    }
                                }

                                LaunchedEffect(dismissState.currentValue) {
                                    if (!isSelectionMode &&
                                        draggingTabId == null &&
                                        (dismissState.currentValue == SwipeToDismissBoxValue.StartToEnd ||
                                            dismissState.currentValue == SwipeToDismissBoxValue.EndToStart)
                                    ) {
                                        handleCloseTabWithUndo(tab)
                                    }
                                }

                                val itemIndex = localTabs.indexOfFirst { it.id == tab.id }
                                val reorderActions = if (!isSelectionMode && localTabs.size > 1) {
                                    buildList {
                                        if (itemIndex > 0) {
                                            add(
                                                CustomAccessibilityAction("Move tab earlier") {
                                                    moveTabByStep(tab.id, -1)
                                                    true
                                                }
                                            )
                                        }
                                        if (itemIndex in 0 until localTabs.lastIndex) {
                                            add(
                                                CustomAccessibilityAction("Move tab later") {
                                                    moveTabByStep(tab.id, 1)
                                                    true
                                                }
                                            )
                                        }
                                    }
                                } else {
                                    emptyList()
                                }

                                val itemModifier = Modifier
                                    .then(
                                        if (isDragging) {
                                            Modifier
                                                .zIndex(10f)
                                                .graphicsLayer {
                                                    translationX = dragVisualOffset.x
                                                    translationY = dragVisualOffset.y
                                                    scaleX = 1.045f
                                                    scaleY = 1.045f
                                                    alpha = 0.96f
                                                }
                                        } else {
                                            Modifier.animateItem()
                                        }
                                    )
                                    .semantics {
                                        if (reorderActions.isNotEmpty()) {
                                            customActions = reorderActions
                                        }
                                    }
                                    .testTag("tab_card_swipe_${tab.id}")

                                SwipeToDismissBox(
                                    state = dismissState,
                                    enableDismissFromStartToEnd = !isSelectionMode && draggingTabId == null,
                                    enableDismissFromEndToStart = !isSelectionMode && draggingTabId == null,
                                    backgroundContent = {},
                                    modifier = itemModifier
                                ) {
                                    VeyraTabCard(
                                        title = if (tab.isHomePage) "New tab" else tab.title,
                                        url = if (tab.isHomePage) "" else tab.url,
                                        isActive = tab.id == activeTabId,
                                        isPrivate = tab.isIncognito,
                                        thumbnail = loadedThumbnail,
                                        faviconState = domainKey?.let { faviconStates[it] },
                                        isSelectionMode = isSelectionMode,
                                        isSelected = isSelected,
                                        isDragging = isDragging,
                                        isDropTarget = isDropTarget,
                                        onClick = {
                                            if (draggingTabId != null) return@VeyraTabCard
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
                                        onClose = {
                                            if (draggingTabId == null) {
                                                handleCloseTabWithUndo(tab)
                                            }
                                        },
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
