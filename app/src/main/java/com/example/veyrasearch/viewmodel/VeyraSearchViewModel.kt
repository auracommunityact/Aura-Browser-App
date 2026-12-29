package com.example.veyrasearch.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.veyrasearch.data.AccountAdminClient
import com.example.veyrasearch.data.CloudWebmasterDataSource
import com.example.veyrasearch.data.DeveloperGatewayClient
import com.example.veyrasearch.data.DeveloperGatewayResult
import com.example.veyrasearch.data.Phase1LocalWebmasterRepository
import com.example.veyrasearch.data.UnconfiguredVeyraSearchApiClient
import com.example.veyrasearch.data.VeyraSearchApiClient
import com.example.veyrasearch.data.VeyraSearchApiResponse
import com.example.veyrasearch.data.VeyraWebmasterRepository
import com.example.veyrasearch.data.WebmasterActionOutcome
import com.example.veyrasearch.data.WebmasterBackendResult
import com.example.veyrasearch.data.WebmasterDomainNormalizer
import com.example.veyrasearch.data.WebmasterRegistrationOutcome
import com.example.veyrasearch.model.AccountAdminUiState
import com.example.veyrasearch.model.DeveloperGatewayUiState
import com.example.veyrasearch.model.SavedSearchEntry
import com.example.veyrasearch.model.SubmittedWebsiteRecord
import com.example.veyrasearch.model.VeyraSafeSearchLevel
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchFilters
import com.example.veyrasearch.model.VeyraSearchResultState
import com.example.veyrasearch.model.VeyraSearchTab
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.model.VeyraSortOrder
import com.example.veyrasearch.model.VeyraTimeRange
import com.example.veyrasearch.model.WebmasterErrorCode
import com.example.veyrasearch.model.WebmasterVerificationMethod
import com.example.veyrasearch.model.WebmasterVerificationStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class VeyraSearchViewModel(
    private val searchApiClient: VeyraSearchApiClient = UnconfiguredVeyraSearchApiClient(),
    private val webmasterRepository: VeyraWebmasterRepository = Phase1LocalWebmasterRepository(),
    private val cloudWebmasterRepository: CloudWebmasterDataSource? = null,
    private val onRecordRecentSearch: (String) -> Unit = {},
    private val onRemoveRecentSearch: (String) -> Unit = {},
    private val onClearRecentSearches: () -> Unit = {},
    private val isOnlineCheck: () -> Boolean = { true },
    private val developerGatewayClient: DeveloperGatewayClient? = null,
    private val idTokenProvider: (suspend () -> String?)? = null,
    private val accountAdminClient: AccountAdminClient? = null,
    private val freshIdTokenProvider: (suspend (Boolean) -> String?)? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        VeyraSearchUiState(
            isSearchBackendConnected = searchApiClient.isConfigured,
            isWebmasterCloudConnected = false,
            isWebmasterBackendWorkerConfigured = cloudWebmasterRepository?.isBackendWorkerConfigured == true
        )
    )
    val uiState: StateFlow<VeyraSearchUiState> = _uiState.asStateFlow()

    private var activeSearchJob: Job? = null
    private var activeSuggestJob: Job? = null
    private var activeWebmasterSyncJob: Job? = null
    private var boundUid: String? = null
    private var lastIndexSyncEpochMs: Long = 0L
    private var lastObservedIndexedSignature: String? = null

    fun syncExternalRecentSearches(searches: List<String>) {
        _uiState.update { current ->
            if (current.recentSearches == searches) current
            else current.copy(recentSearches = searches)
        }
    }

    fun bindAuthenticatedUser(uid: String?, forceRestart: Boolean = false) {
        val cleanUid = uid?.takeIf { it.isNotBlank() }
        if (!forceRestart && cleanUid == boundUid && (cleanUid == null || activeWebmasterSyncJob?.isActive == true)) {
            return
        }
        boundUid = cleanUid
        activeWebmasterSyncJob?.cancel()
        activeWebmasterSyncJob = null

        if (cloudWebmasterRepository == null) {
            _uiState.update { it.copy(webmasterAuthenticatedUid = cleanUid) }
            return
        }

        if (cleanUid == null) {
            _uiState.update {
                it.copy(
                    isWebmasterCloudConnected = false,
                    webmasterAuthenticatedUid = null,
                    isWebmasterLoading = false,
                    webmasterError = null,
                    webmasterActionBanner = null,
                    submittedSites = emptyList(),
                    selectedSiteId = null,
                    webmasterVerifications = emptyList(),
                    webmasterSitemaps = emptyList(),
                    webmasterIndexedPages = emptyList(),
                    webmasterCrawlJobs = emptyList(),
                    webmasterCrawlLogs = emptyList(),
                    webmasterRemovalRequests = emptyList(),
                    developerGateway = DeveloperGatewayUiState(
                        docs = it.developerGateway.docs
                    ),
                    developerPortalNotice = null,
                    accountAdmin = AccountAdminUiState()
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isWebmasterCloudConnected = true,
                webmasterAuthenticatedUid = cleanUid,
                isWebmasterLoading = true,
                webmasterError = null
            )
        }

        activeWebmasterSyncJob = viewModelScope.launch {
            launch {
                cloudWebmasterRepository.observeWebsites(cleanUid)
                    .catch { err ->
                        if (err is CancellationException) throw err
                        _uiState.update {
                            it.copy(
                                isWebmasterLoading = false,
                                webmasterError = err.message ?: "Failed to sync websites from Cloud Firestore."
                            )
                        }
                    }
                    .collect { sites ->
                        _uiState.update { current ->
                            val activeId = current.selectedSiteId?.takeIf { id -> sites.any { it.id == id } }
                                ?: sites.firstOrNull()?.id
                            val activeSite = sites.firstOrNull { it.id == activeId }
                            val updatedSitemap = if (current.sitemapInput.isBlank() && activeSite != null) {
                                activeSite.sitemapUrl ?: "https://${activeSite.domain}/sitemap.xml"
                            } else current.sitemapInput
                            current.copy(
                                isWebmasterLoading = false,
                                webmasterError = null,
                                submittedSites = sites,
                                selectedSiteId = activeId,
                                sitemapInput = updatedSitemap
                            )
                        }
                    }
            }
            launch {
                cloudWebmasterRepository.observeVerifications(cleanUid)
                    .catch { err -> if (err is CancellationException) throw err }
                    .collect { list ->
                        _uiState.update { it.copy(webmasterVerifications = list) }
                    }
            }
            launch {
                cloudWebmasterRepository.observeSitemaps(cleanUid)
                    .catch { err -> if (err is CancellationException) throw err }
                    .collect { list ->
                        _uiState.update { it.copy(webmasterSitemaps = list) }
                    }
            }
            launch {
                cloudWebmasterRepository.observeIndexedPages(cleanUid)
                    .catch { err -> if (err is CancellationException) throw err }
                    .collect { list ->
                        val signature = list
                            .map { "${it.pageId}:${it.status}" }
                            .sorted()
                            .joinToString("|")
                        val previousSignature = lastObservedIndexedSignature
                        lastObservedIndexedSignature = signature
                        _uiState.update { it.copy(webmasterIndexedPages = list) }
                        if (previousSignature != null && previousSignature != signature) {
                            syncIndexIfNeeded(force = true)
                            val current = _uiState.value
                            if (current.activeTab == VeyraSearchTab.SEARCH &&
                                current.searchQuery.trim().isNotEmpty() &&
                                current.resultsState is VeyraSearchResultState.Success
                            ) {
                                refreshCurrentSearchSilently()
                            }
                        }
                    }
            }
            launch {
                cloudWebmasterRepository.observeCrawlJobs(cleanUid)
                    .catch { err -> if (err is CancellationException) throw err }
                    .collect { list ->
                        _uiState.update { it.copy(webmasterCrawlJobs = list) }
                    }
            }
            launch {
                cloudWebmasterRepository.observeCrawlLogs(cleanUid)
                    .catch { err -> if (err is CancellationException) throw err }
                    .collect { list ->
                        _uiState.update { it.copy(webmasterCrawlLogs = list) }
                    }
            }
            launch {
                cloudWebmasterRepository.observeRemovalRequests(cleanUid)
                    .catch { err -> if (err is CancellationException) throw err }
                    .collect { list ->
                        _uiState.update { it.copy(webmasterRemovalRequests = list) }
                    }
            }
        }
    }

    fun retryWebmasterSync() {
        bindAuthenticatedUser(boundUid, forceRestart = true)
    }

    fun applyInitialRoute(tab: VeyraSearchTab, initialQuery: String) {
        val clean = initialQuery.trim()
        if (clean.isNotEmpty()) {
            val current = _uiState.value
            val alreadyLoadedOrLoading = current.searchQuery.trim().equals(clean, ignoreCase = true) &&
                (current.resultsState is VeyraSearchResultState.Loading ||
                    current.resultsState is VeyraSearchResultState.Success)
            if (!alreadyLoadedOrLoading) {
                _uiState.update {
                    it.copy(
                        homeDraftQuery = clean,
                        searchQuery = clean
                    )
                }
                submitSearch(clean, category = current.activeCategory, page = 1)
            } else {
                _uiState.update { it.copy(activeTab = VeyraSearchTab.SEARCH) }
            }
        } else {
            _uiState.update { it.copy(activeTab = tab) }
        }
    }

    suspend fun fetchSuggestionsForOmnibox(rawQuery: String): List<String> {
        val clean = rawQuery.trim()
        if (clean.length < 2 || !searchApiClient.isConfigured || !isOnlineCheck()) {
            return emptyList()
        }
        return runCatching { searchApiClient.suggest(clean) }.getOrDefault(emptyList())
    }

    fun selectTab(tab: VeyraSearchTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun handleBackPress(): Boolean {
        val current = _uiState.value.activeTab
        return if (current != VeyraSearchTab.HOME) {
            _uiState.update { it.copy(activeTab = VeyraSearchTab.HOME) }
            true
        } else {
            false
        }
    }

    fun updateHomeDraftQuery(value: String) {
        _uiState.update { it.copy(homeDraftQuery = value) }
        scheduleLiveSuggestions(value, forHome = true)
    }

    fun updateSearchQuery(value: String) {
        _uiState.update { it.copy(searchQuery = value) }
        scheduleLiveSuggestions(value, forHome = false)
    }

    private fun scheduleLiveSuggestions(rawValue: String, forHome: Boolean) {
        activeSuggestJob?.cancel()
        val clean = rawValue.trim()
        if (clean.length < 2 || !searchApiClient.isConfigured) {
            _uiState.update {
                it.copy(
                    searchSuggestions = emptyList(),
                    isSuggestionsLoading = false,
                    suggestionsError = null
                )
            }
            return
        }
        if (!isOnlineCheck()) {
            _uiState.update {
                it.copy(
                    searchSuggestions = emptyList(),
                    isSuggestionsLoading = false,
                    suggestionsError = "Offline — suggestions unavailable"
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isSuggestionsLoading = true,
                suggestionsError = null
            )
        }
        activeSuggestJob = viewModelScope.launch {
            kotlinx.coroutines.delay(220L)
            val result = runCatching { searchApiClient.suggest(clean) }
            _uiState.update { current ->
                val matches = if (forHome) {
                    current.homeDraftQuery.trim() == clean
                } else {
                    current.searchQuery.trim() == clean
                }
                if (!matches) {
                    current
                } else {
                    result.fold(
                        onSuccess = { list ->
                            current.copy(
                                searchSuggestions = list,
                                isSuggestionsLoading = false,
                                suggestionsError = null
                            )
                        },
                        onFailure = {
                            current.copy(
                                searchSuggestions = emptyList(),
                                isSuggestionsLoading = false,
                                suggestionsError = "Suggestions unavailable right now"
                            )
                        }
                    )
                }
            }
        }
    }

    fun syncIndexIfNeeded(force: Boolean = false, minIntervalMs: Long = 20_000L) {
        if (!searchApiClient.isConfigured) return
        val now = System.currentTimeMillis()
        if (!force && now - lastIndexSyncEpochMs < minIntervalMs) return
        lastIndexSyncEpochMs = now
        viewModelScope.launch {
            val publicStats = runCatching { searchApiClient.fetchIndexStats() }.getOrNull()
                ?: return@launch
            val previousCount = _uiState.value.searchIndexStats?.indexedPagesCount
            _uiState.update { it.copy(searchIndexStats = publicStats) }
            val current = _uiState.value
            if (previousCount != null &&
                previousCount != publicStats.indexedPagesCount &&
                current.activeTab == VeyraSearchTab.SEARCH &&
                current.searchQuery.trim().isNotEmpty()
            ) {
                refreshCurrentSearchSilently()
            }
        }
    }

    fun refreshCurrentSearch() {
        val current = _uiState.value
        val clean = current.searchQuery.trim()
        if (clean.isEmpty()) {
            syncIndexIfNeeded(force = true)
            return
        }
        submitSearch(clean, category = current.activeCategory, page = current.currentPage)
        syncIndexIfNeeded(force = true)
    }

    private fun refreshCurrentSearchSilently() {
        val snapshot = _uiState.value
        val cleanQuery = snapshot.searchQuery.trim()
        if (cleanQuery.isEmpty() || !searchApiClient.isConfigured) return
        val category = snapshot.activeCategory
        val filters = snapshot.filters
        val page = snapshot.currentPage.coerceAtLeast(1)
        viewModelScope.launch {
            val res = runCatching { searchApiClient.search(cleanQuery, category, filters, page) }.getOrNull()
                ?: return@launch
            _uiState.update { current ->
                if (current.searchQuery.trim() != cleanQuery || current.activeCategory != category) {
                    return@update current
                }
                when (res) {
                    is VeyraSearchApiResponse.Success -> current.copy(
                        currentPage = res.page,
                        resultsState = VeyraSearchResultState.Success(
                            query = cleanQuery,
                            category = category,
                            webResults = res.webResults,
                            imageResults = res.imageResults,
                            newsResults = res.newsResults,
                            totalResults = res.totalResults,
                            page = res.page,
                            totalPages = res.totalPages,
                            hasNextPage = res.hasNextPage
                        )
                    )
                    VeyraSearchApiResponse.Empty -> current.copy(
                        resultsState = VeyraSearchResultState.Empty(cleanQuery, category)
                    )
                    else -> current
                }
            }
        }
    }

    fun refreshIndexStats() {
        val activeSite = currentSelectedSite()
        val cloudRepo = cloudWebmasterRepository
        viewModelScope.launch {
            _uiState.update { it.copy(isStatsRefreshing = true) }
            val publicStats = if (searchApiClient.isConfigured) {
                runCatching { searchApiClient.fetchIndexStats() }.getOrNull()
            } else null

            var siteBanner: String? = null
            if (cloudRepo != null && activeSite != null) {
                when (val res = cloudRepo.fetchWebsiteStatsLive(activeSite.id)) {
                    is WebmasterBackendResult.Success -> {
                        val s = res.data
                        siteBanner = "${activeSite.domain}: ${s.indexedPagesCount} indexed, " +
                            "${s.pendingJobsCount} pending, ${s.failedJobsCount} failed, ${s.blockedJobsCount} blocked."
                    }
                    is WebmasterBackendResult.Failure -> {
                        siteBanner = res.message
                    }
                    is WebmasterBackendResult.WorkerNotConfigured -> Unit
                }
            }
            _uiState.update { current ->
                current.copy(
                    isStatsRefreshing = false,
                    searchIndexStats = publicStats ?: current.searchIndexStats,
                    webmasterActionBanner = siteBanner ?: current.webmasterActionBanner
                )
            }
        }
    }

    fun runCrawlerForSelectedSite() {
        val activeSite = currentSelectedSite()
        val cloudRepo = cloudWebmasterRepository
        if (cloudRepo == null || activeSite == null) {
            _uiState.update { it.copy(sitemapFeedback = "Select a verified website first to run VEYRABot.") }
            return
        }
        if (!activeSite.isVerified) {
            _uiState.update { it.copy(sitemapFeedback = "Verify ${activeSite.domain} ownership before running VEYRABot.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isCrawlRunning = true, sitemapFeedback = null) }
            when (val res = cloudRepo.runCrawlLive(activeSite.id, maxJobs = 5)) {
                is WebmasterBackendResult.Success -> {
                    val d = res.data
                    _uiState.update {
                        it.copy(
                            isCrawlRunning = false,
                            sitemapFeedback = "Crawl batch complete: ${d.processed} processed, ${d.indexed} indexed, " +
                                "${d.retrying} retrying, ${d.failed} failed, ${d.blockedRobots} blocked, ${d.noindex} noindex."
                        )
                    }
                    refreshIndexStats()
                }
                is WebmasterBackendResult.WorkerNotConfigured -> {
                    _uiState.update { it.copy(isCrawlRunning = false, sitemapFeedback = res.message) }
                }
                is WebmasterBackendResult.Failure -> {
                    _uiState.update { it.copy(isCrawlRunning = false, sitemapFeedback = res.message) }
                }
            }
        }
    }

    fun retryFailedJobsForSelectedSite() {
        val activeSite = currentSelectedSite()
        val cloudRepo = cloudWebmasterRepository
        if (cloudRepo == null || activeSite == null) {
            _uiState.update { it.copy(sitemapFeedback = "Select a verified website first to retry failed jobs.") }
            return
        }
        if (!activeSite.isVerified) {
            _uiState.update { it.copy(sitemapFeedback = "Verify ${activeSite.domain} ownership before retrying jobs.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRetryingFailed = true, sitemapFeedback = null) }
            when (val res = cloudRepo.retryFailedLive(activeSite.id)) {
                is WebmasterBackendResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isRetryingFailed = false,
                            sitemapFeedback = "Requeued ${res.data.requeuedCount} failed crawl job(s) to CRAWL_PENDING."
                        )
                    }
                    refreshIndexStats()
                }
                is WebmasterBackendResult.WorkerNotConfigured -> {
                    _uiState.update { it.copy(isRetryingFailed = false, sitemapFeedback = res.message) }
                }
                is WebmasterBackendResult.Failure -> {
                    _uiState.update { it.copy(isRetryingFailed = false, sitemapFeedback = res.message) }
                }
            }
        }
    }

    fun submitSearch(
        rawQuery: String,
        category: VeyraSearchCategory = _uiState.value.activeCategory,
        page: Int = 1,
        recordHistory: Boolean = true
    ) {
        val cleanQuery = rawQuery.trim()
        if (cleanQuery.isEmpty()) {
            _uiState.update {
                it.copy(
                    activeTab = VeyraSearchTab.SEARCH,
                    activeCategory = category,
                    resultsState = VeyraSearchResultState.Idle
                )
            }
            return
        }

        val stateSnapshot = _uiState.value
        val updatedRecent = if (recordHistory && stateSnapshot.saveSearchHistoryEnabled) {
            onRecordRecentSearch(cleanQuery)
            (listOf(cleanQuery) + stateSnapshot.recentSearches.filterNot {
                it.equals(cleanQuery, ignoreCase = true)
            }).take(15)
        } else {
            stateSnapshot.recentSearches
        }

        activeSuggestJob?.cancel()
        if (searchApiClient.isConfigured && !isOnlineCheck()) {
            _uiState.update {
                it.copy(
                    activeTab = VeyraSearchTab.SEARCH,
                    homeDraftQuery = cleanQuery,
                    searchQuery = cleanQuery,
                    activeCategory = category,
                    currentPage = page.coerceAtLeast(1),
                    recentSearches = updatedRecent,
                    searchSuggestions = emptyList(),
                    isSuggestionsLoading = false,
                    suggestionsError = null,
                    resultsState = VeyraSearchResultState.Error(
                        query = cleanQuery,
                        category = category,
                        message = "You're offline. Connect to the internet and tap Retry to search the live VEYRA index.",
                        isOffline = true
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                activeTab = VeyraSearchTab.SEARCH,
                homeDraftQuery = cleanQuery,
                searchQuery = cleanQuery,
                activeCategory = category,
                currentPage = page.coerceAtLeast(1),
                recentSearches = updatedRecent,
                searchSuggestions = emptyList(),
                isSuggestionsLoading = false,
                suggestionsError = null,
                resultsState = VeyraSearchResultState.Loading(cleanQuery, category)
            )
        }

        activeSearchJob?.cancel()
        val filters = _uiState.value.filters
        activeSearchJob = viewModelScope.launch {
            when (val res = searchApiClient.search(cleanQuery, category, filters, page.coerceAtLeast(1))) {
                is VeyraSearchApiResponse.Success -> {
                    val related = deriveRelatedSearches(cleanQuery, res.webResults)
                    _uiState.update {
                        it.copy(
                            currentPage = res.page,
                            resultsState = VeyraSearchResultState.Success(
                                query = cleanQuery,
                                category = category,
                                webResults = res.webResults,
                                imageResults = res.imageResults,
                                newsResults = res.newsResults,
                                totalResults = res.totalResults,
                                page = res.page,
                                totalPages = res.totalPages,
                                hasNextPage = res.hasNextPage,
                                relatedSearches = related
                            )
                        )
                    }
                }

                VeyraSearchApiResponse.Empty -> {
                    _uiState.update {
                        it.copy(resultsState = VeyraSearchResultState.Empty(cleanQuery, category))
                    }
                }

                is VeyraSearchApiResponse.NotConfigured -> {
                    _uiState.update {
                        it.copy(
                            resultsState = VeyraSearchResultState.BackendNotConfigured(
                                query = cleanQuery,
                                category = category,
                                detail = res.reason
                            )
                        )
                    }
                }

                is VeyraSearchApiResponse.Error -> {
                    val offlineNow = !isOnlineCheck()
                    _uiState.update {
                        it.copy(
                            resultsState = VeyraSearchResultState.Error(
                                query = cleanQuery,
                                category = category,
                                message = if (offlineNow) {
                                    "You're offline. Connect to the internet and tap Retry to search the live VEYRA index."
                                } else {
                                    res.message
                                },
                                isOffline = offlineNow
                            )
                        )
                    }
                }
            }
        }
    }

    private fun deriveRelatedSearches(
        currentQuery: String,
        webResults: List<com.example.veyrasearch.model.VeyraWebResult>
    ): List<String> {
        if (webResults.isEmpty()) return emptyList()
        val currentLower = currentQuery.trim().lowercase()
        val candidates = linkedSetOf<String>()
        for (result in webResults) {
            // Split real indexed titles on common separators (–, —, |, :)
            val segments = result.title
                .split("–", "—", "|", ":")
                .map { it.trim() }
                .filter { it.length in 4..42 }
            for (seg in segments) {
                val segLower = seg.lowercase()
                if (segLower != currentLower && !candidates.any { it.equals(seg, ignoreCase = true) }) {
                    candidates.add(seg)
                }
                if (candidates.size >= 6) return candidates.toList()
            }
        }
        return candidates.toList()
    }

    fun selectSearchCategory(category: VeyraSearchCategory) {
        val q = _uiState.value.searchQuery.trim()
        _uiState.update { it.copy(activeCategory = category, currentPage = 1) }
        if (q.isNotEmpty()) {
            submitSearch(q, category = category, page = 1)
        }
    }

    fun toggleFiltersPanel() {
        _uiState.update { it.copy(showFiltersPanel = !it.showFiltersPanel) }
    }

    fun updateSafeSearch(level: VeyraSafeSearchLevel) {
        updateFilters(_uiState.value.filters.copy(safeSearch = level))
    }

    fun updateTimeRange(range: VeyraTimeRange) {
        updateFilters(_uiState.value.filters.copy(timeRange = range))
    }

    fun updateSortOrder(sort: VeyraSortOrder) {
        updateFilters(_uiState.value.filters.copy(sortOrder = sort))
    }

    fun updateRegionCode(region: String) {
        updateFilters(_uiState.value.filters.copy(regionCode = region))
    }

    private fun updateFilters(newFilters: VeyraSearchFilters) {
        _uiState.update { it.copy(filters = newFilters, currentPage = 1) }
        val q = _uiState.value.searchQuery.trim()
        if (q.isNotEmpty()) {
            submitSearch(q, category = _uiState.value.activeCategory, page = 1)
        }
    }

    fun selectPage(page: Int) {
        val targetPage = page.coerceAtLeast(1)
        val q = _uiState.value.searchQuery.trim()
        _uiState.update { it.copy(currentPage = targetPage) }
        if (q.isNotEmpty()) {
            submitSearch(q, category = _uiState.value.activeCategory, page = targetPage)
        }
    }

    fun toggleSaveSearch(query: String, category: VeyraSearchCategory) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        _uiState.update { state ->
            val exists = state.savedSearches.any {
                it.query.equals(clean, ignoreCase = true) && it.category == category
            }
            val updated = if (exists) {
                state.savedSearches.filterNot {
                    it.query.equals(clean, ignoreCase = true) && it.category == category
                }
            } else {
                listOf(
                    SavedSearchEntry(
                        id = UUID.randomUUID().toString(),
                        query = clean,
                        category = category,
                        savedAtMs = System.currentTimeMillis()
                    )
                ) + state.savedSearches
            }
            state.copy(savedSearches = updated)
        }
    }

    fun removeSavedSearch(id: String) {
        _uiState.update { state ->
            state.copy(savedSearches = state.savedSearches.filterNot { it.id == id })
        }
    }

    fun setSaveSearchHistoryEnabled(enabled: Boolean) {
        _uiState.update { it.copy(saveSearchHistoryEnabled = enabled) }
    }

    fun removeRecentSearchItem(query: String) {
        onRemoveRecentSearch(query)
        _uiState.update { state ->
            state.copy(recentSearches = state.recentSearches.filterNot { it == query })
        }
    }

    fun clearAllRecentSearches() {
        onClearRecentSearches()
        _uiState.update { it.copy(recentSearches = emptyList()) }
    }

    // ==================== Webmaster Console Actions ====================

    fun setWebmasterAddFormVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                webmasterAddFormVisible = visible,
                webmasterDomainError = null,
                webmasterRegistrationCode = null
            )
        }
    }

    fun updateWebmasterDomainInput(domain: String) {
        _uiState.update {
            it.copy(
                webmasterDomainInput = domain,
                webmasterDomainError = null,
                webmasterRegistrationCode = null
            )
        }
    }

    fun dismissWebmasterBanner() {
        _uiState.update {
            it.copy(
                webmasterActionBanner = null,
                webmasterError = null,
                webmasterRegistrationCode = null
            )
        }
    }

    fun submitWebsiteDraft(method: WebmasterVerificationMethod = WebmasterVerificationMethod.HTML_META_TAG) {
        val currentState = _uiState.value
        val raw = currentState.webmasterDomainInput
        val cloudRepo = cloudWebmasterRepository
        if (cloudRepo == null) {
            when (val outcome = webmasterRepository.createDraftWebsite(raw, method)) {
                is WebmasterActionOutcome.ValidationError -> {
                    _uiState.update {
                        it.copy(
                            webmasterDomainError = outcome.message,
                            webmasterRegistrationCode = WebmasterErrorCode.INVALID_DOMAIN
                        )
                    }
                }

                is WebmasterActionOutcome.DraftSaved -> {
                    _uiState.update { state ->
                        val deduplicated = listOf(outcome.site) +
                            state.submittedSites.filterNot { it.domain == outcome.site.domain }
                        state.copy(
                            webmasterAddFormVisible = false,
                            webmasterDomainInput = "",
                            webmasterDomainError = null,
                            webmasterRegistrationCode = null,
                            submittedSites = deduplicated,
                            selectedSiteId = outcome.site.id,
                            sitemapInput = "https://${outcome.site.domain}/sitemap.xml",
                            sitemapFeedback = outcome.note
                        )
                    }
                }

                is WebmasterActionOutcome.BackendPending -> {
                    _uiState.update { it.copy(sitemapFeedback = outcome.message) }
                }
            }
            return
        }

        if (currentState.isWebmasterSubmitting) return

        if (currentState.webmasterAuthenticatedUid.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    webmasterDomainError = "Sign in on the Profile tab first to submit a website to Cloud Firestore.",
                    webmasterRegistrationCode = WebmasterErrorCode.AUTH_REQUIRED
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isWebmasterSubmitting = true,
                    webmasterDomainError = null,
                    webmasterError = null,
                    webmasterRegistrationCode = null
                )
            }
            when (val outcome = cloudRepo.registerWebsite(raw, method)) {
                is WebmasterRegistrationOutcome.Created -> {
                    val site = outcome.website
                    _uiState.update { current ->
                        val merged = listOf(site) + current.submittedSites.filterNot { it.id == site.id }
                        current.copy(
                            isWebmasterSubmitting = false,
                            webmasterAddFormVisible = false,
                            webmasterDomainInput = "",
                            webmasterDomainError = null,
                            webmasterRegistrationCode = null,
                            submittedSites = merged,
                            selectedSiteId = site.id,
                            sitemapInput = site.sitemapUrl ?: "https://${site.domain}/sitemap.xml",
                            webmasterActionBanner = outcome.message
                        )
                    }
                }

                is WebmasterRegistrationOutcome.AlreadyVerifiedByYou -> {
                    val site = outcome.website
                    _uiState.update { current ->
                        val merged = listOf(site) + current.submittedSites.filterNot { it.id == site.id }
                        current.copy(
                            isWebmasterSubmitting = false,
                            webmasterAddFormVisible = false,
                            webmasterDomainInput = "",
                            webmasterDomainError = null,
                            webmasterRegistrationCode = outcome.code,
                            submittedSites = merged,
                            selectedSiteId = site.id,
                            sitemapInput = site.sitemapUrl ?: "https://${site.domain}/sitemap.xml",
                            webmasterActionBanner = outcome.message
                        )
                    }
                }

                is WebmasterRegistrationOutcome.PendingVerificationExists -> {
                    val site = outcome.website
                    _uiState.update { current ->
                        val merged = listOf(site) + current.submittedSites.filterNot { it.id == site.id }
                        current.copy(
                            isWebmasterSubmitting = false,
                            webmasterAddFormVisible = false,
                            webmasterDomainInput = "",
                            webmasterDomainError = null,
                            webmasterRegistrationCode = outcome.code,
                            submittedSites = merged,
                            selectedSiteId = site.id,
                            sitemapInput = site.sitemapUrl ?: "https://${site.domain}/sitemap.xml",
                            webmasterActionBanner = outcome.message
                        )
                    }
                }

                is WebmasterRegistrationOutcome.Failure -> {
                    _uiState.update {
                        it.copy(
                            isWebmasterSubmitting = false,
                            webmasterDomainError = outcome.message,
                            webmasterRegistrationCode = outcome.code
                        )
                    }
                }
            }
        }
    }

    fun selectSubmittedSite(siteId: String) {
        val selected = _uiState.value.submittedSites.firstOrNull { it.id == siteId }
        _uiState.update {
            it.copy(
                selectedSiteId = siteId,
                sitemapInput = selected?.sitemapUrl ?: selected?.let { s -> "https://${s.domain}/sitemap.xml" }.orEmpty(),
                webmasterError = null,
                webmasterActionBanner = null,
                sitemapFeedback = null
            )
        }
    }

    fun selectVerificationMethod(siteId: String, method: WebmasterVerificationMethod) {
        _uiState.update { state ->
            state.copy(
                submittedSites = state.submittedSites.map { site ->
                    if (site.id == siteId) site.copy(selectedMethod = method) else site
                }
            )
        }
        val site = _uiState.value.submittedSites.firstOrNull { it.id == siteId }
        val cloudRepo = cloudWebmasterRepository
        if (cloudRepo != null && site != null && !site.isVerified) {
            viewModelScope.launch {
                cloudRepo.updateVerificationMethod(siteId, method)
                    .onFailure { err ->
                        _uiState.update {
                            it.copy(webmasterError = err.message ?: "Unable to save verification method.")
                        }
                    }
            }
        }
    }

    fun regenerateTokenForSelectedSite() {
        val cloudRepo = cloudWebmasterRepository ?: return
        val site = currentSelectedSite() ?: return
        if (site.isVerified) return
        viewModelScope.launch {
            _uiState.update { it.copy(isWebmasterVerifying = true, webmasterError = null) }
            cloudRepo.regenerateVerificationToken(site.id).fold(
                onSuccess = { newToken ->
                    _uiState.update { current ->
                        current.copy(
                            isWebmasterVerifying = false,
                            submittedSites = current.submittedSites.map { s ->
                                if (s.id == site.id) {
                                    s.copy(
                                        verificationToken = newToken,
                                        hasLocalRawToken = true
                                    )
                                } else s
                            },
                            webmasterActionBanner = "Generated a fresh verification token hash in Cloud Firestore for ${site.domain}."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isWebmasterVerifying = false,
                            webmasterError = err.message ?: "Failed to regenerate token."
                        )
                    }
                }
            )
        }
    }

    fun verifySelectedWebsite() {
        val cloudRepo = cloudWebmasterRepository ?: return
        val site = currentSelectedSite()
        if (site == null) {
            _uiState.update { it.copy(webmasterError = "Add a website property before verifying ownership.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isWebmasterVerifying = true,
                    webmasterError = null,
                    webmasterActionBanner = null
                )
            }
            when (val res = cloudRepo.verifyWebsiteLive(site.id, site.selectedMethod)) {
                is WebmasterBackendResult.Success -> {
                    val data = res.data
                    _uiState.update { current ->
                        current.copy(
                            isWebmasterVerifying = false,
                            submittedSites = current.submittedSites.map { s ->
                                if (s.id == site.id) {
                                    s.copy(
                                        isVerified = data.verified,
                                        verificationStatus = if (data.verified) {
                                            WebmasterVerificationStatus.VERIFIED
                                        } else {
                                            WebmasterVerificationStatus.VERIFICATION_FAILED
                                        },
                                        backendStatus = if (data.verified) "Verified" else data.message,
                                        robotsStatus = data.robotsStatus ?: s.robotsStatus,
                                        sitemapUrl = data.discoveredSitemaps.firstOrNull() ?: s.sitemapUrl
                                    )
                                } else s
                            },
                            webmasterActionBanner = if (data.verified) {
                                "Ownership verified for ${site.domain}. ${data.robotsStatus.orEmpty()}"
                            } else data.message,
                            webmasterError = if (data.verified) null else data.message
                        )
                    }
                }

                is WebmasterBackendResult.WorkerNotConfigured -> {
                    _uiState.update {
                        it.copy(
                            isWebmasterVerifying = false,
                            webmasterActionBanner = res.message
                        )
                    }
                }

                is WebmasterBackendResult.Failure -> {
                    _uiState.update { current ->
                        current.copy(
                            isWebmasterVerifying = false,
                            submittedSites = current.submittedSites.map { s ->
                                if (s.id == site.id && !s.isVerified) {
                                    s.copy(
                                        verificationStatus = WebmasterVerificationStatus.VERIFICATION_FAILED,
                                        backendStatus = "Verification failed",
                                        verificationFailureReason = res.message
                                    )
                                } else s
                            },
                            webmasterError = res.message
                        )
                    }
                }
            }
        }
    }

    fun updateSitemapInput(value: String) {
        _uiState.update { it.copy(sitemapInput = value, sitemapFeedback = null) }
    }

    fun submitSitemapDraft() {
        val state = _uiState.value
        val activeSite = currentSelectedSite()
        val cloudRepo = cloudWebmasterRepository

        if (cloudRepo == null) {
            val domain = activeSite?.domain ?: webmasterRepository.normalizeWebsiteDomain(state.sitemapInput).orEmpty()
            if (domain.isBlank()) {
                _uiState.update {
                    it.copy(sitemapFeedback = "Add a website domain first or enter a full sitemap URL (https://example.org/sitemap.xml).")
                }
                return
            }
            when (val outcome = webmasterRepository.validateSitemapUrl(domain, state.sitemapInput)) {
                is WebmasterActionOutcome.ValidationError -> {
                    _uiState.update { it.copy(sitemapFeedback = outcome.message) }
                }

                is WebmasterActionOutcome.BackendPending -> {
                    val resolvedUrl = state.sitemapInput.trim().let { raw ->
                        if (raw.contains("://")) raw else "https://$domain/${raw.trimStart('/')}"
                    }
                    _uiState.update { current ->
                        current.copy(
                            sitemapFeedback = outcome.message,
                            submittedSites = current.submittedSites.map { site ->
                                if (activeSite != null && site.id == activeSite.id) {
                                    site.copy(sitemapUrl = resolvedUrl)
                                } else site
                            }
                        )
                    }
                }

                is WebmasterActionOutcome.DraftSaved -> Unit
            }
            return
        }

        if (activeSite == null) {
            _uiState.update { it.copy(sitemapFeedback = "Add and select a website property first.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSitemapDiscovering = true, sitemapFeedback = null) }
            val saveRes = cloudRepo.saveSitemapDraftUrl(activeSite.id, activeSite.domain, state.sitemapInput)
            val savedUrl = saveRes.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isSitemapDiscovering = false,
                        sitemapFeedback = err.message ?: "Invalid sitemap URL."
                    )
                }
                return@launch
            }

            if (!activeSite.isVerified) {
                _uiState.update { current ->
                    current.copy(
                        isSitemapDiscovering = false,
                        submittedSites = current.submittedSites.map { s ->
                            if (s.id == activeSite.id) s.copy(sitemapUrl = savedUrl) else s
                        },
                        sitemapFeedback = "Sitemap URL saved ($savedUrl). Verify domain ownership first to run live sitemap discovery and queue crawl jobs."
                    )
                }
                return@launch
            }

            when (val discovery = cloudRepo.discoverSitemapsLive(activeSite.id, savedUrl)) {
                is WebmasterBackendResult.Success -> {
                    val d = discovery.data
                    _uiState.update { current ->
                        current.copy(
                            isSitemapDiscovering = false,
                            submittedSites = current.submittedSites.map { s ->
                                if (s.id == activeSite.id) {
                                    s.copy(
                                        sitemapUrl = savedUrl,
                                        robotsStatus = d.robotsStatus,
                                        crawlDelaySeconds = d.crawlDelaySeconds,
                                        sitemapDiscoveryStatus = "Sitemap discovered (${d.queuedCrawlJobs} URLs queued)"
                                    )
                                } else s
                            },
                            sitemapFeedback = "Discovered ${d.discoveredSitemapCount} sitemap(s). Queued ${d.queuedCrawlJobs} crawl job(s) " +
                                "(${d.blockedByRobotsCount} blocked by robots.txt)."
                        )
                    }
                }

                is WebmasterBackendResult.WorkerNotConfigured -> {
                    _uiState.update {
                        it.copy(
                            isSitemapDiscovering = false,
                            sitemapFeedback = "Sitemap URL saved in Firestore ($savedUrl). ${discovery.message}"
                        )
                    }
                }

                is WebmasterBackendResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSitemapDiscovering = false,
                            sitemapFeedback = "Sitemap URL saved, but discovery failed: ${discovery.message}"
                        )
                    }
                }
            }
        }
    }

    fun updateInspectionUrl(value: String) {
        _uiState.update {
            it.copy(
                urlInspection = it.urlInspection.copy(
                    targetUrl = value,
                    error = null
                )
            )
        }
    }

    fun submitUrlInspection() {
        val state = _uiState.value
        val raw = state.urlInspection.targetUrl
        val cloudRepo = cloudWebmasterRepository

        if (cloudRepo == null) {
            when (val outcome = webmasterRepository.validateInspectionUrl(raw)) {
                is WebmasterActionOutcome.ValidationError -> {
                    _uiState.update {
                        it.copy(urlInspection = it.urlInspection.copy(error = outcome.message, statusNote = null))
                    }
                }

                is WebmasterActionOutcome.BackendPending -> {
                    _uiState.update {
                        it.copy(
                            urlInspection = it.urlInspection.copy(
                                lastCheckedAt = System.currentTimeMillis(),
                                statusNote = outcome.message,
                                error = null
                            )
                        )
                    }
                }

                is WebmasterActionOutcome.DraftSaved -> Unit
            }
            return
        }

        val activeSite = currentSelectedSite()
        if (activeSite == null) {
            _uiState.update {
                it.copy(urlInspection = it.urlInspection.copy(error = "Add and select a website property first."))
            }
            return
        }
        val resolved = WebmasterDomainNormalizer.resolveCandidateUrl(raw, activeSite.domain)
        if (resolved == null || !WebmasterDomainNormalizer.isUrlWithinVerifiedDomain(resolved, activeSite.domain)) {
            _uiState.update {
                it.copy(
                    urlInspection = it.urlInspection.copy(
                        error = "Enter a valid public URL inside ${activeSite.domain}.",
                        statusNote = null
                    )
                )
            }
            return
        }
        if (!activeSite.isVerified) {
            _uiState.update {
                it.copy(
                    urlInspection = it.urlInspection.copy(
                        error = "Verify ownership of ${activeSite.domain} before running live URL inspection."
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isUrlInspecting = true, urlInspection = it.urlInspection.copy(error = null)) }
            when (val res = cloudRepo.inspectUrlLive(activeSite.id, resolved)) {
                is WebmasterBackendResult.Success -> {
                    val d = res.data
                    _uiState.update {
                        it.copy(
                            isUrlInspecting = false,
                            urlInspection = it.urlInspection.copy(
                                targetUrl = d.targetUrl,
                                canonicalUrl = d.canonicalUrl,
                                robotsAllowed = d.robotsAllowed,
                                httpStatus = d.httpStatus,
                                indexStatusLabel = d.indexStatus,
                                lastCheckedAt = System.currentTimeMillis(),
                                statusNote = d.note,
                                error = null
                            )
                        )
                    }
                }

                is WebmasterBackendResult.WorkerNotConfigured -> {
                    _uiState.update {
                        it.copy(
                            isUrlInspecting = false,
                            urlInspection = it.urlInspection.copy(
                                lastCheckedAt = System.currentTimeMillis(),
                                statusNote = res.message,
                                error = null
                            )
                        )
                    }
                }

                is WebmasterBackendResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isUrlInspecting = false,
                            urlInspection = it.urlInspection.copy(error = res.message)
                        )
                    }
                }
            }
        }
    }

    fun requestCrawlForSelectedSite() {
        val state = _uiState.value
        val activeSite = currentSelectedSite()
        val cloudRepo = cloudWebmasterRepository
        val target = activeSite?.let { "https://${it.domain}/" }
            ?: state.urlInspection.targetUrl.trim().takeIf { it.isNotBlank() }

        if (cloudRepo == null) {
            if (target == null) {
                _uiState.update {
                    it.copy(sitemapFeedback = "Select or add a website before requesting a crawl.")
                }
                return
            }
            _uiState.update { current ->
                val updated = (listOf("$target (Pending Cloud Firestore Queue)") + current.pendingCrawlRequests).distinct().take(10)
                current.copy(
                    pendingCrawlRequests = updated,
                    sitemapFeedback = "Crawl request staged locally for $target. Live crawling requires Cloud Firestore & VEYRA Crawler backend."
                )
            }
            return
        }

        if (activeSite == null) {
            _uiState.update { it.copy(sitemapFeedback = "Select or add a website before requesting a crawl.") }
            return
        }
        if (!activeSite.isVerified) {
            _uiState.update {
                it.copy(sitemapFeedback = "Verify ${activeSite.domain} ownership before queuing a crawl job.")
            }
            return
        }

        val crawlUrl = state.urlInspection.targetUrl.trim().takeIf {
            it.isNotBlank() && WebmasterDomainNormalizer.isUrlWithinVerifiedDomain(it, activeSite.domain)
        } ?: "https://${activeSite.domain}/"

        viewModelScope.launch {
            _uiState.update { it.copy(isSitemapDiscovering = true, sitemapFeedback = null) }
            when (val res = cloudRepo.requestCrawlLive(activeSite.id, crawlUrl)) {
                is WebmasterBackendResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSitemapDiscovering = false,
                            sitemapFeedback = res.data.note.ifBlank { "Queued crawl job for $crawlUrl (${res.data.crawlStatus})." }
                        )
                    }
                }

                is WebmasterBackendResult.WorkerNotConfigured -> {
                    _uiState.update { it.copy(isSitemapDiscovering = false, sitemapFeedback = res.message) }
                }

                is WebmasterBackendResult.Failure -> {
                    _uiState.update { it.copy(isSitemapDiscovering = false, sitemapFeedback = res.message) }
                }
            }
        }
    }

    fun updateRemovalTargetUrl(value: String) {
        _uiState.update { it.copy(removalTargetUrlInput = value, removalFormError = null) }
    }

    fun updateRemovalReason(value: String) {
        _uiState.update { it.copy(removalReasonInput = value, removalFormError = null) }
    }

    fun submitRemovalRequest() {
        val cloudRepo = cloudWebmasterRepository ?: return
        val activeSite = currentSelectedSite()
        if (activeSite == null) {
            _uiState.update { it.copy(removalFormError = "Select a website property first.") }
            return
        }
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingRemoval = true, removalFormError = null) }
            cloudRepo.submitRemovalRequest(
                websiteId = activeSite.id,
                domain = activeSite.domain,
                rawTargetUrl = state.removalTargetUrlInput,
                reason = state.removalReasonInput
            ).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isSubmittingRemoval = false,
                            removalTargetUrlInput = "",
                            removalReasonInput = "",
                            removalFormError = null,
                            webmasterActionBanner = "Removal request submitted for ${state.removalTargetUrlInput.trim().ifBlank { activeSite.domain }}."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSubmittingRemoval = false,
                            removalFormError = err.message ?: "Unable to submit removal request."
                        )
                    }
                }
            )
        }
    }

    fun loadDeveloperPortal(force: Boolean = false) {
        val client = developerGatewayClient
        val currentState = _uiState.value.developerGateway
        if (!force && currentState.isLoading) return

        // Always populate docs preview safely when unavailable
        if (currentState.docs == null && client != null) {
            _uiState.update {
                it.copy(
                    developerGateway = it.developerGateway.copy(
                        docs = DeveloperGatewayClient.buildLocalDocsContract(client.publicBaseUrl)
                    )
                )
            }
        }

        if (client == null || !client.isConfigured) {
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    developerGateway = it.developerGateway.copy(
                        isLoading = true,
                        errorMessage = null
                    )
                )
            }

            // Load public API docs contract first (no auth needed)
            when (val docsRes = client.fetchDocs()) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update {
                        it.copy(developerGateway = it.developerGateway.copy(docs = docsRes.data))
                    }
                }
                else -> Unit
            }

            val token = resolveIdToken()
            if (token.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        developerGateway = it.developerGateway.copy(
                            isLoading = false,
                            hasLoadedOnce = true,
                            keys = emptyList(),
                            recentLogs = emptyList(),
                            errorMessage = null
                        )
                    )
                }
                return@launch
            }

            val keysRes = client.listKeys(token)
            val usageRes = client.getUsage(token)
            _uiState.update { state ->
                var next = state.developerGateway.copy(isLoading = false, hasLoadedOnce = true)
                when (keysRes) {
                    is DeveloperGatewayResult.Success -> {
                        next = next.copy(
                            keys = keysRes.data.keys,
                            maxActiveKeysPerUser = keysRes.data.maxActiveKeysPerUser,
                            errorMessage = null
                        )
                    }
                    is DeveloperGatewayResult.Failure -> {
                        next = next.copy(errorMessage = keysRes.message)
                    }
                    is DeveloperGatewayResult.WorkerNotConfigured -> {
                        next = next.copy(errorMessage = keysRes.message)
                    }
                }
                if (usageRes is DeveloperGatewayResult.Success) {
                    next = next.copy(
                        usageSummary = usageRes.data.summary,
                        recentLogs = usageRes.data.recentLogs
                    )
                }
                state.copy(developerGateway = next)
            }
        }
    }

    fun requestDeveloperApiKey(label: String) {
        val clean = label.trim()
        if (clean.length < 2 || clean.length > 60) {
            _uiState.update {
                it.copy(
                    developerPortalNotice = "Please enter an API key label between 2 and 60 characters."
                )
            }
            return
        }

        val client = developerGatewayClient
        if (client == null || !client.isConfigured) {
            _uiState.update {
                it.copy(
                    developerPortalNotice = "Developer Gateway endpoint is not configured for '$clean'. Check VEYRA_WEBMASTER_API_URL."
                )
            }
            return
        }

        viewModelScope.launch {
            val token = resolveIdToken()
            if (token.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        developerPortalNotice = "Sign in with your VEYRA account above to create an API key."
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    developerPortalNotice = null,
                    developerGateway = it.developerGateway.copy(
                        isMutating = true,
                        errorMessage = null
                    )
                )
            }

            when (val res = client.createKey(token, clean)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update { state ->
                        val updatedKeys = listOf(res.data.key) + state.developerGateway.keys
                        state.copy(
                            developerPortalNotice = "API key '${res.data.key.label}' created.",
                            developerGateway = state.developerGateway.copy(
                                isMutating = false,
                                keys = updatedKeys,
                                newlyCreatedApiKey = res.data.apiKey,
                                newlyCreatedKeyLabel = res.data.key.label,
                                oneTimeSecretNotice = res.data.oneTimeSecretNotice,
                                errorMessage = null
                            )
                        )
                    }
                    refreshDeveloperUsageSilently(token)
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            developerPortalNotice = res.message,
                            developerGateway = it.developerGateway.copy(
                                isMutating = false,
                                errorMessage = res.message
                            )
                        )
                    }
                }
                is DeveloperGatewayResult.WorkerNotConfigured -> {
                    _uiState.update {
                        it.copy(
                            developerPortalNotice = res.message,
                            developerGateway = it.developerGateway.copy(
                                isMutating = false,
                                errorMessage = res.message
                            )
                        )
                    }
                }
            }
        }
    }

    fun revokeDeveloperApiKey(keyId: String) {
        val client = developerGatewayClient ?: return
        viewModelScope.launch {
            val token = resolveIdToken()
            if (token.isNullOrBlank()) {
                _uiState.update {
                    it.copy(developerPortalNotice = "Sign in with your VEYRA account to revoke API keys.")
                }
                return@launch
            }
            _uiState.update {
                it.copy(developerGateway = it.developerGateway.copy(isMutating = true, errorMessage = null))
            }
            when (val res = client.revokeKey(token, keyId)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update { state ->
                        val updatedKeys = state.developerGateway.keys.map {
                            if (it.keyId == keyId) res.data else it
                        }
                        state.copy(
                            developerPortalNotice = "API key '${res.data.label}' revoked immediately.",
                            developerGateway = state.developerGateway.copy(
                                isMutating = false,
                                keys = updatedKeys,
                                errorMessage = null
                            )
                        )
                    }
                    refreshDeveloperUsageSilently(token)
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            developerPortalNotice = res.message,
                            developerGateway = it.developerGateway.copy(
                                isMutating = false,
                                errorMessage = res.message
                            )
                        )
                    }
                }
                is DeveloperGatewayResult.WorkerNotConfigured -> {
                    _uiState.update {
                        it.copy(
                            developerPortalNotice = res.message,
                            developerGateway = it.developerGateway.copy(isMutating = false)
                        )
                    }
                }
            }
        }
    }

    fun regenerateDeveloperApiKey(keyId: String) {
        val client = developerGatewayClient ?: return
        viewModelScope.launch {
            val token = resolveIdToken()
            if (token.isNullOrBlank()) {
                _uiState.update {
                    it.copy(developerPortalNotice = "Sign in with your VEYRA account to regenerate API keys.")
                }
                return@launch
            }
            _uiState.update {
                it.copy(developerGateway = it.developerGateway.copy(isMutating = true, errorMessage = null))
            }
            when (val res = client.regenerateKey(token, keyId)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update { state ->
                        val updatedKeys = state.developerGateway.keys.map {
                            if (it.keyId == keyId) res.data.key else it
                        }
                        state.copy(
                            developerPortalNotice = "New secret generated for '${res.data.key.label}'. Old secret is now invalid.",
                            developerGateway = state.developerGateway.copy(
                                isMutating = false,
                                keys = updatedKeys,
                                newlyCreatedApiKey = res.data.apiKey,
                                newlyCreatedKeyLabel = res.data.key.label,
                                oneTimeSecretNotice = res.data.oneTimeSecretNotice,
                                errorMessage = null
                            )
                        )
                    }
                    refreshDeveloperUsageSilently(token)
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            developerPortalNotice = res.message,
                            developerGateway = it.developerGateway.copy(
                                isMutating = false,
                                errorMessage = res.message
                            )
                        )
                    }
                }
                is DeveloperGatewayResult.WorkerNotConfigured -> {
                    _uiState.update {
                        it.copy(
                            developerPortalNotice = res.message,
                            developerGateway = it.developerGateway.copy(isMutating = false)
                        )
                    }
                }
            }
        }
    }

    fun dismissNewlyCreatedApiKey() {
        _uiState.update {
            it.copy(
                developerGateway = it.developerGateway.copy(
                    newlyCreatedApiKey = null,
                    newlyCreatedKeyLabel = null,
                    oneTimeSecretNotice = null
                )
            )
        }
    }

    fun toggleDeveloperDocsExpanded() {
        val next = !_uiState.value.developerGateway.isDocsExpanded
        _uiState.update {
            val fallbackDocs = it.developerGateway.docs
                ?: developerGatewayClient?.let { c -> DeveloperGatewayClient.buildLocalDocsContract(c.publicBaseUrl) }
            it.copy(
                developerGateway = it.developerGateway.copy(
                    isDocsExpanded = next,
                    docs = fallbackDocs
                )
            )
        }
    }

    private suspend fun resolveIdToken(forceRefresh: Boolean = false): String? {
        val provider = freshIdTokenProvider
        val raw = if (provider != null) {
            runCatching { provider.invoke(forceRefresh) }.getOrNull()
        } else {
            runCatching { idTokenProvider?.invoke() }.getOrNull()
        }
        return raw?.takeIf { it.isNotBlank() }
    }

    private suspend fun refreshDeveloperUsageSilently(token: String) {
        val client = developerGatewayClient ?: return
        val usageRes = client.getUsage(token)
        if (usageRes is DeveloperGatewayResult.Success) {
            _uiState.update {
                it.copy(
                    developerGateway = it.developerGateway.copy(
                        usageSummary = usageRes.data.summary,
                        recentLogs = usageRes.data.recentLogs
                    )
                )
            }
        }
    }

    fun dismissDeveloperPortalNotice() {
        _uiState.update {
            it.copy(
                developerPortalNotice = null,
                developerGateway = it.developerGateway.copy(errorMessage = null)
            )
        }
    }

    // ==================== Account, Developer Account & Admin RBAC ====================

    fun loadAccountAndAdmin(force: Boolean = false) {
        val client = accountAdminClient ?: return
        val current = _uiState.value.accountAdmin
        if (!force && current.hasLoadedAccount) return
        if (!client.isConfigured) {
            _uiState.update {
                it.copy(accountAdmin = it.accountAdmin.copy(isLoading = false, hasLoadedAccount = true))
            }
            return
        }
        viewModelScope.launch {
            val token = resolveIdToken() ?: run {
                _uiState.update {
                    it.copy(accountAdmin = AccountAdminUiState(hasLoadedAccount = false))
                }
                return@launch
            }
            _uiState.update {
                it.copy(accountAdmin = it.accountAdmin.copy(isLoading = true, errorMessage = null))
            }
            var activeToken = token
            var accRes = client.getMyAccount(activeToken)
            if (accRes is DeveloperGatewayResult.Failure && accRes.httpCode == 401) {
                val refreshedToken = resolveIdToken(forceRefresh = true)
                if (!refreshedToken.isNullOrBlank()) {
                    activeToken = refreshedToken
                    accRes = client.getMyAccount(activeToken)
                }
            }
            when (val finalRes = accRes) {
                is DeveloperGatewayResult.Success -> {
                    val account = finalRes.data
                    val devAccount = when (val devRes = client.getDeveloperAccount(activeToken)) {
                        is DeveloperGatewayResult.Success -> devRes.data
                        else -> null
                    }
                    val services = when (val svcRes = client.listServices(activeToken)) {
                        is DeveloperGatewayResult.Success -> svcRes.data.ifEmpty { AccountAdminUiState.defaultRegisteredServices() }
                        else -> AccountAdminUiState.defaultRegisteredServices()
                    }
                    val metrics = if (account.canAccessAdmin) {
                        when (val dashRes = client.getAdminDashboard(activeToken)) {
                            is DeveloperGatewayResult.Success -> dashRes.data
                            else -> null
                        }
                    } else null
                    _uiState.update {
                        it.copy(
                            accountAdmin = it.accountAdmin.copy(
                                isLoading = false,
                                accountInfo = account,
                                developerAccount = devAccount,
                                services = services,
                                adminMetrics = metrics,
                                hasLoadedAccount = true,
                                errorMessage = null
                            )
                        )
                    }
                }
                is DeveloperGatewayResult.WorkerNotConfigured -> {
                    _uiState.update {
                        it.copy(accountAdmin = it.accountAdmin.copy(isLoading = false, hasLoadedAccount = true))
                    }
                }
                is DeveloperGatewayResult.Failure -> {
                    val uiError = when (finalRes.httpCode) {
                        404 -> null
                        401 -> "Account profile sync failed after sign-in. Your account session is still active."
                        else -> finalRes.message
                    }
                    _uiState.update {
                        it.copy(
                            accountAdmin = it.accountAdmin.copy(
                                isLoading = false,
                                hasLoadedAccount = true,
                                errorMessage = uiError
                            )
                        )
                    }
                }
            }
        }
    }

    fun createDeveloperAccount(developerName: String) {
        val client = accountAdminClient ?: return
        val cleanName = developerName.trim()
        if (cleanName.length < 2) {
            _uiState.update {
                it.copy(accountAdmin = it.accountAdmin.copy(errorMessage = "Developer name must be at least 2 characters."))
            }
            return
        }
        viewModelScope.launch {
            val token = resolveIdToken() ?: run {
                _uiState.update {
                    it.copy(accountAdmin = it.accountAdmin.copy(errorMessage = "Please sign in to register a developer account."))
                }
                return@launch
            }
            _uiState.update {
                it.copy(accountAdmin = it.accountAdmin.copy(isMutating = true, errorMessage = null, notice = null))
            }
            when (val res = client.createDeveloperAccount(token, cleanName)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update {
                        it.copy(
                            accountAdmin = it.accountAdmin.copy(
                                isMutating = false,
                                developerAccount = res.data,
                                notice = "Developer account registered (${res.data.developerId})."
                            )
                        )
                    }
                    loadAccountAndAdmin(force = true)
                }
                is DeveloperGatewayResult.WorkerNotConfigured -> {
                    _uiState.update {
                        it.copy(accountAdmin = it.accountAdmin.copy(isMutating = false, errorMessage = res.message))
                    }
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update {
                        it.copy(accountAdmin = it.accountAdmin.copy(isMutating = false, errorMessage = res.message))
                    }
                }
            }
        }
    }

    fun loadAdminDashboard() {
        val client = accountAdminClient ?: return
        viewModelScope.launch {
            val token = resolveIdToken() ?: return@launch
            when (val res = client.getAdminDashboard(token)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(adminMetrics = res.data, errorMessage = null)) }
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(errorMessage = res.message)) }
                }
                else -> Unit
            }
        }
    }

    fun loadAdminUsers(query: String = "") {
        val client = accountAdminClient ?: return
        viewModelScope.launch {
            val token = resolveIdToken() ?: return@launch
            when (val res = client.listAdminUsers(token, query)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(adminUsers = res.data, errorMessage = null)) }
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(errorMessage = res.message)) }
                }
                else -> Unit
            }
        }
    }

    fun setAdminUserStatus(targetUid: String, nextStatus: String) {
        val client = accountAdminClient ?: return
        viewModelScope.launch {
            val token = resolveIdToken() ?: return@launch
            _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(isMutating = true, errorMessage = null, notice = null)) }
            when (val res = client.setAdminUserStatus(token, targetUid, nextStatus)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update {
                        it.copy(
                            accountAdmin = it.accountAdmin.copy(
                                isMutating = false,
                                notice = "User status updated to ${res.data}."
                            )
                        )
                    }
                    loadAdminUsers()
                    loadAdminDashboard()
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(isMutating = false, errorMessage = res.message)) }
                }
                else -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(isMutating = false)) }
                }
            }
        }
    }

    fun loadAdminDevelopers(query: String = "") {
        val client = accountAdminClient ?: return
        viewModelScope.launch {
            val token = resolveIdToken() ?: return@launch
            when (val res = client.listAdminDevelopers(token, query)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(adminDevelopers = res.data, errorMessage = null)) }
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(errorMessage = res.message)) }
                }
                else -> Unit
            }
        }
    }

    fun setAdminDeveloperStatus(developerId: String, nextStatus: String) {
        val client = accountAdminClient ?: return
        viewModelScope.launch {
            val token = resolveIdToken() ?: return@launch
            _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(isMutating = true, errorMessage = null, notice = null)) }
            when (val res = client.setAdminDeveloperStatus(token, developerId, nextStatus)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update {
                        it.copy(
                            accountAdmin = it.accountAdmin.copy(
                                isMutating = false,
                                notice = "Developer status updated to ${res.data}."
                            )
                        )
                    }
                    loadAdminDevelopers()
                    loadAdminDashboard()
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(isMutating = false, errorMessage = res.message)) }
                }
                else -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(isMutating = false)) }
                }
            }
        }
    }

    fun loadAdminApiKeys() {
        val client = accountAdminClient ?: return
        viewModelScope.launch {
            val token = resolveIdToken() ?: return@launch
            when (val res = client.listAdminApiKeys(token)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(adminApiKeys = res.data, errorMessage = null)) }
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(errorMessage = res.message)) }
                }
                else -> Unit
            }
        }
    }

    fun revokeAdminApiKey(keyId: String) {
        val client = accountAdminClient ?: return
        viewModelScope.launch {
            val token = resolveIdToken() ?: return@launch
            _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(isMutating = true, errorMessage = null, notice = null)) }
            when (val res = client.revokeAdminApiKey(token, keyId)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update {
                        it.copy(
                            accountAdmin = it.accountAdmin.copy(
                                isMutating = false,
                                notice = "API key revoked."
                            )
                        )
                    }
                    loadAdminApiKeys()
                    loadAdminDashboard()
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(isMutating = false, errorMessage = res.message)) }
                }
                else -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(isMutating = false)) }
                }
            }
        }
    }

    fun loadAdminAuditLogs() {
        val client = accountAdminClient ?: return
        viewModelScope.launch {
            val token = resolveIdToken() ?: return@launch
            when (val res = client.listAdminAuditLogs(token)) {
                is DeveloperGatewayResult.Success -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(adminAuditLogs = res.data, errorMessage = null)) }
                }
                is DeveloperGatewayResult.Failure -> {
                    _uiState.update { it.copy(accountAdmin = it.accountAdmin.copy(errorMessage = res.message)) }
                }
                else -> Unit
            }
        }
    }

    fun dismissAccountAdminNotice() {
        _uiState.update {
            it.copy(accountAdmin = it.accountAdmin.copy(notice = null, errorMessage = null))
        }
    }

    private fun currentSelectedSite(): SubmittedWebsiteRecord? {
        val state = _uiState.value
        return state.submittedSites.firstOrNull { it.id == state.selectedSiteId }
            ?: state.submittedSites.firstOrNull()
    }
}
