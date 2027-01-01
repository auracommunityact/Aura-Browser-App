package com.example.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        HistoryEntity::class,
        BookmarkEntity::class,
        DownloadEntity::class,
        ClosedTabEntity::class,
        WebsitePermissionEntity::class,
        WebsiteNotificationEntity::class,
        AiConversationEntity::class,
        AiMessageEntity::class,
        PersistedTabEntity::class,
        BrowserSessionMetaEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class AuraDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun downloadDao(): DownloadDao
    abstract fun closedTabDao(): ClosedTabDao
    abstract fun websitePermissionDao(): WebsitePermissionDao
    abstract fun websiteNotificationDao(): WebsiteNotificationDao
    abstract fun aiAssistantDao(): AiAssistantDao
    abstract fun tabSessionDao(): TabSessionDao

    companion object {
        @Volatile
        private var INSTANCE: AuraDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `website_permissions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `origin` TEXT NOT NULL,
                        `permissionType` TEXT NOT NULL,
                        `permissionState` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `expiresAt` INTEGER,
                        `sessionOnly` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_website_permissions_origin_permissionType` ON `website_permissions` (`origin`, `permissionType`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `website_notifications` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `origin` TEXT NOT NULL,
                        `websiteName` TEXT NOT NULL,
                        `faviconUrl` TEXT,
                        `title` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `targetUrl` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `isRead` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_website_notifications_origin` ON `website_notifications` (`origin`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `totalBytes` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `downloadedBytes` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `progressPercent` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `speedBytesPerSec` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `etaSeconds` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `destinationUri` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `tempFilePath` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `eTag` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `lastModified` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `acceptsRanges` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `segmentsCount` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `completedAt` INTEGER")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `errorMessage` TEXT")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `sourceHost` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `isIncognito` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `queueOrder` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `retryCount` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_conversations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `pageUrl` TEXT,
                        `pageTitle` TEXT,
                        `pageContextText` TEXT,
                        `lastMessagePreview` TEXT NOT NULL DEFAULT '',
                        `messageCount` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ai_conversations_updatedAt` ON `ai_conversations` (`updatedAt`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_messages` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `conversationId` INTEGER NOT NULL,
                        `role` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `actionType` TEXT NOT NULL DEFAULT 'CHAT',
                        `sourceSnippet` TEXT,
                        `targetLanguage` TEXT,
                        `promptTokens` INTEGER NOT NULL DEFAULT 0,
                        `generatedTokens` INTEGER NOT NULL DEFAULT 0,
                        `prefillMs` INTEGER NOT NULL DEFAULT 0,
                        `decodeMs` INTEGER NOT NULL DEFAULT 0,
                        `isCancelled` INTEGER NOT NULL DEFAULT 0,
                        `timestamp` INTEGER NOT NULL,
                        FOREIGN KEY(`conversationId`) REFERENCES `ai_conversations`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ai_messages_conversationId` ON `ai_messages` (`conversationId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ai_messages_timestamp` ON `ai_messages` (`timestamp`)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `persisted_tabs` (
                        `tabId` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `lastValidUrl` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `faviconUrl` TEXT,
                        `sessionStatePath` TEXT,
                        `tabOrder` INTEGER NOT NULL,
                        `isHomePage` INTEGER NOT NULL DEFAULT 0,
                        `isDesktopMode` INTEGER NOT NULL DEFAULT 0,
                        `canGoBack` INTEGER NOT NULL DEFAULT 0,
                        `canGoForward` INTEGER NOT NULL DEFAULT 0,
                        `scrollY` INTEGER NOT NULL DEFAULT 0,
                        `isSuspended` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL,
                        `lastUpdatedAt` INTEGER NOT NULL,
                        `lastAccessedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tabId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_persisted_tabs_tabOrder` ON `persisted_tabs` (`tabOrder`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_persisted_tabs_lastAccessedAt` ON `persisted_tabs` (`lastAccessedAt`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `browser_session_meta` (
                        `id` INTEGER NOT NULL,
                        `activeTabId` TEXT,
                        `schemaVersion` INTEGER NOT NULL DEFAULT 1,
                        `lastSavedAt` INTEGER NOT NULL,
                        `wasCleanExit` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AuraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AuraDatabase::class.java,
                    "aura_browser.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
