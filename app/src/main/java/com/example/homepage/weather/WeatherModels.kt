package com.example.homepage.weather

import com.example.homepage.data.CachedWeatherEntity
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class CitySearchResult(
    val id: Long,
    val name: String,
    val admin1: String = "",
    val country: String = "",
    val latitude: Double,
    val longitude: Double
) {
    val displaySubtitle: String
        get() = listOf(admin1, country)
            .filter { it.isNotBlank() && !it.equals(name, ignoreCase = true) }
            .joinToString(", ")
}

data class DeviceLocationFix(
    val latitude: Double,
    val longitude: Double,
    val isPrecise: Boolean
)

enum class WeatherConditionCategory {
    CLEAR,
    PARTLY_CLOUDY,
    CLOUDY,
    FOG,
    DRIZZLE,
    RAIN,
    SNOW,
    THUNDERSTORM
}

sealed interface WeatherUiState {
    data class Loading(val cached: CachedWeatherEntity? = null) : WeatherUiState

    data class Ready(
        val weather: CachedWeatherEntity,
        val isStaleOffline: Boolean = false,
        val isRefreshing: Boolean = false
    ) : WeatherUiState

    data class PermissionRequired(
        val cached: CachedWeatherEntity? = null
    ) : WeatherUiState

    data class LocationUnavailable(
        val message: String,
        val cached: CachedWeatherEntity? = null
    ) : WeatherUiState

    data class NetworkError(
        val message: String,
        val cached: CachedWeatherEntity? = null
    ) : WeatherUiState
}

object WmoWeatherMapper {
    fun describe(code: Int): Pair<String, WeatherConditionCategory> = when (code) {
        0 -> "Clear sky" to WeatherConditionCategory.CLEAR
        1 -> "Mainly clear" to WeatherConditionCategory.CLEAR
        2 -> "Partly cloudy" to WeatherConditionCategory.PARTLY_CLOUDY
        3 -> "Overcast" to WeatherConditionCategory.CLOUDY
        45, 48 -> "Foggy" to WeatherConditionCategory.FOG
        51, 53, 55 -> "Drizzle" to WeatherConditionCategory.DRIZZLE
        56, 57 -> "Freezing drizzle" to WeatherConditionCategory.DRIZZLE
        61 -> "Light rain" to WeatherConditionCategory.RAIN
        63 -> "Moderate rain" to WeatherConditionCategory.RAIN
        65 -> "Heavy rain" to WeatherConditionCategory.RAIN
        66, 67 -> "Freezing rain" to WeatherConditionCategory.RAIN
        71, 73, 75, 77 -> "Snow" to WeatherConditionCategory.SNOW
        80, 81, 82 -> "Rain showers" to WeatherConditionCategory.RAIN
        85, 86 -> "Snow showers" to WeatherConditionCategory.SNOW
        95 -> "Thunderstorm" to WeatherConditionCategory.THUNDERSTORM
        96, 99 -> "Thunderstorm with hail" to WeatherConditionCategory.THUNDERSTORM
        else -> "Weather update" to WeatherConditionCategory.PARTLY_CLOUDY
    }

    /**
     * Great-circle Haversine distance in kilometers for detecting meaningful location shifts.
     */
    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2.0).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2.0).pow(2)
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return r * c
    }
}
