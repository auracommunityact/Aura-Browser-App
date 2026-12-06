package com.example

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import com.example.browser.OAuthCallbackResult
import com.example.browser.OAuthPkceManager
import com.example.browser.WebAuthDetector
import com.example.browser.WebAuthDiagnostics
import com.example.permissions.PermissionState
import com.example.permissions.WebsitePermissionType
import com.example.privacy.PrivacyManager
import com.example.settings.BrowserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuraWebAuthCompatibilityTest {

    // 1. Google Sign-In on a test website
    @Test
    fun `detects Google OAuth and GSI requests on test websites without intercepting normal sites`() {
        val oauthUrl = "https://accounts.google.com/o/oauth2/v2/auth?client_id=123&redirect_uri=https%3A%2F%2Fexample.com%2Fcb&response_type=code"
        val gsiPopupUrl = "https://accounts.google.com/gsi/select?client_id=123&ux_mode=popup"
        val normalLoginUrl = "https://example.com/login"
        val passiveGoogleCheck = "https://accounts.google.com/CheckConnection?pmpo=https%3A%2F%2Fwww.youtube.com"

        assertTrue(WebAuthDetector.isGoogleOAuthOrSignInUrl(oauthUrl))
        assertTrue(WebAuthDetector.isGoogleOAuthOrSignInUrl(gsiPopupUrl))
        assertFalse(WebAuthDetector.isGoogleOAuthOrSignInUrl(normalLoginUrl))
        assertFalse(WebAuthDetector.isGoogleOAuthOrSignInUrl(passiveGoogleCheck))

        // Prefers opening parent website in Custom Tab so cookies stay in one consistent browser session
        val preferred = WebAuthDetector.resolvePreferredCustomTabSiteUrl(oauthUrl, "https://example.com/login")
        assertEquals("https://example.com/login", preferred)
    }

    // 2. YouTube Google Login
    @Test
    fun `detects YouTube Google Login and resolves YouTube parent session for Chrome Custom Tab`() {
        val ytSignInUrl = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2Fsignin"
        assertTrue(WebAuthDetector.isGoogleOAuthOrSignInUrl(ytSignInUrl))
        assertTrue(WebAuthDetector.isYouTubeSignIn(ytSignInUrl, "https://m.youtube.com"))
        assertEquals(
            "https://m.youtube.com",
            WebAuthDetector.resolvePreferredCustomTabSiteUrl(ytSignInUrl, "https://m.youtube.com")
        )
    }

    // 3, 4, 5, 6. Normal email/password login, signup, OTP verification, password reset WebView compatibility
    @Test
    fun `secure WebView settings support login signup OTP and password reset while blocking unsafe file access`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val webView = WebView(context)
        val defaultPrefs = BrowserPreferences()

        // VEYRA defaults to blocking cross-site trackers (GeckoView ACCEPT_NON_TRACKERS) while accepting standard cookies for logins
        assertTrue(defaultPrefs.blockThirdPartyCookies)
        assertTrue(defaultPrefs.acceptCookies)

        PrivacyManager.applySecureWebViewSettings(
            webView = webView,
            preferences = defaultPrefs,
            isIncognito = false,
            isDesktopMode = false
        )

        val settings = webView.settings
        assertTrue(settings.javaScriptEnabled)
        assertTrue(settings.domStorageEnabled)
        assertTrue(settings.supportMultipleWindows())
        assertTrue(settings.javaScriptCanOpenWindowsAutomatically)
        assertTrue(settings.loadsImagesAutomatically)

        // Security invariants preserved (no global unsafe file access or MIXED_CONTENT_ALWAYS_ALLOW)
        assertFalse(settings.allowFileAccess)
        assertFalse(settings.allowContentAccess)
        assertNotEquals(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW, settings.mixedContentMode)
        assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, settings.mixedContentMode)

        // Local test servers exempt from forced HTTPS-Only rewrite
        assertTrue(WebAuthDetector.isLocalOrLoopbackHost("localhost"))
        assertTrue(WebAuthDetector.isLocalOrLoopbackHost("127.0.0.1"))
        assertFalse(WebAuthDetector.isLocalOrLoopbackHost("example.com"))
    }

    // 7. OAuth redirect callbacks with PKCE S256 & cryptographic state validation
    @Test
    fun `PKCE S256 and OAuth state validation accept matching callback and reject tampering or replay`() {
        var fakeNow = 1_000_000L
        val pkceManager = OAuthPkceManager(nowProvider = { fakeNow })

        val (request, authUrl) = pkceManager.createAuthRequest(
            authorizationEndpoint = "https://auth.example.com/oauth/authorize",
            clientId = "aura-test-client",
            scopes = listOf("openid", "profile", "email"),
            returnPageUrl = "https://example.com/dashboard"
        )

        assertEquals("S256", request.codeChallengeMethod)
        assertEquals(
            OAuthPkceManager.computeS256Challenge(request.codeVerifier),
            request.codeChallenge
        )
        assertTrue(authUrl.contains("code_challenge_method=S256"))
        assertTrue(authUrl.contains("state=${request.state}"))

        // Tampered state MUST be rejected
        val tamperedUri = Uri.parse("aurabrowser://oauth/callback?code=authcode123&state=wrong_state")
        val tamperedResult = pkceManager.validateCallback(tamperedUri)
        assertTrue(tamperedResult is OAuthCallbackResult.Failure)
        assertEquals("state_mismatch", (tamperedResult as OAuthCallbackResult.Failure).errorCode)

        // Matching state succeeds once
        val validUri = Uri.parse("aurabrowser://oauth/callback?code=authcode123&state=${request.state}")
        val validResult = pkceManager.validateCallback(validUri)
        assertTrue(validResult is OAuthCallbackResult.Success)
        val success = validResult as OAuthCallbackResult.Success
        assertEquals("authcode123", success.authorizationCode)
        assertEquals(request.codeVerifier, success.codeVerifier)
        assertEquals("https://example.com/dashboard", success.returnPageUrl)

        // Replay of the same state MUST be rejected
        val replayResult = pkceManager.validateCallback(validUri)
        assertTrue(replayResult is OAuthCallbackResult.Failure)
        assertEquals("state_mismatch", (replayResult as OAuthCallbackResult.Failure).errorCode)

        // Expired state MUST be rejected
        val (expReq, _) = pkceManager.createAuthRequest(
            authorizationEndpoint = "https://auth.example.com/oauth/authorize",
            clientId = "aura-test-client",
            scopes = listOf("openid")
        )
        fakeNow += OAuthPkceManager.MAX_STATE_LIFETIME_MS + 1000L
        val expiredUri = Uri.parse("aurabrowser://oauth/callback?code=latecode&state=${expReq.state}")
        assertTrue(pkceManager.validateCallback(expiredUri) is OAuthCallbackResult.Failure)
    }

    // 8. Login session persistence: opening an incognito tab must NOT disable global cookies for normal tabs
    @Test
    fun `incognito WebView configuration does not disable global cookies for normal tabs`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val normalWebView = WebView(context)
        val incognitoWebView = WebView(context)
        val prefs = BrowserPreferences(acceptCookies = true, blockThirdPartyCookies = false)

        PrivacyManager.applySecureWebViewSettings(normalWebView, prefs, isIncognito = false, isDesktopMode = false)
        assertTrue(CookieManager.getInstance().acceptCookie())

        // Configuring an incognito WebView must keep global cookies enabled for normal browsing sessions
        PrivacyManager.applySecureWebViewSettings(incognitoWebView, prefs, isIncognito = true, isDesktopMode = false)
        assertTrue(CookieManager.getInstance().acceptCookie())
        // Incognito still gets DOM storage for modern SPA forms without breaking normal cookies
        assertTrue(incognitoWebView.settings.domStorageEnabled)
    }

    // 9. Popup-based authentication & per-origin content permissions
    @Test
    fun `popup auth detection and site content permissions preserve multi-window popup login support`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val webView = WebView(context)
        PrivacyManager.applySecureWebViewSettings(webView, BrowserPreferences(), isIncognito = false, isDesktopMode = false)

        // Applying default site permissions (where POPUPS defaults to BLOCK for unsolicited ads)
        // must keep setSupportMultipleWindows enabled so WebChromeClient.onCreateWindow can permit auth/user-gesture popups
        PrivacyManager.applySiteContentPermissions(
            webView,
            mapOf(
                WebsitePermissionType.JAVASCRIPT to PermissionState.ALLOW,
                WebsitePermissionType.IMAGES to PermissionState.ALLOW,
                WebsitePermissionType.POPUPS to PermissionState.BLOCK
            )
        )
        assertTrue(webView.settings.supportMultipleWindows())
        assertTrue(webView.settings.javaScriptCanOpenWindowsAutomatically)

        assertTrue(WebAuthDetector.isLikelyAuthFlowUrl("https://login.microsoftonline.com/common/oauth2/v2.0/authorize?client_id=abc"))
        assertTrue(WebAuthDetector.isLikelyAuthFlowUrl("https://bank.example.com/otp/verify"))
        assertFalse(WebAuthDetector.isLikelyAuthFlowUrl("https://en.wikipedia.org/wiki/Kotlin"))
    }

    // Security & Diagnostics: Redaction prevents passwords, tokens, codes, and cookies from ever appearing in logs
    @Test
    fun `diagnostics strictly redact tokens codes passwords and query strings`() {
        val sensitiveUrl = "https://example.com/oauth/callback?code=SECRET_CODE_999&state=XYZ&access_token=eyJhbGciOi"
        val sanitizedUrl = WebAuthDiagnostics.sanitizeUrl(sensitiveUrl)
        assertEquals("https://example.com/oauth/callback?[REDACTED]", sanitizedUrl)
        assertFalse(sanitizedUrl.contains("SECRET_CODE_999"))
        assertFalse(sanitizedUrl.contains("eyJhbGciOi"))

        val sensitiveLog = "Login failed password=MySecret123&id_token=tok_abc987&cookie=SID=xyz123"
        val sanitizedLog = WebAuthDiagnostics.sanitizeText(sensitiveLog)
        assertFalse(sanitizedLog.contains("MySecret123"))
        assertFalse(sanitizedLog.contains("tok_abc987"))
        assertFalse(sanitizedLog.contains("SID=xyz123"))

        // Safe intent:// fallback extraction allows only http(s) and rejects javascript:
        val safeIntent = "intent://open#Intent;scheme=https;S.browser_fallback_url=https%3A%2F%2Fexample.com%2Flogin;end"
        assertEquals("https://example.com/login", WebAuthDetector.extractSafeIntentFallbackUrl(safeIntent))

        val unsafeIntent = "intent://open#Intent;S.browser_fallback_url=javascript%3Aalert(1);end"
        assertNull(WebAuthDetector.extractSafeIntentFallbackUrl(unsafeIntent))
    }
}
