package com.example.homepage.weather

import android.content.Context
import android.util.Log
import com.example.homepage.data.CachedWeatherEntity
import com.example.homepage.data.WeatherCacheDao
import com.example.search.SearchManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Local-first, rate-limited Live Weather repository:
 * - Persists weather snapshots in Room for instant cold-start and offline resilience.
 * - Auto-refreshes when homepage opens if cached data is stale (> 30 min) or location moved > 5 km.
 * - Supports manual city search via Open-Meteo Geocoding API without hardcoding any city.
 * - Never simulates or fabricates weather data.
 */
class WeatherRepository(
    private val context: Context,
    private val weatherCacheDao: WeatherCacheDao,
    private val locationProvider: VeyraLocationProvider = VeyraLocationProvider(context),
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val refreshMutex = Mutex()
    private var lastApiAttemptMs: Long = 0L

    private val _uiState = MutableStateFlow<WeatherUiState>(WeatherUiState.Loading())
    val uiState: StateFlow<WeatherUiState> = _uiState.asStateFlow()

    val cachedWeatherFlow: Flow<CachedWeatherEntity?> = weatherCacheDao.observeWeather()

    suspend fun initializeAndRefreshIfStale() {
        val cached = withContext(Dispatchers.IO) { weatherCacheDao.getWeather() }
        if (cached != null) {
            val isStale = isStale(cached.updatedAt)
            _uiState.value = WeatherUiState.Ready(
                weather = cached,
                isStaleOffline = !SearchManager.isNetworkAvailable(context) && isStale,
                isRefreshing = false
            )
            if (isStale || (!cached.isManualCity && locationProvider.hasAnyLocationPermission())) {
                refreshWeather(force = false)
            }
        } else {
            if (!locationProvider.hasAnyLocationPermission()) {
                _uiState.value = WeatherUiState.PermissionRequired(cached = null)
            } else {
                refreshWeather(force = true)
            }
        }
    }

    suspend fun refreshWeather(force: Boolean = false) {
        refreshMutex.withLock {
            val cached = withContext(Dispatchers.IO) { weatherCacheDao.getWeather() }
            val now = nowProvider()

            // Avoid redundant network calls inside throttle window unless explicitly forced after stale
            if (!force && cached != null && !isStale(cached.updatedAt)) {
                // Still check if device moved > 5 km when using automatic location
                if (!cached.isManualCity && locationProvider.hasAnyLocationPermission()) {
                    val fix = locationProvider.fetchCurrentLocation()
                    if (fix != null) {
                        val movedKm = WmoWeatherMapper.distanceKm(
                            cached.latitude,
                            cached.longitude,
                            fix.latitude,
                            fix.longitude
                        )
                        if (movedKm < LOCATION_MOVE_THRESHOLD_KM) {
                            _uiState.value = WeatherUiState.Ready(weather = cached, isStaleOffline = false, isRefreshing = false)
                            return
                        }
                    } else {
                        _uiState.value = WeatherUiState.Ready(weather = cached, isStaleOffline = false, isRefreshing = false)
                        return
                    }
                } else {
                    _uiState.value = WeatherUiState.Ready(weather = cached, isStaleOffline = false, isRefreshing = false)
                    return
                }
            }

            if (!force && (now - lastApiAttemptMs) < MIN_REFRESH_INTERVAL_MS && cached != null) {
                return
            }

            if (!SearchManager.isNetworkAvailable(context)) {
                _uiState.value = if (cached != null) {
                    WeatherUiState.Ready(weather = cached, isStaleOffline = true, isRefreshing = false)
                } else {
                    WeatherUiState.NetworkError(
                        message = "Offline — connect to load live weather.",
                        cached = null
                    )
                }
                return
            }

            if (cached != null) {
                _uiState.value = WeatherUiState.Ready(weather = cached, isStaleOffline = false, isRefreshing = true)
            } else {
                _uiState.value = WeatherUiState.Loading(cached = null)
            }

            // Manual city selected: refresh directly for saved manual coordinates
            if (cached != null && cached.isManualCity) {
                fetchAndPersist(
                    latitude = cached.latitude,
                    longitude = cached.longitude,
                    cityName = cached.cityName,
                    regionName = cached.regionName,
                    countryName = cached.countryName,
                    isManualCity = true,
                    fallbackCache = cached
                )
                return
            }

            // Automatic device location
            if (!locationProvider.hasAnyLocationPermission()) {
                _uiState.value = WeatherUiState.PermissionRequired(cached = cached)
                return
            }

            val fix = locationProvider.fetchCurrentLocation()
            if (fix == null) {
                _uiState.value = WeatherUiState.LocationUnavailable(
                    message = "Location unavailable. Turn on device location or select a city.",
                    cached = cached
                )
                return
            }

            val place = locationProvider.resolvePlaceName(fix.latitude, fix.longitude)
            fetchAndPersist(
                latitude = fix.latitude,
                longitude = fix.longitude,
                cityName = place.city,
                regionName = place.region,
                countryName = place.country,
                isManualCity = false,
                fallbackCache = cached
            )
        }
    }

    suspend fun selectManualCity(city: CitySearchResult) {
        refreshMutex.withLock {
            val cached = withContext(Dispatchers.IO) { weatherCacheDao.getWeather() }
            if (!SearchManager.isNetworkAvailable(context)) {
                _uiState.value = WeatherUiState.NetworkError(
                    message = "Connect to the internet to load weather for ${city.name}.",
                    cached = cached
                )
                return
            }
            _uiState.value = if (cached != null) {
                WeatherUiState.Ready(weather = cached, isStaleOffline = false, isRefreshing = true)
            } else {
                WeatherUiState.Loading()
            }
            fetchAndPersist(
                latitude = city.latitude,
                longitude = city.longitude,
                cityName = city.name,
                regionName = city.admin1,
                countryName = city.country,
                isManualCity = true,
                fallbackCache = cached
            )
        }
    }

    suspend fun switchToDeviceLocation() {
        withContext(Dispatchers.IO) {
            val existing = weatherCacheDao.getWeather()
            if (existing != null && existing.isManualCity) {
                weatherCacheDao.upsertWeather(existing.copy(isManualCity = false, updatedAt = 0L))
            }
        }
        refreshWeather(force = true)
    }

    suspend fun searchCities(query: String): Result<List<CitySearchResult>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext Result.success(emptyList())
        if (!SearchManager.isNetworkAvailable(context)) {
            return@withContext Result.failure(IllegalStateException("Offline — connect to search cities."))
        }
        runCatching {
            val response = WeatherApiClient.geocodingService.searchCities(query = trimmed)
            if (!response.isSuccessful) {
                throw IllegalStateException("City search failed (${response.code()})")
            }
            val body = response.body()?.string().orEmpty()
            WeatherApiClient.parseCitySearchJson(body)
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        if (!granted) {
            val currentCached = when (val s = _uiState.value) {
                is WeatherUiState.Ready -> s.weather
                is WeatherUiState.Loading -> s.cached
                is WeatherUiState.PermissionRequired -> s.cached
                is WeatherUiState.LocationUnavailable -> s.cached
                is WeatherUiState.NetworkError -> s.cached
            }
            if (currentCached == null) {
                _uiState.value = WeatherUiState.PermissionRequired(cached = null)
            }
        }
    }

    private suspend fun fetchAndPersist(
        latitude: Double,
        longitude: Double,
        cityName: String,
        regionName: String,
        countryName: String,
        isManualCity: Boolean,
        fallbackCache: CachedWeatherEntity?
    ) {
        lastApiAttemptMs = nowProvider()
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                val response = WeatherApiClient.forecastService.getCurrentWeather(
                    latitude = latitude,
                    longitude = longitude
                )
                if (!response.isSuccessful) {
                    Log.w(TAG, "Open-Meteo forecast HTTP ${response.code()}")
                    return@runCatching null
                }
                val body = response.body()?.string().orEmpty()
                WeatherApiClient.parseForecastJson(body)
            }.onFailure {
                Log.w(TAG, "Open-Meteo forecast request failed: ${it.javaClass.simpleName}")
            }.getOrNull()
        }

        if (parsed == null) {
            _uiState.value = if (fallbackCache != null) {
                WeatherUiState.Ready(
                    weather = fallbackCache,
                    isStaleOffline = true,
                    isRefreshing = false
                )
            } else {
                WeatherUiState.NetworkError(
                    message = "Unable to load weather right now. Tap to retry.",
                    cached = null
                )
            }
            return
        }

        val entity = CachedWeatherEntity(
            id = CachedWeatherEntity.SINGLETON_ID,
            latitude = latitude,
            longitude = longitude,
            cityName = cityName.ifBlank { "Current location" },
            regionName = regionName,
            countryName = countryName,
            temperatureC = parsed.temperatureC,
            feelsLikeC = parsed.feelsLikeC,
            weatherCode = parsed.weatherCode,
            conditionLabel = parsed.conditionLabel,
            isDay = parsed.isDay,
            windSpeedKmh = parsed.windSpeedKmh,
            isManualCity = isManualCity,
            updatedAt = nowProvider()
        )

        withContext(Dispatchers.IO) {
            weatherCacheDao.upsertWeather(entity)
        }
        _uiState.value = WeatherUiState.Ready(
            weather = entity,
            isStaleOffline = false,
            isRefreshing = false
        )
    }

    fun isStale(updatedAtMs: Long): Boolean {
        return (nowProvider() - updatedAtMs) >= STALE_THRESHOLD_MS
    }

    companion object {
        private const val TAG = "VeyraWeatherRepo"
        const val STALE_THRESHOLD_MS = 30 * 60 * 1000L // 30 minutes
        const val MIN_REFRESH_INTERVAL_MS = 60 * 1000L // 1 minute throttle
        const val LOCATION_MOVE_THRESHOLD_KM = 5.0
    }
}
