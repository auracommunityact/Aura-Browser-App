package com.example

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.unit.dp
import com.example.ai.browsing.SafeHttpClient
import com.example.ai.browsing.SearchResult
import com.example.ai.browsing.SourceManager
import com.example.ai.browsing.WebReadOutcome
import com.example.ai.browsing.WebReader
import com.example.ai.browsing.WebSourceCitation
import com.example.ai.ui.AiCitationFormatter
import com.example.ai.ui.AiMarkdownContent
import com.example.ai.ui.AiSourcesChipRow
import com.example.ai.ui.buildMarkdownInlineAnnotatedString
import com.example.favicons.FaviconDiskCache
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconHttpFetcher
import com.example.favicons.FaviconHttpResponse
import com.example.favicons.FaviconManager
import com.example.favicons.FaviconSource
import com.example.favicons.FaviconState
import com.example.settings.ThemeMode
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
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
class VeyraWebsiteCitationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var mockWebServer: MockWebServer

    @Before
    fun setup() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    private fun createValidPngBytes(color: Int = Color.BLUE, sizePx: Int = 32): ByteArray {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    @Test
    fun sourceManager_deduplicatesUrlsAndPreservesIdentityFields() {
        val results = listOf(
            SearchResult(
                title = "Google AI Studio",
                url = "https://www.aistudio.google.com/prompts/new_chat/",
                snippet = "Build quickly with Gemini models.",
                sourceDomain = "aistudio.google.com"
            ),
            SearchResult(
                title = "Duplicate AI Studio",
                url = "https://aistudio.google.com:443/prompts/new_chat",
                snippet = "Should be deduplicated",
                sourceDomain = "aistudio.google.com"
            ),
            SearchResult(
                title = "Android Developers",
                url = "https://developer.android.com/jetpack/compose",
                snippet = "Modern declarative UI toolkit.",
                sourceDomain = "developer.android.com"
            )
        )

        val assigned = SourceManager.deduplicateAndAssign(results)
        assertEquals(2, assigned.size)
        assertEquals("S1", assigned[0].id)
        assertEquals("aistudio.google.com", assigned[0].domain)
        assertEquals("S2", assigned[1].id)
        assertEquals("developer.android.com", assigned[1].domain)

        val enriched = listOf(
            assigned[0].copy(
                publisherName = "Google AI Studio",
                faviconUrl = "https://aistudio.google.com/favicon.png",
                description = "Build and prototype with Gemini models."
            ),
            assigned[1].copy(
                publisherName = "",
                faviconUrl = null,
                description = "",
                snippet = "Overview of **Jetpack Compose** UI.\nFavicon / Icon URLs:\n- https://developer.android.com/favicon.ico"
            )
        )

        val json = SourceManager.serializeSourcesToJson(enriched)
        val roundTrip = SourceManager.deserializeSourcesFromJson(json)
        assertEquals(2, roundTrip.size)
        assertEquals("Google AI Studio", SourceManager.resolvePublisherName(roundTrip[0]))
        assertEquals("aistudio.google.com", SourceManager.resolveDisplayDomain(roundTrip[0]))
        assertEquals("https://aistudio.google.com/favicon.png", roundTrip[0].faviconUrl)
        assertEquals("Build and prototype with Gemini models.", SourceManager.resolveShortExcerpt(roundTrip[0]))

        // Never invents fake publisher names when publisherName is empty
        assertEquals("developer.android.com", SourceManager.resolvePublisherName(roundTrip[1]))
        val excerpt2 = SourceManager.resolveShortExcerpt(roundTrip[1])
        assertTrue(excerpt2.contains("Overview of Jetpack Compose UI."))
        assertFalse(excerpt2.contains("Favicon / Icon URLs"))
    }

    @Test
    fun faviconPriority_relIconBeatsAppleTouchIconAndUsesServiceFallbackWithCaching() = runTest {
        val htmlWithBoth = """
            <html>
              <head>
                <link rel="apple-touch-icon" sizes="180x180" href="/apple-touch-icon.png">
                <link rel="icon" type="image/png" sizes="32x32" href="/brand-icon.png">
              </head>
            </html>
        """.trimIndent()
        val candidates = FaviconDomainKey.extractFaviconCandidatesFromHtml(htmlWithBoth, "https://aistudio.google.com/app")
        assertEquals("https://aistudio.google.com/brand-icon.png", candidates.first())
        assertTrue(candidates.contains("https://aistudio.google.com/apple-touch-icon.png"))

        // Verify WebReader also extracts rel="icon" before apple-touch-icon and meta description
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html")
                .setBody(
                    """
                    <!DOCTYPE html>
                    <html>
                      <head>
                        <title>Veyra Docs</title>
                        <meta name="description" content="Official privacy-first browser documentation."/>
                        <link rel="apple-touch-icon" href="/apple.png"/>
                        <link rel="icon" href="/site-logo.png"/>
                      </head>
                      <body><article><p>Veyra runs local AI on Android.</p></article></body>
                    </html>
                    """.trimIndent()
                )
        )
        val reader = WebReader(SafeHttpClient.buildClient(allowLocalhostForTesting = true))
        val readUrl = mockWebServer.url("/docs").toString()
        val outcome = reader.readWebpageDetailed(readUrl, allowLocalhostForTesting = true) as WebReadOutcome.Success
        assertEquals(mockWebServer.url("/site-logo.png").toString(), outcome.snapshot.faviconUrls.first())
        assertEquals("Official privacy-first browser documentation.", outcome.snapshot.description)

        // Verify FaviconManager priority, local caching, and domain isolation
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val tempDir = Files.createTempDirectory("veyra_citation_favicon_test").toFile()
        val diskCache = FaviconDiskCache(tempDir)
        val siteAPng = createValidPngBytes(Color.RED)
        val fallbackPng = createValidPngBytes(Color.GREEN)
        val fetchCounter = AtomicInteger(0)

        val fakeFetcher = object : FaviconHttpFetcher {
            override suspend fun fetchBytes(url: String, maxBytes: Int): FaviconHttpResponse? {
                fetchCounter.incrementAndGet()
                return when {
                    url == "https://site-a.example/page" -> FaviconHttpResponse(
                        statusCode = 200,
                        contentType = "text/html",
                        finalUrl = url,
                        body = """<html><head><link rel="apple-touch-icon" href="/apple.png"><link rel="icon" href="/rel.png"></head></html>""".toByteArray()
                    )
                    url == "https://site-a.example" -> FaviconHttpResponse(
                        statusCode = 200,
                        contentType = "text/html",
                        finalUrl = url,
                        body = "<html><head></head></html>".toByteArray()
                    )
                    url == "https://site-a.example/rel.png" -> FaviconHttpResponse(
                        statusCode = 200,
                        contentType = "image/png",
                        finalUrl = url,
                        body = siteAPng
                    )
                    url.startsWith("https://www.google.com/s2/favicons") && url.contains("service-only.example") -> FaviconHttpResponse(
                        statusCode = 200,
                        contentType = "image/png",
                        finalUrl = url,
                        body = fallbackPng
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

        // 1. Site A finds rel="icon" on page HTML and caches locally
        manager.requestFavicon("https://site-a.example/page")
        scope.advanceUntilIdle()
        val stateA = manager.states.value["site-a.example"] as? FaviconState.Available
        assertNotNull(stateA)
        assertEquals("https://site-a.example/rel.png", stateA!!.sourceUrl)
        assertEquals(FaviconSource.SITE_HTML, stateA.source)
        assertTrue(File(stateA.localFilePath!!).exists())

        val countBeforeRepeat = fetchCounter.get()
        manager.requestFavicon("https://site-a.example/another-article")
        scope.advanceUntilIdle()
        assertEquals(countBeforeRepeat, fetchCounter.get())

        // 2. Site B has no HTML/root icon -> falls back to reliable favicon service
        manager.requestFavicon("https://service-only.example/home")
        scope.advanceUntilIdle()
        val stateB = manager.states.value["service-only.example"] as? FaviconState.Available
        assertNotNull(stateB)
        assertEquals(FaviconSource.FALLBACK_SERVICE, stateB!!.source)
        assertNotEquals(stateA.localFilePath, stateB.localFilePath)

        // 3. Site C fails every method -> Unavailable
        manager.requestFavicon("https://broken.invalid-site.example")
        scope.advanceUntilIdle()
        assertEquals(FaviconState.Unavailable, manager.states.value["broken.invalid-site.example"])

        tempDir.deleteRecursively()
    }

    @Test
    fun inlineCitationFormatter_removesRawSourceIdsAndMapsExactUrls() {
        val citations = listOf(
            WebSourceCitation(
                id = "S1",
                title = "Google AI Studio",
                url = "https://aistudio.google.com/docs",
                domain = "aistudio.google.com",
                snippet = "Docs",
                publisherName = "Google AI Studio"
            ),
            WebSourceCitation(
                id = "S2",
                title = "Jetpack Compose Guide",
                url = "https://developer.android.com/compose",
                domain = "developer.android.com",
                snippet = "Compose",
                publisherName = "Android Developers"
            )
        )

        val clickedUrls = mutableListOf<String>()
        val rawMarkdown = "Build prompts in **AI Studio [S1]** and UI with Compose [S1, S2]. Also ignore unknown [S3] and [S4] or [[S2]](https://developer.android.com/compose)."

        val annotated = buildMarkdownInlineAnnotatedString(
            text = rawMarkdown,
            colorScheme = lightColorScheme(),
            citations = citations,
            onOpenSafeUrl = { clickedUrls.add(it) }
        )

        val renderedText = annotated.text
        assertFalse("Rendered text exposed [S1]: $renderedText", renderedText.contains("[S1]"))
        assertFalse("Rendered text exposed [S2]: $renderedText", renderedText.contains("[S2]"))
        assertFalse("Rendered text exposed [S3]: $renderedText", renderedText.contains("[S3]"))
        assertFalse("Rendered text exposed [S4]: $renderedText", renderedText.contains("[S4]"))
        assertFalse("Rendered text exposed S1: $renderedText", Regex("\\bS[1-4]\\b").containsMatchIn(renderedText))
        assertTrue(renderedText.contains("aistudio.google.com"))
        assertTrue(renderedText.contains("developer.android.com"))

        val links = annotated.getLinkAnnotations(0, annotated.length)
        val linkUrls = links.mapNotNull { (it.item as? LinkAnnotation.Url)?.url }
        assertTrue(linkUrls.contains("https://aistudio.google.com/docs"))
        assertTrue(linkUrls.contains("https://developer.android.com/compose"))

        // Streaming state without citations yet strips raw [S1]/[S2] markers cleanly
        val streamingAnnotated = buildMarkdownInlineAnnotatedString(
            text = "Answering now [S1] with details [S2].",
            colorScheme = darkColorScheme(),
            citations = emptyList(),
            onOpenSafeUrl = null
        )
        assertFalse(streamingAnnotated.text.contains("[S1]"))
        assertFalse(streamingAnnotated.text.contains("[S2]"))
        assertEquals("Answering now with details.", streamingAnnotated.text)

        val copyPlain = AiCitationFormatter.formatPlainTextForCopy(rawMarkdown, citations)
        assertFalse(copyPlain.contains("[S1]"))
        assertFalse(copyPlain.contains("[S3]"))
        assertTrue(copyPlain.contains("(aistudio.google.com)"))
        assertTrue(copyPlain.contains("(aistudio.google.com, developer.android.com)"))
    }

    @Test
    fun websiteSourceCards_renderIdentityFaviconFallbackAndClickUrlsAcrossLightAndDarkModes() {
        val tempFile = Files.createTempFile("veyra_card_favicon", ".png").toFile()
        tempFile.writeBytes(createValidPngBytes(Color.CYAN))

        val citations = listOf(
            WebSourceCitation(
                id = "S1",
                title = "Google AI Studio – Gemini API Quickstart",
                url = "https://aistudio.google.com/prompts/new_chat",
                domain = "aistudio.google.com",
                snippet = "Quickstart guide.",
                publisherName = "Google AI Studio",
                faviconUrl = "https://aistudio.google.com/favicon.png",
                description = "Prototype prompts and run Gemini models directly."
            ),
            WebSourceCitation(
                id = "S2",
                title = "Android Developers – Compose Overview",
                url = "https://developer.android.com/develop/ui/compose",
                domain = "developer.android.com",
                snippet = "Modern toolkit for building native Android UI.",
                publisherName = "developer.android.com",
                faviconUrl = null,
                description = ""
            )
        )
        val sourcesJson = SourceManager.serializeSourcesToJson(citations)
        val faviconStates = mapOf(
            "aistudio.google.com" to FaviconState.Available(
                domainKey = "aistudio.google.com",
                localFilePath = tempFile.absolutePath,
                sourceUrl = "https://aistudio.google.com/favicon.png",
                source = FaviconSource.SITE_HTML
            ),
            "developer.android.com" to FaviconState.Unavailable
        )

        val openedUrls = mutableListOf<String>()
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                androidx.compose.foundation.layout.Column {
                    AiMarkdownContent(
                        markdown = "Try prototyping in Google AI Studio [S1] or building UI in Compose [S2].",
                        onCopyCode = {},
                        onOpenSafeUrl = { openedUrls.add(it) },
                        citations = citations
                    )
                    AiSourcesChipRow(
                        sourcesJson = sourcesJson,
                        onOpenUrl = { openedUrls.add(it) },
                        faviconStates = faviconStates
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // No raw [S1]/[S2] anywhere in UI
        composeRule.onNodeWithText("[S1]", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("[S2]", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("S1", substring = false).assertDoesNotExist()
        composeRule.onNodeWithText("S2", substring = false).assertDoesNotExist()

        // Cards & metadata rendered accurately
        composeRule.onNodeWithTag("ai_sources_chip_row").assertIsDisplayed()
        composeRule.onNodeWithText("Sources (2)").assertIsDisplayed()

        composeRule.onNodeWithTag("ai_source_card_S1")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText("Google AI Studio").assertIsDisplayed()
        composeRule.onNodeWithText("aistudio.google.com").assertIsDisplayed()
        composeRule.onNodeWithText("Google AI Studio – Gemini API Quickstart").assertIsDisplayed()
        composeRule.onNodeWithText("Prototype prompts and run Gemini models directly.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Google AI Studio icon").assertIsDisplayed()

        composeRule.onNodeWithTag("ai_source_card_S2")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText("developer.android.com").assertIsDisplayed()
        composeRule.onNodeWithText("Android Developers – Compose Overview").assertIsDisplayed()
        // Neutral default website icon fallback renders when favicon fails
        composeRule.onNodeWithContentDescription("developer.android.com default globe icon").assertIsDisplayed()

        assertEquals(
            listOf(
                "https://aistudio.google.com/prompts/new_chat",
                "https://developer.android.com/develop/ui/compose"
            ),
            openedUrls
        )

        tempFile.delete()
    }

    @Test
    fun websiteSourceCard_lightModeAndLoadingStateRenderNeutralFallbackAndDomain() {
        val citations = listOf(
            WebSourceCitation(
                id = "S1",
                title = "Wikipedia – Kotlin (programming language)",
                url = "https://en.wikipedia.org/wiki/Kotlin_(programming_language)",
                domain = "en.wikipedia.org",
                snippet = "Kotlin is a cross-platform, statically typed programming language.",
                publisherName = "Wikipedia"
            )
        )
        val sourcesJson = SourceManager.serializeSourcesToJson(citations)
        var clickedUrl: String? = null

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                AiSourcesChipRow(
                    sourcesJson = sourcesJson,
                    onOpenUrl = { clickedUrl = it },
                    faviconStates = mapOf("en.wikipedia.org" to FaviconState.Loading)
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Source").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_source_card_S1")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText("Wikipedia").assertIsDisplayed()
        composeRule.onNodeWithText("en.wikipedia.org").assertIsDisplayed()
        composeRule.onNodeWithText("Wikipedia – Kotlin (programming language)").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Wikipedia default globe icon").assertIsDisplayed()
        assertEquals("https://en.wikipedia.org/wiki/Kotlin_(programming_language)", clickedUrl)
    }
}
