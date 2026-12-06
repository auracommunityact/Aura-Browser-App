package com.example

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.database.HistoryEntity
import com.example.favicons.FaviconDiskCache
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconHttpFetcher
import com.example.favicons.FaviconHttpResponse
import com.example.favicons.FaviconManager
import com.example.favicons.FaviconSource
import com.example.favicons.FaviconState
import com.example.settings.BrowserPreferences
import com.example.settings.BrowserPreferencesRepository
import com.example.settings.HomeShortcut
import com.example.settings.ThemeMode
import com.example.ui.home.HomeScreen
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraFaviconAndResponsiveLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createValidPngBytes(color: Int = Color.CYAN, sizePx: Int = 32): ByteArray {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    @Test
    fun `domain normalization isolates distinct websites and rejects invalid urls`() {
        assertEquals("wikipedia.org", FaviconDomainKey.normalize("https://www.wikipedia.org/wiki/Android"))
        assertEquals("wikipedia.org", FaviconDomainKey.normalize("https://wikipedia.org"))
        assertEquals("developer.mozilla.org", FaviconDomainKey.normalize("https://developer.mozilla.org/en-US/"))
        assertEquals("news.ycombinator.com", FaviconDomainKey.normalize("https://news.ycombinator.com/"))
        assertNotEquals(
            FaviconDomainKey.normalize("https://docs.example.com"),
            FaviconDomainKey.normalize("https://mail.example.com")
        )
        assertNull(FaviconDomainKey.normalize(""))
        assertNull(FaviconDomainKey.normalize("about:blank"))
        assertNull(FaviconDomainKey.normalize("javascript:alert(1)"))
        assertNull(FaviconDomainKey.normalize("not a url"))
    }

    @Test
    fun `GeckoView WebAppManifest icon extraction prefers high-res raster icon over SVG`() {
        val manifest = JSONObject().apply {
            put(
                "icons",
                JSONArray().apply {
                    put(JSONObject().apply {
                        put("src", "/icons/vector.svg")
                        put("type", "image/svg+xml")
                        put("sizes", "any")
                    })
                    put(JSONObject().apply {
                        put("src", "/icons/icon-32.png")
                        put("type", "image/png")
                        put("sizes", "32x32")
                    })
                    put(JSONObject().apply {
                        put("src", "/icons/icon-128.png")
                        put("type", "image/png")
                        put("sizes", "128x128")
                    })
                }
            )
        }
        val best = FaviconDomainKey.extractBestIconFromWebAppManifest(manifest, "https://example.org/app/start")
        assertEquals("https://example.org/icons/icon-128.png", best)
    }

    @Test
    fun `HTML link extraction resolves apple-touch-icon and standard icon urls`() {
        val html = """
            <html>
              <head>
                <link rel="icon" type="image/svg+xml" href="/logo.svg">
                <link rel="shortcut icon" href="/favicon.ico">
                <link rel="apple-touch-icon" sizes="180x180" href="/assets/touch-180.png">
              </head>
            </html>
        """.trimIndent()
        val candidates = FaviconDomainKey.extractFaviconCandidatesFromHtml(html, "https://portal.example.org/home")
        assertTrue(candidates.isNotEmpty())
        assertEquals("https://portal.example.org/assets/touch-180.png", candidates.first())
        assertTrue(candidates.contains("https://portal.example.org/favicon.ico"))
    }

    @Test
    fun `FaviconManager caches locally, avoids repeat downloads, and isolates domains`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val tempDir = Files.createTempDirectory("veyra_favicon_test").toFile()
        val diskCache = FaviconDiskCache(tempDir)
        val pngBytes = createValidPngBytes()
        val fetchCount = AtomicInteger(0)

        val fakeFetcher = object : FaviconHttpFetcher {
            override suspend fun fetchBytes(url: String, maxBytes: Int): FaviconHttpResponse? {
                fetchCount.incrementAndGet()
                return when {
                    url == "https://github.com/favicon.ico" -> FaviconHttpResponse(
                        statusCode = 200,
                        contentType = "image/png",
                        finalUrl = url,
                        body = pngBytes
                    )
                    url == "https://github.com" -> FaviconHttpResponse(
                        statusCode = 200,
                        contentType = "text/html",
                        finalUrl = url,
                        body = "<html><head></head></html>".toByteArray()
                    )
                    else -> null
                }
            }
        }

        val manager = FaviconManager(
            diskCache = diskCache,
            scope = scope,
            fetcher = fakeFetcher,
            ioDispatcher = dispatcher
        )
        scope.advanceUntilIdle()

        // First fetch for github.com
        manager.requestFavicon("https://github.com/trending")
        scope.advanceUntilIdle()

        val ghState = manager.states.value["github.com"] as? FaviconState.Available
        assertNotNull(ghState)
        assertEquals("github.com", ghState!!.domainKey)
        assertNotNull(ghState.localFilePath)
        assertTrue(File(ghState.localFilePath!!).exists())

        val callsAfterFirst = fetchCount.get()
        // Second request for another path on github.com hits cache with ZERO extra network calls
        manager.requestFavicon("https://github.com/settings")
        scope.advanceUntilIdle()
        assertEquals(callsAfterFirst, fetchCount.get())

        // Missing website marks Unavailable and caches negative result so repeat requests do not re-fetch
        manager.requestFavicon("https://missing.invalid-domain.test")
        scope.advanceUntilIdle()
        assertEquals(FaviconState.Unavailable, manager.states.value["missing.invalid-domain.test"])
        val callsAfterMissing = fetchCount.get()
        manager.requestFavicon("https://missing.invalid-domain.test/page2")
        scope.advanceUntilIdle()
        assertEquals(callsAfterMissing, fetchCount.get())

        // Confirm domain isolation: github icon never leaks to missing domain
        assertNotEquals(manager.states.value["github.com"], manager.states.value["missing.invalid-domain.test"])
        tempDir.deleteRecursively()
    }

    @Test
    fun `HomeShortcut serialization supports both legacy 2-part and favicon 3-part format`() {
        val raw = "Wikipedia|https://www.wikipedia.org\nGitHub|https://github.com|https://github.com/favicon.ico"
        val parsed = BrowserPreferencesRepository.parseShortcuts(raw)
        assertEquals(2, parsed.size)
        assertNull(parsed[0].faviconUrl)
        assertEquals("https://github.com/favicon.ico", parsed[1].faviconUrl)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp")
    fun `HomeScreen renders shortcuts and recently visited favicons cleanly on compact small phone`() {
        val tempDir = Files.createTempDirectory("veyra_ui_compact").toFile()
        val diskCache = FaviconDiskCache(tempDir)
        val saved = diskCache.saveImageBytes(
            domainKey = "github.com",
            bytes = createValidPngBytes(Color.BLUE),
            sourceUrl = "https://github.com/favicon.ico",
            source = FaviconSource.SITE_ROOT_ICO
        )
        assertNotNull(saved)
        val localFile = diskCache.resolveFile(saved!!)!!.absolutePath

        val faviconStates = mapOf(
            "github.com" to FaviconState.Available(
                domainKey = "github.com",
                localFilePath = localFile,
                sourceUrl = "https://github.com/favicon.ico",
                source = FaviconSource.SITE_ROOT_ICO
            ),
            "unavailable.test" to FaviconState.Unavailable
        )

        val prefs = BrowserPreferences(
            themeMode = ThemeMode.DARK,
            customShortcuts = listOf(
                HomeShortcut("GitHub", "https://github.com"),
                HomeShortcut("No Icon Site", "https://unavailable.test")
            )
        )
        val recent = listOf(
            HistoryEntity(
                id = 10L,
                title = "GitHub Explore",
                url = "https://github.com/explore",
                faviconUrl = "https://github.com/favicon.ico"
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                HomeScreen(
                    preferences = prefs,
                    isPrivate = false,
                    tabCount = 2,
                    recentHistory = recent,
                    bookmarks = emptyList(),
                    unreadNotificationCount = 0,
                    faviconStates = faviconStates,
                    onSearchSubmit = { true },
                    onVoiceSearchClick = {},
                    onOpenUrl = {},
                    onNewTab = {},
                    onOpenTabs = {},
                    onOpenLibrary = {},
                    onOpenNotificationCenter = {},
                    onOpenWebsitePermissions = {},
                    onOpenSettings = {},
                    onAddCustomShortcut = { _, _ -> },
                    onRemoveCustomShortcut = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_shortcut_github.com").assertIsDisplayed()
        composeRule.onNodeWithTag("home_shortcut_favicon_github.com", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("home_shortcut_unavailable.test").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("No Icon Site default globe icon", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("home_recent_10").assertExists()
        composeRule.onNodeWithTag("home_recent_favicon_10", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("GitHub Explore").assertExists()
        tempDir.deleteRecursively()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w900dp-h1280dp")
    fun `HomeScreen renders responsive wide tablet layout cleanly in Light theme`() {
        val prefs = BrowserPreferences(
            themeMode = ThemeMode.LIGHT
        )
        val recent = listOf(
            HistoryEntity(
                id = 21L,
                title = "MDN Web Docs",
                url = "https://developer.mozilla.org/en-US/"
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                HomeScreen(
                    preferences = prefs,
                    isPrivate = false,
                    tabCount = 3,
                    recentHistory = recent,
                    bookmarks = emptyList(),
                    unreadNotificationCount = 0,
                    faviconStates = emptyMap(),
                    onSearchSubmit = { true },
                    onVoiceSearchClick = {},
                    onOpenUrl = {},
                    onNewTab = {},
                    onOpenTabs = {},
                    onOpenLibrary = {},
                    onOpenNotificationCenter = {},
                    onOpenWebsitePermissions = {},
                    onOpenSettings = {},
                    onAddCustomShortcut = { _, _ -> },
                    onRemoveCustomShortcut = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("home_shortcut_wikipedia.org").assertIsDisplayed()
        composeRule.onNodeWithTag("home_shortcut_news.ycombinator.com").assertIsDisplayed()
        composeRule.onNodeWithTag("home_recent_21").assertIsDisplayed()
        composeRule.onNodeWithText("MDN Web Docs").assertIsDisplayed()
    }
}
