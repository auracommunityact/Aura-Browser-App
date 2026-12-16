package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.designsystem.VeyraAddressBar
import com.example.reader.ArticleBlock
import com.example.reader.ArticleHtmlExtractor
import com.example.reader.ExtractedArticle
import com.example.reader.GeckoReaderBridge
import com.example.reader.ReadingModeAppearance
import com.example.reader.ReadingModeFontFamily
import com.example.reader.ReadingModeLineSpacing
import com.example.reader.ReadingModeTheme
import com.example.reader.ReadingModeUiState
import com.example.settings.ThemeMode
import com.example.ui.browser.ChromeOverflowMenu
import com.example.ui.browser.ChromeReadingModeView
import com.example.ui.browser.ReadingModeAppearanceContent
import com.example.ui.theme.VeyraBrowserTheme
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraReadingModeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun htmlExtractor_extractsFullArticleAndStripsClutter() {
        val sampleHtml = """
            <!doctype html>
            <html>
              <head>
                <title>Quantum Batteries Breakthrough - Science Daily</title>
                <meta property="og:site_name" content="Science Daily" />
                <meta name="author" content="Dr. Elena Vance" />
                <meta property="article:published_time" content="2026-04-12T08:00:00Z" />
                <style>.banner { color: red; }</style>
                <script>window.trackAd("should-never-appear");</script>
              </head>
              <body>
                <header>
                  <nav><a href="/home">Home</a> <a href="/news">News</a> <a href="/login">Sign in</a></nav>
                </header>
                <aside class="advertisement">Buy now! Sponsored links and cookie banner.</aside>
                <main>
                  <article>
                    <h1>Quantum Batteries Reach Room-Temperature Stability</h1>
                    <figure>
                      <img src="https://cdn.sciencedaily.example/images/quantum-cell.jpg" alt="Laboratory quantum cell prototype" />
                    </figure>
                    <p>Researchers have demonstrated a new solid-state quantum energy storage cell that maintains coherent charging dynamics at room temperature without requiring cryogenic cooling equipment.</p>
                    <h2>How Collective Superabsorption Works</h2>
                    <p>Unlike classical electrochemical batteries that rely on ion diffusion across an electrolyte, quantum cells harness collective optical coupling so charging speeds scale favorably with cell size.</p>
                    <blockquote>This result moves quantum thermodynamics out of theoretical physics journals and into practical benchtop engineering.</blockquote>
                    <ul>
                      <li>Coherence preserved for over twelve microseconds in ambient air</li>
                      <li>Zero rare-earth cobalt required in the microcavity substrate</li>
                    </ul>
                    <pre><code>chargeRate = baseRate * sqrt(numQubits)</code></pre>
                  </article>
                </main>
                <footer>Copyright 2026 Science Daily &mdash; Privacy Policy</footer>
              </body>
            </html>
        """.trimIndent()

        val article = ArticleHtmlExtractor.extract(
            html = sampleHtml,
            pageUrl = "https://sciencedaily.example/articles/quantum-batteries",
            fallbackTitle = "Fallback Title"
        )

        assertNotNull("Expected valid article extraction", article)
        article!!
        assertEquals("Quantum Batteries Reach Room-Temperature Stability", article.title)
        assertEquals("Science Daily", article.siteName)
        assertEquals("Dr. Elena Vance", article.byline)
        assertEquals("2026-04-12", article.publishedDate)
        assertTrue(article.wordCount >= 40)
        assertTrue(article.estimatedReadMinutes >= 1)

        // Ensure scripts, nav, ads, and footers are excluded
        val combinedText = article.blocks.joinToString("\n") { block ->
            when (block) {
                is ArticleBlock.Heading -> block.text
                is ArticleBlock.Paragraph -> block.text
                is ArticleBlock.Quote -> block.text
                is ArticleBlock.ListBlock -> block.items.joinToString(" ")
                is ArticleBlock.CodeBlock -> block.text
                is ArticleBlock.ImageBlock -> block.caption
            }
        }
        assertFalse(combinedText.contains("should-never-appear"))
        assertFalse(combinedText.contains("Buy now!"))
        assertFalse(combinedText.contains("Privacy Policy"))

        // Verify structured blocks extracted
        assertTrue(article.blocks.any { it is ArticleBlock.Heading && it.text.contains("Superabsorption") })
        assertTrue(article.blocks.any { it is ArticleBlock.Paragraph && it.text.contains("solid-state quantum energy") })
        assertTrue(article.blocks.any { it is ArticleBlock.Quote && it.text.contains("benchtop engineering") })
        assertTrue(article.blocks.any { it is ArticleBlock.ListBlock && it.items.size == 2 })
        assertTrue(article.blocks.any { it is ArticleBlock.CodeBlock && it.text.contains("sqrt(numQubits)") })
        assertTrue(
            article.blocks.any {
                it is ArticleBlock.ImageBlock &&
                    it.url == "https://cdn.sciencedaily.example/images/quantum-cell.jpg"
            } || article.leadImageUrl == "https://cdn.sciencedaily.example/images/quantum-cell.jpg"
        )
    }

    @Test
    fun htmlExtractor_rejectsNonArticleNavigationPagesAndUnsafeImageUrls() {
        val navOnlyHtml = """
            <html><body>
              <nav><a href="/a">A</a><a href="/b">B</a><a href="/c">C</a></nav>
              <div><p>Short stub.</p></div>
            </body></html>
        """.trimIndent()

        val result = ArticleHtmlExtractor.extract(
            html = navOnlyHtml,
            pageUrl = "https://example.org/menu",
            fallbackTitle = "Menu"
        )
        assertNull("Navigation-only page should return null so UI shows Unavailable state", result)

        val unsafeImgHtml = """
            <html><body><article>
              <h1>Security Hygiene in Modern Mobile Browsers</h1>
              <img src="javascript:alert(1)" alt="bad" />
              <img src="file:///etc/passwd" alt="bad2" />
              <p>Modern mobile browsers isolate rendering processes, enforce strict origin boundaries, and sanitize untrusted markup before presenting simplified article layouts to users across devices.</p>
              <p>By validating image protocols explicitly and discarding non-HTTP schemes, reader surfaces prevent local file probing and script injection attempts even on untrusted sites.</p>
            </article></body></html>
        """.trimIndent()

        val safeArticle = ArticleHtmlExtractor.extract(
            html = unsafeImgHtml,
            pageUrl = "https://security.example/article",
            fallbackTitle = "Security"
        )
        assertNotNull(safeArticle)
        assertTrue(
            "Unsafe image schemes must never be retained",
            safeArticle!!.blocks.none { it is ArticleBlock.ImageBlock }
        )
    }

    @Test
    fun geckoReaderBridge_parsesStructuredWebExtensionPayload() {
        val payload = JSONObject().apply {
            put("ok", true)
            put("url", "https://journal.example/calm-reading")
            put("title", "Designing Calm Reading Experiences")
            put("siteName", "Veyra Journal")
            put("byline", "Maya Lin")
            put("publishedDate", "2026-05-01")
            put("wordCount", 360)
            put(
                "blocks",
                JSONArray().apply {
                    put(JSONObject().put("type", "heading").put("level", 2).put("text", "Typography First"))
                    put(
                        JSONObject().put("type", "paragraph").put(
                            "text",
                            "Generous line height, comfortable measure, and warm sepia backgrounds reduce eye strain during long reading sessions on mobile displays."
                        )
                    )
                    put(
                        JSONObject().put("type", "quote").put(
                            "text",
                            "Clarity is the quiet removal of everything that competes with the sentence in front of you."
                        )
                    )
                    put(
                        JSONObject().put("type", "list").put("ordered", false).put(
                            "items",
                            JSONArray().put("Light, Sepia, and Dark themes").put("Sans-serif, Serif, and Monospace fonts")
                        )
                    )
                }
            )
        }

        val parsed = GeckoReaderBridge.parseArticleJson(payload)

        assertNotNull(parsed)
        parsed!!
        assertEquals("Designing Calm Reading Experiences", parsed.title)
        assertEquals("Veyra Journal", parsed.siteName)
        assertEquals("Maya Lin", parsed.byline)
        assertEquals(2, parsed.estimatedReadMinutes)
        assertEquals(4, parsed.blocks.size)
        assertTrue(parsed.blocks[0] is ArticleBlock.Heading)
        assertTrue(parsed.blocks[1] is ArticleBlock.Paragraph)
        assertTrue(parsed.blocks[2] is ArticleBlock.Quote)
        assertTrue(parsed.blocks[3] is ArticleBlock.ListBlock)
    }

    @Test
    fun chromeReadingModeView_rendersArticleAndHandlesExitAndUnavailableStates() {
        val sampleArticle = ExtractedArticle(
            url = "https://journal.example/calm-reading",
            siteName = "journal.example",
            title = "Designing Calm Reading Experiences",
            byline = "Maya Lin",
            publishedDate = "2026-05-01",
            wordCount = 620,
            blocks = listOf(
                ArticleBlock.Heading(level = 2, text = "Typography First"),
                ArticleBlock.Paragraph("Generous line height and balanced margins make long articles effortless to read."),
                ArticleBlock.Quote("Clarity removes everything competing with the words.")
            )
        )

        var currentState by mutableStateOf<ReadingModeUiState>(
            ReadingModeUiState.Ready(tabId = "tab-1", article = sampleArticle)
        )
        var exitClicks = 0
        var retryClicks = 0
        var sharedUrl: String? = null

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                ChromeReadingModeView(
                    state = currentState,
                    appearance = ReadingModeAppearance(
                        theme = ReadingModeTheme.SEPIA,
                        fontFamily = ReadingModeFontFamily.SERIF,
                        fontSizePercent = 120,
                        lineSpacing = ReadingModeLineSpacing.RELAXED
                    ),
                    onExitReadingMode = { exitClicks++ },
                    onRetryExtraction = { retryClicks++ },
                    onShareArticle = { _, url -> sharedUrl = url },
                    onSelectTheme = {},
                    onSelectFontFamily = {},
                    onFontSizePercentChange = {},
                    onSelectLineSpacing = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chrome_reading_mode_view")
            .assertIsDisplayed()
            .assertContentDescriptionContains("Sepia theme", substring = true)
            .assertContentDescriptionContains("Serif", substring = true)
            .assertContentDescriptionContains("120%", substring = true)
        composeRule.onNodeWithText("Designing Calm Reading Experiences").assertIsDisplayed()
        composeRule.onNodeWithText("Simplified view • 3 min read").assertIsDisplayed()
        composeRule.onNodeWithText("Typography First").assertIsDisplayed()

        composeRule.onNodeWithTag("reading_mode_share_button").performClick()
        assertEquals("https://journal.example/calm-reading", sharedUrl)

        composeRule.onNodeWithTag("reading_mode_close_button").performClick()
        assertEquals(1, exitClicks)

        // Transition to Unavailable state and verify Retry + View Original actions
        currentState = ReadingModeUiState.Unavailable(
            tabId = "tab-1",
            url = "https://app.example/dashboard",
            pageTitle = "Dashboard",
            reason = "Simplified view isn't available for this page."
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reading_mode_unavailable").assertIsDisplayed()
        composeRule.onNodeWithTag("reading_mode_retry_button").performClick()
        assertEquals(1, retryClicks)
        composeRule.onNodeWithTag("reading_mode_fallback_original_button").performClick()
        assertEquals(2, exitClicks)
    }

    @Test
    fun appearanceSheetContent_updatesThemeFontSizeAndLineSpacing() {
        var appearance by mutableStateOf(ReadingModeAppearance())

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                ReadingModeAppearanceContent(
                    appearance = appearance,
                    primaryText = appearance.theme.primaryTextColor,
                    secondaryText = appearance.theme.secondaryTextColor,
                    accent = appearance.theme.accentColor,
                    chipUnselectedBg = appearance.theme.surfaceColor,
                    onSelectTheme = { appearance = appearance.copy(theme = it) },
                    onSelectFontFamily = { appearance = appearance.copy(fontFamily = it) },
                    onFontSizePercentChange = { appearance = appearance.copy(fontSizePercent = it) },
                    onSelectLineSpacing = { appearance = appearance.copy(lineSpacing = it) },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Switch theme to Sepia then Dark
        composeRule.onNodeWithTag("reading_theme_sepia").performClick()
        assertEquals(ReadingModeTheme.SEPIA, appearance.theme)
        composeRule.onNodeWithTag("reading_theme_dark").performClick()
        assertEquals(ReadingModeTheme.DARK, appearance.theme)

        // Switch font family to Serif then Monospace
        composeRule.onNodeWithTag("reading_font_serif").performClick()
        assertEquals(ReadingModeFontFamily.SERIF, appearance.fontFamily)
        composeRule.onNodeWithTag("reading_font_monospace").performClick()
        assertEquals(ReadingModeFontFamily.MONOSPACE, appearance.fontFamily)

        // Increase and decrease text size
        composeRule.onNodeWithTag("reading_font_size_increase").performClick()
        assertEquals(110, appearance.fontSizePercent)
        composeRule.onNodeWithTag("reading_font_size_decrease").performClick()
        composeRule.onNodeWithTag("reading_font_size_decrease").performClick()
        assertEquals(90, appearance.fontSizePercent)

        // Switch line spacing to Relaxed then Compact
        composeRule.onNodeWithTag("reading_spacing_relaxed").performClick()
        assertEquals(ReadingModeLineSpacing.RELAXED, appearance.lineSpacing)
        composeRule.onNodeWithTag("reading_spacing_compact").performClick()
        assertEquals(ReadingModeLineSpacing.COMPACT, appearance.lineSpacing)
    }

    @Test
    fun omniboxAndOverflowMenu_triggerReadingModeCleanly() {
        var omniboxToggled = 0
        var menuToggled = 0

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraAddressBar(
                    url = "https://journal.example/calm-reading",
                    title = "Calm Reading",
                    isSecure = true,
                    isLoading = false,
                    isPrivate = false,
                    onAddressClick = {},
                    onAddressLongPress = {},
                    onSiteInfoClick = {},
                    onReloadOrStop = {},
                    showReadingModeAction = true,
                    isReadingModeActive = false,
                    onToggleReadingMode = { omniboxToggled++ }
                )
                ChromeOverflowMenu(
                    expanded = true,
                    onDismiss = {},
                    canGoForward = false,
                    isBookmarked = false,
                    isLoading = false,
                    isDesktopMode = false,
                    isOnWebPage = true,
                    onGoForward = {},
                    onToggleBookmark = {},
                    onDownloadPage = {},
                    onOpenPageInfo = {},
                    onReloadOrStop = {},
                    onNewTab = {},
                    onNewIncognitoTab = {},
                    onOpenHistory = {},
                    onOpenDownloads = {},
                    onOpenBookmarks = {},
                    onOpenRecentTabs = {},
                    onShare = {},
                    onFindInPage = {},
                    onToggleDesktopSite = {},
                    onOpenSettings = {},
                    isReadingModeActive = false,
                    onToggleReadingMode = { menuToggled++ }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("browser_reading_mode_button").assertIsDisplayed().performClick()
        assertEquals(1, omniboxToggled)

        composeRule.onNodeWithTag("chrome_menu_reading_mode").assertIsDisplayed().performClick()
        assertEquals(1, menuToggled)
    }
}
