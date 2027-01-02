package com.example.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ads.AdMobConfig
import com.example.ads.DiscoverFeedEntry
import com.example.ads.DiscoverNativeAdController
import com.example.ads.NativeAdSlotState
import com.example.ads.buildDiscoverFeedEntries
import com.example.database.BookmarkEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraAIIconBadge
import com.example.designsystem.VeyraFaviconIcon
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraTabCountButton
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.ghost.GhostSessionSnapshot
import com.example.ghost.GhostShieldState
import com.example.homepage.data.DiscoverArticleEntity
import com.example.homepage.discover.DiscoverCategory
import com.example.homepage.discover.DiscoverFilter
import com.example.homepage.discover.DiscoverLanguage
import com.example.homepage.discover.DiscoverUiState
import com.example.homepage.weather.CitySearchResult
import com.example.homepage.weather.WeatherUiState
import com.example.navigation.LibrarySection
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumFeature
import com.example.search.SearchEngineType
import com.example.search.SearchUrlResolver
import com.example.settings.BrowserPreferences
import com.example.settings.HomeShortcut
import com.example.ui.browser.ChromeOverflowMenu
import com.example.ui.browser.OmniboxAutocompleteEngine
import com.example.ui.navigation.rememberDynamicChromeState
import com.example.ui.theme.VeyraChromeBlue
import com.example.ui.theme.VeyraErrorRed
import com.example.veyrasearch.model.VeyraSearchTab

/**
 * VEYRA Homepage V2 — Strict 4-section architecture:
 * 1. VEYRA branding
 * 2. Google-style Search Bar (URL/search detection, suggestions, voice search, clear input)
 * 3. Compact Live Weather Card (approximate-first location, Open-Meteo, manual city, offline cache)
 * 4. VEYRA Discover Personalized News Feed (local Room cache, on-device ranker, English & Hindi)
 *
 * Website shortcuts, speed dials, and recently/most visited homepage widgets are completely removed.
 * All browser Bookmarks, History, Tabs, Settings, and Incognito capabilities remain intact.
 */
