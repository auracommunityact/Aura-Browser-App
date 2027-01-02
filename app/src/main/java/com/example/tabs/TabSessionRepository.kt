package com.example.tabs

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.util.Log
import com.example.database.BrowserSessionMetaEntity
import com.example.database.PersistedTabEntity
import com.example.database.TabSessionDao
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Room-backed local session repository coordinating:
 * - Reactive observation of persisted normal tabs.
 * - Debounced automatic saves during rapid browsing updates (URL/title/scroll/state).
 * - Immediate atomic flushes on tab create/close/switch, backgrounding, memory pressure, and exit.
 * - Strict incognito isolation (private tabs are never written to disk).
 * - Corruption recovery without losing unrelated browser data (bookmarks/history/downloads).
 */
class TabSessionRepository(
    private val dao: TabSessionDao,
    val stateStorage: TabSessionStateStorage,
    val previewStorage: TabPreviewStorage? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS
) {
    constructor(
        context: Context,
        dao: TabSessionDao,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    ) : this(
        dao = dao,
        stateStorage = TabSessionStateStorage(context.applicationContext),
        previewStorage = TabPreviewStorage(context.applicationContext),
        ioDispatcher = ioDispatcher,
        scope = scope
    )

    private val writeMutex = Mutex()

    @Volatile
    private var debounceJob: Job? = null

    @Volatile
    private var pendingSnapshot: NormalSessionSnapshot? = null

    @Volatile
    private var pendingCleanExit: Boolean = false

    /**
     * Reactive stream of persisted normal tabs ordered by `tabOrder`.
     */
    fun observePersistedTabs(): Flow<List<PersistedTabRecord>> =
        dao.observeAllTabs().map { rows -> rows.map { it.toModel() } }

    /**
     * Loads and validates the stored browsing session on startup.
     *
     * Never throws: if Room encounters database corruption or invalid records,
     * corrupt entries are safely quarantined/cleaned and the repository recovers cleanly.
     */
    suspend fun loadSessionOnStartup(legacyFallbackUrls: List<String> = emptyList()): RestoredBrowserSession =
        withContext(ioDispatcher) {
            try {
                val rawTabs = dao.getAllTabsSnapshot()
                val meta = dao.getSessionMeta()

                if (rawTabs.isEmpty()) {
                    // One-time seamless migration from legacy DataStore URL list
                    val migrated = migrateLegacyUrls(legacyFallbackUrls)
                    if (migrated != null) {
                        return@withContext migrated
                    }
                    stateStorage.retainOnly(emptySet())
                    previewStorage?.retainOnly(emptySet())
                    return@withContext RestoredBrowserSession(
                        tabs = emptyList(),
                        activeTabId = null,
                        lastSavedAt = 0L,
                        wasCleanExit = true
                    )
                }

                val validatedTabs = validateAndSanitizeRecords(rawTabs)
                val validIds = validatedTabs.map { it.tabId }.toSet()
                stateStorage.retainOnly(validIds)
                previewStorage?.retainOnly(validIds)

                if (validatedTabs.isEmpty()) {
                    dao.clearAllTabs()
                    dao.clearSessionMeta()
                    return@withContext RestoredBrowserSession(
                        tabs = emptyList(),
                        activeTabId = null,
                        lastSavedAt = meta?.lastSavedAt ?: 0L,
                        wasCleanExit = meta?.wasCleanExit ?: false,
                        recoveredFromCorruption = true
                    )
                }

                val resolvedActiveId = meta?.activeTabId
                    ?.takeIf { it in validIds }
                    ?: validatedTabs.maxByOrNull { it.lastAccessedAt }?.tabId
                    ?: validatedTabs.first().tabId

                // Persist normalized records back if any corrupt rows were removed
                if (validatedTabs.size != rawTabs.size) {
                    writeMutex.withLock {
                        dao.replaceSessionSnapshot(
                            tabs = validatedTabs.map { it.toEntity() },
                            meta = BrowserSessionMetaEntity(
                                id = 1,
                                activeTabId = resolvedActiveId,
                                lastSavedAt = System.currentTimeMillis(),
                                wasCleanExit = false
                            )
                        )
                    }
                } else {
                    // Mark session as active so unexpected termination is detectable on next launch
                    runCatching {
                        dao.updateSessionMetaStatus(
                            activeTabId = resolvedActiveId,
                            savedAt = meta?.lastSavedAt ?: System.currentTimeMillis(),
                            wasCleanExit = false
                        )
                    }
                }

                RestoredBrowserSession(
                    tabs = validatedTabs,
                    activeTabId = resolvedActiveId,
                    lastSavedAt = meta?.lastSavedAt ?: System.currentTimeMillis(),
                    wasCleanExit = meta?.wasCleanExit ?: false,
                    recoveredFromCorruption = validatedTabs.size != rawTabs.size
                )
            } catch (corrupt: SQLiteDatabaseCorruptException) {
                Log.e(TAG, "Tab session database corruption detected; recovering safely", corrupt)
                recoverFromCorruption()
            } catch (sqlErr: SQLiteException) {
                Log.e(TAG, "Tab session SQLite read failed; recovering safely", sqlErr)
                recoverFromCorruption()
            } catch (t: Throwable) {
                Log.e(TAG, "Unexpected error loading saved tab session: ${t.javaClass.simpleName}", t)
                RestoredBrowserSession(
                    tabs = emptyList(),
                    activeTabId = null,
                    lastSavedAt = 0L,
                    wasCleanExit = false,
                    recoveredFromCorruption = true
                )
            }
        }

    /**
     * Schedules a debounced background write so rapid navigation/title/scroll events
     * do not thrash disk I/O.
     */
    fun scheduleSave(snapshot: NormalSessionSnapshot) {
        pendingSnapshot = snapshot
        pendingCleanExit = false
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(debounceMs)
            val toWrite = pendingSnapshot ?: return@launch
            val cleanExit = pendingCleanExit
            pendingSnapshot = null
            persistSnapshotInternal(toWrite, wasCleanExit = cleanExit)
        }
    }

    /**
     * Immediately writes the latest session snapshot inside a single Room transaction.
     * Used for critical transitions: tab create/close/switch, backgrounding, low-memory, and exit.
     */
    suspend fun flushNow(
        snapshot: NormalSessionSnapshot? = null,
        wasCleanExit: Boolean = false
    ) {
        debounceJob?.cancel()
        debounceJob = null
        val effective = snapshot ?: pendingSnapshot ?: run {
            if (wasCleanExit) {
                withContext(ioDispatcher) {
                    runCatching {
                        val meta = dao.getSessionMeta()
                        if (meta != null) {
                            dao.updateSessionMetaStatus(
                                activeTabId = meta.activeTabId,
                                savedAt = System.currentTimeMillis(),
                                wasCleanExit = true
                            )
                        }
                    }
                }
            }
            return
        }
        pendingSnapshot = null
        pendingCleanExit = wasCleanExit
        withContext(ioDispatcher) {
            persistSnapshotInternal(effective, wasCleanExit = wasCleanExit)
        }
    }

    /**
     * Fire-and-forget immediate flush dispatched on [scope] for synchronous lifecycle hooks.
     */
    fun flushAsync(
        snapshot: NormalSessionSnapshot? = null,
        wasCleanExit: Boolean = false
    ) {
        debounceJob?.cancel()
        debounceJob = null
        val effective = snapshot ?: pendingSnapshot ?: return
        pendingSnapshot = null
        pendingCleanExit = wasCleanExit
        scope.launch {
            persistSnapshotInternal(effective, wasCleanExit = wasCleanExit)
        }
    }

    /**
     * Persists a sanitized GeckoView `SessionState` JSON blob for a single normal tab.
     * Strictly refuses incognito tabs.
     */
    fun saveTabSessionStateAsync(
        tabId: String,
        rawSessionStateJson: String?,
        isIncognito: Boolean
    ) {
        if (isIncognito || tabId.isBlank() || rawSessionStateJson.isNullOrBlank()) return
        scope.launch {
            val savedPath = stateStorage.writeState(
                tabId = tabId,
                rawSessionStateJson = rawSessionStateJson,
                isIncognito = false
            )
            if (savedPath != null) {
                writeMutex.withLock {
                    runCatching {
                        dao.updateSessionStatePath(
                            tabId = tabId,
                            path = savedPath,
                            updatedAt = System.currentTimeMillis()
                        )
                    }
                }
            }
        }
    }

    /**
     * Reads and validates a tab's saved `SessionState` JSON synchronously (used only when
     * constructing or waking a single GeckoSession on demand) or from a coroutine.
     */
    fun readTabSessionState(tabId: String, storedPath: String? = null): String? {
        return stateStorage.readState(tabId = tabId, storedPath = storedPath)
    }

    /**
     * Compresses and saves a visual thumbnail for a normal tab asynchronously.
     * Invokes [onSaved] with the saved timestamp when persisted. Strictly refuses incognito/sensitive tabs.
     */
    fun saveTabPreviewAsync(
        tabId: String,
        bitmap: android.graphics.Bitmap,
        isIncognito: Boolean,
        isSensitive: Boolean,
        onSaved: (Long) -> Unit = {}
    ) {
        val storage = previewStorage ?: return
        if (isIncognito || isSensitive || tabId.isBlank() || bitmap.isRecycled) return
        scope.launch {
            val savedFile = storage.savePreview(
                tabId = tabId,
                source = bitmap,
                isIncognito = false,
                isSensitive = false
            )
            if (savedFile != null) {
                onSaved(savedFile.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis())
            }
        }
    }

    /**
     * Fast O(1) memory cache lookup for a tab preview bitmap.
     */
    fun getCachedTabPreview(tabId: String): android.graphics.Bitmap? =
        previewStorage?.getCachedPreview(tabId)

    /**
     * Loads a tab preview bitmap from memory cache or compressed disk storage.
     */
    suspend fun loadTabPreview(tabId: String): android.graphics.Bitmap? = withContext(ioDispatcher) {
        previewStorage?.loadPreview(tabId)
    }

    /**
     * Returns the saved preview timestamp for a normal tab, or `0L` if no preview exists.
     */
    fun getPreviewTimestamp(tabId: String): Long =
        previewStorage?.getPreviewTimestamp(tabId) ?: 0L

    /**
     * Trims the in-memory preview LRU cache under OS memory pressure while keeping
     * all compressed disk previews intact.
     */
    fun trimPreviewMemory(isCritical: Boolean) {
        previewStorage?.trimMemory(isCritical)
    }

    /**
     * Deletes persisted state file, preview thumbnail, and row for a closed tab.
     */
    fun deleteTabStateAsync(tabId: String) {
        if (tabId.isBlank()) return
        scope.launch {
            stateStorage.deleteState(tabId)
            previewStorage?.deletePreview(tabId)
            writeMutex.withLock {
                runCatching { dao.deleteTabById(tabId) }
            }
        }
    }

    /**
     * Clears all persisted normal tab records, state files, and preview thumbnails safely.
     */
    suspend fun clearAll() = withContext(ioDispatcher) {
        debounceJob?.cancel()
        debounceJob = null
        pendingSnapshot = null
        writeMutex.withLock {
            runCatching {
                dao.clearAllTabs()
                dao.clearSessionMeta()
            }
            stateStorage.clearAll()
            previewStorage?.clearAll()
        }
    }

    private suspend fun persistSnapshotInternal(
        snapshot: NormalSessionSnapshot,
        wasCleanExit: Boolean
    ) {
        writeMutex.withLock {
            try {
                val sanitizedTabs = snapshot.tabs
                    .filter { it.tabId.isNotBlank() }
                    .distinctBy { it.tabId }
                    .mapIndexed { index, tab ->
                        val cleanUrl = TabSessionStateSanitizer.sanitizeNavigableUrl(tab.url).orEmpty()
                        val cleanLastValid = TabSessionStateSanitizer.sanitizeNavigableUrl(tab.lastValidUrl)
                            ?: cleanUrl
                        val effectiveHome = tab.isHomePage || (cleanUrl.isBlank() && cleanLastValid.isBlank())
                        val statePath = if (effectiveHome) {
                            stateStorage.deleteState(tab.tabId)
                            previewStorage?.deletePreview(tab.tabId)
                            null
                        } else {
                            tab.sessionStatePath ?: stateStorage.existingStatePath(tab.tabId)
                        }
                        tab.copy(
                            url = if (effectiveHome) "" else cleanUrl,
                            lastValidUrl = if (effectiveHome) "" else cleanLastValid,
                            title = TabSessionStateSanitizer.sanitizeTitle(
                                rawTitle = tab.title,
                                fallbackUrl = cleanLastValid.ifBlank { cleanUrl },
                                isHomePage = effectiveHome
                            ),
                            faviconUrl = if (effectiveHome) null else TabSessionStateSanitizer.sanitizeFaviconUrl(tab.faviconUrl),
                            sessionStatePath = statePath,
                            tabOrder = index,
                            isHomePage = effectiveHome,
                            scrollY = tab.scrollY.coerceAtLeast(0)
                        )
                    }

                val keepIds = sanitizedTabs.map { it.tabId }.toSet()
                val resolvedActiveId = snapshot.activeTabId
                    ?.takeIf { it in keepIds }
                    ?: sanitizedTabs.maxByOrNull { it.lastAccessedAt }?.tabId
                    ?: sanitizedTabs.firstOrNull()?.tabId

                dao.replaceSessionSnapshot(
                    tabs = sanitizedTabs.map { it.toEntity() },
                    meta = BrowserSessionMetaEntity(
                        id = 1,
                        activeTabId = resolvedActiveId,
                        lastSavedAt = snapshot.capturedAt,
                        wasCleanExit = wasCleanExit
                    )
                )
                stateStorage.retainOnly(keepIds)
                previewStorage?.retainOnly(keepIds)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed saving tab session snapshot: ${t.javaClass.simpleName}", t)
            }
        }
    }

    private suspend fun migrateLegacyUrls(legacyUrls: List<String>): RestoredBrowserSession? {
        val valid = legacyUrls
            .mapNotNull { TabSessionStateSanitizer.sanitizeNavigableUrl(it) }
            .distinct()
        if (valid.isEmpty()) return null
        val now = System.currentTimeMillis()
        val migratedTabs = valid.mapIndexed { index, url ->
            PersistedTabRecord(
                tabId = UUID.randomUUID().toString(),
                url = url,
                lastValidUrl = url,
                title = TabSessionStateSanitizer.sanitizeTitle(null, url, isHomePage = false),
                tabOrder = index,
                isHomePage = false,
                isSuspended = index != 0,
                createdAt = now,
                lastUpdatedAt = now,
                lastAccessedAt = now - (valid.size - index)
            )
        }
        val activeId = migratedTabs.last().tabId
        persistSnapshotInternal(
            snapshot = NormalSessionSnapshot(
                tabs = migratedTabs,
                activeTabId = activeId,
                capturedAt = now
            ),
            wasCleanExit = true
        )
        return RestoredBrowserSession(
            tabs = migratedTabs,
            activeTabId = activeId,
            lastSavedAt = now,
            wasCleanExit = true
        )
    }

    private fun validateAndSanitizeRecords(rawTabs: List<PersistedTabEntity>): List<PersistedTabRecord> {
        return rawTabs
            .sortedBy { it.tabOrder }
            .filter { it.tabId.isNotBlank() }
            .distinctBy { it.tabId }
            .mapIndexedNotNull { index, entity ->
                val cleanUrl = TabSessionStateSanitizer.sanitizeNavigableUrl(entity.url).orEmpty()
                val cleanLastValid = TabSessionStateSanitizer.sanitizeNavigableUrl(entity.lastValidUrl)
                    ?: cleanUrl
                val isHome = entity.isHomePage || (cleanUrl.isBlank() && cleanLastValid.isBlank())
                val validatedStatePath = if (isHome) {
                    null
                } else {
                    entity.sessionStatePath?.takeIf { path ->
                        val f = java.io.File(path)
                        f.exists() && f.isFile && f.length() in 2L..TabSessionStateSanitizer.MAX_SESSION_STATE_BYTES
                    } ?: stateStorage.existingStatePath(entity.tabId)
                }
                PersistedTabRecord(
                    tabId = entity.tabId,
                    url = if (isHome) "" else cleanUrl,
                    lastValidUrl = if (isHome) "" else cleanLastValid,
                    title = TabSessionStateSanitizer.sanitizeTitle(
                        rawTitle = entity.title,
                        fallbackUrl = cleanLastValid.ifBlank { cleanUrl },
                        isHomePage = isHome
                    ),
                    faviconUrl = if (isHome) null else TabSessionStateSanitizer.sanitizeFaviconUrl(entity.faviconUrl),
                    sessionStatePath = validatedStatePath,
                    tabOrder = index,
                    isHomePage = isHome,
                    isDesktopMode = entity.isDesktopMode,
                    canGoBack = entity.canGoBack,
                    canGoForward = entity.canGoForward,
                    scrollY = entity.scrollY.coerceAtLeast(0),
                    isSuspended = true, // Restored tabs start lazy so nothing reloads unnecessarily
                    createdAt = entity.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    lastUpdatedAt = entity.lastUpdatedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    lastAccessedAt = entity.lastAccessedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                )
            }
    }

    private suspend fun recoverFromCorruption(): RestoredBrowserSession {
        runCatching { stateStorage.clearAll() }
        runCatching { previewStorage?.clearAll() }
        runCatching { dao.clearAllTabs() }
        runCatching { dao.clearSessionMeta() }
        return RestoredBrowserSession(
            tabs = emptyList(),
            activeTabId = null,
            lastSavedAt = 0L,
            wasCleanExit = false,
            recoveredFromCorruption = true
        )
    }

    private fun PersistedTabEntity.toModel(): PersistedTabRecord = PersistedTabRecord(
        tabId = tabId,
        url = url,
        lastValidUrl = lastValidUrl,
        title = title,
        faviconUrl = faviconUrl,
        sessionStatePath = sessionStatePath,
        tabOrder = tabOrder,
        isHomePage = isHomePage,
        isDesktopMode = isDesktopMode,
        canGoBack = canGoBack,
        canGoForward = canGoForward,
        scrollY = scrollY,
        isSuspended = isSuspended,
        createdAt = createdAt,
        lastUpdatedAt = lastUpdatedAt,
        lastAccessedAt = lastAccessedAt
    )

    private fun PersistedTabRecord.toEntity(): PersistedTabEntity = PersistedTabEntity(
        tabId = tabId,
        url = url,
        lastValidUrl = lastValidUrl,
        title = title,
        faviconUrl = faviconUrl,
        sessionStatePath = sessionStatePath,
        tabOrder = tabOrder,
        isHomePage = isHomePage,
        isDesktopMode = isDesktopMode,
        canGoBack = canGoBack,
        canGoForward = canGoForward,
        scrollY = scrollY,
        isSuspended = isSuspended,
        createdAt = createdAt,
        lastUpdatedAt = lastUpdatedAt,
        lastAccessedAt = lastAccessedAt
    )

    companion object {
        private const val TAG = "TabSessionRepository"
        const val DEFAULT_DEBOUNCE_MS: Long = 450L
    }
}
