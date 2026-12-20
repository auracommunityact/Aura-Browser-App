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
}
