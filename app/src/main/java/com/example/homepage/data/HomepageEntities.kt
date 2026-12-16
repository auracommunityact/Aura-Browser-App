package com.example.homepage.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "cached_weather")
data class CachedWeatherEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val latitude: Double,
    val longitude: Double,
    val cityName: String,
    val regionName: String = "",
    val countryName: String = "",
    val temperatureC: Double,
    val feelsLikeC: Double? = null,
    val weatherCode: Int,
    val conditionLabel: String,
    val isDay: Boolean = true,
    val windSpeedKmh: Double? = null,
    val isManualCity: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val displayLocation: String
        get() = listOf(cityName, regionName.takeIf { it.isNotBlank() && !it.equals(cityName, ignoreCase = true) })
            .filterNotNull()
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .ifBlank { countryName.ifBlank { "Current location" } }

    companion object {
        const val SINGLETON_ID = 1
    }
}

@Entity(
    tableName = "discover_articles",
    indices = [
        Index(value = ["category"]),
        Index(value = ["language"]),
        Index(value = ["publishedAt"]),
        Index(value = ["isHidden", "isReported"])
    ]
)
data class DiscoverArticleEntity(
    @PrimaryKey val canonicalUrl: String,
    val rawUrl: String,
    val title: String,
    val titleFingerprint: String,
    val description: String,
    val publisherName: String,
    val publisherDomain: String,
    val publisherIconUrl: String? = null,
    val imageUrl: String? = null,
    val category: String,
    val language: String,
    val publishedAt: Long,
    val fetchedAt: Long,
    val isTrending: Boolean = false,
    val isSaved: Boolean = false,
    val isOpened: Boolean = false,
    val openedAt: Long? = null,
    val isHidden: Boolean = false,
    val isReported: Boolean = false
)

@Entity(tableName = "discover_signals")
data class DiscoverSignalEntity(
    @PrimaryKey val signalKey: String,
    val signalType: String, // "topic" or "source"
    val targetKey: String,
    val weight: Float,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "discover_interests")
data class DiscoverInterestEntity(
    @PrimaryKey val category: String,
    val isSelected: Boolean,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "discover_languages")
data class DiscoverLanguageEntity(
    @PrimaryKey val languageCode: String,
    val isSelected: Boolean,
    val updatedAt: Long = System.currentTimeMillis()
)
