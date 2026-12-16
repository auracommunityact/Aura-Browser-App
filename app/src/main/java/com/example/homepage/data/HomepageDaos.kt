package com.example.homepage.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WeatherCacheDao {
    @Query("SELECT * FROM cached_weather WHERE id = 1 LIMIT 1")
    fun observeWeather(): Flow<CachedWeatherEntity?>

    @Query("SELECT * FROM cached_weather WHERE id = 1 LIMIT 1")
    suspend fun getWeather(): CachedWeatherEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeather(weather: CachedWeatherEntity)

    @Query("DELETE FROM cached_weather")
    suspend fun clearWeather()
}

@Dao
interface DiscoverDao {
    @Query(
        """
        SELECT * FROM discover_articles
        WHERE isHidden = 0 AND isReported = 0
        ORDER BY publishedAt DESC
        LIMIT :limit
        """
    )
    fun observeVisibleArticles(limit: Int = 400): Flow<List<DiscoverArticleEntity>>

    @Query(
        """
        SELECT * FROM discover_articles
        WHERE isSaved = 1 AND isHidden = 0 AND isReported = 0
        ORDER BY publishedAt DESC
        """
    )
    fun observeSavedArticles(): Flow<List<DiscoverArticleEntity>>

    @Query("SELECT * FROM discover_articles WHERE canonicalUrl = :canonicalUrl LIMIT 1")
    suspend fun getArticleByUrl(canonicalUrl: String): DiscoverArticleEntity?

    @Query("SELECT canonicalUrl, isSaved, isOpened, openedAt, isHidden, isReported FROM discover_articles")
    suspend fun getExistingArticleFlags(): List<ArticleUserFlags>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticles(articles: List<DiscoverArticleEntity>)

    @Query("UPDATE discover_articles SET isSaved = :saved WHERE canonicalUrl = :canonicalUrl")
    suspend fun setSaved(canonicalUrl: String, saved: Boolean)

    @Query("UPDATE discover_articles SET isOpened = 1, openedAt = :openedAt WHERE canonicalUrl = :canonicalUrl")
    suspend fun markOpened(canonicalUrl: String, openedAt: Long)

    @Query("UPDATE discover_articles SET isHidden = 1 WHERE canonicalUrl = :canonicalUrl")
    suspend fun markHidden(canonicalUrl: String)

    @Query("UPDATE discover_articles SET isReported = 1, isHidden = 1 WHERE canonicalUrl = :canonicalUrl")
    suspend fun markReported(canonicalUrl: String)

    @Query("UPDATE discover_articles SET isHidden = 0, isReported = 0, isOpened = 0, openedAt = NULL")
    suspend fun resetArticleInteractions()

    @Query("DELETE FROM discover_articles WHERE isSaved = 0 AND fetchedAt < :cutoffMs")
    suspend fun pruneOldUnsavedArticles(cutoffMs: Long)

    @Query("SELECT MAX(fetchedAt) FROM discover_articles")
    suspend fun getLastFetchedAt(): Long?

    @Query("SELECT * FROM discover_signals")
    fun observeSignals(): Flow<List<DiscoverSignalEntity>>

    @Query("SELECT * FROM discover_signals WHERE signalKey = :key LIMIT 1")
    suspend fun getSignal(key: String): DiscoverSignalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSignal(signal: DiscoverSignalEntity)

    @Query("DELETE FROM discover_signals")
    suspend fun clearSignals()

    @Query("SELECT * FROM discover_interests")
    fun observeInterests(): Flow<List<DiscoverInterestEntity>>

    @Query("SELECT * FROM discover_interests")
    suspend fun getInterests(): List<DiscoverInterestEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInterest(interest: DiscoverInterestEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInterests(interests: List<DiscoverInterestEntity>)

    @Query("DELETE FROM discover_interests")
    suspend fun clearInterests()

    @Query("SELECT * FROM discover_languages")
    fun observeLanguages(): Flow<List<DiscoverLanguageEntity>>

    @Query("SELECT * FROM discover_languages")
    suspend fun getLanguages(): List<DiscoverLanguageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLanguage(language: DiscoverLanguageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLanguages(languages: List<DiscoverLanguageEntity>)

    @Query("DELETE FROM discover_languages")
    suspend fun clearLanguages()
}

data class ArticleUserFlags(
    val canonicalUrl: String,
    val isSaved: Boolean,
    val isOpened: Boolean,
    val openedAt: Long?,
    val isHidden: Boolean,
    val isReported: Boolean
)
