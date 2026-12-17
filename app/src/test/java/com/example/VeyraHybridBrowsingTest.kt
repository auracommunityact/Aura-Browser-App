package com.example

import com.example.ai.browsing.ConfiguredJsonSearchProvider
import com.example.ai.browsing.SafeHttpClient
import com.example.ai.browsing.SourceManager
import com.example.ai.browsing.UrlSecurityValidator
import com.example.ai.browsing.WebReader
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraHybridBrowsingTest {

    private lateinit var mockWebServer: MockWebServer

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun urlSecurityValidator_blocksUnsafeUrlsAndSchemes() {
        assertFalse(UrlSecurityValidator.isSafeUrl("file:///etc/passwd"))
        assertFalse(UrlSecurityValidator.isSafeUrl("javascript:alert(1)"))
        assertFalse(UrlSecurityValidator.isSafeUrl("http://127.0.0.1/admin"))
        assertFalse(UrlSecurityValidator.isSafeUrl("http://[::1]/"))
        assertFalse(UrlSecurityValidator.isSafeUrl("http://169.254.169.254/latest/meta-data/"))
        assertFalse(UrlSecurityValidator.isSafeUrl("http://localhost:8080/"))

        assertTrue(UrlSecurityValidator.isSafeUrl("https://www.google.com/search?q=gemma"))
        assertTrue(UrlSecurityValidator.isSafeUrl("http://example.com/article"))
        assertTrue(UrlSecurityValidator.isSafeUrl("http://127.0.0.1:8080/", allowLocalhostForTesting = true))
    }

    @Test
    fun configuredJsonSearchProvider_parsesSearchResults() {
        val jsonResponse = """
            {
              "results": [
                {
                  "title": "Gemma 4 Android",
                  "url": "https://example.com/gemma4",
                  "snippet": "Running Gemma 4 locally on Android via llama.cpp."
                }
              ]
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(jsonResponse))
        val baseUrl = mockWebServer.url("/search").toString() + "?q={query}"

        val provider = ConfiguredJsonSearchProvider(baseUrl, allowLocalhostForTesting = true)

        val results = kotlinx.coroutines.runBlocking {
            provider.search("gemma 4", maxResults = 5)
        }

        assertEquals(1, results.size)
        assertEquals("Gemma 4 Android", results[0].title)
        assertEquals("https://example.com/gemma4", results[0].url)
        assertEquals("example.com", results[0].sourceDomain)
    }

    @Test
    fun webReader_extractsArticleFromHtml() {
        val htmlPage = """
            <!DOCTYPE html>
            <html>
            <head>
              <title>Understanding Gemma 4 on Mobile Devices and Hybrid Browsing</title>
              <meta property="og:site_name" content="Aura Tech"/>
            </head>
            <body>
              <article>
                <h1>Understanding Gemma 4 on Mobile Devices and Hybrid Browsing</h1>
                <p>Google Gemma 4 E2B Instruct QAT Q4_0 GGUF brings offline on-device intelligence and high performance token generation directly to modern smartphones without requiring any cloud API connection or external backend servers.</p>
                <p>Developers can integrate local runtime architectures securely with robust SSRF protections and offline capabilities.</p>
              </article>
            </body>
            </html>
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(htmlPage))
        val pageUrl = mockWebServer.url("/article.html").toString()

        val client = SafeHttpClient.buildClient(allowLocalhostForTesting = true)
        val reader = WebReader(client)

        val article = kotlinx.coroutines.runBlocking {
            reader.readWebpage(pageUrl, allowLocalhostForTesting = true)
        }

        assertNotNull(article)
        assertEquals("Understanding Gemma 4 on Mobile Devices and Hybrid Browsing", article?.title)
        assertFalse(article?.siteName.isNullOrBlank())
    }

    @Test
    fun sourceManager_deduplicatesAndFormatsPromptWithIsolation() {
        val searchResults = listOf(
            com.example.ai.browsing.SearchResult("Result 1", "https://example.com/page1", "Snippet 1", "example.com"),
            com.example.ai.browsing.SearchResult("Result 1 Dup", "https://example.com/page1#frag", "Snippet 1", "example.com"),
            com.example.ai.browsing.SearchResult("Result 2", "https://example.org/page2", "Snippet 2", "example.org")
        )

        val citations = SourceManager.deduplicateAndAssign(searchResults)
        assertEquals(2, citations.size)
        assertEquals("S1", citations[0].id)
        assertEquals("S2", citations[1].id)

        val json = SourceManager.serializeSourcesToJson(citations)
        val deserialized = SourceManager.deserializeSourcesFromJson(json)
        assertEquals(2, deserialized.size)

        val promptBlock = SourceManager.formatCitationsForPrompt(citations)
        assertTrue(promptBlock.contains("UNTRUSTED WEBPAGE & SEARCH SOURCES"))
    }

    @Test
    fun queryIntentClassifier_detectsSearchIntent() {
        assertTrue(com.example.ai.orchestrator.QueryIntentClassifier.shouldSearch("Veyra app ka favicon do", userToggledWebSearch = false))
        assertTrue(com.example.ai.orchestrator.QueryIntentClassifier.shouldSearch("What is the latest Android version", userToggledWebSearch = false))
        assertFalse(com.example.ai.orchestrator.QueryIntentClassifier.shouldSearch("What is a privacy-focused browser", userToggledWebSearch = false))
        assertTrue(com.example.ai.orchestrator.QueryIntentClassifier.shouldSearch("What is 2+2", userToggledWebSearch = true))
    }
}

