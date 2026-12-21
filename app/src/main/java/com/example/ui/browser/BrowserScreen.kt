package com.example.ui.browser

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.GeckoViewAuthConfigurator
import com.example.database.BookmarkEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraAIIcon
import com.example.designsystem.VeyraAddressBar
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraLoadingIndicator
import com.example.designsystem.VeyraTabCountButton
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.ghost.GhostSessionSnapshot
import com.example.ghost.GhostShieldState
import com.example.navigation.LibrarySection
import com.example.network.NetworkSnapshot
import com.example.reader.ReadingModeAppearance
import com.example.reader.ReadingModeFontFamily
import com.example.reader.ReadingModeLineSpacing
import com.example.reader.ReadingModeTheme
import com.example.reader.ReadingModeUiState
import com.example.tabs.BrowserTab
import com.example.ui.theme.VeyraChromeBlue
import org.mozilla.geckoview.GeckoView

/**
 * Exact Material 3 browser viewport powered by Mozilla GeckoView:
 * - Pill-shaped Omnibox (#F1F3F4 light / #303134 dark), optional Home button, rounded-square
 *   Tab Counter (showing ":D" for 100+ tabs), and exact 3-dot Overflow Popup Menu.
 * - Ultra-thin 2dp #1A73E8 loading progress bar directly beneath the toolbar.
 * - GPU-accelerated smooth auto-hide/reveal toolbar synced to GeckoView scroll position.
 * - Circular Material pull-to-refresh spinner at top of viewport when scrollY <= 2.
 * - Inline Find-in-Page bar with real current/total match counter from GeckoSession.FinderResult.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    tab: BrowserTab,
    tabCount: Int,
    isBookmarked: Boolean,
    isFindInPageVisible: Boolean,
    unreadNotificationCount: Int,
    accountTitle: String? = null,
    onOpenAccount: () -> Unit = {},
    onAttachGeckoView: (String, GeckoView) -> Unit,
    onDetachGeckoView: (GeckoView) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onGoBack: () -> Boolean,
    onGoForward: () -> Unit = {},
    onGoHome: () -> Unit,
    onReloadOrStop: () -> Unit,
    onDownloadCurrentPage: () -> Unit = {},
    onToggleBookmark: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onOpenTabs: () -> Unit,
    onNewTab: (Boolean) -> Unit,
    onOpenLibrary: (LibrarySection) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSiteSettings: () -> Unit,
    onOpenNotificationCenter: () -> Unit,
    onToggleFindInPage: (Boolean) -> Unit,
    onUpdateFindQuery: (String) -> Unit,
    onFindNext: (Boolean) -> Unit,
    findMatchState: Pair<Int, Int> = 0 to 0,
    activeTabScrollY: Int = 0,
    showHomeButton: Boolean = true,
    toolbarShortcut: com.example.settings.ToolbarShortcutAction = com.example.settings.ToolbarShortcutAction.HOME,
    onResolveSslError: (Boolean) -> Unit,
    onOpenInCustomTab: () -> Unit,
    onOpenShortcutSheet: () -> Unit = {},
    adBlockerMenuSummary: String? = null,
    onOpenPrivateDnsAdBlocker: () -> Unit = {},
    searchEngineName: String = "Google",
    recentSearches: List<String> = emptyList(),
    history: List<HistoryEntity> = emptyList(),
    bookmarks: List<BookmarkEntity> = emptyList(),
    faviconStates: Map<String, FaviconState> = emptyMap(),
    onVoiceSearchClick: () -> Unit = {},
    onRemoveRecentSearch: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    isPcModeEnabled: Boolean = false,
    onTogglePcMode: (Boolean) -> Unit = {},
    incognitoTabCount: Int = 0,
    onTogglePrivateMode: (Boolean) -> Unit = {},
    onEndIncognitoSession: () -> Unit = {},
    ghostSession: GhostSessionSnapshot = GhostSessionSnapshot(),
    ghostShield: GhostShieldState = GhostShieldState(),
    onOpenGhostControlCenter: () -> Unit = {},
    onExecuteGhostPanic: () -> Unit = {},
    onSavePageToPrivateStorage: () -> Unit = {},
    onSaveBookmarkToPrivateStorage: () -> Unit = {},
    onOpenPrivateStorage: () -> Unit = {},
    onLockGhostNow: () -> Unit = {},
    networkSnapshot: NetworkSnapshot = NetworkSnapshot(),
    onRetryWithConnectivityCheck: () -> Unit = onReloadOrStop,
    onOpenCaptivePortalLogin: () -> Unit = {},
    onGoBackToSafety: () -> Unit = { if (!onGoBack()) onGoHome() },
    readingModeState: ReadingModeUiState = ReadingModeUiState.Inactive,
    readingModeAppearance: ReadingModeAppearance = ReadingModeAppearance(),
    onToggleReadingMode: () -> Unit = {},
    onExitReadingMode: () -> Unit = {},
    onRetryReadingMode: () -> Unit = {},
    onUpdateReadingModeTheme: (ReadingModeTheme) -> Unit = {},
    onUpdateReadingModeFontFamily: (ReadingModeFontFamily) -> Unit = {},
    onUpdateReadingModeFontSizePercent: (Int) -> Unit = {},
    onUpdateReadingModeLineSpacing: (ReadingModeLineSpacing) -> Unit = {},
    onOpenAiAssistant: (() -> Unit)? = null,
    onSummarizePageWithAi: (() -> Unit)? = null,
    onAskAiAboutPage: (() -> Unit)? = null,
    onExplainSelectedTextWithAi: (() -> Unit)? = null,
    onTranslateSelectedTextWithAi: (() -> Unit)? = null,
    liveSearchSuggestions: List<String> = emptyList(),
    onLiveSearchQueryChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    var isSearchOverlayOpen by remember { mutableStateOf(false) }
    var isUrlLongPressSheetOpen by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var isMenuOpen by remember { mutableStateOf(false) }

    val isWebArticleEligible = remember(tab.isHomePage, tab.url, tab.errorState) {
        !tab.isHomePage &&
            tab.errorState == null &&
            (tab.url.startsWith("http://", ignoreCase = true) ||
                tab.url.startsWith("https://", ignoreCase = true))
    }
    val isReadingModeForThisTab = readingModeState.isActive && readingModeState.activeTabId == tab.id

    // Exit Reading Mode automatically when switching tabs or navigating away to a different URL.
    LaunchedEffect(tab.id, tab.url, readingModeState) {
        if (!readingModeState.isActive) return@LaunchedEffect
        val stateTabId = readingModeState.activeTabId
        val stateUrl = when (readingModeState) {
            is ReadingModeUiState.Loading -> readingModeState.url
            is ReadingModeUiState.Ready -> readingModeState.article.url
            is ReadingModeUiState.Unavailable -> readingModeState.url
            ReadingModeUiState.Inactive -> ""
        }
        val tabChanged = stateTabId != null && stateTabId != tab.id
        val urlChanged = stateUrl.isNotBlank() &&
            tab.url.isNotBlank() &&
            !tab.url.equals(stateUrl, ignoreCase = true)
        if (tabChanged || urlChanged || tab.isHomePage) {
            onExitReadingMode()
        }
    }

    // Hardware-accelerated top toolbar auto-hide/reveal synced to GeckoView scrollY
    var lastScrollY by remember(tab.id) { mutableIntStateOf(0) }
    var toolbarVisible by remember(tab.id) { mutableStateOf(true) }

    LaunchedEffect(activeTabScrollY, tab.isLoading, isFindInPageVisible, isMenuOpen, isReadingModeForThisTab) {
        if (tab.isLoading || isFindInPageVisible || isMenuOpen || isReadingModeForThisTab || activeTabScrollY <= 16) {
            toolbarVisible = true
        } else {
            val delta = activeTabScrollY - lastScrollY
            if (delta > 36 && activeTabScrollY > 96) {
                toolbarVisible = false
            } else if (delta < -20) {
                toolbarVisible = true
            }
        }
        lastScrollY = activeTabScrollY
    }

    // Circular Material Pull-to-Refresh gesture state (active only at top of page)
    val pullThresholdPx = with(density) { 84.dp.toPx() }
    var pullDragPx by remember { mutableFloatStateOf(0f) }
    val pullFraction = (pullDragPx / pullThresholdPx).coerceIn(0f, 1.25f)
    val animatedToolbarHeight by animateDpAsState(
        targetValue = if (toolbarVisible) 56.dp else 0.dp,
        animationSpec = tween(durationMillis = 180),
        label = "chrome_toolbar_height"
    )
    val animatedToolbarAlpha by animateFloatAsState(
        targetValue = if (toolbarVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "chrome_toolbar_alpha"
    )

    BackHandler {
        when {
            isMenuOpen -> isMenuOpen = false
            isUrlLongPressSheetOpen -> isUrlLongPressSheetOpen = false
            isSearchOverlayOpen -> {
                focusManager.clearFocus()
                isSearchOverlayOpen = false
            }
            isFindInPageVisible -> {
                findQuery = ""
                onToggleFindInPage(false)
            }
            isReadingModeForThisTab -> onExitReadingMode()
            else -> onGoBack()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .imePadding()
        ) {
            // Status bar inset backing + Auto-hiding Material 3 Top Toolbar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .testTag("browser_top_toolbar")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (animatedToolbarHeight > 0.dp) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(animatedToolbarHeight)
                                .graphicsLayer {
                                    alpha = animatedToolbarAlpha
                                }
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (showHomeButton) {
                                VeyraIconButton(
                                    icon = Icons.Default.Home,
                                    contentDescription = stringResource(R.string.home_desc),
                                    onClick = onGoHome,
                                    testTag = "browser_home_button"
                                )
                            }

                            VeyraAddressBar(
                                url = tab.url,
                                title = tab.title,
                                isSecure = tab.isSecure,
                                isLoading = tab.isLoading,
                                isPrivate = tab.isIncognito,
                                securityLevel = tab.securityState.level,
                                onAddressClick = {
                                    isUrlLongPressSheetOpen = false
                                    isSearchOverlayOpen = true
                                },
                                onAddressLongPress = {
                                    if (tab.url.isNotBlank()) {
                                        isUrlLongPressSheetOpen = true
                                    }
                                },
                                onSiteInfoClick = onOpenSiteSettings,
                                onReloadOrStop = onReloadOrStop,
                                showReadingModeAction = isWebArticleEligible,
                                isReadingModeActive = isReadingModeForThisTab,
                                onToggleReadingMode = onToggleReadingMode,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = if (showHomeButton) 0.dp else 8.dp)
                            )

                            if (onOpenAiAssistant != null) {
                                IconButton(
                                    onClick = onOpenAiAssistant,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("browser_ai_helper_button")
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(
                                            width = 0.75.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            VeyraAIIcon(
                                                size = 19.dp,
                                                contentDescription = stringResource(R.string.ai_helper_open_desc)
                                            )
                                        }
                                    }
                                }
                            }

                            if (toolbarShortcut != com.example.settings.ToolbarShortcutAction.HOME) {
                                val (shortcutIcon, shortcutDesc, shortcutAction) = when (toolbarShortcut) {
                                    com.example.settings.ToolbarShortcutAction.NEW_TAB -> Triple(
                                        Icons.Default.Add,
                                        "New tab",
                                        { onNewTab(tab.isIncognito) }
                                    )
                                    com.example.settings.ToolbarShortcutAction.SHARE -> Triple(
                                        Icons.Default.Share,
                                        "Share page",
                                        {
                                            if (tab.url.isNotBlank()) {
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_SUBJECT, tab.title)
                                                    putExtra(Intent.EXTRA_TEXT, tab.url)
                                                }
                                                runCatching {
                                                    context.startActivity(Intent.createChooser(shareIntent, "Share link"))
                                                }
                                            }
                                        }
                                    )
                                    com.example.settings.ToolbarShortcutAction.VOICE -> Triple(
                                        Icons.Default.Mic,
                                        "Voice search",
                                        onVoiceSearchClick
                                    )
                                    com.example.settings.ToolbarShortcutAction.PC_MODE -> Triple(
                                        Icons.Default.DesktopWindows,
                                        "Toggle desktop mode",
                                        onToggleDesktopMode
                                    )
                                    com.example.settings.ToolbarShortcutAction.BOOKMARK -> Triple(
                                        if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                        if (isBookmarked) "Remove bookmark" else "Add bookmark",
                                        onToggleBookmark
                                    )
                                    com.example.settings.ToolbarShortcutAction.HOME -> Triple(
                                        Icons.Default.Home,
                                        "Home",
                                        onGoHome
                                    )
                                }
                                VeyraIconButton(
                                    icon = shortcutIcon,
                                    contentDescription = shortcutDesc,
                                    onClick = shortcutAction,
                                    testTag = "browser_toolbar_shortcut_button"
                                )
                            }

                            VeyraTabCountButton(
                                tabCount = tabCount,
                                onClick = onOpenTabs,
                                contentDescription = stringResource(R.string.tabs_desc),
                                testTag = "browser_tabs_button"
                            )

                            Box {
                                VeyraIconButton(
                                    icon = Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.more_options_desc),
                                    onClick = { isMenuOpen = true },
                                    testTag = "browser_menu_button"
                                )
                                ChromeOverflowMenu(
                                    expanded = isMenuOpen,
                                    onDismiss = { isMenuOpen = false },
                                    canGoForward = tab.canGoForward,
                                    isBookmarked = isBookmarked,
                                    isLoading = tab.isLoading,
                                    isDesktopMode = tab.isDesktopMode,
                                    isOnWebPage = !tab.isHomePage && tab.url.isNotBlank(),
                                    onGoForward = { onGoForward() },
                                    onToggleBookmark = onToggleBookmark,
                                    onDownloadPage = onDownloadCurrentPage,
                                    onOpenPageInfo = onOpenSiteSettings,
                                    onReloadOrStop = onReloadOrStop,
                                    onNewTab = { onNewTab(false) },
                                    onNewIncognitoTab = { onNewTab(true) },
                                    onOpenHistory = { onOpenLibrary(LibrarySection.HISTORY) },
                                    onOpenDownloads = { onOpenLibrary(LibrarySection.DOWNLOADS) },
                                    onOpenBookmarks = { onOpenLibrary(LibrarySection.BOOKMARKS) },
                                    onOpenRecentTabs = { onOpenLibrary(LibrarySection.CLOSED_TABS) },
                                    onShare = {
                                        if (tab.url.isNotBlank()) {
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, tab.title)
                                                putExtra(Intent.EXTRA_TEXT, tab.url)
                                            }
                                            runCatching {
                                                context.startActivity(
                                                    Intent.createChooser(shareIntent, "Share via Veyra")
                                                )
                                            }
                                        }
                                    },
                                    onFindInPage = { onToggleFindInPage(true) },
                                    onToggleDesktopSite = onToggleDesktopMode,
                                    onOpenSettings = onOpenSettings,
                                    isReadingModeActive = isReadingModeForThisTab,
                                    onToggleReadingMode = onToggleReadingMode,
                                    onSummarizePageWithAi = onSummarizePageWithAi,
                                    onAskAiAboutPage = onAskAiAboutPage,
                                    onExplainSelectedTextWithAi = onExplainSelectedTextWithAi,
                                    onTranslateSelectedTextWithAi = onTranslateSelectedTextWithAi
                                )
                            }
                        }
                    }

                    // Ultra-thin 2dp #1A73E8 loading progress bar directly beneath the toolbar
                    VeyraLoadingIndicator(progress = tab.progress, visible = tab.isLoading)
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
            }

            // Inline Find-in-Page Bar with real match counter (e.g., 1/5)
            AnimatedVisibility(visible = isFindInPageVisible) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("find_in_page_bar")
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    if (findQuery.isEmpty()) {
                                        Text(
                                            text = "Find in page",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    BasicTextField(
                                        value = findQuery,
                                        onValueChange = {
                                            findQuery = it
                                            onUpdateFindQuery(it)
                                        },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(VeyraChromeBlue),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("find_in_page_input")
                                    )
                                }
                                if (findQuery.isNotBlank()) {
                                    val (currentMatch, totalMatches) = findMatchState
                                    Text(
                                        text = "$currentMatch/$totalMatches",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 12.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .padding(start = 8.dp)
                                            .testTag("find_in_page_counter")
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onFindNext(false) },
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("find_in_page_prev")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = "Previous match",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = { onFindNext(true) },
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("find_in_page_next")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Next match",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = {
                                    findQuery = ""
                                    onToggleFindInPage(false)
                                },
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("find_in_page_close")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close find in page",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }

            // Full-Height Mozilla GeckoView Web Surface + Circular Pull-to-Refresh Spinner
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("veyra_geckoview_surface"),
                    factory = { ctx ->
                        GeckoView(ctx).also { gv ->
                            GeckoViewAuthConfigurator.configureForAuthAndAutofill(
                                geckoView = gv,
                                hostContext = ctx,
                                isIncognito = tab.isIncognito
                            )
                            gv.tag = tab.id
                            onAttachGeckoView(tab.id, gv)
                        }
                    },
                    update = { gv ->
                        GeckoViewAuthConfigurator.configureForAuthAndAutofill(
                            geckoView = gv,
                            hostContext = context,
                            isIncognito = tab.isIncognito
                        )
                        if (gv.tag != tab.id || gv.session == null) {
                            gv.tag = tab.id
                            onAttachGeckoView(tab.id, gv)
                        }
                    },
                    onRelease = { gv ->
                        gv.tag = null
                        GeckoViewAuthConfigurator.clearActivityContextDelegate(gv)
                        onDetachGeckoView(gv)
                    }
                )

                // Top-edge pull-to-refresh gesture strip active ONLY when page is scrolled to the very top
                if (activeTabScrollY <= 2 && tab.errorState == null && !tab.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .align(Alignment.TopCenter)
                            .pointerInput(tab.id, activeTabScrollY) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        if (pullDragPx >= pullThresholdPx) {
                                            onReloadOrStop()
                                        }
                                        pullDragPx = 0f
                                    },
                                    onDragCancel = { pullDragPx = 0f },
                                    onVerticalDrag = { _, dragAmount ->
                                        if (dragAmount > 0f || pullDragPx > 0f) {
                                            pullDragPx = (pullDragPx + dragAmount * 0.65f)
                                                .coerceIn(0f, pullThresholdPx * 1.4f)
                                        }
                                    }
                                )
                            }
                            .testTag("browser_pull_to_refresh_zone")
                    )
                }

                // Circular Material Pull-to-Refresh Spinner Indicator
                if (pullFraction > 0.08f) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = (12 + (pullFraction * 36)).dp)
                            .size(40.dp)
                            .graphicsLayer {
                                alpha = pullFraction.coerceIn(0f, 1f)
                                scaleX = (0.7f + 0.3f * pullFraction.coerceIn(0f, 1f))
                                scaleY = (0.7f + 0.3f * pullFraction.coerceIn(0f, 1f))
                            }
                            .testTag("browser_pull_to_refresh_spinner")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            CircularProgressIndicator(
                                progress = { pullFraction.coerceIn(0.1f, 1f) },
                                strokeWidth = 2.6.dp,
                                color = VeyraChromeBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Real Security Interstitial (SSL / Safe Browsing) vs Actionable Offline / Captive Portal overlay
                tab.errorState?.let { errorState ->
                    if (errorState.category.isSecurityBlock) {
                        VeyraSecurityInterstitialOverlay(
                            errorState = errorState,
                            onGoBackToSafety = onGoBackToSafety
                        )
                    } else {
                        VeyraNetworkErrorOverlay(
                            errorState = errorState,
                            networkSnapshot = networkSnapshot,
                            onRetry = onRetryWithConnectivityCheck,
                            onOpenCaptivePortal = onOpenCaptivePortalLogin,
                            onGoHome = onGoHome
                        )
                    }
                }

                // Chrome Simplified View / Reading Mode overlay (keeps live GeckoView session intact underneath)
                androidx.compose.animation.AnimatedVisibility(
                    visible = isReadingModeForThisTab,
                    enter = fadeIn(animationSpec = tween(160)),
                    exit = fadeOut(animationSpec = tween(130))
                ) {
                    ChromeReadingModeView(
                        state = readingModeState,
                        appearance = readingModeAppearance,
                        onExitReadingMode = onExitReadingMode,
                        onRetryExtraction = onRetryReadingMode,
                        onShareArticle = { shareTitle, shareUrl ->
                            if (shareUrl.isNotBlank()) {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, shareTitle)
                                    putExtra(Intent.EXTRA_TEXT, shareUrl)
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "Share via Veyra")
                                    )
                                }
                            }
                        },
                        onSelectTheme = onUpdateReadingModeTheme,
                        onSelectFontFamily = onUpdateReadingModeFontFamily,
                        onFontSizePercentChange = onUpdateReadingModeFontSizePercent,
                        onSelectLineSpacing = onUpdateReadingModeLineSpacing,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Full-Screen Omnibox Search / URL Edit Mode Overlay
        AnimatedVisibility(
            visible = isSearchOverlayOpen,
            enter = fadeIn(animationSpec = tween(140)),
            exit = fadeOut(animationSpec = tween(110))
        ) {
            ChromeStyleUrlSearchOverlay(
                currentUrl = tab.url,
                currentTitle = tab.title,
                isPrivate = tab.isIncognito,
                searchEngineName = searchEngineName,
                recentSearches = recentSearches,
                history = history,
                bookmarks = bookmarks,
                faviconStates = faviconStates,
                liveSearchSuggestions = liveSearchSuggestions,
                onLiveSearchQueryChanged = onLiveSearchQueryChanged,
                onSubmitQueryOrUrl = { query -> onSubmitUrl(query) },
                onVoiceSearchClick = onVoiceSearchClick,
                onRemoveRecentSearch = onRemoveRecentSearch,
                onClearRecentSearches = onClearRecentSearches,
                onDismiss = { isSearchOverlayOpen = false }
            )
        }
    }

    // Long-Press (Hold) URL Bar Bottom Sheet: Copy & Share
    if (isUrlLongPressSheetOpen && tab.url.isNotBlank()) {
        val currentDomainKey = FaviconDomainKey.normalize(tab.url)
        UrlLongPressBottomSheet(
            url = tab.url,
            title = tab.title,
            faviconState = currentDomainKey?.let { faviconStates[it] },
            onDismiss = { isUrlLongPressSheetOpen = false },
            onCopy = {
                isUrlLongPressSheetOpen = false
                copyUrlWithToast(context, tab.url)
            },
            onShare = {
                isUrlLongPressSheetOpen = false
                shareUrlViaAndroidSheet(context, tab.url, tab.title)
            }
        )
    }

    // SSL Warning Dialog
    if (tab.pendingSslError != null) {
        AlertDialog(
            onDismissRequest = { onResolveSslError(false) },
            title = { Text(stringResource(R.string.ssl_warning_title)) },
            text = { Text(stringResource(R.string.ssl_warning_message)) },
            confirmButton = {
                TextButton(onClick = { onResolveSslError(false) }) {
                    Text(stringResource(R.string.go_back_safety))
                }
            },
            dismissButton = {
                TextButton(onClick = { onResolveSslError(true) }) {
                    Text(
                        text = stringResource(R.string.proceed_anyway),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        )
    }
}
