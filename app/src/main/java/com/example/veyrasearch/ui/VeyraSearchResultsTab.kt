package com.example.veyrasearch.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.search.SearchEngineType
import com.example.search.SearchProviderCategoryResolver
import com.example.search.SearchResultCategory
import com.example.ui.navigation.LocalVeyraBottomChromePadding
import com.example.veyrasearch.model.VeyraSafeSearchLevel
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchResultState
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.model.VeyraSortOrder
import com.example.veyrasearch.model.VeyraTimeRange
import org.mozilla.geckoview.GeckoView

/**
 * Google-inspired mobile-first Search & Results Tab for VEYRA.
 * - Starts directly from the top with NO header, NO back button, NO Save/Filter controls.
 * - Pinned top search bar: Search icon left, editable query input, Voice Search mic right.
 * - Empty input displays clean vertical recent search history.
 * - Typing displays live debounced suggestions.
 * - Active results display horizontally scrollable provider-supported category tabs with a
 *   thin underline indicator directly beneath the search bar.
 * - Strictly respects the selected default Search Engine from Settings:
 *   - `VEYRA`: native Google-inspired organic results (optional real AI Overview, favicons,
 *     URLs, 3-dot menu, light-blue titles, snippets, genuine expandable details, thin dividers).
 *   - `Google` / `Bing` / `DuckDuckGo` / `Yandex` / `Brave` / `Yahoo` / `Custom`: renders the
 *     selected engine's real HTML results page directly inside VEYRA's GeckoView session.
 */
