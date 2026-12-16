package com.example.homepage.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Dedicated local-only Room database for VEYRA Homepage V2 (Weather cache + Discover news cache +
 * on-device personalization signals). Kept strictly separate from [com.example.database.AuraDatabase]
 * so existing browser data (history, bookmarks, downloads, permissions) is untouched.
 */
@Database(
    entities = [
        CachedWeatherEntity::class,
        DiscoverArticleEntity::class,
        DiscoverSignalEntity::class,
        DiscoverInterestEntity::class,
        DiscoverLanguageEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class HomepageDatabase : RoomDatabase() {
    abstract fun weatherCacheDao(): WeatherCacheDao
    abstract fun discoverDao(): DiscoverDao

    companion object {
        @Volatile
        private var INSTANCE: HomepageDatabase? = null

        fun getInstance(context: Context): HomepageDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HomepageDatabase::class.java,
                    "veyra_homepage_discover.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
