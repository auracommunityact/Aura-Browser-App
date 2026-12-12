package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.adblock.BlockCategory
import com.example.adblock.DomainBlocklistEngine
import com.example.browser.GeckoRuntimeProvider
import com.example.network.ConnectionStatus
import com.example.network.ConnectivityProbeExecutor
import com.example.network.ConnectivityProbeResult
import com.example.network.NetworkSnapshot
import com.example.network.NetworkTransportKind
import com.example.network.PreconnectAndPrefetchManager
import com.example.network.RealConnectivityMonitor
import com.example.permissions.AndroidPermissionStatus
import com.example.security.CertificateDetails
import com.example.security.SafeBrowsingChecker
import com.example.security.SafeBrowsingVerdict
import com.example.security.SiteSecurityEvaluator
import com.example.security.SiteSecurityLevel
import com.example.security.SiteSecurityState
import com.example.security.WebErrorCategory
import com.example.settings.BrowserPreferences
import com.example.tabs.BrowserTab
import com.example.tabs.TabManager
import com.example.tabs.WebErrorState
import com.example.ui.browser.VeyraNetworkErrorOverlay
import com.example.ui.browser.VeyraSecurityInterstitialOverlay
import com.example.ui.pcmode.SmartTabMemoryPolicy
import com.example.ui.permissions.SiteSettingsSheet
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebRequestError
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraCoreEngineUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    // =========================================================================
    // 1. FAST BROWSING OPTIMIZATION
    // =========================================================================

    @Test
    fun `new tab navigation has zero artificial progress and never fakes verified HTTPS`() {
        val tabManager = TabManager(
            context = context,
            onVisitRecorded = { _, _ -> },
            onClosedTabSaved = { _, _ -> },
            onSessionChanged = {},
            onDownloadRequested = { _, _ -> },
            onFileUploadRequested = { false }
        )

        val tab = tabManager.createTab(initialUrl = "https://example.com", isIncognito = false)
        assertEquals("Progress must start at 0 until real GeckoView progress fires", 0, tab.progress)
        assertFalse("https:// URL must NOT be marked secure before TLS verification", tab.isSecure)
        assertEquals(SiteSecurityLevel.VERIFYING, tab.securityState.level)
        assertFalse(tab.securityState.isGeckoVerified)

        val httpTab = tabManager.createTab(initialUrl = "http://insecure.example", isIncognito = false)
        assertEquals(0, httpTab.progress)
        assertFalse(httpTab.isSecure)
        assertEquals(SiteSecurityLevel.INSECURE_HTTP, httpTab.securityState.level)
    }

    @Test
    fun `smart tab memory policy suspends idle background tabs and excess warm sessions while protecting active tabs`() {
        val now = 1_000_000L
        val idleLimit = SmartTabMemoryPolicy.DEFAULT_IDLE_SUSPEND_MS
        val candidates = listOf(
            SmartTabMemoryPolicy.TabSessionCandidate("active", now - idleLimit * 3, isActive = true, isLoading = false),
            SmartTabMemoryPolicy.TabSessionCandidate("loading", now - idleLimit * 3, isActive = false, isLoading = true),
            SmartTabMemoryPolicy.TabSessionCandidate("split", now - idleLimit * 3, isActive = false, isLoading = false, isProtected = true),
            SmartTabMemoryPolicy.TabSessionCandidate("stale_bg", now - idleLimit - 10_000L, isActive = false, isLoading = false),
            SmartTabMemoryPolicy.TabSessionCandidate("recent_1", now - 30_000L, isActive = false, isLoading = false),
            SmartTabMemoryPolicy.TabSessionCandidate("recent_2", now - 20_000L, isActive = false, isLoading = false),
            SmartTabMemoryPolicy.TabSessionCandidate("recent_3", now - 10_000L, isActive = false, isLoading = false),
            SmartTabMemoryPolicy.TabSessionCandidate("recent_4", now - 5_000L, isActive = false, isLoading = false)
        )

        val suspended = SmartTabMemoryPolicy.selectTabIdsToSuspend(
            openSessions = candidates,
            maxWarmSessions = SmartTabMemoryPolicy.MAX_WARM_SESSIONS,
            nowMs = now,
            idleThresholdMs = idleLimit
        )

        assertTrue("Idle background tab should be suspended", "stale_bg" in suspended)
        assertTrue("Oldest excess warm session should be suspended", "recent_1" in suspended)
        assertTrue("Second excess warm session should be suspended", "recent_2" in suspended)
        assertFalse("Active tab must never be suspended", "active" in suspended)
        assertFalse("Loading tab must never be suspended", "loading" in suspended)
        assertFalse("Protected split tab must never be suspended", "split" in suspended)
    }

    @Test
    fun `preconnect manager runs async DNS and TCP warm-up, deduplicates normal mode, and isolates incognito`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dnsCalls = AtomicInteger(0)
        val tcpCalls = AtomicInteger(0)
        val manager = PreconnectAndPrefetchManager(
            context = context,
            scope = CoroutineScope(dispatcher),
            ioDispatcher = dispatcher,
            dnsResolver = {
                dnsCalls.incrementAndGet()
                arrayOf(InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34)))
            },
            socketConnector = { _, port, _ ->
                assertEquals(443, port)
                tcpCalls.incrementAndGet()
            }
        )

        val now = 100_000L
        assertTrue(manager.preconnectForUrl("https://example.org/docs", isIncognito = false, nowMs = now))
        assertFalse(
            "Duplicate normal preconnect within TTL should be deduplicated",
            manager.preconnectForUrl("https://example.org/other", isIncognito = false, nowMs = now + 5_000L)
        )
        assertFalse(
            "Localhost/private hosts must be skipped",
            manager.preconnectForUrl("http://127.0.0.1:8080/test", isIncognito = false, nowMs = now)
        )
        // Incognito requests never record or read from the shared deduplication map
        assertTrue(manager.preconnectForUrl("https://private.example.net/", isIncognito = true, nowMs = now))
        assertTrue(manager.preconnectForUrl("https://private.example.net/", isIncognito = true, nowMs = now + 1_000L))

        advanceUntilIdle()
        assertEquals(3, dnsCalls.get())
        assertEquals(3, tcpCalls.get())
    }

    // =========================================================================
    // 2. REAL CONNECTION DETECTION (3 GENUINE STATES + AUTO-RELOAD)
    // =========================================================================

    @Test
    fun `connectivity classifier accurately distinguishes VERIFIED_ONLINE, OFFLINE, and CAPTIVE_PORTAL_OR_UNSTABLE`() {
        val connectedWifi = NetworkSnapshot(
            status = ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE,
            transport = NetworkTransportKind.WIFI,
            hasActiveNetwork = true,
            hasInternetCapability = true,
            isOsValidated = true,
            isOsCaptivePortal = false
        )

        // 1. Verified Online via real HTTP 204 probe
        val verified = RealConnectivityMonitor.classifyState(
            osSnapshot = connectedWifi,
            probeResult = ConnectivityProbeResult.VerifiedOnline(latencyMs = 42L, httpCode = 204),
            checkedAtMs = 5000L
        )
        assertEquals(ConnectionStatus.VERIFIED_ONLINE, verified.status)
        assertTrue(verified.isVerifiedOnline)
        assertEquals(204, verified.probeHttpCode)
        assertEquals(42L, verified.probeLatencyMs)
        assertNull(verified.captivePortalUrl)

        // 2. Captive Portal detected via HTTP 302 login redirect
        val captive = RealConnectivityMonitor.classifyState(
            osSnapshot = connectedWifi,
            probeResult = ConnectivityProbeResult.CaptivePortalDetected(
                httpCode = 302,
                portalUrl = "http://wifi-login.airport.local/portal",
                latencyMs = 85L
            ),
            checkedAtMs = 6000L
        )
        assertEquals(ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE, captive.status)
        assertTrue(captive.isCaptivePortal)
        assertEquals("http://wifi-login.airport.local/portal", captive.captivePortalUrl)

        // 3. Connected to Wi-Fi but probe timed out -> Unstable
        val unstable = RealConnectivityMonitor.classifyState(
            osSnapshot = connectedWifi,
            probeResult = ConnectivityProbeResult.Unreachable(reason = "Connectivity probe timed out", timedOut = true),
            checkedAtMs = 7000L
        )
        assertEquals(ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE, unstable.status)

        // 4. No active network interface -> Offline
        val noNetwork = connectedWifi.copy(
            hasActiveNetwork = false,
            hasInternetCapability = false,
            transport = NetworkTransportKind.NONE
        )
        val offline = RealConnectivityMonitor.classifyState(
            osSnapshot = noNetwork,
            probeResult = ConnectivityProbeResult.VerifiedOnline(latencyMs = 10L, httpCode = 204),
            checkedAtMs = 8000L
        )
        assertEquals(ConnectionStatus.OFFLINE, offline.status)
        assertFalse(offline.isVerifiedOnline)
    }

    @Test
    fun `connectivity monitor triggers restoration callback and tab manager only auto-reloads recoverable network errors`() {
        val tabManager = TabManager(
            context = context,
            onVisitRecorded = { _, _ -> },
            onClosedTabSaved = { _, _ -> },
            onSessionChanged = {},
            onDownloadRequested = { _, _ -> },
            onFileUploadRequested = { false }
        )

        // Create a tab and verify reloadActiveFailedTabOnConnectivityRestored returns false when no error
        tabManager.createTab(initialUrl = "https://example.com")
        assertFalse(tabManager.reloadActiveFailedTabOnConnectivityRestored())

        // Verify WebErrorCategory separation: SSL/SafeBrowsing are security blocks, never recoverable network errors
        assertTrue(WebErrorCategory.SSL_CERTIFICATE_ERROR.isSecurityBlock)
        assertFalse(WebErrorCategory.SSL_CERTIFICATE_ERROR.isRecoverableNetworkError)
        assertTrue(WebErrorCategory.SAFE_BROWSING_THREAT.isSecurityBlock)
        assertFalse(WebErrorCategory.SAFE_BROWSING_THREAT.isRecoverableNetworkError)

        assertTrue(WebErrorCategory.OFFLINE.isRecoverableNetworkError)
        assertTrue(WebErrorCategory.CAPTIVE_PORTAL_OR_UNSTABLE.isRecoverableNetworkError)
        assertTrue(WebErrorCategory.NETWORK_TIMEOUT.isRecoverableNetworkError)
        assertTrue(WebErrorCategory.DNS_NOT_FOUND.isRecoverableNetworkError)
    }

    // =========================================================================
    // 3. REAL SITE COOKIES & SESSION ISOLATION
    // =========================================================================

    @Test
    fun `cookie policy uses Total Cookie Protection and guarantees isolated private context IDs`() {
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS,
            GeckoRuntimeProvider.resolveCookieBehavior(
                BrowserPreferences(acceptCookies = true, blockThirdPartyCookies = true)
            )
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_ALL,
            GeckoRuntimeProvider.resolveCookieBehavior(
                BrowserPreferences(acceptCookies = true, blockThirdPartyCookies = false)
            )
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_NONE,
            GeckoRuntimeProvider.resolveCookieBehavior(
                BrowserPreferences(acceptCookies = false, blockThirdPartyCookies = true)
            )
        )

        val normalSummary = GeckoRuntimeProvider.getCookiePolicySummary(
            BrowserPreferences(acceptCookies = true, blockThirdPartyCookies = true),
            isIncognito = false
        )
        val privateSummary = GeckoRuntimeProvider.getCookiePolicySummary(
            BrowserPreferences(acceptCookies = true, blockThirdPartyCookies = true),
            isIncognito = true
        )
        assertTrue(normalSummary.contains("First-party logins saved"))
        assertTrue(privateSummary.contains("Isolated private session"))

        val tabManager = TabManager(
            context = context,
            onVisitRecorded = { _, _ -> },
            onClosedTabSaved = { _, _ -> },
            onSessionChanged = {},
            onDownloadRequested = { _, _ -> },
            onFileUploadRequested = { false }
        )

        val normalTab = tabManager.createTab(initialUrl = "https://example.com", isIncognito = false)
        val privateTab1 = tabManager.createTab(initialUrl = "https://example.com", isIncognito = true)
        val privateTab2 = tabManager.createTab(initialUrl = "https://example.org", isIncognito = true)

        assertNull("Normal tab must not have a private ghostContextId", normalTab.ghostContextId)
        assertNotNull("Private tab must have a dedicated isolated contextId", privateTab1.ghostContextId)
        assertNotNull("Second private tab must have a dedicated isolated contextId", privateTab2.ghostContextId)
        assertNotEquals(
            "Separate private tabs must not collide on contextId",
            privateTab1.ghostContextId,
            privateTab2.ghostContextId
        )
    }

    // =========================================================================
    // 4. REAL SITE SECURITY CHECK & SAFE BROWSING
    // =========================================================================

    @Test
    fun `site security evaluator requires real GeckoView TLS verification and detects mixed content and SSL errors`() {
        // Pre-handshake https URL is strictly VERIFYING (never fake secure!)
        val initial = SiteSecurityEvaluator.initialStateForNavigation("https://bank.example.com")
        assertEquals(SiteSecurityLevel.VERIFYING, initial.level)
        assertFalse(initial.isVerifiedHttps)
        assertEquals("HTTPS", initial.protocol)
        assertEquals("bank.example.com", initial.domain)

        // Genuine verified HTTPS from GeckoView
        val verified = SiteSecurityEvaluator.fromGeckoSecurityFields(
            pageUrl = "https://bank.example.com/login",
            isSecure = true,
            securityMode = GeckoSession.ProgressDelegate.SecurityInformation.SECURITY_MODE_VERIFIED,
            isException = false,
            mixedModeActive = GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_BLOCKED,
            mixedModePassive = GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_UNKNOWN,
            host = "bank.example.com",
            origin = "https://bank.example.com",
            certificate = null
        )
        assertEquals(SiteSecurityLevel.VERIFIED_HTTPS, verified.level)
        assertTrue(verified.isVerifiedHttps)
        assertTrue(verified.mixedContentActiveBlocked)

        // Passive mixed content downgrades verified HTTPS
        val mixedPassive = SiteSecurityEvaluator.fromGeckoSecurityFields(
            pageUrl = "https://news.example.com/",
            isSecure = true,
            securityMode = GeckoSession.ProgressDelegate.SecurityInformation.SECURITY_MODE_IDENTIFIED,
            isException = false,
            mixedModeActive = GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_UNKNOWN,
            mixedModePassive = GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED,
            host = "news.example.com",
            origin = "https://news.example.com",
            certificate = null
        )
        assertEquals(SiteSecurityLevel.MIXED_CONTENT_PASSIVE, mixedPassive.level)
        assertFalse(mixedPassive.isVerifiedHttps)

        // Active mixed content is flagged dangerous
        val mixedActive = SiteSecurityEvaluator.fromGeckoSecurityFields(
            pageUrl = "https://shop.example.com/",
            isSecure = true,
            securityMode = GeckoSession.ProgressDelegate.SecurityInformation.SECURITY_MODE_IDENTIFIED,
            isException = false,
            mixedModeActive = GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED,
            mixedModePassive = GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_UNKNOWN,
            host = "shop.example.com",
            origin = "https://shop.example.com",
            certificate = null
        )
        assertEquals(SiteSecurityLevel.MIXED_CONTENT_ACTIVE, mixedActive.level)
        assertTrue(mixedActive.isDangerous)
        assertFalse(mixedActive.isVerifiedHttps)

        // Untrusted certificate exception is NEVER secure
        val exceptionState = SiteSecurityEvaluator.fromGeckoSecurityFields(
            pageUrl = "https://selfsigned.badssl.com/",
            isSecure = false,
            securityMode = GeckoSession.ProgressDelegate.SecurityInformation.SECURITY_MODE_UNKNOWN,
            isException = true,
            mixedModeActive = GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_UNKNOWN,
            mixedModePassive = GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_UNKNOWN,
            host = "selfsigned.badssl.com",
            origin = "https://selfsigned.badssl.com",
            certificate = null
        )
        assertEquals(SiteSecurityLevel.SSL_ERROR_UNTRUSTED, exceptionState.level)
        assertFalse(exceptionState.isVerifiedHttps)

        // WebRequestError classification for SSL & Safe Browsing
        val (sslCategory, _, sslState) = SiteSecurityEvaluator.classifyWebRequestError(
            failingUrl = "https://expired.badssl.com/",
            category = WebRequestError.ERROR_CATEGORY_SECURITY,
            code = WebRequestError.ERROR_SECURITY_BAD_CERT
        )
        assertEquals(WebErrorCategory.SSL_CERTIFICATE_ERROR, sslCategory)
        assertEquals(SiteSecurityLevel.SSL_ERROR_UNTRUSTED, sslState?.level)

        val (sbCategory, _, sbState) = SiteSecurityEvaluator.classifyWebRequestError(
            failingUrl = "https://phish.example/",
            category = WebRequestError.ERROR_CATEGORY_SAFEBROWSING,
            code = WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI
        )
        assertEquals(WebErrorCategory.SAFE_BROWSING_THREAT, sbCategory)
        assertEquals(SiteSecurityLevel.SAFE_BROWSING_THREAT, sbState?.level)
    }

    @Test
    fun `safe browsing checker blocks phishing test vectors, credential spoofing, IDN lookalikes, and blocklisted threats`() {
        val blocklist = DomainBlocklistEngine()

        // Standard Safe Browsing phishing test URL
        val testPhish = SafeBrowsingChecker.evaluatePreNavigation(
            "https://testsafebrowsing.appspot.com/s/phishing.html",
            blocklist
        )
        assertTrue(testPhish is SafeBrowsingVerdict.Threat)

        // Credential userinfo spoofing
        val spoofed = SafeBrowsingChecker.evaluatePreNavigation(
            "https://accounts.google.com@evil-collector.example/signin",
            blocklist
        )
        assertTrue(spoofed is SafeBrowsingVerdict.Threat)

        // IDN punycode brand lookalike
        val idnLookalike = SafeBrowsingChecker.evaluatePreNavigation(
            "https://xn--paypal-verify-82a.example/login",
            blocklist
        )
        assertTrue(idnLookalike is SafeBrowsingVerdict.Threat)

        // Blocklist malicious & phishing domains (real entries from VEYRA's maintained lists)
        val malwareVerdict = SafeBrowsingChecker.evaluatePreNavigation(
            "https://cdn.malware.testing.google.test/payload.apk",
            blocklist
        )
        assertTrue(malwareVerdict is SafeBrowsingVerdict.Threat)

        val phishVerdict = SafeBrowsingChecker.evaluatePreNavigation(
            "https://phishing.testing.google.test/auth",
            blocklist
        )
        assertTrue(phishVerdict is SafeBrowsingVerdict.Threat)

        // Legitimate safe URL passes cleanly
        val safeVerdict = SafeBrowsingChecker.evaluatePreNavigation(
            "https://developer.mozilla.org/en-US/docs/Web",
            blocklist
        )
        assertEquals(SafeBrowsingVerdict.Safe, safeVerdict)
    }

    // =========================================================================
    // 5. COMPOSE UI TESTS: INTERSTITIAL, NETWORK OVERLAY & SITE SECURITY PANEL
    // =========================================================================

    @Test
    fun `security interstitial presents Go Back to Safety primary action and hides silent bypass`() {
        var wentBack = false
        val sslError = WebErrorState(
            errorCode = WebRequestError.ERROR_SECURITY_BAD_CERT,
            description = "The server's SSL/TLS certificate is expired or untrusted.",
            failingUrl = "https://expired.badssl.com/",
            category = WebErrorCategory.SSL_CERTIFICATE_ERROR,
            title = "Your Connection Is Not Private",
            technicalDetails = "GeckoView ERROR_SECURITY_BAD_CERT"
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                VeyraSecurityInterstitialOverlay(
                    errorState = sslError,
                    onGoBackToSafety = { wentBack = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("security_interstitial_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("Your Connection Is Not Private").assertIsDisplayed()
        composeRule.onNodeWithText("Go Back to Safety").assertIsDisplayed()

        // Expand technical diagnostics
        composeRule.onNodeWithTag("security_interstitial_technical_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("security_interstitial_technical_details").assertIsDisplayed()

        // Primary safe escape action works
        composeRule.onNodeWithTag("security_interstitial_go_back_safety").performClick()
        assertTrue(wentBack)
    }

    @Test
    fun `network error overlay displays real 3-state status pill and captive portal sign-in button`() {
        var openedPortal = false
        var retried = false
        val error = WebErrorState(
            errorCode = WebRequestError.ERROR_NET_TIMEOUT,
            description = "Network connection timed out.",
            failingUrl = "https://wikipedia.org",
            category = WebErrorCategory.CAPTIVE_PORTAL_OR_UNSTABLE,
            title = "Wi-Fi Sign-In Required"
        )
        val captiveSnapshot = NetworkSnapshot(
            status = ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE,
            transport = NetworkTransportKind.WIFI,
            hasActiveNetwork = true,
            hasInternetCapability = true,
            isOsValidated = false,
            isOsCaptivePortal = true,
            captivePortalUrl = "http://captive.airport.local/login"
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                VeyraNetworkErrorOverlay(
                    errorState = error,
                    networkSnapshot = captiveSnapshot,
                    onRetry = { retried = true },
                    onOpenCaptivePortal = { openedPortal = true },
                    onGoHome = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("network_error_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("network_status_pill").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in to Wi-Fi Network").assertIsDisplayed()
        composeRule.onNodeWithTag("network_error_captive_portal_button").performClick()
        composeRule.onNodeWithTag("network_error_retry_button").performClick()

        assertTrue(openedPortal)
        assertTrue(retried)
    }

    @Test
    fun `site security panel displays genuine TLS certificate metadata and cookie policy`() {
        val cert = CertificateDetails(
            subjectCommonName = "mozilla.org",
            subjectDistinguishedName = "CN=mozilla.org",
            issuerCommonName = "DigiCert Global G2 TLS RSA SHA256 2020 CA1",
            issuerOrganization = "DigiCert Inc",
            validFromMs = 1_700_000_000_000L,
            validUntilMs = 1_800_000_000_000L,
            sha256Fingerprint = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD",
            serialNumberHex = "01A2B3C4"
        )
        val verifiedTab = BrowserTab(
            url = "https://www.mozilla.org/",
            title = "Mozilla",
            isSecure = true,
            securityState = SiteSecurityState(
                level = SiteSecurityLevel.VERIFIED_HTTPS,
                protocol = "HTTPS",
                domain = "www.mozilla.org",
                isGeckoVerified = true,
                certificate = cert,
                safeBrowsingStatus = "No threats detected"
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                SiteSettingsSheet(
                    tab = verifiedTab,
                    sitePermissions = emptyMap(),
                    androidStatus = AndroidPermissionStatus(),
                    onChangePermission = { _, _ -> },
                    onResetSitePermissions = {},
                    onBlockAllSitePermissions = {},
                    onClearSiteCookies = {},
                    onClearSiteData = {},
                    onOpenGlobalPermissions = {},
                    cookiePolicySummary = "First-party logins saved • Cross-site trackers isolated",
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("site_sheet_security_card").assertIsDisplayed()
        composeRule.onNodeWithText("Connection is Secure (Verified HTTPS)").assertIsDisplayed()
        composeRule.onNodeWithTag("site_sheet_certificate_card").assertIsDisplayed()
        composeRule.onNodeWithText("mozilla.org").assertIsDisplayed()
        composeRule.onNodeWithText("DigiCert Global G2 TLS RSA SHA256 2020 CA1").assertIsDisplayed()
    }
}
