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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.veyrasearch.model.VeyraImageResult
import com.example.veyrasearch.model.VeyraNewsResult
import com.example.veyrasearch.model.VeyraSafeSearchLevel
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchResultState
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.model.VeyraSortOrder
import com.example.veyrasearch.model.VeyraTimeRange
import com.example.veyrasearch.model.VeyraWebResult

/**
 * Minimalist Google-style Search Tab for VEYRA Search.
 * - Starts directly from the top with no header, back button, or toolbar.
 * - Pinned full-width search bar containing only: Search icon, text input ("Search"), and Voice Search mic.
 * - Empty input displays recent search history as a clean vertical list (no rounded cards per item).
 * - Typing replaces history with live debounced suggestions from the existing VEYRA Search Suggestions API.
 * - Submitting displays live VEYRA Search results below the pinned search bar.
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
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var isInputFocused by remember { mutableStateOf(false) }
    var isEditingQuery by rememberSaveable { mutableStateOf(false) }

    val cleanQuery = uiState.searchQuery.trim()
    val hasActiveResults = uiState.resultsState !is VeyraSearchResultState.Idle
    val showLiveSuggestions = cleanQuery.isNotEmpty() && (isEditingQuery || !hasActiveResults)
    val showHistory = cleanQuery.isEmpty()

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
        onSubmitSearch(target)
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
        // Pinned top search bar (NO header, NO back button, NO Save/Filter/Menu controls)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = if (isInputFocused) 1.25.dp else 1.dp,
                    color = if (isInputFocused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxContentWidth)
                    .height(52.dp)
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

        // Subtle loading indicator while live suggestions are being fetched
        if (showLiveSuggestions && uiState.isSuggestionsLoading) {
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

        // Independently scrollable body area below pinned search bar
        when {
            showHistory -> {
                SearchHistoryList(
                    recentSearches = uiState.recentSearches,
                    horizontalPadding = horizontalPadding,
                    maxContentWidth = maxContentWidth,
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
                    onSelectSuggestion = ::executeSearch,
                    modifier = Modifier.weight(1f)
                )
            }

            else -> {
                SearchResultsList(
                    uiState = uiState,
                    isDesktopLayout = isDesktopLayout,
                    horizontalPadding = horizontalPadding,
                    maxContentWidth = maxContentWidth,
                    onSubmitSearch = ::executeSearch,
                    onSelectCategory = onSelectCategory,
                    onSelectPage = onSelectPage,
                    onOpenUrlInBrowser = onOpenUrlInBrowser,
                    onOpenUrlInNewTab = onOpenUrlInNewTab,
                    onOpenWebmaster = onOpenWebmaster,
                    onRefreshSearch = onRefreshSearch,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SearchHistoryList(
    recentSearches: List<String>,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    maxContentWidth: androidx.compose.ui.unit.Dp,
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
        contentPadding = PaddingValues(vertical = 4.dp)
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
    horizontalPadding: androidx.compose.ui.unit.Dp,
    maxContentWidth: androidx.compose.ui.unit.Dp,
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
                contentPadding = PaddingValues(vertical = 4.dp)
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
    horizontalPadding: androidx.compose.ui.unit.Dp,
    maxContentWidth: androidx.compose.ui.unit.Dp,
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
    horizontalPadding: androidx.compose.ui.unit.Dp,
    maxContentWidth: androidx.compose.ui.unit.Dp,
    onSubmitSearch: (String) -> Unit,
    onSelectCategory: (VeyraSearchCategory) -> Unit,
    onSelectPage: (Int) -> Unit,
    onOpenUrlInBrowser: (String) -> Unit,
    onOpenUrlInNewTab: ((String) -> Unit)?,
    onOpenWebmaster: () -> Unit,
    onRefreshSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanQuery = uiState.searchQuery.trim()
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            horizontal = horizontalPadding,
            vertical = 12.dp
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (val state = uiState.resultsState) {
            VeyraSearchResultState.Idle -> Unit

            is VeyraSearchResultState.Loading -> {
                item(key = "search_loading") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = maxContentWidth)
                            .testTag("veyra_search_loading_state")
                    ) {
                        Row(
                            modifier = Modifier.padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.4.dp)
                            Text(
                                text = "Searching VEYRA ${state.category.label} for \"${state.query}\"…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            is VeyraSearchResultState.BackendNotConfigured -> {
                item(key = "search_not_configured") {
                    SearchStatusCard(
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

            is VeyraSearchResultState.Empty -> {
                item(key = "search_empty") {
                    val isMediaCategory = state.category != VeyraSearchCategory.WEB
                    SearchStatusCard(
                        icon = Icons.Default.Search,
                        title = "No ${state.category.label} results found",
                        body = if (isMediaCategory) {
                            "${state.category.label} indexing is not populated yet in the VEYRA index. Switch to Web to search live indexed pages for \"${state.query}\"."
                        } else {
                            "No indexed entries matched \"${state.query}\". Try broadening your keywords."
                        },
                        primaryActionLabel = if (isMediaCategory) "Search Web" else "Submit Website",
                        onPrimaryAction = {
                            if (isMediaCategory) onSelectCategory(VeyraSearchCategory.WEB) else onOpenWebmaster()
                        },
                        modifier = Modifier
                            .widthIn(max = maxContentWidth)
                            .testTag("veyra_search_empty_state")
                    )
                }
            }

            is VeyraSearchResultState.Error -> {
                item(key = "search_error") {
                    SearchStatusCard(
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

            is VeyraSearchResultState.Success -> {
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
                            text = "${state.totalResults} indexed $resultNoun for \"${state.query}\"$indexSuffix",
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
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                when (state.category) {
                    VeyraSearchCategory.WEB -> {
                        items(state.webResults, key = { it.id }) { item ->
                            WebResultCard(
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
                                    .widthIn(max = maxContentWidth),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { img ->
                                    ImageResultCard(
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
                            NewsResultCard(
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
                                .testTag("veyra_search_related_section"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Related searches",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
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
                SearchPaginationBar(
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

@Composable
private fun WebResultCard(
    result: VeyraWebResult,
    onClick: () -> Unit,
    onOpenInNewTab: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = result.displayDomain,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                val dateLabel = result.lastCrawledAt?.take(10)
                if (!dateLabel.isNullOrBlank()) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (onOpenInNewTab != null) {
                    IconButton(
                        onClick = onOpenInNewTab,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("veyra_result_open_new_tab")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open ${result.title} in new tab",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Text(
                text = result.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = result.url,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val cleanDesc = result.description.trim()
            val cleanSnippet = result.snippet.trim()
            val hasDistinctSnippet = cleanSnippet.isNotBlank() &&
                !cleanSnippet.equals(cleanDesc, ignoreCase = true)
            if (cleanDesc.isNotBlank()) {
                Text(
                    text = cleanDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (hasDistinctSnippet) {
                Text(
                    text = cleanSnippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (cleanDesc.isBlank() && cleanSnippet.isNotBlank()) {
                Text(
                    text = cleanSnippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ImageResultCard(
    result: VeyraImageResult,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.defaultMinSize(minHeight = 48.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AsyncImage(
                model = result.imageUrl,
                contentDescription = result.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            )
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = result.sourceDomain,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun NewsResultCard(
    result: VeyraNewsResult,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = result.publisherName,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
                if (result.publishedAt.isNotBlank()) {
                    Text(
                        text = result.publishedAt,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = result.headline,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (result.summary.isNotBlank()) {
                Text(
                    text = result.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SearchPaginationBar(
    currentPage: Int,
    totalPages: Int,
    hasNextPage: Boolean,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("veyra_search_pagination_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { onSelectPage((currentPage - 1).coerceAtLeast(1)) },
                enabled = currentPage > 1,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Previous")
            }
            Text(
                text = "Page $currentPage of ${totalPages.coerceAtLeast(currentPage)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { onSelectPage(currentPage + 1) },
                enabled = hasNextPage,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Next")
            }
        }
    }
}

@Composable
private fun SearchStatusCard(
    icon: ImageVector,
    title: String,
    body: String,
    primaryActionLabel: String?,
    onPrimaryAction: (() -> Unit)?,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    isError: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isError) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            0.75.dp,
            if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (primaryActionLabel != null || secondaryActionLabel != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (primaryActionLabel != null && onPrimaryAction != null) {
                        Button(
                            onClick = onPrimaryAction,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(primaryActionLabel)
                        }
                    }
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        OutlinedButton(
                            onClick = onSecondaryAction,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(secondaryActionLabel)
                        }
                    }
                }
            }
        }
    }
}
