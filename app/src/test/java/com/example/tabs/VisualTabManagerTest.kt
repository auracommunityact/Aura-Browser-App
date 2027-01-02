package com.example.tabs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AuraDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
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
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VisualTabManagerTest {

    private lateinit var context: Context
    private lateinit var database: AuraDatabase
    private lateinit var stateDir: File
    private lateinit var previewDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AuraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val suffix = UUID.randomUUID().toString()
        stateDir = File(context.noBackupFilesDir, "test_visual_states_$suffix").apply { mkdirs() }
        previewDir = File(context.noBackupFilesDir, "test_visual_previews_$suffix").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        stateDir.deleteRecursively()
        previewDir.deleteRecursively()
    }

    private fun createMeaningfulBitmap(width: Int = 720, height: Int = 1280, accentColor: Int = Color.BLUE): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = accentColor }
        canvas.drawRect(0f, 0f, width.toFloat(), height * 0.2f, paint)
        paint.color = Color.DKGRAY
        canvas.drawRect(40f, height * 0.28f, width - 40f, height * 0.4f, paint)
        paint.color = Color.LTGRAY
        canvas.drawRect(40f, height * 0.45f, width - 40f, height * 0.72f, paint)
        return bmp
    }

    private fun createRepo(previewStorage: TabPreviewStorage): TabSessionRepository = TabSessionRepository(
        dao = database.tabSessionDao(),
        stateStorage = TabSessionStateStorage(stateDir),
        previewStorage = previewStorage,
        ioDispatcher = Dispatchers.Unconfined,
        scope = kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined),
        debounceMs = 450L
    )

    private fun createTabManager(
        repo: TabSessionRepository,
        snapshots: MutableList<Pair<NormalSessionSnapshot, Boolean>> = mutableListOf()
    ): TabManager = TabManager(
        context = context,
        onVisitRecorded = { _, _ -> },
        onClosedTabSaved = { _, _ -> },
        onSessionChanged = {},
        onDownloadRequested = { _, _ -> },
        onFileUploadRequested = { false },
        onSessionSnapshotChanged = { snapshot, immediate ->
            snapshots.add(snapshot to immediate)
            if (immediate) {
                repo.flushAsync(snapshot, wasCleanExit = false)
            }
        },
        onTabStateDeleted = { tabId -> repo.deleteTabStateAsync(tabId) },
        onTabPreviewCaptured = { tabId, bmp, isIncognito, isSensitive, onSaved ->
            repo.saveTabPreviewAsync(tabId, bmp, isIncognito, isSensitive, onSaved)
        },
        readTabPreviewTimestamp = { tabId -> repo.getPreviewTimestamp(tabId) }
    )

    @Test
    fun `saves compressed thumbnail privately and restores after cold restart`() {
        val storage = TabPreviewStorage(previewDir)
        val source = createMeaningfulBitmap(width = 960, height = 1600, accentColor = Color.rgb(30, 120, 220))

        val savedFile = storage.savePreview(tabId = "tab-news", source = source, isIncognito = false)
        assertNotNull(savedFile)
        assertTrue(savedFile!!.exists())
        assertTrue(savedFile.length() > 16L)
        // Stored filename must be hashed and never expose raw tab ID
        assertFalse(savedFile.name.contains("tab-news"))

        // Cached preview must be downscaled to stay lightweight
        val cached = storage.getCachedPreview("tab-news")
        assertNotNull(cached)
        assertTrue(cached!!.width <= TabPreviewStorage.MAX_THUMBNAIL_WIDTH_PX)
        assertTrue(cached.height <= TabPreviewStorage.MAX_THUMBNAIL_HEIGHT_PX)

        // Simulate cold app restart with brand-new TabPreviewStorage pointing at same dir
        val restartedStorage = TabPreviewStorage(previewDir)
        assertNull(restartedStorage.getCachedPreview("tab-news"))
        assertTrue(restartedStorage.hasPreview("tab-news"))
        val restoredBitmap = restartedStorage.loadPreview("tab-news")
        assertNotNull(restoredBitmap)
        assertEquals(Bitmap.Config.RGB_565, restoredBitmap!!.config)
        assertTrue(restoredBitmap.width <= TabPreviewStorage.MAX_THUMBNAIL_WIDTH_PX)
    }

    @Test
    fun `rejects blank frames, incognito tabs, and sensitive pages`() {
        val storage = TabPreviewStorage(previewDir)
        val realPage = createMeaningfulBitmap()
        val blankWhite = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val blankBlack = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }

        assertNull(storage.savePreview("tab-blank-w", blankWhite, isIncognito = false))
        assertNull(storage.savePreview("tab-blank-b", blankBlack, isIncognito = false))
        assertNull(storage.savePreview("tab-private", realPage, isIncognito = true))
        assertNull(storage.savePreview("tab-secret", realPage, isIncognito = false, isSensitive = true))

        assertFalse(storage.hasPreview("tab-blank-w"))
        assertFalse(storage.hasPreview("tab-blank-b"))
        assertFalse(storage.hasPreview("tab-private"))
        assertFalse(storage.hasPreview("tab-secret"))

        // Policy checks for sensitive authentication/password/payment URLs
        assertFalse(TabPreviewPolicy.shouldCapturePreview("https://accounts.google.com/v3/signin", false, false))
        assertFalse(TabPreviewPolicy.shouldCapturePreview("https://shop.example.com/checkout/card", false, false))
        assertFalse(TabPreviewPolicy.shouldCapturePreview("https://site.example.com/reset-password", false, false))
        assertFalse(TabPreviewPolicy.shouldCapturePreview("https://site.example.com/article", isIncognito = true, isHomePage = false))
        assertFalse(TabPreviewPolicy.shouldCapturePreview("", isIncognito = false, isHomePage = true))
        assertFalse(TabPreviewPolicy.shouldCapturePreview("https://site.example.com/article", false, false, hasError = true))
        assertFalse(TabPreviewPolicy.shouldCapturePreview("https://site.example.com/article", false, false, hasPendingSslError = true))
        assertFalse(TabPreviewPolicy.shouldCapturePreview("https://site.example.com/article", false, false, isWindowFlagSecure = true))
        assertTrue(TabPreviewPolicy.shouldCapturePreview("https://en.wikipedia.org/wiki/Android", false, false))
    }

    @Test
    fun `corrupt preview file is removed safely and trimMemory preserves disk files`() {
        val storage = TabPreviewStorage(previewDir)
        val saved = storage.savePreview("tab-good", createMeaningfulBitmap(), isIncognito = false)
        assertNotNull(saved)

        // Trim memory (critical) -> drops RAM cache, keeps compressed file on disk
        storage.trimMemory(isCritical = true)
        assertNull(storage.getCachedPreview("tab-good"))
        assertTrue(storage.hasPreview("tab-good"))
        assertNotNull(storage.loadPreview("tab-good"))

        // Corrupt the saved file on disk -> loadPreview deletes it and returns null
        saved!!.writeText("corrupted_bytes")
        storage.trimMemory(isCritical = true)
        assertNull(storage.loadPreview("tab-good"))
        assertFalse(saved.exists())
    }

    @Test
    fun `drag and drop reorder persists immediately and survives app restart with previews`() = runTest {
        val storage = TabPreviewStorage(previewDir)
        val repo = createRepo(storage)
        val snapshots = mutableListOf<Pair<NormalSessionSnapshot, Boolean>>()
        val tabManager = createTabManager(repo, snapshots)

        val initialRecords = (0 until 4).map { idx ->
            PersistedTabRecord(
                tabId = "tab-$idx",
                url = "https://site$idx.example.com",
                lastValidUrl = "https://site$idx.example.com",
                title = "Site $idx",
                tabOrder = idx,
                isHomePage = false
            )
        }
        repo.flushNow(NormalSessionSnapshot(tabs = initialRecords, activeTabId = "tab-1"), wasCleanExit = true)
        initialRecords.forEachIndexed { idx, rec ->
            storage.savePreview(
                tabId = rec.tabId,
                source = createMeaningfulBitmap(accentColor = Color.rgb(40 * idx + 20, 90, 200)),
                isIncognito = false
            )
        }

        val restored = repo.loadSessionOnStartup()
        tabManager.restorePersistedSession(restored)
        assertEquals(listOf("tab-0", "tab-1", "tab-2", "tab-3"), tabManager.tabs.value.map { it.id })
        assertTrue(tabManager.tabs.value.all { it.previewUpdatedAt > 0L })

        // Add an incognito tab to verify reordering normal tabs never disturbs incognito tabs
        val privateTab = tabManager.createTab(initialUrl = null, isIncognito = true)
        tabManager.selectTab("tab-1")
        snapshots.clear()

        // Drag tab-3 from bottom-right (index 3) to top-left (index 0)
        assertTrue(tabManager.reorderTabs(fromTabId = "tab-3", toTabId = "tab-0"))
        assertEquals(listOf("tab-3", "tab-0", "tab-1", "tab-2"), tabManager.tabs.value.filter { !it.isIncognito }.map { it.id })
        assertEquals("tab-1", tabManager.activeTabId.value)
        assertTrue(tabManager.tabs.value.any { it.id == privateTab.id && it.isIncognito })
        // Immediate persistence snapshot must have been emitted
        assertTrue(snapshots.any { it.second })

        // Simulate full app restart with new repository, storage, and TabManager instances
        val restartedStorage = TabPreviewStorage(previewDir)
        val restartedRepo = createRepo(restartedStorage)
        val restartedRestored = restartedRepo.loadSessionOnStartup()
        assertEquals(listOf("tab-3", "tab-0", "tab-1", "tab-2"), restartedRestored.tabs.map { it.tabId })
        assertEquals("tab-1", restartedRestored.activeTabId)

        val restartedManager = createTabManager(restartedRepo)
        val activeAfterRestart = restartedManager.restorePersistedSession(restartedRestored)
        assertEquals("tab-1", activeAfterRestart?.id)
        assertEquals(listOf("tab-3", "tab-0", "tab-1", "tab-2"), restartedManager.tabs.value.map { it.id })
        assertTrue(restartedManager.tabs.value.all { it.previewUpdatedAt > 0L && restartedStorage.loadPreview(it.id) != null })
    }

    @Test
    fun `applyTabOrder ignores unknown IDs and never drops omitted tabs`() = runTest {
        val storage = TabPreviewStorage(previewDir)
        val repo = createRepo(storage)
        val tabManager = createTabManager(repo)

        tabManager.restorePersistedSession(
            RestoredBrowserSession(
                tabs = (0 until 3).map { idx ->
                    PersistedTabRecord(
                        tabId = "t$idx",
                        url = "https://t$idx.example.com",
                        lastValidUrl = "https://t$idx.example.com",
                        title = "Tab $idx",
                        tabOrder = idx
                    )
                },
                activeTabId = "t0",
                lastSavedAt = 100L,
                wasCleanExit = true
            )
        )

        val changed = tabManager.applyTabOrder(listOf("unknown-id", "t2", "t0"), isIncognito = false)
        assertTrue(changed)
        assertEquals(listOf("t2", "t0", "t1"), tabManager.tabs.value.map { it.id })
        assertEquals("t0", tabManager.activeTabId.value)
    }

    @Test
    fun `closing a tab or resetting it to home deletes only its preview`() = runTest {
        val storage = TabPreviewStorage(previewDir)
        val repo = createRepo(storage)
        val tabManager = createTabManager(repo)

        val records = (0 until 3).map { idx ->
            PersistedTabRecord(
                tabId = "p$idx",
                url = "https://p$idx.example.com",
                lastValidUrl = "https://p$idx.example.com",
                title = "Preview $idx",
                tabOrder = idx
            )
        }
        repo.flushNow(NormalSessionSnapshot(tabs = records, activeTabId = "p0"), wasCleanExit = true)
        records.forEach { storage.savePreview(it.tabId, createMeaningfulBitmap(), isIncognito = false) }

        tabManager.restorePersistedSession(repo.loadSessionOnStartup())

        // Closing p1 deletes only p1's preview
        tabManager.closeTab("p1")
        assertFalse(storage.hasPreview("p1"))
        assertTrue(storage.hasPreview("p0"))
        assertTrue(storage.hasPreview("p2"))

        // Switching to p2 does not destroy p0's preview
        tabManager.selectTab("p2")
        assertTrue(storage.hasPreview("p0"))
        assertTrue(storage.hasPreview("p2"))

        // Resetting p2 to home deletes p2's preview while keeping p0 intact
        tabManager.setTabHomePage("p2")
        assertFalse(storage.hasPreview("p2"))
        assertEquals(0L, tabManager.tabs.value.first { it.id == "p2" }.previewUpdatedAt)
        assertTrue(storage.hasPreview("p0"))

        // retainOnly removes any orphaned preview files
        storage.savePreview("orphan-id", createMeaningfulBitmap(), isIncognito = false)
        assertTrue(storage.hasPreview("orphan-id"))
        storage.retainOnly(setOf("p0"))
        assertFalse(storage.hasPreview("orphan-id"))
        assertTrue(storage.hasPreview("p0"))
    }
}
