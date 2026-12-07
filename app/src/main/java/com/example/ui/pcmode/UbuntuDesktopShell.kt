package com.example.ui.pcmode

import android.content.Context
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.GeckoViewAuthConfigurator
import com.example.database.BookmarkEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraErrorState
import com.example.designsystem.VeyraFaviconIcon
import com.example.designsystem.VeyraLoadingIndicator
import com.example.designsystem.VeyraLogoMark
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.navigation.LibrarySection
import com.example.search.SearchUrlResolver
import com.example.settings.BrowserPreferences
import com.example.tabs.BrowserTab
import com.example.ui.browser.ChromeStyleUrlSearchOverlay
import com.example.ui.browser.UrlLongPressBottomSheet
import com.example.ui.browser.copyUrlWithToast
import com.example.ui.browser.shareUrlViaAndroidSheet
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import kotlinx.coroutines.delay
import org.mozilla.geckoview.GeckoView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full Ubuntu / Xfce Desktop Environment UI for VEYRA Browser PC Mode:
 * - Top Panel (28.dp): active window title, URL address bar, window controls (Minimize, Maximize, Close),
 *   battery/clock widget, and Trackpad toggle.
 * - Left Vertical Dock (48.dp, translucent #2C001E): New Tab, open tab icons, Bookmarks, History,
 *   Downloads, Terminal/DevTools toggle, Settings, and bottom 'Exit PC Mode' power button.
 * - Desktop Frame: 1280px desktop simulation in GeckoView + Ubuntu desktop launcher icons.
 * - Virtual Mouse Pointer Arrow SVG (`zIndex(9999f)`) + draggable bottom-right Trackpad Widget.
 */
@Composable
fun UbuntuDesktopShell(
    tabs: List<BrowserTab>,
    activeTab: BrowserTab?,
    preferences: BrowserPreferences,
    recentSearches: List<String>,
    history: List<HistoryEntity>,
    bookmarks: List<BookmarkEntity>,
    faviconStates: Map<String, FaviconState>,
    adBlockerSummary: String,
    onAttachGeckoView: (String, GeckoView) -> Unit,
    onDetachGeckoView: (GeckoView) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onGoBack: () -> Boolean,
    onGoForward: () -> Boolean,
    onReloadOrStop: () -> Unit,
    onOpenLibrary: (LibrarySection) -> Unit,
    onOpenSettings: () -> Unit,
    onVoiceSearchClick: () -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onRequestExitPcMode: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    var isWindowMinimized by remember { mutableStateOf(false) }
    var isWindowMaximized by remember { mutableStateOf(true) }
    var isTerminalOpen by remember { mutableStateOf(false) }
    var isTrackpadVisible by remember { mutableStateOf(true) }
    var isSearchOverlayOpen by remember { mutableStateOf(false) }
    var isUrlLongPressSheetOpen by remember { mutableStateOf(false) }
    var isContextMenuOpen by remember { mutableStateOf(false) }

    var attachedGeckoView by remember { mutableStateOf<GeckoView?>(null) }
    var rootWindowPos by remember { mutableStateOf(Offset.Zero) }
    var cursorPosPx by remember { mutableStateOf(Offset(260f, 180f)) }
    var cursorInitialized by remember { mutableStateOf(false) }
    var clickPulseTrigger by remember { mutableIntStateOf(0) }

    // Live system battery + clock polling
    var currentTimeLabel by remember { mutableStateOf(formatCurrentTime()) }
    var batteryPercent by remember { mutableIntStateOf(readBatteryPercent(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            currentTimeLabel = formatCurrentTime()
            batteryPercent = readBatteryPercent(context)
            delay(20_000L)
        }
    }

    val currentTab = activeTab
    val showWebContent = currentTab != null && !currentTab.isHomePage && !isWindowMinimized

    BackHandler {
        when {
            isContextMenuOpen -> isContextMenuOpen = false
            isUrlLongPressSheetOpen -> isUrlLongPressSheetOpen = false
            isSearchOverlayOpen -> isSearchOverlayOpen = false
            isTerminalOpen -> isTerminalOpen = false
            showWebContent -> onGoBack()
            isWindowMinimized -> isWindowMinimized = false
            else -> onRequestExitPcMode()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF2C001E), Color(0xFF4A153B), Color(0xFF1D0D1A))
                )
            )
            .onGloballyPositioned { coords ->
                rootWindowPos = coords.positionInWindow()
            }
            .testTag("pc_mode_ubuntu_desktop")
    ) {
        val containerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val containerHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        LaunchedEffect(containerWidthPx, containerHeightPx) {
            if (!cursorInitialized) {
                cursorPosPx = Offset(containerWidthPx * 0.48f, containerHeightPx * 0.44f)
                cursorInitialized = true
            }
        }

        fun moveCursorBy(delta: Offset) {
            val next = Offset(
                x = (cursorPosPx.x + delta.x).coerceIn(4f, containerWidthPx - 6f),
                y = (cursorPosPx.y + delta.y).coerceIn(4f, containerHeightPx - 6f)
            )
            cursorPosPx = next
            if (showWebContent) {
                PcModeGeckoInputDispatcher.dispatchHoverMove(attachedGeckoView, rootWindowPos, next)
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // 1. TOP XFCE PANEL (28dp height)
            UbuntuTopPanel(
                windowTitle = if (showWebContent) {
                    currentTab?.title?.ifBlank { "VEYRA Desktop" } ?: "VEYRA Desktop"
                } else {
                    "Xfce4 Desktop • VEYRA"
                },
                url = currentTab?.url.orEmpty(),
                isSecure = currentTab?.isSecure == true,
                isLoading = currentTab?.isLoading == true,
                isPrivate = currentTab?.isIncognito == true,
                isTrackpadVisible = isTrackpadVisible,
                isMaximized = isWindowMaximized,
                batteryPercent = batteryPercent,
                timeLabel = currentTimeLabel,
                onAddressClick = {
                    isContextMenuOpen = false
                    isSearchOverlayOpen = true
                },
                onAddressLongPress = {
                    if (!currentTab?.url.isNullOrBlank()) {
                        isUrlLongPressSheetOpen = true
                    }
                },
                onReloadOrStop = onReloadOrStop,
                onToggleTrackpad = { isTrackpadVisible = !isTrackpadVisible },
                onMinimizeWindow = { isWindowMinimized = !isWindowMinimized },
                onMaximizeWindow = {
                    isWindowMinimized = false
                    isWindowMaximized = !isWindowMaximized
                },
                onCloseWindow = {
                    if (currentTab != null && tabs.size > 1) {
                        onCloseTab(currentTab.id)
                    } else {
                        isWindowMinimized = true
                    }
                }
            )

            // 2. BODY: LEFT VERTICAL DOCK (48dp) + DESKTOP WORKSPACE
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // LEFT VERTICAL DOCK (48dp wide, dark translucent #2C001E)
                UbuntuLeftDock(
                    tabs = tabs,
                    activeTabId = currentTab?.id,
                    faviconStates = faviconStates,
                    isTerminalOpen = isTerminalOpen,
                    onNewTab = {
                        isWindowMinimized = false
                        onNewTab(false)
                    },
                    onSelectTab = { tabId ->
                        isWindowMinimized = false
                        onSelectTab(tabId)
                    },
                    onOpenBookmarks = { onOpenLibrary(LibrarySection.BOOKMARKS) },
                    onOpenHistory = { onOpenLibrary(LibrarySection.HISTORY) },
                    onOpenDownloads = { onOpenLibrary(LibrarySection.DOWNLOADS) },
                    onToggleTerminal = { isTerminalOpen = !isTerminalOpen },
                    onOpenSettings = onOpenSettings,
                    onExitPcMode = onRequestExitPcMode
                )

                // MAIN DESKTOP WORKSPACE
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(if (isWindowMaximized || !showWebContent) 0.dp else 10.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(if (isWindowMaximized) 0.dp else 10.dp))
                                .border(
                                    width = if (isWindowMaximized) 0.dp else 1.dp,
                                    color = if (isWindowMaximized) Color.Transparent else Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(if (isWindowMaximized) 0.dp else 10.dp)
                                )
                        ) {
                            if (showWebContent && currentTab != null) {
                                // Live GeckoView Desktop Browser Frame (1280px desktop simulation)
                                Box(modifier = Modifier.fillMaxSize()) {
                                    AndroidView(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("pc_mode_geckoview_surface"),
                                        factory = { ctx ->
                                            GeckoView(ctx).also { gv ->
                                                attachedGeckoView = gv
                                                GeckoViewAuthConfigurator.configureForAuthAndAutofill(gv, ctx)
                                                onAttachGeckoView(currentTab.id, gv)
                                            }
                                        },
                                        update = { gv ->
                                            attachedGeckoView = gv
                                            GeckoViewAuthConfigurator.configureForAuthAndAutofill(gv, context)
                                            onAttachGeckoView(currentTab.id, gv)
                                        },
                                        onRelease = { gv ->
                                            if (attachedGeckoView === gv) attachedGeckoView = null
                                            GeckoViewAuthConfigurator.clearActivityContextDelegate(gv)
                                            onDetachGeckoView(gv)
                                        }
                                    )

                                    // Suppress direct finger touch when Virtual Trackpad mouse control is ON
                                    if (isTrackpadVisible) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .pointerInput(Unit) {
                                                    awaitPointerEventScope {
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            event.changes.forEach { it.consume() }
                                                        }
                                                    }
                                                }
                                                .testTag("pc_mode_touch_shield")
                                        )
                                    }

                                    // Thin Ubuntu progress bar on top of browser frame
                                    Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                                        VeyraLoadingIndicator(
                                            progress = currentTab.progress,
                                            visible = currentTab.isLoading
                                        )
                                    }

                                    currentTab.errorState?.let { err ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            VeyraErrorState(
                                                title = "Page Could Not Be Loaded",
                                                message = "${err.description}\n${err.failingUrl}",
                                                retryLabel = "Reload Page",
                                                onRetry = onReloadOrStop
                                            )
                                        }
                                    }
                                }
                            } else {
                                // Ubuntu Desktop Wallpaper + Desktop Shortcut Grid
                                UbuntuDesktopHomeSurface(
                                    preferences = preferences,
                                    faviconStates = faviconStates,
                                    isMinimizedNotice = isWindowMinimized,
                                    onOpenUrl = { url ->
                                        isWindowMinimized = false
                                        onOpenUrl(url)
                                    },
                                    onOpenSearchBar = { isSearchOverlayOpen = true }
                                )
                            }
                        }

                        // Collapsible Xfce4 Terminal / DevTools Drawer
                        AnimatedVisibility(visible = isTerminalOpen) {
                            XfceTerminalDevToolsPanel(
                                currentUrl = currentTab?.url.orEmpty(),
                                currentTitle = currentTab?.title.orEmpty(),
                                adBlockerSummary = adBlockerSummary,
                                viewportInfo = "1280px Desktop Simulation (GeckoView)",
                                onReload = onReloadOrStop,
                                onNavigateUrl = { url ->
                                    isWindowMinimized = false
                                    onSubmitUrl(url)
                                },
                                onClose = { isTerminalOpen = false }
                            )
                        }
                    }
                }
            }
        }

        // Right-Click Custom Context Menu anchored at cursor tip
        if (isContextMenuOpen) {
            PcContextMenuPopup(
                cursorPosPx = cursorPosPx,
                containerWidthPx = containerWidthPx,
                containerHeightPx = containerHeightPx,
                canGoBack = currentTab?.canGoBack == true,
                canGoForward = currentTab?.canGoForward == true,
                onBack = { onGoBack() },
                onForward = { onGoForward() },
                onReload = onReloadOrStop,
                onCopyUrl = {
                    val u = currentTab?.url.orEmpty()
                    if (u.isNotBlank()) copyUrlWithToast(context, u)
                },
                onOpenNewTab = {
                    isWindowMinimized = false
                    onNewTab(false)
                },
                onToggleTerminal = { isTerminalOpen = !isTerminalOpen },
                onDismiss = { isContextMenuOpen = false }
            )
        }

        // Draggable Semi-Transparent Virtual Trackpad Widget (Bottom-Right)
        if (isTrackpadVisible) {
            VirtualTrackpadWidget(
                containerWidthPx = containerWidthPx,
                containerHeightPx = containerHeightPx,
                onMoveCursorDelta = ::moveCursorBy,
                onLeftClick = {
                    isContextMenuOpen = false
                    clickPulseTrigger++
                    if (showWebContent) {
                        PcModeGeckoInputDispatcher.dispatchLeftClick(
                            geckoView = attachedGeckoView,
                            rootWindowPos = rootWindowPos,
                            cursorRootPx = cursorPosPx
                        )
                    }
                },
                onRightClick = {
                    isContextMenuOpen = !isContextMenuOpen
                },
                onScrollWheel = { delta ->
                    if (showWebContent) {
                        PcModeGeckoInputDispatcher.dispatchScroll(
                            geckoView = attachedGeckoView,
                            rootWindowPos = rootWindowPos,
                            cursorRootPx = cursorPosPx,
                            verticalScrollUnits = delta
                        )
                    }
                },
                onCloseTrackpad = { isTrackpadVisible = false }
            )
        }

        // Virtual PC Mouse Pointer Arrow SVG (`zIndex = 9999f`, non-blocking)
        VirtualMouseCursorOverlay(
            cursorPosPx = cursorPosPx,
            clickPulseTrigger = clickPulseTrigger,
            visible = isTrackpadVisible
        )

        // Chrome-Style Full-Screen Search / URL Edit Overlay (works cleanly inside PC Mode too)
        AnimatedVisibility(
            visible = isSearchOverlayOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            ChromeStyleUrlSearchOverlay(
                currentUrl = currentTab?.url.orEmpty(),
                currentTitle = currentTab?.title.orEmpty(),
                isPrivate = currentTab?.isIncognito == true,
                searchEngineName = preferences.searchEngine.displayName,
                recentSearches = recentSearches,
                history = history,
                bookmarks = bookmarks,
                faviconStates = faviconStates,
                onSubmitQueryOrUrl = { query ->
                    isWindowMinimized = false
                    onSubmitUrl(query)
                },
                onVoiceSearchClick = onVoiceSearchClick,
                onRemoveRecentSearch = onRemoveRecentSearch,
                onClearRecentSearches = onClearRecentSearches,
                onDismiss = { isSearchOverlayOpen = false }
            )
        }
    }

    if (isUrlLongPressSheetOpen && !currentTab?.url.isNullOrBlank()) {
        val url = currentTab?.url.orEmpty()
        val domainKey = FaviconDomainKey.normalize(url)
        UrlLongPressBottomSheet(
            url = url,
            title = currentTab?.title.orEmpty(),
            faviconState = domainKey?.let { faviconStates[it] },
            onDismiss = { isUrlLongPressSheetOpen = false },
            onCopy = {
                isUrlLongPressSheetOpen = false
                copyUrlWithToast(context, url)
            },
            onShare = {
                isUrlLongPressSheetOpen = false
                shareUrlViaAndroidSheet(context, url, currentTab?.title.orEmpty())
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UbuntuTopPanel(
    windowTitle: String,
    url: String,
    isSecure: Boolean,
    isLoading: Boolean,
    isPrivate: Boolean,
    isTrackpadVisible: Boolean,
    isMaximized: Boolean,
    batteryPercent: Int,
    timeLabel: String,
    onAddressClick: () -> Unit,
    onAddressLongPress: () -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleTrackpad: () -> Unit,
    onMinimizeWindow: () -> Unit,
    onMaximizeWindow: () -> Unit,
    onCloseWindow: () -> Unit
) {
    Surface(
        color = UbuntuPanelDark,
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .testTag("pc_mode_top_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Active Window Title Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.width(142.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isPrivate) Color(0xFFBA68C8) else UbuntuOrange)
                    )
                    Text(
                        text = windowTitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Inline Desktop URL Address Bar (Single-Click Search Overlay / Long-Press Copy & Share)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(11.dp))
                        .combinedClickable(
                            onClick = onAddressClick,
                            onLongClick = onAddressLongPress
                        )
                        .padding(horizontal = 8.dp)
                        .testTag("pc_mode_url_bar"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isPrivate) Icons.Default.Shield else if (isSecure) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = null,
                        tint = if (isSecure) VeyraSuccessGreen else VeyraWarningAmber,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = url.ifBlank { "Search or enter desktop URL (1280px)…" },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.5.sp
                        ),
                        color = if (url.isNotBlank()) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onReloadOrStop),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isLoading) Icons.Default.Close else Icons.Default.Refresh,
                            contentDescription = "Reload",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                // Trackpad Toggle Pill
                Row(
                    modifier = Modifier
                        .height(21.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isTrackpadVisible) UbuntuOrange.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.08f))
                        .border(
                            1.dp,
                            if (isTrackpadVisible) UbuntuOrange else Color.White.copy(alpha = 0.14f),
                            RoundedCornerShape(6.dp)
                        )
                        .clickable(onClick = onToggleTrackpad)
                        .padding(horizontal = 7.dp)
                        .testTag("pc_mode_trackpad_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Mouse,
                        contentDescription = stringResource(R.string.pc_mode_trackpad_toggle_desc),
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = if (isTrackpadVisible) "Cursor ON" else "Touch",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = Color.White
                    )
                }

                // Battery + Clock Widget
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (batteryPercent in 0..100) {
                        Icon(
                            imageVector = Icons.Default.BatteryFull,
                            contentDescription = "Battery $batteryPercent%",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "$batteryPercent%",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White
                    )
                }

                // Xfce Window Controls (Minimize, Maximize, Close)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    WindowControlDot(
                        icon = Icons.Default.Minimize,
                        contentDescription = "Minimize window",
                        bgColor = Color(0xFF474747),
                        onClick = onMinimizeWindow,
                        testTag = "pc_mode_window_minimize"
                    )
                    WindowControlDot(
                        icon = Icons.Default.CropSquare,
                        contentDescription = if (isMaximized) "Restore window" else "Maximize window",
                        bgColor = Color(0xFF474747),
                        onClick = onMaximizeWindow,
                        testTag = "pc_mode_window_maximize"
                    )
                    WindowControlDot(
                        icon = Icons.Default.Close,
                        contentDescription = "Close window",
                        bgColor = UbuntuOrange,
                        onClick = onCloseWindow,
                        testTag = "pc_mode_window_close"
                    )
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        }
    }
}