@Composable
fun VeyraSearchResultsTab(
    uiState: VeyraSearchUiState,
    isDesktopLayout: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onSelectCategory: (VeyraSearchCategory) -> Unit,
    onToggleFiltersPanel: () -> Unit,
    onUpdateSafeSearch: (VeyraSafeSearchLevel) -> Unit,
    onUpdateTimeRange: (VeyraTimeRange) -> Unit,
    onUpdateSortOrder: (VeyraSortOrder) -> Unit,
    onUpdateRegionCode: (String) -> Unit,
    onSelectPage: (Int) -> Unit,
    onToggleSaveSearch: () -> Unit,
    onOpenUrlInBrowser: (String) -> Unit,
    onOpenUrlInNewTab: ((String) -> Unit)? = null,
    onOpenWebmaster: () -> Unit,
    onRefreshSearch: () -> Unit = {},
    onVoiceSearchClick: () -> Unit = {},
    // Default search engine & live GeckoView integration (optional defaults keep existing tests clean)
    selectedSearchEngine: SearchEngineType = SearchEngineType.VEYRA,
    customSearchEngineUrl: String = "",
    activeProviderCategory: SearchResultCategory = SearchResultCategory.ALL,
    providerResultsUrl: String? = null,
    providerResultsTabId: String? = null,
    providerLoadingProgress: Int = 0,
    providerIsLoading: Boolean = false,
    providerIsOffline: Boolean = false,
    providerErrorMessage: String? = null,
    onSubmitProviderSearch: ((String, SearchResultCategory) -> Unit)? = null,
    onSelectProviderCategory: ((SearchResultCategory) -> Unit)? = null,
    onAttachGeckoView: ((String, GeckoView) -> Unit)? = null,
    onDetachGeckoView: ((GeckoView) -> Unit)? = null,
    onReloadProviderResults: (() -> Unit)? = null,
    onOpenProviderInFullBrowser: (() -> Unit)? = null,
    onPlayAiOverviewAudio: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var isInputFocused by remember { mutableStateOf(false) }
    var isEditingQuery by rememberSaveable { mutableStateOf(false) }

    val isExternalEngine = selectedSearchEngine != SearchEngineType.VEYRA && onSubmitProviderSearch != null
    val hasProviderResults = isExternalEngine && (!providerResultsUrl.isNullOrBlank() || !providerErrorMessage.isNullOrBlank())
    val hasVeyraResults = uiState.resultsState !is VeyraSearchResultState.Idle
    val hasActiveResults = hasProviderResults || hasVeyraResults

    val cleanQuery = uiState.searchQuery.trim()
    val showHistory = cleanQuery.isEmpty() && !hasProviderResults
    val showLiveSuggestions = cleanQuery.isNotEmpty() && (isEditingQuery || !hasActiveResults)
    val showCategoryStrip = hasActiveResults && !showLiveSuggestions && !showHistory

    val supportedCategories = remember(selectedSearchEngine) {
        SearchProviderCategoryResolver.supportedCategories(selectedSearchEngine)
    }
    val effectiveSelectedCategory = remember(selectedSearchEngine, activeProviderCategory, uiState.activeCategory) {
        val candidate = if (isExternalEngine) {
            activeProviderCategory
        } else {
            SearchResultCategory.fromVeyraCategory(uiState.activeCategory)
        }
        SearchProviderCategoryResolver.normalizeCategory(selectedSearchEngine, candidate)
    }

    val matchingLocalHistory = remember(cleanQuery, uiState.recentSearches) {
        if (cleanQuery.isEmpty()) emptyList()
        else uiState.recentSearches.filter { it.contains(cleanQuery, ignoreCase = true) }
    }

    fun executeSearch(rawQuery: String) {
        val target = rawQuery.trim()
        if (target.isEmpty()) return
        isEditingQuery = false
        focusManager.clearFocus()
        keyboardController?.hide()
        if (isExternalEngine && onSubmitProviderSearch != null) {
            onQueryChange(target)
            onSubmitProviderSearch(target, effectiveSelectedCategory)
        } else {
            onSubmitSearch(target)
        }
    }

    fun handleCategorySelection(category: SearchResultCategory) {
        isEditingQuery = false
        focusManager.clearFocus()
        keyboardController?.hide()
        if (isExternalEngine && onSelectProviderCategory != null) {
            onSelectProviderCategory(category)
        } else {
            val mapped = category.toVeyraCategoryOrNull()
            if (mapped != null) onSelectCategory(mapped)
        }
    }

    val horizontalPadding = if (isDesktopLayout) 24.dp else 16.dp
    val maxContentWidth = 820.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(if (!isDesktopLayout) Modifier.statusBarsPadding() else Modifier)
            .imePadding()
            .testTag("veyra_search_results_tab")
    ) {
        // Pinned Top Search Bar (NO header, NO back button, NO Save/Filter controls)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = if (isInputFocused) 1.25.dp else 0.9.dp,
                    color = if (isInputFocused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxContentWidth)
                    .height(50.dp)
                    .testTag("veyra_search_bar_container")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = if (isInputFocused) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (uiState.searchQuery.isEmpty()) {
                            Text(
                                text = "Search",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = uiState.searchQuery,
                            onValueChange = { updated ->
                                isEditingQuery = updated.isNotBlank()
                                onQueryChange(updated)
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { executeSearch(uiState.searchQuery) }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { focusState ->
                                    isInputFocused = focusState.isFocused
                                }
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type == KeyEventType.KeyUp &&
                                        (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                                    ) {
                                        executeSearch(uiState.searchQuery)
                                        true
                                    } else {
                                        false
                                    }
                                }
                                .testTag("veyra_search_tab_input")
                        )
                    }

                    IconButton(
                        onClick = onVoiceSearchClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("veyra_search_voice_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Voice search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // Horizontally scrollable provider-specific category tabs with thin underline indicator
        if (showCategoryStrip) {
            SearchCategoryTabStrip(
                categories = supportedCategories,
                selectedCategory = effectiveSelectedCategory,
                onSelectCategory = ::handleCategorySelection,
                horizontalPadding = horizontalPadding,
                maxContentWidth = maxContentWidth
            )
        } else if (showLiveSuggestions && uiState.isSuggestionsLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .testTag("veyra_search_suggestions_loading")
            )
        } else {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
        }

        val bottomChromePadding = LocalVeyraBottomChromePadding.current

        // Independently scrollable body below pinned search bar & categories
        when {
            showHistory -> {
                SearchHistoryList(
                    recentSearches = uiState.recentSearches,
                    horizontalPadding = horizontalPadding,
                    maxContentWidth = maxContentWidth,
                    bottomChromePadding = bottomChromePadding,
                    onSelectQuery = ::executeSearch,
                    modifier = Modifier.weight(1f)
                )
            }

            showLiveSuggestions -> {
                val displaySuggestions = if (cleanQuery.length < 2) {
                    matchingLocalHistory
                } else {
                    uiState.searchSuggestions
                }
                LiveSuggestionsList(
                    query = cleanQuery,
                    suggestions = displaySuggestions,
                    isLoading = uiState.isSuggestionsLoading,
                    errorMessage = uiState.suggestionsError,
                    horizontalPadding = horizontalPadding,
                    maxContentWidth = maxContentWidth,
                    bottomChromePadding = bottomChromePadding,
                    onSelectSuggestion = ::executeSearch,
                    modifier = Modifier.weight(1f)
                )
            }

            isExternalEngine -> {
                ProviderGeckoResultsPane(
                    providerName = if (selectedSearchEngine == SearchEngineType.CUSTOM && customSearchEngineUrl.isNotBlank()) {
                        SearchEngineType.resolveConfig(selectedSearchEngine, customSearchEngineUrl).displayName
                    } else {
                        selectedSearchEngine.displayName
                    },
                    resolvedUrl = providerResultsUrl.orEmpty(),
                    tabId = providerResultsTabId,
                    progress = providerLoadingProgress,
                    isLoading = providerIsLoading,
                    isOffline = providerIsOffline,
                    errorMessage = providerErrorMessage,
                    onAttachGeckoView = onAttachGeckoView ?: { _, _ -> },
                    onDetachGeckoView = onDetachGeckoView ?: {},
                    onReload = onReloadProviderResults ?: {},
                    onOpenInFullBrowser = onOpenProviderInFullBrowser ?: {},
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = bottomChromePadding)
                )
            }

            else -> {
                SearchResultsList(
                    uiState = uiState,
                    isDesktopLayout = isDesktopLayout,
                    horizontalPadding = horizontalPadding,
                    maxContentWidth = maxContentWidth,
                    bottomChromePadding = bottomChromePadding,
                    onSubmitSearch = ::executeSearch,
                    onSelectCategory = onSelectCategory,
                    onSelectPage = onSelectPage,
                    onOpenUrlInBrowser = onOpenUrlInBrowser,
                    onOpenUrlInNewTab = onOpenUrlInNewTab,
                    onOpenWebmaster = onOpenWebmaster,
                    onRefreshSearch = onRefreshSearch,
                    onPlayAiOverviewAudio = onPlayAiOverviewAudio,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SearchHistoryList(
    recentSearches: List<String>,
    horizontalPadding: Dp,
    maxContentWidth: Dp,
    bottomChromePadding: Dp = 0.dp,
    onSelectQuery: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (recentSearches.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding)
                .testTag("veyra_search_history_empty"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No recent searches",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .testTag("veyra_search_recent_history"),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp + bottomChromePadding)
    ) {
        items(recentSearches, key = { "history_$it" }) { recent ->
            SearchQueryRow(
                text = recent,
                horizontalPadding = horizontalPadding,
                maxContentWidth = maxContentWidth,
                onClick = { onSelectQuery(recent) },
                rowTag = "veyra_search_history_row"
            )
        }
    }
}

@Composable
private fun LiveSuggestionsList(
    query: String,
    suggestions: List<String>,
    isLoading: Boolean,
    errorMessage: String?,
    horizontalPadding: Dp,
    maxContentWidth: Dp,
    bottomChromePadding: Dp = 0.dp,
    onSelectSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        suggestions.isNotEmpty() -> {
            LazyColumn(
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("veyra_search_suggestions_list"),
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp + bottomChromePadding)
            ) {
                items(suggestions, key = { "suggestion_$it" }) { suggestion ->
                    SearchQueryRow(
                        text = suggestion,
                        horizontalPadding = horizontalPadding,
                        maxContentWidth = maxContentWidth,
                        onClick = { onSelectSuggestion(suggestion) },
                        rowTag = "veyra_search_suggestion_row"
                    )
                }
            }
        }

        isLoading -> {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 24.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxContentWidth),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Loading suggestions…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        !errorMessage.isNullOrBlank() -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("veyra_search_suggestions_error"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                SearchQueryRow(
                    text = query,
                    horizontalPadding = horizontalPadding,
                    maxContentWidth = maxContentWidth,
                    onClick = { onSelectSuggestion(query) },
                    rowTag = "veyra_search_direct_query_row"
                )
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxContentWidth)
                        .padding(horizontal = horizontalPadding, vertical = 12.dp)
                )
            }
        }

        else -> {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 24.dp)
                    .testTag("veyra_search_suggestions_empty"),
                contentAlignment = Alignment.TopCenter
            ) {
                Text(
                    text = if (query.length < 2) "Keep typing for suggestions" else "No suggestions found",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxContentWidth)
                )
            }
        }
    }
}

