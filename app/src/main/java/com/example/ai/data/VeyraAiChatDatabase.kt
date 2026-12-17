package com.example.ai.data

import android.content.Context
import android.os.Build
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.database.AuraDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.zetetic.database.sqlcipher.SQLiteConnection
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class VeyraAiChatDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao

    companion object {
        const val DATABASE_NAME = "veyra_ai_chat.db"
        private const val PREF_NAME = "veyra_ai_chat_security_prefs"
        private const val KEY_LEGACY_MIGRATED = "legacy_ai_chats_migrated_v1"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ai_messages ADD COLUMN attachmentImageUri TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE ai_messages ADD COLUMN sourcesJson TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE ai_messages ADD COLUMN webImageUrlsJson TEXT DEFAULT NULL")
            }
        }

        @Volatile
        private var INSTANCE: VeyraAiChatDatabase? = null

        @Volatile
        private var sqlCipherLoaded: Boolean = false

        private val legacyMigrationAttempted = AtomicBoolean(false)

        fun isSqlCipherActive(): Boolean = sqlCipherLoaded

        fun getInstance(context: Context): VeyraAiChatDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildEncryptedDatabase(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }

        private fun buildEncryptedDatabase(appContext: Context): VeyraAiChatDatabase {
            val isRobolectric = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

            if (!isRobolectric) {
                loadSqlCipherNativeLibrary()
                val keyManager = AiChatKeyManager(appContext)
                val keyBytes = keyManager.getOrCreateDatabaseKeyBytes()
                return try {
                    val hook = object : SQLiteDatabaseHook {
                        override fun preKey(connection: SQLiteConnection?) = Unit
                        override fun postKey(connection: SQLiteConnection?) {
                            connection?.execute("PRAGMA cipher_memory_security = ON;", null, null)
                        }
                    }
                    val factory = SupportOpenHelperFactory(keyBytes, hook, false)
                    Room.databaseBuilder(
                        appContext,
                        VeyraAiChatDatabase::class.java,
                        DATABASE_NAME
                    )
                        .openHelperFactory(factory)
                        .addMigrations(MIGRATION_1_2)
                        .fallbackToDestructiveMigration(dropAllTables = false)
                        .build()
                } finally {
                    keyBytes.fill(0)
                }
            }

            val roboKeyManager = AiChatKeyManager(appContext, TestAiChatMasterKeyProvider())
            val keyBytes = roboKeyManager.getOrCreateDatabaseKeyBytes()
            keyBytes.fill(0)
            return Room.databaseBuilder(
                appContext,
                VeyraAiChatDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration(dropAllTables = false)
                .build()
        }

        private fun loadSqlCipherNativeLibrary() {
            if (sqlCipherLoaded) return
            synchronized(this) {
                if (!sqlCipherLoaded) {
                    System.loadLibrary("sqlcipher")
                    sqlCipherLoaded = true
                }
            }
        }

        suspend fun migrateLegacyChatsIfNeeded(appContext: Context, encryptedDb: VeyraAiChatDatabase) {
            if (!legacyMigrationAttempted.compareAndSet(false, true)) return
            withContext(Dispatchers.IO) {
                val prefs = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                if (prefs.getBoolean(KEY_LEGACY_MIGRATED, false)) return@withContext

                runCatching {
                    val legacyDbFile: File = appContext.getDatabasePath("aura_browser.db")
                    if (legacyDbFile.exists() && legacyDbFile.length() > 0L) {
                        val legacyDao = AuraDatabase.getInstance(appContext).aiAssistantDao()
                        val existingEncryptedCount = encryptedDb.conversationDao().getConversationCount()
                        if (existingEncryptedCount == 0) {
                            val legacyConversations = legacyDao.getAllConversationsForMigration()
                            for (legacyConv in legacyConversations) {
                                val newConvId = encryptedDb.conversationDao().insertConversation(
                                    ConversationEntity(
                                        title = legacyConv.title,
                                        modelId = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
                                        createdAt = legacyConv.createdAt,
                                        updatedAt = legacyConv.updatedAt,
                                        pageUrl = legacyConv.pageUrl,
                                        pageTitle = legacyConv.pageTitle,
                                        pageContextText = legacyConv.pageContextText,
                                        lastMessagePreview = legacyConv.lastMessagePreview,
                                        messageCount = legacyConv.messageCount
                                    )
                                )
                                val legacyMsgs = legacyDao.getMessagesForConversation(legacyConv.id)
                                for (msg in legacyMsgs) {
                                    encryptedDb.messageDao().insertMessage(
                                        MessageEntity(
                                            conversationId = newConvId,
                                            role = msg.role,
                                            content = msg.content,
                                            modelId = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
                                            generationStatus = if (msg.isCancelled) {
                                                MessageGenerationStatus.STOPPED.dbValue
                                            } else {
                                                MessageGenerationStatus.COMPLETED.dbValue
                                            },
                                            actionType = msg.actionType,
                                            sourceSnippet = msg.sourceSnippet,
                                            targetLanguage = msg.targetLanguage,
                                            promptTokens = msg.promptTokens,
                                            generatedTokens = msg.generatedTokens,
                                            prefillMs = msg.prefillMs,
                                            decodeMs = msg.decodeMs,
                                            isCancelled = msg.isCancelled,
                                            timestamp = msg.timestamp
                                        )
                                    )
                                }
                            }
                            if (legacyConversations.isNotEmpty()) {
                                legacyDao.deleteAllConversations()
                            }
                        }
                    }
                    prefs.edit().putBoolean(KEY_LEGACY_MIGRATED, true).apply()
                }
            }
        }
    }
}