@Composable
private fun WindowControlDot(
    icon: ImageVector,
    contentDescription: String,
    bgColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(11.dp)
        )
    }
}

@Composable
private fun UbuntuLeftDock(
    tabs: List<BrowserTab>,
    activeTabId: String?,
    faviconStates: Map<String, FaviconState>,
    isTerminalOpen: Boolean,
    onNewTab: () -> Unit,
    onSelectTab: (String) -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onToggleTerminal: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitPcMode: () -> Unit
) {
    Surface(
        color = Color(0xE62C001E),
        modifier = Modifier
            .width(48.dp)
            .fillMaxHeight()
            .testTag("pc_mode_left_dock")
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // New Tab / App Launcher Button
                DockIconButton(
                    icon = Icons.Default.Add,
                    contentDescription = "New desktop tab",
                    tint = Color.White,
                    bgColor = UbuntuOrange,
                    isActive = false,
                    onClick = onNewTab,
                    testTag = "pc_dock_new_tab"
                )

                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )

                // Pinned / Open Browser Tabs with real favicons
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(tabs, key = { it.id }) { tab ->
                        val isActive = tab.id == activeTabId
                        val domainKey = FaviconDomainKey.normalize(tab.url)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isActive) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f)
                                )
                                .border(
                                    width = if (isActive) 1.5.dp else 0.dp,
                                    color = if (isActive) UbuntuOrange else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelectTab(tab.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (tab.url.isNotBlank() && !tab.isHomePage) {
                                VeyraFaviconIcon(
                                    siteUrl = tab.url,
                                    siteTitle = tab.title,
                                    faviconState = domainKey?.let { faviconStates[it] },
                                    size = 26.dp,
                                    iconPadding = 3.dp,
                                    cornerRadius = 7.dp
                                )
                            } else {
                                VeyraLogoMark(size = 24.dp, cornerRadius = 7.dp, showBorder = false)
                            }
                            if (isActive) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .width(3.dp)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(UbuntuOrange)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )

                DockIconButton(
                    icon = Icons.Default.Bookmark,
                    contentDescription = stringResource(R.string.bookmarks_tab),
                    tint = Color.White.copy(alpha = 0.9f),
                    bgColor = Color.White.copy(alpha = 0.08f),
                    isActive = false,
                    onClick = onOpenBookmarks,
                    testTag = "pc_dock_bookmarks"
                )
                DockIconButton(
                    icon = Icons.Default.History,
                    contentDescription = stringResource(R.string.history_tab),
                    tint = Color.White.copy(alpha = 0.9f),
                    bgColor = Color.White.copy(alpha = 0.08f),
                    isActive = false,
                    onClick = onOpenHistory,
                    testTag = "pc_dock_history"
                )
                DockIconButton(
                    icon = Icons.Default.Download,
                    contentDescription = stringResource(R.string.downloads_tab),
                    tint = Color.White.copy(alpha = 0.9f),
                    bgColor = Color.White.copy(alpha = 0.08f),
                    isActive = false,
                    onClick = onOpenDownloads,
                    testTag = "pc_dock_downloads"
                )
                DockIconButton(
                    icon = Icons.Default.Terminal,
                    contentDescription = stringResource(R.string.pc_mode_terminal_title),
                    tint = if (isTerminalOpen) Color.White else Color.White.copy(alpha = 0.9f),
                    bgColor = if (isTerminalOpen) UbuntuOrange else Color.White.copy(alpha = 0.08f),
                    isActive = isTerminalOpen,
                    onClick = onToggleTerminal,
                    testTag = "pc_dock_terminal"
                )
                DockIconButton(
                    icon = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.settings_title),
                    tint = Color.White.copy(alpha = 0.9f),
                    bgColor = Color.White.copy(alpha = 0.08f),
                    isActive = false,
                    onClick = onOpenSettings,
                    testTag = "pc_dock_settings"
                )

                Spacer(Modifier.height(2.dp))

                // Exit PC Mode Power Button at bottom of dock
                DockIconButton(
                    icon = Icons.Default.PowerSettingsNew,
                    contentDescription = stringResource(R.string.pc_mode_exit_button),
                    tint = Color(0xFFFF8A80),
                    bgColor = Color(0xFF4A1822),
                    isActive = false,
                    onClick = onExitPcMode,
                    testTag = "pc_dock_exit_power"
                )
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(Color.White.copy(alpha = 0.12f))
            )
        }
    }
}

