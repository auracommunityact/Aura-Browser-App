package com.example.tabs

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AuraDatabase
import com.example.database.BrowserSessionMetaEntity
import com.example.database.PersistedTabEntity
import com.example.database.TabSessionDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersistentTabSessionTest {

    private lateinit var context: Context
    private lateinit var database: AuraDatabase
    private lateinit var stateDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AuraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        stateDir = File(context.noBackupFilesDir, "test_tab_states_${UUID.randomUUID()}")
        stateDir.mkdirs()
    }

    @After
    fun tearDown() {
        database.close()
        stateDir.deleteRecursively()
    }

    private fun createRepo(
        dispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Unconfined,
        scope: kotlinx.coroutines.CoroutineScope = kotlinx.coroutines.CoroutineScope(dispatcher)
    ): TabSessionRepository = TabSessionRepository(
        dao = database.tabSessionDao(),
        stateStorage = TabSessionStateStorage(stateDir),
        ioDispatcher = dispatcher,
        scope = scope,
        debounceMs = 450L
    )

    private fun buildTabRecords(count: Int, baseTime: Long = 1_700_000_000_000L): List<PersistedTabRecord> =
        (0 until count).map { idx ->
            PersistedTabRecord(
                tabId = "tab-$idx",
                url = "https://example$idx.com/page/$idx",
                lastValidUrl = "https://example$idx.com/page/$idx",
                title = "Example Page $idx",
                faviconUrl = "https://example$idx.com/favicon.ico",
                tabOrder = idx,
                isHomePage = false,
                isDesktopMode = idx % 2 == 0,
                canGoBack = idx > 0,
                canGoForward = false,
                scrollY = idx * 120,
                isSuspended = false,
                createdAt = baseTime + idx,
                lastUpdatedAt = baseTime + idx * 10,
                lastAccessedAt = baseTime + idx * 100
            )
        }

    @Test
    fun `persists and restores 1, 5, 10, and 20 tabs in exact order with active tab`() = runTest {
        val repo = createRepo()

        for (count in listOf(1, 5, 10, 20)) {
            val records = buildTabRecords(count)
            val expectedActiveId = records[count / 2].tabId

            repo.flushNow(
                snapshot = NormalSessionSnapshot(
                    tabs = records,
                    activeTabId = expectedActiveId,
                    capturedAt = 1_700_000_500_000L + count
                ),
                wasCleanExit = true
            )

            // Simulate fresh app/process/phone restart with a new repository instance
            val restartedRepo = createRepo()
            val restored = restartedRepo.loadSessionOnStartup()

            assertTrue(restored.hasRestorableTabs)
            assertEquals(count, restored.tabs.size)
            assertEquals(expectedActiveId, restored.activeTabId)
            assertTrue(restored.wasCleanExit)
            assertFalse(restored.recoveredFromCorruption)

            restored.tabs.forEachIndexed { idx, tab ->
                assertEquals("tab-$idx", tab.tabId)
                assertEquals(idx, tab.tabOrder)
                assertEquals("https://example$idx.com/page/$idx", tab.url)
                assertEquals("https://example$idx.com/page/$idx", tab.lastValidUrl)
                assertEquals("Example Page $idx", tab.title)
                assertEquals("https://example$idx.com/favicon.ico", tab.faviconUrl)
                assertEquals(idx * 120, tab.scrollY)
                // Restored tabs must stay lazy to prevent unnecessary reloads on startup
                assertTrue(tab.isSuspended)
            }
        }
    }

    @Test
    fun `tab manager restores previous active tab without duplicating placeholder or reloading background tabs`() = runTest {
        val repo = createRepo()
        val records = buildTabRecords(10)
        val activeId = "tab-7"
        repo.flushNow(NormalSessionSnapshot(tabs = records, activeTabId = activeId), wasCleanExit = true)

        val restored = repo.loadSessionOnStartup()
        val tabManager = TabManager(context = context, onVisitRecorded = { _, _ -> }, onClosedTabSaved = { _, _ -> }, onSessionChanged = {}, onDownloadRequested = { _, _ -> }, onFileUploadRequested = { false })

        val active = tabManager.restorePersistedSession(restored)
        assertNotNull(active)
        assertEquals(activeId, active?.id)
        assertEquals(10, tabManager.tabs.value.size)
        assertEquals(activeId, tabManager.activeTabId.value)
        assertEquals("https://example7.com/page/7", active?.url)
        assertFalse(active?.isHomePage ?: true)
        assertTrue(tabManager.tabs.value.all { it.isSuspended && !it.isLoading })
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9).map { "tab-$it" }, tabManager.tabs.value.map { it.id })
    }

    @Test
    fun `empty session restores nothing and enables persistence safely`() = runTest {
        val repo = createRepo()
        val restored = repo.loadSessionOnStartup()
        assertFalse(restored.hasRestorableTabs)
        assertNull(restored.activeTabId)

        val tabManager = TabManager(context = context, onVisitRecorded = { _, _ -> }, onClosedTabSaved = { _, _ -> }, onSessionChanged = {}, onDownloadRequested = { _, _ -> }, onFileUploadRequested = { false })
        val active = tabManager.restorePersistedSession(restored)
        assertNull(active)
        assertTrue(tabManager.isPersistenceReady())
        assertEquals(1, tabManager.tabs.value.size)
        assertTrue(tabManager.tabs.value.first().isHomePage)
    }

    @Test
    fun `incognito tabs are never persisted and closing them preserves normal session`() = runTest {
        val repo = createRepo()
        val snapshots = mutableListOf<NormalSessionSnapshot>()
        val tabManager = TabManager(
            context = context,
            onVisitRecorded = { _, _ -> },
            onClosedTabSaved = { _, _ -> },
            onSessionChanged = {},
            onDownloadRequested = { _, _ -> },
            onFileUploadRequested = { false },
            onSessionSnapshotChanged = { snapshot, _ -> snapshots.add(snapshot) }
        )
        tabManager.markPersistenceReady()

        val normalTabId = "normal-tab-1"
        // Simulate normal page restored session before opening incognito tab
        val restoredActive = tabManager.restorePersistedSession(
            RestoredBrowserSession(
                tabs = listOf(
                    PersistedTabRecord(
                        tabId = normalTabId,
                        url = "https://normal.example.org",
                        lastValidUrl = "https://normal.example.org",
                        title = "Normal Site",
                        tabOrder = 0
                    )
                ),
                activeTabId = normalTabId,
                lastSavedAt = 1_000L,
                wasCleanExit = true
            )
        )
        assertNotNull(restoredActive)
        val incognitoTab = tabManager.createTab(initialUrl = null, isIncognito = true)
        tabManager.closeTab(incognitoTab.id)

        val exported = tabManager.exportNormalSessionSnapshot()
        assertEquals(1, exported.tabs.size)
        assertEquals(normalTabId, exported.tabs.first().tabId)
        assertFalse(exported.tabs.any { it.tabId == incognitoTab.id })

        // Direct state storage must also reject incognito writes
        val storage = TabSessionStateStorage(stateDir)
        val rejected = storage.writeState(incognitoTab.id, """{"entries":[{"url":"https://secret.test"}]}""", isIncognito = true)
        assertNull(rejected)
        assertNull(storage.readState(incognitoTab.id))

        repo.flushNow(exported, wasCleanExit = true)
        val loaded = repo.loadSessionOnStartup()
        assertEquals(1, loaded.tabs.size)
        assertEquals("https://normal.example.org", loaded.tabs.first().url)
    }

    @Test
    fun `debounced saves coalesce rapid updates and flushNow writes immediately`() = runTest {
        val repoScheduler = kotlinx.coroutines.test.TestCoroutineScheduler()
        val repoDispatcher = StandardTestDispatcher(repoScheduler)
        val repo = TabSessionRepository(
            dao = database.tabSessionDao(),
            stateStorage = TabSessionStateStorage(stateDir),
            ioDispatcher = repoDispatcher,
            scope = TestScope(repoDispatcher),
            debounceMs = 450L
        )

        repo.scheduleSave(NormalSessionSnapshot(tabs = buildTabRecords(1), activeTabId = "tab-0"))
        repo.scheduleSave(NormalSessionSnapshot(tabs = buildTabRecords(2), activeTabId = "tab-1"))
        repo.scheduleSave(NormalSessionSnapshot(tabs = buildTabRecords(3), activeTabId = "tab-2"))

        // Before debounce window elapses, nothing written yet
        assertTrue(database.tabSessionDao().getAllTabsSnapshot().isEmpty())

        // After advancing past debounce window, final coalesced snapshot is persisted
        repoScheduler.advanceTimeBy(500L)
        repoScheduler.runCurrent()
        // Wait briefly for Room's internal transaction executor to commit
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            var attempts = 0
            while (database.tabSessionDao().getAllTabsSnapshot().size != 3 && attempts < 20) {
                kotlinx.coroutines.delay(25L)
                attempts++
            }
        }
        assertEquals(3, database.tabSessionDao().getAllTabsSnapshot().size)
        assertEquals("tab-2", database.tabSessionDao().getSessionMeta()?.activeTabId)

        // Immediate flush bypasses debounce
        val immediateFlushDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        val immediateRepo = TabSessionRepository(
            dao = database.tabSessionDao(),
            stateStorage = TabSessionStateStorage(stateDir),
            ioDispatcher = immediateFlushDispatcher,
            scope = kotlinx.coroutines.CoroutineScope(immediateFlushDispatcher),
            debounceMs = 450L
        )
        immediateRepo.flushNow(NormalSessionSnapshot(tabs = buildTabRecords(5), activeTabId = "tab-4"), wasCleanExit = true)
        assertEquals(5, database.tabSessionDao().getAllTabsSnapshot().size)
        assertEquals("tab-4", database.tabSessionDao().getSessionMeta()?.activeTabId)
    }

    @Test
    fun `sanitizer strips sensitive formdata, passwords, tokens, and storage keys from SessionState`() {
        val raw = """
            {
              "index": 1,
              "entries": [
                {
                  "url": "https://example.com/login",
                  "title": "Login",
                  "formdata": {"email": "secret@example.com"},
                  "passwords": ["supersecret"],
                  "nested": {
                    "access_token": "tok_123",
                    "localStorage": {"session": "abc"},
                    "cookies": "sid=xyz"
                  }
                }
              ],
              "presState": [{"scrollY": 200}],
              "scrollY": 200
            }
        """.trimIndent()

        val sanitized = TabSessionStateSanitizer.sanitizeSessionStateJson(raw)
        assertNotNull(sanitized)
        val obj = JSONObject(sanitized!!)
        assertEquals(1, obj.getInt("index"))
        assertEquals(200, obj.getInt("scrollY"))
        assertFalse(obj.has("presState"))

        val entry = obj.getJSONArray("entries").getJSONObject(0)
        assertEquals("https://example.com/login", entry.getString("url"))
        assertFalse(entry.has("formdata"))
        assertFalse(entry.has("passwords"))
        val nested = entry.getJSONObject("nested")
        assertFalse(nested.has("access_token"))
        assertFalse(nested.has("localStorage"))
        assertFalse(nested.has("cookies"))
    }

    @Test
    fun `corrupted state files, oversized payloads, and unsafe URLs are rejected safely`() {
        val storage = TabSessionStateStorage(stateDir)
        assertNull(storage.writeState("bad-1", "not-valid-json{{{", isIncognito = false))
        val oversized = "{\"data\":\"" + "a".repeat(TabSessionStateSanitizer.MAX_SESSION_STATE_BYTES + 100) + "\"}"
        assertNull(storage.writeState("bad-2", oversized, isIncognito = false))

        // Corrupt existing file on disk and ensure readState deletes it and returns null
        val savedPath = storage.writeState("tab-ok", """{"index":0,"entries":[{"url":"https://ok.com"}]}""", isIncognito = false)
        assertNotNull(savedPath)
        File(savedPath!!).writeText("corrupted{{{")
        assertNull(storage.readState("tab-ok", savedPath))
        assertFalse(File(savedPath).exists())

        // Unsafe URLs must be rejected
        assertNull(TabSessionStateSanitizer.sanitizeNavigableUrl("javascript:alert(1)"))
        assertNull(TabSessionStateSanitizer.sanitizeNavigableUrl("data:text/html,hi"))
        assertNull(TabSessionStateSanitizer.sanitizeNavigableUrl("file:///etc/passwd"))
        assertNull(TabSessionStateSanitizer.sanitizeNavigableUrl("about:blank"))
        assertEquals("https://veyra.app/docs", TabSessionStateSanitizer.sanitizeNavigableUrl("https://veyra.app/docs"))
    }

    @Test
    fun `database corruption recovers cleanly without throwing`() = runTest {
        val corruptDao = object : TabSessionDao {
            override fun observeAllTabs(): Flow<List<PersistedTabEntity>> = emptyFlow()
            override suspend fun getAllTabsSnapshot(): List<PersistedTabEntity> {
                throw SQLiteDatabaseCorruptException("simulated corruption")
            }
            override fun observeSessionMeta(): Flow<BrowserSessionMetaEntity?> = emptyFlow()
            override suspend fun getSessionMeta(): BrowserSessionMetaEntity? = null
            override suspend fun upsertTabs(tabs: List<PersistedTabEntity>) {}
            override suspend fun upsertTab(tab: PersistedTabEntity) {}
            override suspend fun upsertSessionMeta(meta: BrowserSessionMetaEntity) {}
            override suspend fun updateSessionStatePath(tabId: String, path: String?, updatedAt: Long) {}
            override suspend fun updateSessionMetaStatus(activeTabId: String?, savedAt: Long, wasCleanExit: Boolean) {}
            override suspend fun deleteTabsNotIn(keepIds: List<String>) {}
            override suspend fun deleteTabById(tabId: String) {}
            override suspend fun clearAllTabs() {}
            override suspend fun clearSessionMeta() {}
        }
        val repo = TabSessionRepository(
            dao = corruptDao,
            stateStorage = TabSessionStateStorage(stateDir)
        )
        val restored = repo.loadSessionOnStartup()
        assertFalse(restored.hasRestorableTabs)
        assertTrue(restored.recoveredFromCorruption)
    }

    @Test
    fun `migrates legacy DataStore URL list once when Room session table is empty`() = runTest {
        val repo = createRepo()
        val restored = repo.loadSessionOnStartup(
            legacyFallbackUrls = listOf(
                "https://wikipedia.org",
                "javascript:bad()",
                "https://github.com"
            )
        )
        assertTrue(restored.hasRestorableTabs)
        assertEquals(2, restored.tabs.size)
        assertEquals("https://wikipedia.org", restored.tabs[0].url)
        assertEquals("https://github.com", restored.tabs[1].url)
        assertEquals(restored.tabs[1].tabId, restored.activeTabId)
    }

    @Test
    fun `fallback URL uses lastValidUrl when current URL is invalid`() {
        val record = PersistedTabRecord(
            tabId = "tab-fallback",
            url = "javascript:invalid",
            lastValidUrl = "https://safe.example.com/article",
            title = "Safe Article",
            tabOrder = 0,
            isHomePage = false
        )
        assertEquals("https://safe.example.com/article", record.resolveFallbackUrl())
    }

    @Test
    fun `tabs opened before startup restore finishes merge saved tabs ahead without losing them`() {
        val snapshots = mutableListOf<Pair<NormalSessionSnapshot, Boolean>>()
        val tabManager = TabManager(
            context = context,
            onVisitRecorded = { _, _ -> },
            onClosedTabSaved = { _, _ -> },
            onSessionChanged = {},
            onDownloadRequested = { _, _ -> },
            onFileUploadRequested = { false },
            onSessionSnapshotChanged = { snapshot, immediate -> snapshots.add(snapshot to immediate) }
        )

        // User opens a new tab before Room finishes loading saved tabs
        val newlyOpenedTab = tabManager.createTab(initialUrl = null, isIncognito = false)
        assertEquals(2, tabManager.tabs.value.size)

        val savedRecords = buildTabRecords(3)
        val restored = RestoredBrowserSession(
            tabs = savedRecords,
            activeTabId = "tab-1",
            lastSavedAt = 1_700_000_000_000L,
            wasCleanExit = false
        )

        val returnedActive = tabManager.restorePersistedSession(restored)
        // Must NOT steal focus away from the newly opened tab
        assertNull(returnedActive)
        assertEquals(newlyOpenedTab.id, tabManager.activeTabId.value)
        assertTrue(tabManager.isPersistenceReady())

        // All 3 previously saved tabs must be prepended in exact order, keeping all tabs intact
        val tabIds = tabManager.tabs.value.map { it.id }
        assertEquals("tab-0", tabIds[0])
        assertEquals("tab-1", tabIds[1])
        assertEquals("tab-2", tabIds[2])
        assertTrue(tabIds.contains(newlyOpenedTab.id))
        assertEquals(5, tabIds.size)
        assertTrue(tabManager.tabs.value.take(3).all { it.isSuspended && !it.isLoading })
        assertTrue(snapshots.isNotEmpty())
    }

    @Test
    fun `manual single tab close removes only that tab and preserves order and active fallback`() {
        val deletedIds = mutableListOf<String>()
        val tabManager = TabManager(
            context = context,
            onVisitRecorded = { _, _ -> },
            onClosedTabSaved = { _, _ -> },
            onSessionChanged = {},
            onDownloadRequested = { _, _ -> },
            onFileUploadRequested = { false },
            onTabStateDeleted = { deletedIds.add(it) }
        )

        val restored = RestoredBrowserSession(
            tabs = buildTabRecords(5),
            activeTabId = "tab-2",
            lastSavedAt = 1_700_000_000_000L,
            wasCleanExit = true
        )
        tabManager.restorePersistedSession(restored)

        // Close active tab (tab-2) -> should select tab-1 and keep 4 tabs in exact order
        tabManager.closeTab("tab-2")

        assertEquals(listOf("tab-2"), deletedIds)
        assertEquals(listOf("tab-0", "tab-1", "tab-3", "tab-4"), tabManager.tabs.value.map { it.id })
        assertEquals("tab-1", tabManager.activeTabId.value)

        // Close non-active tab (tab-0) -> active tab should remain tab-1
        tabManager.closeTab("tab-0")
        assertEquals(listOf("tab-2", "tab-0"), deletedIds)
        assertEquals(listOf("tab-1", "tab-3", "tab-4"), tabManager.tabs.value.map { it.id })
        assertEquals("tab-1", tabManager.activeTabId.value)
    }

    @Test
    fun `onPause flushes snapshot immediately without dropping tabs or setting loading state`() {
        val snapshots = mutableListOf<Pair<NormalSessionSnapshot, Boolean>>()
        val tabManager = TabManager(
            context = context,
            onVisitRecorded = { _, _ -> },
            onClosedTabSaved = { _, _ -> },
            onSessionChanged = {},
            onDownloadRequested = { _, _ -> },
            onFileUploadRequested = { false },
            onSessionSnapshotChanged = { snapshot, immediate -> snapshots.add(snapshot to immediate) }
        )

        tabManager.restorePersistedSession(
            RestoredBrowserSession(
                tabs = buildTabRecords(5),
                activeTabId = "tab-3",
                lastSavedAt = 1_700_000_000_000L,
                wasCleanExit = true
            )
        )
        snapshots.clear()

        tabManager.onPause()

        assertEquals(5, tabManager.tabs.value.size)
        assertEquals("tab-3", tabManager.activeTabId.value)
        assertTrue(tabManager.tabs.value.none { it.isLoading })
        assertEquals(1, snapshots.size)
        assertTrue(snapshots.first().second)
        assertEquals(5, snapshots.first().first.tabs.size)
        assertEquals("tab-3", snapshots.first().first.activeTabId)
    }

    @Test
    fun `per-tab desktopMode and scrollY survive restore and export round-trip`() = runTest {
        val repo = createRepo()
        val originalRecords = listOf(
            PersistedTabRecord(
                tabId = "tab-desktop",
                url = "https://desktop.example.com",
                lastValidUrl = "https://desktop.example.com",
                title = "Desktop Site",
                tabOrder = 0,
                isDesktopMode = true,
                scrollY = 1480
            ),
            PersistedTabRecord(
                tabId = "tab-mobile",
                url = "https://mobile.example.com",
                lastValidUrl = "https://mobile.example.com",
                title = "Mobile Site",
                tabOrder = 1,
                isDesktopMode = false,
                scrollY = 320
            )
        )
        repo.flushNow(NormalSessionSnapshot(tabs = originalRecords, activeTabId = "tab-desktop"), wasCleanExit = true)

        val restored = repo.loadSessionOnStartup()
        val tabManager = TabManager(
            context = context,
            onVisitRecorded = { _, _ -> },
            onClosedTabSaved = { _, _ -> },
            onSessionChanged = {},
            onDownloadRequested = { _, _ -> },
            onFileUploadRequested = { false }
        )
        val active = tabManager.restorePersistedSession(restored)
        assertNotNull(active)
        assertTrue(active!!.isDesktopMode)
        assertEquals(1480, active.scrollY)
        assertEquals(1480, tabManager.activeTabScrollY.value)

        val exported = tabManager.exportNormalSessionSnapshot()
        assertTrue(exported.tabs[0].isDesktopMode)
        assertEquals(1480, exported.tabs[0].scrollY)
        assertFalse(exported.tabs[1].isDesktopMode)
        assertEquals(320, exported.tabs[1].scrollY)
    }

    @Test
    fun `destroyAll respects skipFlush flag to avoid redundant writes`() {
        val flushes = mutableListOf<Boolean>()
        val tabManager = TabManager(
            context = context,
            onVisitRecorded = { _, _ -> },
            onClosedTabSaved = { _, _ -> },
            onSessionChanged = {},
            onDownloadRequested = { _, _ -> },
            onFileUploadRequested = { false },
            onSessionSnapshotChanged = { _, immediate -> flushes.add(immediate) }
        )
        tabManager.markPersistenceReady()

        tabManager.destroyAll(skipFlush = true)
        assertTrue(flushes.isEmpty())

        tabManager.destroyAll(skipFlush = false)
        assertEquals(listOf(true), flushes)
    }
}

