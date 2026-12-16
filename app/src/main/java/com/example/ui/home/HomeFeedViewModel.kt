package com.example.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.homepage.data.DiscoverArticleEntity
import com.example.homepage.data.HomepageDatabase
import com.example.homepage.discover.DiscoverCategory
import com.example.homepage.discover.DiscoverFilter
import com.example.homepage.discover.DiscoverLanguage
import com.example.homepage.discover.DiscoverRanker
import com.example.homepage.discover.DiscoverRepository
import com.example.homepage.discover.DiscoverUiState
import com.example.homepage.discover.DiscoverWorkScheduler
import com.example.homepage.weather.CitySearchResult
import com.example.homepage.weather.WeatherRepository
import com.example.homepage.weather.WeatherUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CityPickerUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val results: List<CitySearchResult> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Dedicated ViewModel powering VEYRA Homepage V2:
 * - Real-time approximate-first location & cached Open-Meteo Weather
 * - Local-first VEYRA Discover personalized RSS/Atom feed, pagination, interests & languages
 */
class HomeFeedViewModel(application: Application) : AndroidViewModel(application) {

    private val database = HomepageDatabase.getInstance(application)
    private val weatherRepository = WeatherRepository(
        context = application,
        weatherCacheDao = database.weatherCacheDao()
    )
    private val discoverRepository = DiscoverRepository(
        context = application,
        discoverDao = database.discoverDao()
    )

    val weatherUiState: StateFlow<WeatherUiState> = weatherRepository.uiState

    private val _selectedFilter = MutableStateFlow<DiscoverFilter>(DiscoverFilter.ForYou)
    private val _visibleCount = MutableStateFlow(DiscoverUiState.INITIAL_PAGE_SIZE)
    private val _isInitialLoading = MutableStateFlow(true)
    private val _isRefreshing = MutableStateFlow(false)
    private val _isOffline = MutableStateFlow(false)
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val _lastUpdatedAt = MutableStateFlow<Long?>(null)

    private val _cityPickerState = MutableStateFlow(CityPickerUiState())
    val cityPickerState: StateFlow<CityPickerUiState> = _cityPickerState.asStateFlow()

    private val _noticeMessage = MutableStateFlow<String?>(null)
    val noticeMessage: StateFlow<String?> = _noticeMessage.asStateFlow()

    private var citySearchJob: Job? = null

    private data class FeedRuntimeFlags(
        val filter: DiscoverFilter,
        val visibleCount: Int,
        val isInitialLoading: Boolean,
        val isRefreshing: Boolean,
        val isOffline: Boolean,
        val errorMessage: String?,
        val lastUpdatedAt: Long?
    )

    private val runtimeFlagsFlow = combine(
        _selectedFilter,
        _visibleCount,
        _isInitialLoading,
        _isRefreshing,
        _isOffline
    ) { filter, visibleCount, initialLoading, refreshing, offline ->
        FeedRuntimeFlags(
            filter = filter,
            visibleCount = visibleCount,
            isInitialLoading = initialLoading,
            isRefreshing = refreshing,
            isOffline = offline,
            errorMessage = null,
            lastUpdatedAt = null
        )
    }.combine(_errorMessage) { flags, err ->
        flags.copy(errorMessage = err)
    }.combine(_lastUpdatedAt) { flags, updatedAt ->
        flags.copy(lastUpdatedAt = updatedAt)
    }

