package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.adblock.BlockCategory
import com.example.adblock.BlockDecision
import com.example.adblock.DnsProviderPreset
import com.example.adblock.DnsValidationResult
import com.example.adblock.DohClient
import com.example.adblock.DohQueryResult
import com.example.adblock.DomainBlocklistEngine
import com.example.adblock.PrivateDnsConfig
import com.example.adblock.PrivateDnsMode
import com.example.adblock.PrivateDnsValidator
import com.example.adblock.VeyraPrivateDnsController
import com.example.adblock.WhitelistEntry
import com.example.settings.BrowserPreferencesRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VeyraPrivateDnsAdBlockerTest {

    @Test
    fun `validator accepts valid DoH hostnames and HTTPS endpoints and normalizes properly`() {
        val fromHost = PrivateDnsValidator.validateProviderInput("dns.adguard-dns.com")
        assertTrue(fromHost is DnsValidationResult.Valid)
        fromHost as DnsValidationResult.Valid
        assertEquals("dns.adguard-dns.com", fromHost.hostname)
        assertEquals("https://dns.adguard-dns.com/dns-query", fromHost.dohUrl)

        val fromFullUrl = PrivateDnsValidator.validateProviderInput("https://dns.nextdns.io/abc123")
        assertTrue(fromFullUrl is DnsValidationResult.Valid)
        fromFullUrl as DnsValidationResult.Valid
        assertEquals("dns.nextdns.io", fromFullUrl.hostname)
        assertEquals("https://dns.nextdns.io/abc123", fromFullUrl.dohUrl)

        // Sensitive path token is redacted in logging helper
        assertEquals("https://dns.nextdns.io/***", PrivateDnsValidator.redactEndpointForLogging(fromFullUrl.dohUrl))
    }

    @Test
    fun `validator rejects insecure schemes credentials loopback and private IP targets`() {
        val rejectedInputs = listOf(
            "",
            "http://dns.adguard-dns.com/dns-query",
            "file:///etc/hosts",
            "https://user:pass@dns.adguard-dns.com/dns-query",
            "localhost",
            "127.0.0.1",
            "169.254.169.254",
            "10.0.0.1",
            "192.168.1.1",
            "[::1]",
            "dns.adguard-dns.com:8080",
            "bad host name"
        )
        rejectedInputs.forEach { bad ->
            val res = PrivateDnsValidator.validateProviderInput(bad)
            assertTrue("Expected '$bad' to be rejected", res is DnsValidationResult.Invalid)
        }
    }

    @Test
    fun `doh client encodes valid RFC 1035 wire query and detects sinkhole and SERVFAIL responses`() {
        val query = DohClient.buildDnsWireQuery("example.com")
        assertTrue(query.size >= 29)
        // Header QDCOUNT == 1
        assertEquals(0, query[4].toInt())
        assertEquals(1, query[5].toInt())

        // Simulated NOERROR response with 1 A-record answer pointing to 0.0.0.0 (DNS ad-block sinkhole)
        val sinkholeResponse = byteArrayOf(
            0x00, 0x00, // ID
            0x81.toByte(), 0x80.toByte(), // QR=1, RD=1, RA=1, RCODE=0
            0x00, 0x01, // QDCOUNT=1
            0x00, 0x01, // ANCOUNT=1
            0x00, 0x00, // NSCOUNT=0
            0x00, 0x00, // ARCOUNT=0
            // Question: ads.test
            0x03, 'a'.code.toByte(), 'd'.code.toByte(), 's'.code.toByte(),
            0x04, 't'.code.toByte(), 'e'.code.toByte(), 's'.code.toByte(), 't'.code.toByte(),
            0x00,
            0x00, 0x01, // QTYPE=A
            0x00, 0x01, // QCLASS=IN
            // Answer: pointer 0xC00C, TYPE=A, CLASS=IN, TTL=60, RDLENGTH=4, RDATA=0.0.0.0
            0xC0.toByte(), 0x0C,
            0x00, 0x01,
            0x00, 0x01,
            0x00, 0x00, 0x00, 0x3C,
            0x00, 0x04,
            0x00, 0x00, 0x00, 0x00
        )
        val parsedSinkhole = DohClient.parseDnsWireResponse(sinkholeResponse, latencyMs = 18L)
        assertTrue(parsedSinkhole is DohQueryResult.Success)
        parsedSinkhole as DohQueryResult.Success
        assertEquals(0, parsedSinkhole.rcode)
        assertEquals(1, parsedSinkhole.answersCount)
        assertTrue(parsedSinkhole.isSinkholed)
        assertEquals(18L, parsedSinkhole.latencyMs)

        // Simulated SERVFAIL response (RCODE = 2)
        val servfailResponse = byteArrayOf(
            0x00, 0x00,
            0x81.toByte(), 0x82.toByte(),
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
        )
        val parsedFail = DohClient.parseDnsWireResponse(servfailResponse, latencyMs = 25L)
        assertTrue(parsedFail is DohQueryResult.Failure)
    }

    @Test
    fun `blocklist engine loads bundled asset and blocks ads trackers analytics malware and phishing safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = DomainBlocklistEngine(context)
        val metadata = engine.getMetadata()
        assertTrue("Expected bundled blocklist to load >100 real rules", metadata.totalRules > 100)
        assertTrue(metadata.adsCount > 50)
        assertTrue(metadata.trackersCount > 20)
        assertTrue(metadata.analyticsCount > 10)
        assertTrue(metadata.maliciousCount > 10)
        assertTrue(metadata.phishingCount > 10)

        val activeConfig = PrivateDnsConfig(mode = PrivateDnsMode.AUTOMATIC)

        val adDecision = engine.evaluateRequest(
            requestUrl = "https://googleads.g.doubleclick.net/pagead/ads?id=1",
            pageUrl = "https://news.example.org/article",
            config = activeConfig,
            allowlist = emptyList(),
            isMainFrame = false
        )
        assertTrue(adDecision is BlockDecision.Block)
        assertEquals(BlockCategory.ADS, (adDecision as BlockDecision.Block).category)

        val trackerDecision = engine.evaluateRequest(
            requestUrl = "https://pixel.quantserve.com/pixel.gif",
            pageUrl = "https://news.example.org/article",
            config = activeConfig,
            allowlist = emptyList(),
            isMainFrame = false
        )
        assertTrue(trackerDecision is BlockDecision.Block)
        assertEquals(BlockCategory.TRACKERS, (trackerDecision as BlockDecision.Block).category)

        val analyticsDecision = engine.evaluateRequest(
            requestUrl = "https://www.google-analytics.com/g/collect",
            pageUrl = "https://news.example.org/article",
            config = activeConfig,
            allowlist = emptyList(),
            isMainFrame = false
        )
        assertTrue(analyticsDecision is BlockDecision.Block)
        assertEquals(BlockCategory.ANALYTICS, (analyticsDecision as BlockDecision.Block).category)

        val malwareDecision = engine.evaluateRequest(
            requestUrl = "https://coinhive.com/lib/coinhive.min.js",
            pageUrl = "https://news.example.org/article",
            config = activeConfig,
            allowlist = emptyList(),
            isMainFrame = true
        )
        assertTrue(malwareDecision is BlockDecision.Block)
        assertEquals(BlockCategory.MALICIOUS, (malwareDecision as BlockDecision.Block).category)

        val phishingDecision = engine.evaluateRequest(
            requestUrl = "https://phishing.testing.google.test/login",
            pageUrl = "https://news.example.org/article",
            config = activeConfig,
            allowlist = emptyList(),
            isMainFrame = true
        )
        assertTrue(phishingDecision is BlockDecision.Block)
        assertEquals(BlockCategory.PHISHING, (phishingDecision as BlockDecision.Block).category)

        // Normal websites and Google Auth / Passkeys must never be blocked
        assertEquals(
            BlockDecision.Allow,
            engine.evaluateRequest(
                requestUrl = "https://www.wikipedia.org/wiki/DNS_over_HTTPS",
                pageUrl = "https://www.wikipedia.org/",
                config = activeConfig,
                allowlist = emptyList(),
                isMainFrame = true
            )
        )
        assertEquals(
            BlockDecision.Allow,
            engine.evaluateRequest(
                requestUrl = "https://accounts.google.com/v3/signin",
                pageUrl = "https://github.com/login",
                config = activeConfig,
                allowlist = emptyList(),
                isMainFrame = false
            )
        )
    }

    @Test
    fun `allowlist and temporary pauses bypass blocking while active and auto-restore after expiry`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = DomainBlocklistEngine(context)
        val config = PrivateDnsConfig(mode = PrivateDnsMode.AUTOMATIC)
        val now = 1_700_000_000_000L

        // Permanent allowlist on page domain disables blocking on that site
        val permList = listOf(WhitelistEntry(domain = "example.org", addedAt = now, expiresAt = null))
        assertEquals(
            BlockDecision.Allow,
            engine.evaluateRequest(
                requestUrl = "https://googleads.g.doubleclick.net/ad.js",
                pageUrl = "https://news.example.org/story",
                config = config,
                allowlist = permList,
                isMainFrame = false,
                nowMs = now
            )
        )

        // Temporary pause active before expiry
        val tempList = listOf(WhitelistEntry(domain = "example.org", addedAt = now, expiresAt = now + 60_000L))
        assertEquals(
            BlockDecision.Allow,
            engine.evaluateRequest(
                requestUrl = "https://googleads.g.doubleclick.net/ad.js",
                pageUrl = "https://www.example.org/story",
                config = config,
                allowlist = tempList,
                isMainFrame = false,
                nowMs = now + 30_000L
            )
        )

        // Once expired, protection automatically resumes!
        val afterExpiry = engine.evaluateRequest(
            requestUrl = "https://googleads.g.doubleclick.net/ad.js",
            pageUrl = "https://www.example.org/story",
            config = config,
            allowlist = tempList,
            isMainFrame = false,
            nowMs = now + 120_000L
        )
        assertTrue(afterExpiry is BlockDecision.Block)
    }

    @Test
    fun `web extension sync payload contains active config allowlist and categorized blocklists`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = DomainBlocklistEngine(context)
        val now = 1_700_000_000_000L
        val payload = engine.buildWebExtensionSyncPayload(
            config = PrivateDnsConfig(mode = PrivateDnsMode.CUSTOM, selectedPreset = DnsProviderPreset.MULLVAD_ADBLOCK),
            allowlist = listOf(
                WhitelistEntry("trusted.org", addedAt = now, expiresAt = null),
                WhitelistEntry("expired.org", addedAt = now - 10_000L, expiresAt = now - 1_000L)
            ),
            includeRules = true,
            nowMs = now
        )
        assertEquals("full_sync", payload.getString("type"))
        assertTrue(payload.getBoolean("enabled"))
        assertEquals(1, payload.getJSONArray("allowlist").length())
        assertEquals("trusted.org", payload.getJSONArray("allowlist").getJSONObject(0).getString("domain"))
        assertTrue(payload.getJSONArray("ads").length() > 50)
        assertTrue(payload.getJSONArray("malicious").length() > 10)
    }

    @Test
    fun `controller starts with zero real stats and updates only on genuine blocked requests`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testScope = TestScope(StandardTestDispatcher(testScheduler))
        val repo = BrowserPreferencesRepository(context)
        val controller = VeyraPrivateDnsController(
            appContext = context,
            settingsRepo = repo,
            scope = testScope
        )

        // Zero fabricated stats on startup
        val initialStats = controller.uiState.value.stats
        assertEquals(0L, initialStats.adsBlocked)
        assertEquals(0L, initialStats.trackersBlocked)
        assertEquals(0L, initialStats.maliciousBlocked)
        assertEquals(0L, initialStats.totalBlocked)

        // Real blocked events increment exact categories and deduplicate burst duplicates
        controller.recordBlockedRequest("doubleclick.net", BlockCategory.ADS, "webext")
        controller.recordBlockedRequest("doubleclick.net", BlockCategory.ADS, "gecko_cb") // duplicate within dedupe window
        controller.recordBlockedRequest("hotjar.com", BlockCategory.TRACKERS, "webext")
        controller.recordBlockedRequest("coinhive.com", BlockCategory.MALICIOUS, "nav")

        val afterBlocks = controller.uiState.value.stats
        assertEquals(1L, afterBlocks.adsBlocked)
        assertEquals(1L, afterBlocks.trackersBlocked)
        assertEquals(1L, afterBlocks.maliciousBlocked)
        assertEquals(3L, afterBlocks.totalBlocked)
        assertEquals("coinhive.com", afterBlocks.lastBlockedDomain)

        // Mode Off disables active filtering without resetting stats
        controller.setMode(PrivateDnsMode.OFF)
        assertFalse(controller.uiState.value.config.isProtectionActive)
        assertEquals(
            BlockDecision.Allow,
            controller.evaluateNavigationRequest("https://coinhive.com/miner", "https://example.com")
        )

        // Whitelist add, temporary pause, and restore
        assertTrue(controller.addWhitelistDomain("https://www.Wikipedia.org/wiki/Main_Page"))
        assertNotNull(controller.getWhitelistEntryForUrl("https://en.wikipedia.org/wiki/Android"))
        controller.removeWhitelistDomain("wikipedia.org")
        assertTrue(controller.uiState.value.whitelist.isEmpty())

        assertTrue(controller.temporarilyPauseForSite("https://news.ycombinator.com", durationMinutes = 15))
        assertTrue(controller.uiState.value.whitelist.first().isTemporary)
        controller.restoreAllTemporaryPauses()
        assertTrue(controller.uiState.value.whitelist.isEmpty())

        controller.resetStatistics()
        assertEquals(0L, controller.uiState.value.stats.totalBlocked)

        testScope.advanceUntilIdle()
        controller.cleanup()
    }
}