@Composable
private fun SearchQueryRow(
    text: String,
    horizontalPadding: Dp,
    maxContentWidth: Dp,
    onClick: () -> Unit,
    rowTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = maxContentWidth)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = horizontalPadding, vertical = 14.dp)
                .testTag(rowTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            modifier = Modifier.padding(start = horizontalPadding + 36.dp, end = horizontalPadding)
        )
    }
}

@Composable
private fun SearchResultsList(
    uiState: VeyraSearchUiState,
    isDesktopLayout: Boolean,
    horizontalPadding: Dp,
    maxContentWidth: Dp,
    bottomChromePadding: Dp = 0.dp,
    onSubmitSearch: (String) -> Unit,
    onSelectCategory: (VeyraSearchCategory) -> Unit,
    onSelectPage: (Int) -> Unit,
    onOpenUrlInBrowser: (String) -> Unit,
    onOpenUrlInNewTab: ((String) -> Unit)?,
    onOpenWebmaster: () -> Unit,
    onRefreshSearch: () -> Unit,
    onPlayAiOverviewAudio: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val cleanQuery = uiState.searchQuery.trim()
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .testTag("veyra_search_results_list"),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = 8.dp,
            bottom = 16.dp + bottomChromePadding
        ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (val state = uiState.resultsState) {
            VeyraSearchResultState.Idle -> Unit

            is VeyraSearchResultState.Loading -> {
                item(key = "search_loading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = maxContentWidth)
                            .padding(vertical = 24.dp)
                            .testTag("veyra_search_loading_state"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.2.dp)
                        Text(
                            text = "Searching ${state.category.label} for \"${state.query}\"…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            is VeyraSearchResultState.BackendNotConfigured -> {
                item(key = "search_not_configured") {
                    Box(modifier = Modifier.padding(top = 8.dp)) {
                        SearchStatusBlock(
                            icon = Icons.Default.Public,
                            title = "VEYRA Search API Ready (Not Connected Yet)",
                            body = "${state.detail}\n\nQuery: \"${state.query}\" • Category: ${state.category.label} • " +
                                "SafeSearch: ${uiState.filters.safeSearch.label} • Page ${uiState.currentPage}",
                            primaryActionLabel = "Open Webmaster Console",
                            onPrimaryAction = onOpenWebmaster,
                            secondaryActionLabel = "Retry",
                            onSecondaryAction = { onSubmitSearch(state.query) },
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .testTag("veyra_search_unconfigured_state")
                        )
                    }
                }
            }

            is VeyraSearchResultState.Empty -> {
                item(key = "search_empty") {
                    val isMediaCategory = state.category != VeyraSearchCategory.WEB
                    Box(modifier = Modifier.padding(top = 8.dp)) {
                        SearchStatusBlock(
                            icon = Icons.Default.Search,
                            title = "No ${state.category.label} results found",
                            body = if (isMediaCategory) {
                                "${state.category.label} indexing is not populated yet in the VEYRA index. Switch to All to search live indexed pages for \"${state.query}\"."
                            } else {
                                "No indexed entries matched \"${state.query}\". Try broadening your keywords."
                            },
                            primaryActionLabel = if (isMediaCategory) "Show All" else "Submit Website",
                            onPrimaryAction = {
                                if (isMediaCategory) onSelectCategory(VeyraSearchCategory.WEB) else onOpenWebmaster()
                            },
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .testTag("veyra_search_empty_state")
                        )
                    }
                }
            }

            is VeyraSearchResultState.Error -> {
                item(key = "search_error") {
                    Box(modifier = Modifier.padding(top = 8.dp)) {
                        SearchStatusBlock(
                            icon = if (state.isOffline) Icons.Default.WifiOff else Icons.Default.ErrorOutline,
                            title = if (state.isOffline) "You're Offline" else "Search Request Failed",
                            body = state.message,
                            primaryActionLabel = "Retry",
                            onPrimaryAction = { onSubmitSearch(state.query) },
                            isError = !state.isOffline,
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .testTag(if (state.isOffline) "veyra_search_offline_state" else "veyra_search_error_state")
                        )
                    }
                }
            }

            is VeyraSearchResultState.Success -> {
                // Optional AI Overview — rendered ONLY when a real provider supplies non-blank content
                val aiOverview = state.aiOverview
                if (aiOverview != null && aiOverview.summary.isNotBlank() && state.category == VeyraSearchCategory.WEB) {
                    item(key = "search_ai_overview") {
                        AiOverviewSection(
                            overview = aiOverview,
                            onOpenSource = onOpenUrlInBrowser,
                            onPlayAudio = onPlayAiOverviewAudio,
                            modifier = Modifier.widthIn(max = maxContentWidth)
                        )
                    }
                }

                item(key = "search_results_summary") {
                    val resultNoun = if (state.totalResults == 1) "result" else "results"
                    val indexSuffix = uiState.searchIndexStats?.let { " • ${it.indexedPagesCount} pages indexed" }.orEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = maxContentWidth)
                            .testTag("veyra_search_results_summary"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${state.totalResults} $resultNoun for \"${state.query}\"$indexSuffix",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onRefreshSearch,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("veyra_search_refresh_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh live search results",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                when (state.category) {
                    VeyraSearchCategory.WEB -> {
                        items(state.webResults, key = { it.id }) { item ->
                            GoogleStyleWebResultRow(
                                result = item,
                                onClick = { onOpenUrlInBrowser(item.url) },
                                onOpenInNewTab = onOpenUrlInNewTab?.let { openNew -> { openNew(item.url) } },
                                modifier = Modifier.widthIn(max = maxContentWidth)
                            )
                        }
                    }

                    VeyraSearchCategory.IMAGES -> {
                        items(state.imageResults.chunked(if (isDesktopLayout) 3 else 2)) { rowItems ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = maxContentWidth)
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { img ->
                                    GoogleStyleImageResultTile(
                                        result = img,
                                        onClick = { onOpenUrlInBrowser(img.sourcePageUrl) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                val missing = (if (isDesktopLayout) 3 else 2) - rowItems.size
                                repeat(missing) { Spacer(modifier = Modifier.weight(1f)) }
                            }
                        }
                    }

                    VeyraSearchCategory.NEWS -> {
                        items(state.newsResults, key = { it.id }) { news ->
                            GoogleStyleNewsResultRow(
                                result = news,
                                onClick = { onOpenUrlInBrowser(news.url) },
                                modifier = Modifier.widthIn(max = maxContentWidth)
                            )
                        }
                    }
                }

                if (state.relatedSearches.isNotEmpty()) {
                    item(key = "search_related_queries") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = maxContentWidth)
                                .padding(top = 14.dp)
                                .testTag("veyra_search_related_section"),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Related searches",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                            state.relatedSearches.forEach { related ->
                                SearchQueryRow(
                                    text = related,
                                    horizontalPadding = 0.dp,
                                    maxContentWidth = maxContentWidth,
                                    onClick = { onSubmitSearch(related) },
                                    rowTag = "veyra_search_related_row"
                                )
                            }
                        }
                    }
                }
            }
        }

        val successState = uiState.resultsState as? VeyraSearchResultState.Success
        if (cleanQuery.isNotEmpty() && successState != null) {
            item(key = "search_pagination") {
                SearchPaginationRow(
                    currentPage = successState.page,
                    totalPages = successState.totalPages,
                    hasNextPage = successState.hasNextPage,
                    onSelectPage = onSelectPage,
                    modifier = Modifier.widthIn(max = maxContentWidth)
                )
            }
        }
    }
}