@Composable
fun HomeScreen(
    preferences: BrowserPreferences,
    isPrivate: Boolean,
    tabCount: Int,
    recentHistory: List<HistoryEntity>,
    bookmarks: List<BookmarkEntity>,
    unreadNotificationCount: Int,
    faviconStates: Map<String, FaviconState> = emptyMap(),
    recentSearches: List<String> = emptyList(),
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
    onAddCustomShortcut: (String, String) -> Unit = { _, _ -> },
    onRemoveCustomShortcut: (HomeShortcut) -> Unit = {},
    onEditCustomShortcut: (HomeShortcut, String, String) -> Unit = { _, _, _ -> },
    onTogglePcMode: (Boolean) -> Unit = {},
    incognitoTabCount: Int = 0,
    onTogglePrivateMode: (Boolean) -> Unit = {},
    onEndIncognitoSession: () -> Unit = {},
    ghostSession: GhostSessionSnapshot = GhostSessionSnapshot(),
    ghostShield: GhostShieldState = GhostShieldState(),
    privateStorageFileCount: Int = 0,
    onOpenGhostControlCenter: () -> Unit = {},
    onExecuteGhostPanic: () -> Unit = {},
    onOpenPrivateStorage: () -> Unit = {},
    premiumEntitlement: PremiumEntitlementSnapshot = PremiumEntitlementSnapshot(),
    onOpenPremium: (PremiumFeature?) -> Unit = {},
    // Homepage V2 Live Weather & VEYRA Discover state + callbacks
    weatherUiState: WeatherUiState = WeatherUiState.PermissionRequired(),
    cityPickerState: CityPickerUiState = CityPickerUiState(),
    discoverUiState: DiscoverUiState = DiscoverUiState(isInitialLoading = false),
    onHomepageOpened: () -> Unit = {},
    onLocationPermissionResult: (Boolean) -> Unit = {},
    onRefreshWeather: () -> Unit = {},
    onCitySearchQueryChange: (String) -> Unit = {},
    onSelectManualCity: (CitySearchResult) -> Unit = {},
    onUseDeviceLocationForWeather: () -> Unit = {},
    onClearCityPicker: () -> Unit = {},
    onRefreshDiscover: () -> Unit = {},
    onSelectDiscoverFilter: (DiscoverFilter) -> Unit = {},
    onLoadMoreDiscover: () -> Unit = {},
    onDiscoverArticleClick: (DiscoverArticleEntity) -> Unit = { onOpenUrl(it.rawUrl) },
    onToggleSaveDiscoverArticle: (DiscoverArticleEntity) -> Unit = {},
    onHideDiscoverStory: (DiscoverArticleEntity) -> Unit = {},
    onNotInterestedDiscoverTopic: (DiscoverArticleEntity) -> Unit = {},
    onLessFromDiscoverSource: (DiscoverArticleEntity) -> Unit = {},
    onMoreFromDiscoverTopic: (DiscoverArticleEntity) -> Unit = {},
    onReportDiscoverContent: (DiscoverArticleEntity) -> Unit = {},
    onToggleDiscoverInterest: (DiscoverCategory, Boolean) -> Unit = { _, _ -> },
    onToggleDiscoverLanguage: (DiscoverLanguage, Boolean) -> Unit = { _, _ -> },
    onResetDiscoverPersonalization: () -> Unit = {},
    onOpenAiAssistant: (() -> Unit)? = null,
    onOpenVeyraSection: ((VeyraSearchTab) -> Unit)? = null,
    veyraSearchSuggestions: List<String> = emptyList(),
    onVeyraHomeQueryChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isMenuOpen by remember { mutableStateOf(false) }
    var isCityPickerOpen by remember { mutableStateOf(false) }
    var isManageInterestsOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // Lifecycle-scoped native ad controller (never instantiated in Private / Incognito mode)
    val nativeAdController = remember(isPrivate) {
        if (!isPrivate && AdMobConfig.NATIVE_FEED_ADS_ENABLED) {
            DiscoverNativeAdController(context)
        } else {
            null
        }
    }
    DisposableEffect(nativeAdController) {
        onDispose {
            nativeAdController?.releaseAll()
        }
    }

    val shouldIncludeNativeAds = !isPrivate &&
        nativeAdController != null &&
        !discoverUiState.isOffline &&
        discoverUiState.selectedFilter != DiscoverFilter.Saved

    val discoverFeedEntries = remember(discoverUiState.paginatedArticles, shouldIncludeNativeAds) {
        buildDiscoverFeedEntries(
            articles = discoverUiState.paginatedArticles,
            includeAds = shouldIncludeNativeAds
        )
    }

    val activeAdSlotKeys = remember(discoverFeedEntries) {
        discoverFeedEntries
            .filterIsInstance<DiscoverFeedEntry.NativeAdSlot>()
            .mapTo(HashSet()) { it.slotKey }
    }
    LaunchedEffect(nativeAdController, activeAdSlotKeys) {
        nativeAdController?.pruneUnusedSlots(activeAdSlotKeys)
    }

    // Request approximate location permission first (never asking for fine GPS unless needed)
    val approximateLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onLocationPermissionResult(granted)
    }

    // Trigger stale weather & Discover checks whenever Homepage V2 opens in normal mode
    LaunchedEffect(isPrivate) {
        if (!isPrivate) {
            onHomepageOpened()
        }
    }

    // Auto-paginate when scrolling near the end of Discover articles
    val shouldLoadMore by remember(discoverUiState.hasMorePages, discoverUiState.paginatedArticles.size) {
        derivedStateOf {
            if (!discoverUiState.hasMorePages) return@derivedStateOf false
            val lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val totalItems = listState.layoutInfo.totalItemsCount
            totalItems > 4 && lastVisibleIndex >= totalItems - 3
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            onLoadMoreDiscover()
        }
    }

    fun submitQuery(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        focusManager.clearFocus()
        if (onSearchSubmit(trimmed)) {
            searchQuery = ""
        }
    }

    val inlineAutocomplete = remember(searchQuery, bookmarks, recentHistory, isPrivate) {
        if (searchQuery.trim().length < 2) null
        else OmniboxAutocompleteEngine.computeInlineAutocomplete(
            typedInput = searchQuery,
            bookmarks = bookmarks,
            history = recentHistory,
            isPrivate = isPrivate
        )
    }

    val matchingRecentSearches = remember(searchQuery, recentSearches, isPrivate) {
        val q = searchQuery.trim()
        if (q.isEmpty() || isPrivate) emptyList()
        else recentSearches.filter { it.contains(q, ignoreCase = true) }.take(3)
    }

    val liveSiteSuggestions = remember(searchQuery, bookmarks, recentHistory, isPrivate) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else {
            val seen = LinkedHashSet<String>()
            buildList {
                bookmarks.filter {
                    it.title.contains(q, ignoreCase = true) || it.url.contains(q, ignoreCase = true)
                }.take(3).forEach { b ->
                    if (seen.add(b.url)) add(b.title.ifBlank { SearchUrlResolver.extractHost(b.url) } to b.url)
                }
                if (!isPrivate) {
                    recentHistory.filter {
                        it.title.contains(q, ignoreCase = true) || it.url.contains(q, ignoreCase = true)
                    }.take(3).forEach { h ->
                        if (seen.add(h.url)) add(h.title.ifBlank { SearchUrlResolver.extractHost(h.url) } to h.url)
                    }
                }
            }.take(4)
        }
    }

    val density = LocalDensity.current
    val topBarHeight = 52.dp
    val topGuardPx = remember(density) { with(density) { 48.dp.toPx() } }
    val hasUnifiedBottomNav = onOpenVeyraSection != null
    val chromeState = rememberDynamicChromeState(
        canHideChrome = {
            if (isPrivate) {
                false
            } else {
                listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > topGuardPx
            }
        }
    )
    val isAtTop by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= topGuardPx
        }
    }
    LaunchedEffect(isAtTop, isPrivate) {
        if (isAtTop || isPrivate) {
            chromeState.showChrome()
        }
    }
    var measuredBottomNavHeight by remember { mutableStateOf(80.dp) }
    val navBarsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val feedBottomPadding = when {
        chromeState.isImeVisible -> 16.dp
        hasUnifiedBottomNav && chromeState.isScrollChromeVisible -> measuredBottomNavHeight + 16.dp
        hasUnifiedBottomNav -> navBarsBottom + 16.dp
        else -> 24.dp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("home_screen_root")
    ) {
        // Main full-bleed scrollable content area (uses freed space when top/bottom chrome hides)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .imePadding()
                .then(
                    if (!hasUnifiedBottomNav) {
                        Modifier.navigationBarsPadding()
                    } else {
                        Modifier
                    }
                )
                .nestedScroll(chromeState.nestedScrollConnection)
        ) {
            val isWide = maxWidth >= 600.dp
            val isCompactControlsRow = maxWidth < 420.dp
            val horizontalPadding = if (isWide) 20.dp else 10.dp
            val contentMaxWidth = 760.dp

            if (isPrivate) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = topBarHeight + 16.dp,
                        bottom = feedBottomPadding
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    item(key = "incognito_content") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 560.dp)
                        ) {
                            IncognitoNewTabContent(
                                incognitoTabCount = incognitoTabCount.coerceAtLeast(1),
                                searchQuery = searchQuery,
                                isSearchSubmitting = isSearchSubmitting,
                                onQueryChange = {
                                    searchQuery = it
                                    if (searchError != null) onClearSearchError()
                                },
                                onSubmit = { submitQuery(searchQuery) },
                                onVoiceSearch = onVoiceSearchClick,
                                onOpenAiHelper = onOpenAiAssistant,
                                onExitIncognito = { onTogglePrivateMode(false) },
                                onEndIncognitoSession = onEndIncognitoSession
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("home_v2_feed_list"),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = topBarHeight + if (isWide) 12.dp else 4.dp,
                        bottom = feedBottomPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // ==================== 1. VEYRA HANGING BRANDING ====================
                    item(key = "section_branding") {
                            Box(
                                contentAlignment = Alignment.TopCenter,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = contentMaxWidth)
                                    .padding(bottom = 4.dp)
                                    .testTag("ntp_veyra_brand_header")
                            ) {
                                HangingVeyraWordmark(
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        // ==================== 2. WIDER SEARCH BAR + 3-CONTROL ROW ====================
                        item(key = "section_search") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = contentMaxWidth),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val isVeyraDefault = preferences.searchEngine == SearchEngineType.VEYRA
                                ChromeNtpSearchPill(
                                    query = searchQuery,
                                    inlineAutocompleteSuffix = inlineAutocomplete?.completionSuffix,
                                    isPrivate = false,
                                    isSubmitting = isSearchSubmitting,
                                    placeholder = if (isVeyraDefault) {
                                        "Search with VEYRA Search or type URL"
                                    } else {
                                        "Search or type URL"
                                    },
                                    onQueryChange = {
                                        searchQuery = it
                                        if (searchError != null) onClearSearchError()
                                        if (isVeyraDefault) {
                                            onVeyraHomeQueryChanged(it)
                                        }
                                    },
                                    onSubmit = { submitQuery(searchQuery) },
                                    onVoiceSearch = onVoiceSearchClick
                                )

                                // Single horizontal row: AI Helper | Incognito Mode | Weather
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("home_primary_controls_row"),
                                    horizontalArrangement = Arrangement.spacedBy(if (isCompactControlsRow) 6.dp else 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    HomeAiHelperTile(
                                        onClick = { onOpenAiAssistant?.invoke() },
                                        enabled = onOpenAiAssistant != null,
                                        compactLayout = isCompactControlsRow,
                                        modifier = Modifier.weight(1f)
                                    )

                                    HomeIncognitoTile(
                                        isPrivate = isPrivate,
                                        onClick = { onTogglePrivateMode(!isPrivate) },
                                        compactLayout = isCompactControlsRow,
                                        modifier = Modifier.weight(1f)
                                    )

                                    HomeCompactWeatherControl(
                                        state = weatherUiState,
                                        onRequestLocationPermission = {
                                            approximateLocationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                        },
                                        onOpenCityPicker = { isCityPickerOpen = true },
                                        onRefresh = onRefreshWeather,
                                        compactLayout = isCompactControlsRow,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                if (!searchError.isNullOrBlank()) {
                                    Text(
                                        text = searchError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VeyraErrorRed,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp)
                                    )
                                }

                                val activeVeyraSuggestions = remember(isVeyraDefault, searchQuery, veyraSearchSuggestions) {
                                    if (!isVeyraDefault || searchQuery.trim().length < 2) emptyList()
                                    else veyraSearchSuggestions.filter { it.isNotBlank() }.take(5)
                                }

                                if (inlineAutocomplete != null || activeVeyraSuggestions.isNotEmpty() || matchingRecentSearches.isNotEmpty() || liveSiteSuggestions.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                                        shadowElevation = 2.dp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ntp_autocomplete_dropdown")
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            if (inlineAutocomplete != null) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { submitQuery(inlineAutocomplete.fullUrl) }
                                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Language,
                                                        contentDescription = null,
                                                        tint = VeyraChromeBlue,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = inlineAutocomplete.displayDomain,
                                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = inlineAutocomplete.fullUrl,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }

                                            activeVeyraSuggestions.forEachIndexed { idx, suggestion ->
                                                if (idx > 0 || inlineAutocomplete != null) {
                                                    HorizontalDivider(
                                                        thickness = 0.5.dp,
                                                        color = MaterialTheme.colorScheme.outlineVariant
                                                    )
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .defaultMinSize(minHeight = 48.dp)
                                                        .clickable { submitQuery(suggestion) }
                                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                                        .testTag("ntp_veyra_suggestion_row"),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Search,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                    Text(
                                                        text = suggestion,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }

                                            matchingRecentSearches.forEachIndexed { idx, recentQuery ->
                                                if (idx > 0 || inlineAutocomplete != null || activeVeyraSuggestions.isNotEmpty()) {
                                                    HorizontalDivider(
                                                        thickness = 0.5.dp,
                                                        color = MaterialTheme.colorScheme.outlineVariant
                                                    )
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { submitQuery(recentQuery) }
                                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.History,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                    Text(
                                                        text = recentQuery,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }

                                            liveSiteSuggestions.forEach { (title, url) ->
                                                if (url != inlineAutocomplete?.fullUrl) {
                                                    HorizontalDivider(
                                                        thickness = 0.5.dp,
                                                        color = MaterialTheme.colorScheme.outlineVariant
                                                    )
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { submitQuery(url) }
                                                            .padding(horizontal = 16.dp, vertical = 11.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                    ) {
                                                        val domainKey = FaviconDomainKey.normalize(url)
                                                        VeyraFaviconIcon(
                                                            siteUrl = url,
                                                            siteTitle = title,
                                                            faviconState = domainKey?.let { faviconStates[it] },
                                                            size = 24.dp,
                                                            iconPadding = 3.dp,
                                                            cornerRadius = 6.dp
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = title,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                text = SearchUrlResolver.extractHost(url),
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

                        // ==================== 3. VEYRA DISCOVER NEWS FEED ====================
                        item(key = "section_discover_header") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = contentMaxWidth)
                                    .padding(top = 6.dp)
                                    .testTag("home_discover_section"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DiscoverSectionHeader(
                                    isRefreshing = discoverUiState.isRefreshing,
                                    isOffline = discoverUiState.isOffline,
                                    onManageInterests = { isManageInterestsOpen = true },
                                    onRefresh = onRefreshDiscover
                                )
                                DiscoverFilterBar(
                                    selectedFilter = discoverUiState.selectedFilter,
                                    savedCount = discoverUiState.savedCount,
                                    onSelectFilter = onSelectDiscoverFilter
                                )
                            }
                        }

                        when {
                            discoverUiState.isInitialLoading -> {
                                items(3, key = { "skeleton_$it" }) {
                                    DiscoverSkeletonCard(
                                        modifier = Modifier.widthIn(max = contentMaxWidth)
                                    )
                                }
                            }

                            discoverUiState.paginatedArticles.isEmpty() -> {
                                item(key = "discover_empty") {
                                    val isSavedTab = discoverUiState.selectedFilter == DiscoverFilter.Saved
                                    DiscoverEmptyOrErrorCard(
                                        title = when {
                                            isSavedTab -> "No saved stories yet"
                                            !discoverUiState.errorMessage.isNullOrBlank() -> "Unable to load Discover"
                                            else -> "No stories for this filter"
                                        },
                                        message = when {
                                            isSavedTab -> "Tap the bookmark icon on any Discover story to keep it here for offline reading."
                                            !discoverUiState.errorMessage.isNullOrBlank() -> discoverUiState.errorMessage
                                            else -> "Try refreshing or updating your followed topics and languages."
                                        },
                                        primaryLabel = if (isSavedTab) "Browse For you" else "Refresh feed",
                                        onPrimaryClick = {
                                            if (isSavedTab) {
                                                onSelectDiscoverFilter(DiscoverFilter.ForYou)
                                            } else {
                                                onRefreshDiscover()
                                            }
                                        },
                                        secondaryLabel = if (isSavedTab) null else "Manage interests",
                                        onSecondaryClick = if (isSavedTab) null else {
                                            { isManageInterestsOpen = true }
                                        },
                                        modifier = Modifier.widthIn(max = contentMaxWidth)
                                    )
                                }
                            }

                            else -> {
                                val visibleFeedEntries = discoverFeedEntries.filter { entry ->
                                    if (entry is DiscoverFeedEntry.NativeAdSlot) {
                                        nativeAdController?.stateFor(entry.slotKey) !is NativeAdSlotState.Failed
                                    } else {
                                        true
                                    }
                                }

                                items(
                                    items = visibleFeedEntries,
                                    key = { entry -> entry.stableKey },
                                    contentType = { entry ->
                                        when (entry) {
                                            is DiscoverFeedEntry.Article -> "discover_article"
                                            is DiscoverFeedEntry.NativeAdSlot -> "discover_native_ad"
                                        }
                                    }
                                ) { entry ->
                                    when (entry) {
                                        is DiscoverFeedEntry.Article -> {
                                            val article = entry.entity
                                            DiscoverNewsCard(
                                                article = article,
                                                onOpenArticle = { clicked ->
                                                    onDiscoverArticleClick(clicked)
                                                    onOpenUrl(clicked.rawUrl)
                                                },
                                                onToggleSave = onToggleSaveDiscoverArticle,
                                                onHideStory = onHideDiscoverStory,
                                                onNotInterestedTopic = onNotInterestedDiscoverTopic,
                                                onLessFromSource = onLessFromDiscoverSource,
                                                onMoreFromTopic = onMoreFromDiscoverTopic,
                                                onReportContent = onReportDiscoverContent,
                                                modifier = Modifier.widthIn(max = contentMaxWidth)
                                            )
                                        }

                                        is DiscoverFeedEntry.NativeAdSlot -> {
                                            val controller = nativeAdController
                                            if (controller != null) {
                                                LaunchedEffect(controller, entry.slotKey) {
                                                    controller.requestAdIfNeeded(entry.slotKey)
                                                }
                                                when (val adState = controller.stateFor(entry.slotKey)) {
                                                    null, is NativeAdSlotState.Loading -> {
                                                        DiscoverNativeAdLoadingCard(
                                                            slotKey = entry.slotKey,
                                                            modifier = Modifier.widthIn(max = contentMaxWidth)
                                                        )
                                                    }

                                                    is NativeAdSlotState.Loaded -> {
                                                        DiscoverNativeAdCard(
                                                            slotKey = entry.slotKey,
                                                            nativeAd = adState.nativeAd,
                                                            modifier = Modifier.widthIn(max = contentMaxWidth)
                                                        )
                                                    }

                                                    is NativeAdSlotState.Failed -> {
                                                        // Filtered out above to avoid leaving an empty card or gap
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (discoverUiState.hasMorePages) {
                                    item(key = "discover_load_more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .widthIn(max = contentMaxWidth)
                                                .padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            OutlinedButton(
                                                onClick = onLoadMoreDiscover,
                                                shape = RoundedCornerShape(2.dp),
                                                modifier = Modifier.testTag("discover_load_more_button")
                                            ) {
                                                Text("More stories")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

        // Translucent status bar scrim so scrolled news cards remain readable behind system icons
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
                .align(Alignment.TopCenter)
        )

        // Dynamic Top App UI Header (slides smoothly away when scrolling down, returns on scroll up)
        AnimatedVisibility(
            visible = chromeState.isTopChromeVisible,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                initialOffsetY = { -it }
            ) + fadeIn(animationSpec = tween(durationMillis = 180)),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                targetOffsetY = { -it }
            ) + fadeOut(animationSpec = tween(durationMillis = 150)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .testTag("home_dynamic_top_bar")
        ) {
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topBarHeight)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.weight(1f))

                    VeyraTabCountButton(
                        tabCount = tabCount,
                        onClick = onOpenTabs,
                        contentDescription = stringResource(R.string.tabs_desc),
                        testTag = "home_tabs_button"
                    )

                    Box {
                        VeyraIconButton(
                            icon = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.more_options_desc),
                            onClick = { isMenuOpen = true },
                            testTag = "home_menu_button"
                        )
                        ChromeOverflowMenu(
                            expanded = isMenuOpen,
                            onDismiss = { isMenuOpen = false },
                            canGoForward = false,
                            isBookmarked = false,
                            isLoading = false,
                            isDesktopMode = false,
                            isOnWebPage = false,
                            onGoForward = {},
                            onToggleBookmark = {},
                            onDownloadPage = {},
                            onOpenPageInfo = {},
                            onReloadOrStop = {},
                            onNewTab = { onNewTab(false) },
                            onNewIncognitoTab = { onNewTab(true) },
                            onOpenHistory = { onOpenLibrary(LibrarySection.HISTORY) },
                            onOpenDownloads = { onOpenLibrary(LibrarySection.DOWNLOADS) },
                            onOpenBookmarks = { onOpenLibrary(LibrarySection.BOOKMARKS) },
                            onOpenRecentTabs = { onOpenLibrary(LibrarySection.CLOSED_TABS) },
                            onShare = {},
                            onFindInPage = {},
                            onToggleDesktopSite = {},
                            onOpenSettings = onOpenSettings
                        )
                    }
                }
            }
        }

        // Dynamic Bottom Navigation Bar:
        // Strictly removed from composition whenever Android keyboard is open so tabs never
        // float above or overlap the keyboard; animates smoothly on scroll when keyboard is closed.
        if (hasUnifiedBottomNav && !chromeState.isImeVisible) {
            AnimatedVisibility(
                visible = chromeState.isScrollChromeVisible,
                enter = slideInVertically(
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    initialOffsetY = { it }
                ) + fadeIn(animationSpec = tween(durationMillis = 180)),
                exit = slideOutVertically(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    targetOffsetY = { it }
                ) + fadeOut(animationSpec = tween(durationMillis = 150)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .testTag("home_dynamic_bottom_bar_container")
            ) {
                HomeUnifiedBottomNavigationBar(
                    selectedTab = VeyraSearchTab.HOME,
                    onSelectTab = onOpenVeyraSection,
                    modifier = Modifier.onSizeChanged { size ->
                        if (size.height > 0) {
                            measuredBottomNavHeight = with(density) { size.height.toDp() }
                        }
                    }
                )
            }
        }
    }

    if (isCityPickerOpen) {
        WeatherCityPickerDialog(
            pickerState = cityPickerState,
            onQueryChange = onCitySearchQueryChange,
            onSelectCity = { city ->
                onSelectManualCity(city)
                isCityPickerOpen = false
            },
            onUseDeviceLocation = {
                isCityPickerOpen = false
                onUseDeviceLocationForWeather()
            },
            onDismiss = {
                onClearCityPicker()
                isCityPickerOpen = false
            }
        )
    }

    if (isManageInterestsOpen) {
        DiscoverManageInterestsDialog(
            selectedInterests = discoverUiState.selectedInterests,
            selectedLanguages = discoverUiState.selectedLanguages,
            onToggleInterest = onToggleDiscoverInterest,
            onToggleLanguage = onToggleDiscoverLanguage,
            onResetPersonalization = {
                onResetDiscoverPersonalization()
                isManageInterestsOpen = false
            },
            onDismiss = { isManageInterestsOpen = false }
        )
    }
}

@Composable
private fun ChromeNtpSearchPill(
    query: String,
    inlineAutocompleteSuffix: String?,
    isPrivate: Boolean,
    isSubmitting: Boolean,
    placeholder: String = "Search or type URL",
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onVoiceSearch: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .testTag("ntp_search_pill")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isPrivate) Icons.Default.Shield else Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (!inlineAutocompleteSuffix.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = query,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                color = androidx.compose.ui.graphics.Color.Transparent
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = inlineAutocompleteSuffix,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            ),
                            maxLines = 1
                        )
                    }
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    enabled = !isSubmitting,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(VeyraChromeBlue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyUp &&
                                (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                            ) {
                                onSubmit()
                                true
                            } else {
                                false
                            }
                        }
                        .testTag("home_search_input")
                )
            }

            if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(20.dp),
                    strokeWidth = 2.2.dp,
                    color = VeyraChromeBlue
                )
            } else if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.testTag("home_search_clear")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.search_clear_desc),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = onSubmit,
                    modifier = Modifier.testTag("home_search_submit")
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.search_submit_desc),
                        tint = VeyraChromeBlue,
                        modifier = Modifier.size(21.dp)
                    )
                }
            } else {
                IconButton(
                    onClick = onVoiceSearch,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("home_voice_search")
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = stringResource(R.string.voice_search_desc),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeAiHelperTile(
    onClick: () -> Unit,
    enabled: Boolean,
    compactLayout: Boolean = false,
    modifier: Modifier = Modifier
) {
    val contentAlpha = if (enabled) 1f else 0.52f
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .heightIn(min = if (compactLayout) 62.dp else 56.dp)
            .testTag("home_ai_helper_button")
    ) {
        if (compactLayout) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                VeyraAIIconBadge(
                    containerSize = 20.dp,
                    iconSize = 12.dp,
                    cornerRadius = 5.dp
                )
                Text(
                    text = stringResource(R.string.ai_assistant_title),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        lineHeight = 13.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VeyraAIIconBadge(
                    containerSize = 26.dp,
                    iconSize = 15.dp,
                    cornerRadius = 6.dp
                )
                Text(
                    text = stringResource(R.string.ai_assistant_title),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        lineHeight = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun HomeIncognitoTile(
    isPrivate: Boolean,
    onClick: () -> Unit,
    compactLayout: Boolean = false,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isPrivate) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = if (isPrivate) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (isPrivate) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        border = BorderStroke(0.75.dp, borderColor),
        modifier = modifier
            .heightIn(min = if (compactLayout) 62.dp else 56.dp)
            .testTag("home_private_mode_toggle")
    ) {
        if (compactLayout) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IncognitoHatIcon(
                    tint = contentColor,
                    size = 19.dp
                )
                Text(
                    text = if (isPrivate) "Incognito On" else "Incognito",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        lineHeight = 13.sp
                    ),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IncognitoHatIcon(
                    tint = contentColor,
                    size = 20.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = "Incognito",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            lineHeight = 15.sp
                        ),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isPrivate) {
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                lineHeight = 12.sp
                            ),
                            color = contentColor.copy(alpha = 0.8f),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean, recognizable Incognito hat-and-glasses icon rendered with Compose Canvas so it stays
 * razor-sharp at any density and adapts automatically to light, dark, and active states.
 */
@Composable
private fun IncognitoHatIcon(
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        // Hat crown
        val hatPath = Path().apply {
            moveTo(w * 0.24f, h * 0.45f)
            lineTo(w * 0.34f, h * 0.16f)
            quadraticTo(w * 0.50f, h * 0.21f, w * 0.66f, h * 0.16f)
            lineTo(w * 0.76f, h * 0.45f)
            close()
        }
        drawPath(path = hatPath, color = tint)

        // Hat brim
        drawLine(
            color = tint,
            start = Offset(w * 0.08f, h * 0.49f),
            end = Offset(w * 0.92f, h * 0.49f),
            strokeWidth = h * 0.095f,
            cap = StrokeCap.Round
        )

        // Glasses lenses & bridge
        val lensRadius = w * 0.145f
        val lensY = h * 0.73f
        val leftX = w * 0.30f
        val rightX = w * 0.70f
        val strokeWidth = w * 0.085f

        drawCircle(
            color = tint,
            radius = lensRadius,
            center = Offset(leftX, lensY),
            style = Stroke(width = strokeWidth)
        )
        drawCircle(
            color = tint,
            radius = lensRadius,
            center = Offset(rightX, lensY),
            style = Stroke(width = strokeWidth)
        )
        drawLine(
            color = tint,
            start = Offset(leftX + lensRadius, lensY),
            end = Offset(rightX - lensRadius, lensY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun HomeAiHelperButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF3B82F6).copy(alpha = 0.36f),
                    Color(0xFF6366F1).copy(alpha = 0.34f),
                    Color(0xFF8B5CF6).copy(alpha = 0.36f)
                )
            )
        ),
        shadowElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .testTag("home_ai_helper_button")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF2563EB).copy(alpha = 0.06f),
                            Color(0xFF6366F1).copy(alpha = 0.07f),
                            Color(0xFF8B5CF6).copy(alpha = 0.06f)
                        )
                    )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            VeyraAIIconBadge(
                containerSize = 38.dp,
                iconSize = 21.dp,
                cornerRadius = 11.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.ai_assistant_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.ai_helper_home_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.ai_helper_open_desc),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeUnifiedBottomNavigationBar(
    selectedTab: VeyraSearchTab,
    onSelectTab: (VeyraSearchTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_unified_nav_strip")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 620.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        VeyraSearchTab.entries.forEach { tab ->
                            val isSelected = tab == selectedTab
                            val icon = when (tab) {
                                VeyraSearchTab.HOME -> if (isSelected) Icons.Filled.Home else Icons.Outlined.Home
                                VeyraSearchTab.SEARCH -> if (isSelected) Icons.Filled.Search else Icons.Outlined.Search
                                VeyraSearchTab.WEBMASTER -> if (isSelected) Icons.Filled.Public else Icons.Outlined.Public
                                VeyraSearchTab.PROFILE -> if (isSelected) Icons.Filled.Person else Icons.Outlined.Person
                            }
                            Surface(
                                selected = isSelected,
                                onClick = { onSelectTab(tab) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("home_unified_nav_${tab.name.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = tab.label,
                                        tint = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                        ),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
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

@Composable
private fun IncognitoNewTabContent(
    incognitoTabCount: Int,
    searchQuery: String,
    isSearchSubmitting: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onVoiceSearch: () -> Unit,
    onOpenAiHelper: (() -> Unit)? = null,
    onExitIncognito: () -> Unit,
    onEndIncognitoSession: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = "Incognito mode",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(36.dp)
            )
        }

        Text(
            text = "You've gone Incognito",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Normal,
                fontSize = 23.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        ChromeNtpSearchPill(
            query = searchQuery,
            inlineAutocompleteSuffix = null,
            isPrivate = true,
            isSubmitting = isSearchSubmitting,
            onQueryChange = onQueryChange,
            onSubmit = onSubmit,
            onVoiceSearch = onVoiceSearch
        )

        if (onOpenAiHelper != null) {
            HomeAiHelperButton(
                onClick = onOpenAiHelper
            )
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_incognito_privacy_card")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Veyra won't save:",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "• Your browsing history\n• Cookies and site data\n• Information entered in forms",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "Your activity might still be visible to websites you visit, your employer or school, or your internet service provider.",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onExitIncognito,
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("home_exit_incognito_button")
            ) {
                Text("Standard tabs")
            }
            OutlinedButton(
                onClick = onEndIncognitoSession,
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("home_close_incognito_tabs_button")
            ) {
                Text("Close Incognito ($incognitoTabCount)")
            }
        }
    }
}