@Composable
private fun DockIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    bgColor: Color,
    isActive: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(
                width = if (isActive) 1.dp else 0.dp,
                color = if (isActive) Color.White.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun UbuntuDesktopHomeSurface(
    preferences: BrowserPreferences,
    faviconStates: Map<String, FaviconState>,
    isMinimizedNotice: Boolean,
    onOpenUrl: (String) -> Unit,
    onOpenSearchBar: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VeyraLogoMark(size = 34.dp, cornerRadius = 10.dp, showBorder = true)
                Column {
                    Text(
                        text = if (isMinimizedNotice) "Ubuntu Xfce Desktop" else "VEYRA Desktop Workspace",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Text(
                        text = "1280px Desktop Simulation • GeckoView Engine • Virtual Mouse Ready",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }
            Surface(
                onClick = onOpenSearchBar,
                shape = RoundedCornerShape(18.dp),
                color = Color.White.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
            ) {
                Text(
                    text = "Search or Enter Desktop URL…",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // Desktop Application / Website Shortcuts Grid
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 108.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(preferences.customShortcuts, key = { it.url }) { shortcut ->
                val domainKey = FaviconDomainKey.normalize(shortcut.url)
                Surface(
                    onClick = { onOpenUrl(shortcut.url) },
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Black.copy(alpha = 0.24f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.height(94.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        VeyraFaviconIcon(
                            siteUrl = shortcut.url,
                            siteTitle = shortcut.title,
                            faviconState = domainKey?.let { faviconStates[it] },
                            fallbackIconUrl = shortcut.faviconUrl,
                            size = 38.dp,
                            iconPadding = 6.dp,
                            cornerRadius = 10.dp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = shortcut.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun XfceTerminalDevToolsPanel(
    currentUrl: String,
    currentTitle: String,
    adBlockerSummary: String,
    viewportInfo: String,
    onReload: () -> Unit,
    onNavigateUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    var cmdInput by remember { mutableStateOf("") }
    var terminalLog by remember(currentUrl, viewportInfo) {
        mutableStateOf(
            listOf(
                "veyra@ubuntu-xfce:~$ session status",
                "  viewport : $viewportInfo",
                "  adblock  : $adBlockerSummary",
                "  page     : ${currentTitle.ifBlank { "Desktop" }} (${currentUrl.ifBlank { "about:home" }})",
                "  commands : help | reload | open <url> | clear"
            )
        )
    }

    fun executeCommand(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        cmdInput = ""
        val lower = trimmed.lowercase()
        when {
            lower == "clear" -> terminalLog = listOf("veyra@ubuntu-xfce:~$ # cleared")
            lower == "reload" -> {
                terminalLog = terminalLog + "veyra@ubuntu-xfce:~$ reload" + "  Reloading active GeckoSession..."
                onReload()
            }
            lower == "help" -> {
                terminalLog = terminalLog + "veyra@ubuntu-xfce:~$ help" +
                    "  Available: help, reload, open <url>, status, clear"
            }
            lower == "status" -> {
                terminalLog = terminalLog + "veyra@ubuntu-xfce:~$ status" +
                    "  URL=$currentUrl | Viewport=$viewportInfo | AdBlock=$adBlockerSummary"
            }
            lower.startsWith("open ") -> {
                val target = trimmed.removePrefix("open ").removePrefix("OPEN ").trim()
                if (target.isNotEmpty()) {
                    terminalLog = terminalLog + "veyra@ubuntu-xfce:~$ open $target"
                    onNavigateUrl(target)
                }
            }
            else -> {
                terminalLog = terminalLog + "veyra@ubuntu-xfce:~$ $trimmed" +
                    "  Unknown command. Type 'help' or 'open <url>'."
            }
        }
    }

    Surface(
        color = Color(0xFF130B14),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
            .testTag("pc_mode_terminal_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(Color(0xFF261425))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "xfce4-terminal • VEYRA DevTools",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp
                    ),
                    color = Color(0xFFE0E0E0)
                )
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close terminal",
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier
                        .size(14.dp)
                        .clickable(onClick = onClose)
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                terminalLog.takeLast(14).forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp
                        ),
                        color = if (line.startsWith("veyra@")) Color(0xFF66E299) else Color(0xFFD5D2DC)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1A101B))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "veyra@xfce:~$ ",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp
                    ),
                    color = UbuntuOrange
                )
                BasicTextField(
                    value = cmdInput,
                    onValueChange = { cmdInput = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = Color.White
                    ),
                    cursorBrush = SolidColor(UbuntuOrange),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { executeCommand(cmdInput) }),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun formatCurrentTime(): String {
    return runCatching {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }.getOrDefault("12:00")
}

private fun readBatteryPercent(context: Context): Int {
    return runCatching {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
    }.getOrDefault(-1)
}