    val discoverUiState: StateFlow<DiscoverUiState> = combine(
        discoverRepository.visibleArticlesFlow,
        discoverRepository.selectedInterestsFlow,
        discoverRepository.selectedLanguagesFlow,
        discoverRepository.signalsFlow,
        runtimeFlagsFlow
    ) { articles, interests, languages, signals, flags ->
        val ranked = DiscoverRanker.rankArticles(
            articles = articles,
            selectedInterests = interests,
            selectedLanguages = languages,
            signals = signals,
            filter = flags.filter
        )
        val savedCount = articles.count { it.isSaved }
        val latestFetched = articles.maxOfOrNull { it.fetchedAt } ?: flags.lastUpdatedAt

        DiscoverUiState(
            articles = ranked,
            visibleCount = flags.visibleCount.coerceAtLeast(DiscoverUiState.INITIAL_PAGE_SIZE),
            totalAvailableCount = ranked.size,
            selectedFilter = flags.filter,
            selectedInterests = interests,
            selectedLanguages = languages,
            savedCount = savedCount,
            isInitialLoading = flags.isInitialLoading && articles.isEmpty(),
            isRefreshing = flags.isRefreshing,
            isOffline = flags.isOffline,
            errorMessage = if (ranked.isEmpty()) flags.errorMessage else null,
            lastUpdatedAt = latestFetched
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DiscoverUiState()
    )

    init {
        DiscoverWorkScheduler.schedulePeriodicRefresh(application)
        viewModelScope.launch {
            discoverRepository.ensureDefaultsInitialized()
            weatherRepository.initializeAndRefreshIfStale()
            refreshDiscover(force = false)
        }
    }

    fun onHomepageOpened() {
        viewModelScope.launch {
            weatherRepository.initializeAndRefreshIfStale()
        }
        viewModelScope.launch {
            refreshDiscover(force = false)
        }
    }

    // ==================== WEATHER ACTIONS ====================

    fun refreshWeather(force: Boolean = true) {
        viewModelScope.launch {
            weatherRepository.refreshWeather(force = force)
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        weatherRepository.onLocationPermissionResult(granted)
        if (granted) {
            viewModelScope.launch {
                weatherRepository.switchToDeviceLocation()
            }
        }
    }

    fun onCitySearchQueryChanged(query: String) {
        _cityPickerState.value = _cityPickerState.value.copy(
            query = query,
            errorMessage = null
        )
        citySearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _cityPickerState.value = _cityPickerState.value.copy(
                isSearching = false,
                results = emptyList(),
                errorMessage = null
            )
            return
        }
        citySearchJob = viewModelScope.launch {
            _cityPickerState.value = _cityPickerState.value.copy(isSearching = true)
            delay(320L)
            val result = weatherRepository.searchCities(trimmed)
            result.fold(
                onSuccess = { cities ->
                    _cityPickerState.value = _cityPickerState.value.copy(
                        isSearching = false,
                        results = cities,
                        errorMessage = if (cities.isEmpty()) "No matching cities found." else null
                    )
                },
                onFailure = { err ->
                    _cityPickerState.value = _cityPickerState.value.copy(
                        isSearching = false,
                        results = emptyList(),
                        errorMessage = err.message ?: "Unable to search cities."
                    )
                }
            )
        }
    }

    fun selectManualCity(city: CitySearchResult) {
        _cityPickerState.value = CityPickerUiState()
        viewModelScope.launch {
            weatherRepository.selectManualCity(city)
        }
    }

    fun useDeviceLocationForWeather() {
        _cityPickerState.value = CityPickerUiState()
        viewModelScope.launch {
            weatherRepository.switchToDeviceLocation()
        }
    }

    fun clearCityPickerState() {
        citySearchJob?.cancel()
        _cityPickerState.value = CityPickerUiState()
    }

    // ==================== DISCOVER ACTIONS ====================

    fun refreshDiscover(force: Boolean = true) {
        viewModelScope.launch {
            _isRefreshing.value = true
            _errorMessage.value = null
            val result = discoverRepository.refreshIfStale(force = force)
            _isOffline.value = result.isOffline
            _errorMessage.value = result.errorMessage
            if (result.fetchedCount > 0) {
                _lastUpdatedAt.value = System.currentTimeMillis()
            }
            _isRefreshing.value = false
            _isInitialLoading.value = false
        }
    }

    fun selectFilter(filter: DiscoverFilter) {
        _selectedFilter.value = filter
        _visibleCount.value = DiscoverUiState.INITIAL_PAGE_SIZE
    }

    fun loadMoreArticles() {
        _visibleCount.value = _visibleCount.value + DiscoverUiState.PAGE_INCREMENT
    }

    fun onArticleClicked(article: DiscoverArticleEntity) {
        viewModelScope.launch {
            discoverRepository.onArticleOpened(article)
        }
    }

    fun onToggleSaveArticle(article: DiscoverArticleEntity) {
        viewModelScope.launch {
            val saved = discoverRepository.toggleSaveArticle(article)
            _noticeMessage.value = if (saved) "Saved article" else "Removed from saved"
        }
    }

    fun onHideStory(article: DiscoverArticleEntity) {
        viewModelScope.launch {
            discoverRepository.hideStory(article)
            _noticeMessage.value = "Story hidden"
        }
    }

    fun onNotInterestedInTopic(article: DiscoverArticleEntity) {
        viewModelScope.launch {
            discoverRepository.markNotInterestedInTopic(article)
            val label = DiscoverCategory.fromId(article.category)?.displayName ?: article.category
            _noticeMessage.value = "Showing fewer $label stories"
        }
    }

    fun onLessFromSource(article: DiscoverArticleEntity) {
        viewModelScope.launch {
            discoverRepository.lessFromSource(article)
            _noticeMessage.value = "Showing less from ${article.publisherName}"
        }
    }

    fun onMoreFromTopic(article: DiscoverArticleEntity) {
        viewModelScope.launch {
            discoverRepository.moreFromTopic(article)
            val label = DiscoverCategory.fromId(article.category)?.displayName ?: article.category
            _noticeMessage.value = "Showing more $label stories"
        }
    }

    fun onReportContent(article: DiscoverArticleEntity) {
        viewModelScope.launch {
            discoverRepository.reportContent(article)
            _noticeMessage.value = "Story reported and hidden from your feed"
        }
    }

    fun onToggleInterest(category: DiscoverCategory, selected: Boolean) {
        viewModelScope.launch {
            discoverRepository.setInterestSelected(category, selected)
            if (selected) {
                refreshDiscover(force = true)
            }
        }
    }

    fun onToggleLanguage(language: DiscoverLanguage, selected: Boolean) {
        viewModelScope.launch {
            val changed = discoverRepository.setLanguageSelected(language, selected)
            if (!changed) {
                _noticeMessage.value = "Keep at least one feed language enabled"
            } else {
                refreshDiscover(force = true)
            }
        }
    }

    fun onResetPersonalization() {
        viewModelScope.launch {
            discoverRepository.resetPersonalization()
            _selectedFilter.value = DiscoverFilter.ForYou
            _visibleCount.value = DiscoverUiState.INITIAL_PAGE_SIZE
            _noticeMessage.value = "Discover personalization reset"
            refreshDiscover(force = true)
        }
    }

    fun consumeNotice() {
        _noticeMessage.value = null
    }
}
