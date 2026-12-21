package com.example

import com.example.veyrasearch.data.HttpVeyraSearchApiClient
import com.example.veyrasearch.data.WebmasterBackendClient
import com.example.veyrasearch.data.WebmasterBackendResult
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VeyraSearchPipelineTest {

    @Test
    fun httpSearchClient_parsesLiveSuggestionsAndIndexStats() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"query":"vey","suggestions":["VEYRA Independent Search","VEYRA Webmaster Guide"]}""")
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"indexedPagesCount":4,"queuedCrawlJobs":2,"crawlingJobsCount":1,"failedJobsCount":1,"blockedJobsCount":3,"noindexJobsCount":0,"discoveredJobsCount":11,"sitemapsCount":2,"status":"operational"}"""
                    )
            )

            val client = HttpVeyraSearchApiClient(
                baseUrl = server.url("/").toString(),
                allowLocalhostForTesting = true
            )

            val suggestions = client.suggest("vey")
            assertEquals(listOf("VEYRA Independent Search", "VEYRA Webmaster Guide"), suggestions)

            val stats = client.fetchIndexStats()
            assertNotNull(stats)
            assertEquals(4, stats!!.indexedPagesCount)
            assertEquals(2, stats.queuedCrawlJobs)
            assertEquals(1, stats.crawlingJobsCount)
            assertEquals(1, stats.failedJobsCount)
            assertEquals(3, stats.blockedJobsCount)
            assertEquals(11, stats.discoveredJobsCount)
            assertEquals(2, stats.sitemapsCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun webmasterBackendClient_parsesRunCrawlRetryFailedAndWebsiteStats() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"ok":true,"websiteId":"site_1","processed":3,"indexed":2,"failed":0,"retrying":1,"blockedRobots":0,"noindex":0,"deferred":0}""")
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"ok":true,"websiteId":"site_1","requeuedCount":2}""")
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"websiteId":"site_1","discoveredUrlsCount":5,"pendingJobsCount":1,"crawlingJobsCount":0,"indexedPagesCount":2,"failedJobsCount":1,"blockedJobsCount":1,"noindexJobsCount":0,"sitemapsCount":1,"lastCrawledAt":"2026-12-20T10:00:00Z","sitemapDiscoveryStatus":"DISCOVERED"}""")
            )

            val client = WebmasterBackendClient(
                baseUrl = server.url("/").toString(),
                allowLocalhostForTesting = true
            )

            val runRes = client.runCrawl("tok", "site_1", maxJobs = 5)
            assertTrue(runRes is WebmasterBackendResult.Success)
            assertEquals(2, (runRes as WebmasterBackendResult.Success).data.indexed)

            val retryRes = client.retryFailedJobs("tok", "site_1")
            assertTrue(retryRes is WebmasterBackendResult.Success)
            assertEquals(2, (retryRes as WebmasterBackendResult.Success).data.requeuedCount)

            val statsRes = client.getWebsiteStats("tok", "site_1")
            assertTrue(statsRes is WebmasterBackendResult.Success)
            val stats = (statsRes as WebmasterBackendResult.Success).data
            assertEquals(5, stats.discoveredUrlsCount)
            assertEquals(2, stats.indexedPagesCount)
            assertEquals(1, stats.failedJobsCount)
            assertEquals(1, stats.blockedJobsCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun httpSearchClient_parsesMetadataDeduplicatesUrlsAndHandlesErrors() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "query": "privacy",
                          "totalResults": 2,
                          "page": 1,
                          "totalPages": 1,
                          "hasNextPage": false,
                          "results": [
                            {
                              "id": "pg_1",
                              "title": "Privacy & Security Architecture – VEYRA Browser",
                              "url": "$base/privacy/",
                              "canonicalUrl": "$base/privacy",
                              "domain": "veyra.auracommunityact.me",
                              "description": "Read VEYRA Browser privacy principles.",
                              "snippet": "...strict privacy defaults and passkey security...",
                              "score": 196,
                              "lastCrawledAt": "2026-12-20T15:00:00.736Z"
                            },
                            {
                              "id": "pg_1_dup",
                              "title": "Duplicate Privacy Entry",
                              "url": "$base/privacy",
                              "canonicalUrl": "$base/privacy/",
                              "domain": "veyra.auracommunityact.me",
                              "description": "Duplicate should be filtered out.",
                              "snippet": "Duplicate should be filtered out.",
                              "score": 120,
                              "lastCrawledAt": "2026-12-20T14:55:00.000Z"
                            }
                          ]
                        }
                        """.trimIndent()
                    )
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(500)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"error":"Search index query failed."}""")
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("not-json")
            )

            val client = HttpVeyraSearchApiClient(
                baseUrl = server.url("/").toString(),
                allowLocalhostForTesting = true
            )

            val successRes = client.search(
                query = "privacy",
                category = com.example.veyrasearch.model.VeyraSearchCategory.WEB,
                filters = com.example.veyrasearch.model.VeyraSearchFilters(),
                page = 1
            )
            val req = server.takeRequest()
            assertEquals("10", req.requestUrl?.queryParameter("limit"))
            assertEquals("no-cache", req.getHeader("Cache-Control"))
            assertTrue(successRes is com.example.veyrasearch.data.VeyraSearchApiResponse.Success)
            val ok = successRes as com.example.veyrasearch.data.VeyraSearchApiResponse.Success
            assertEquals(1, ok.webResults.size)
            assertEquals(2, ok.totalResults)
            val first = ok.webResults.first()
            assertEquals("Privacy & Security Architecture – VEYRA Browser", first.title)
            assertEquals("Read VEYRA Browser privacy principles.", first.description)
            assertEquals("...strict privacy defaults and passkey security...", first.snippet)
            assertEquals("2026-12-20T15:00:00.736Z", first.lastCrawledAt)
            assertEquals(196, first.score)

            val errRes = client.search(
                query = "privacy",
                category = com.example.veyrasearch.model.VeyraSearchCategory.WEB,
                filters = com.example.veyrasearch.model.VeyraSearchFilters(),
                page = 1
            )
            assertTrue(errRes is com.example.veyrasearch.data.VeyraSearchApiResponse.Error)
            assertEquals(
                "Search index query failed.",
                (errRes as com.example.veyrasearch.data.VeyraSearchApiResponse.Error).message
            )

            val badJsonRes = client.search(
                query = "privacy",
                category = com.example.veyrasearch.model.VeyraSearchCategory.WEB,
                filters = com.example.veyrasearch.model.VeyraSearchFilters(),
                page = 1
            )
            assertTrue(badJsonRes is com.example.veyrasearch.data.VeyraSearchApiResponse.Error)
        } finally {
            server.shutdown()
        }
    }
}
