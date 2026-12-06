package com.example.browser

import android.net.Uri
import com.example.permissions.OriginNormalizer

/**
 * Classifies authentication URLs, Google OAuth requests, popup auth flows,
 * OAuth redirect callbacks, and safe intent:// fallback links.
 */
object WebAuthDetector {

    const val OAUTH_CALLBACK_SCHEME = "aurabrowser"
    const val OAUTH_CALLBACK_HOST = "oauth"
    const val OAUTH_CALLBACK_PATH = "/callback"
    const val OAUTH_REDIRECT_URI = "$OAUTH_CALLBACK_SCHEME://$OAUTH_CALLBACK_HOST$OAUTH_CALLBACK_PATH"

    private val googleAccountHosts = setOf(
        "accounts.google.com",
        "accounts.google.co.in",
        "accounts.google.co.uk"
    )

    private val googleAuthPathPrefixes = listOf(
        "/o/oauth2",
        "/v3/signin",
        "/signin",
        "/servicelogin",
        "/accountchooser",
        "/interactivelogin",
        "/addsession",
        "/gsi/",
        "/oauth/"
    )

    private val popupAuthPathKeywords = listOf(
        "/oauth",
        "/authorize",
        "/auth/",
        "/login",
        "/signin",
        "/sign-in",
        "/sso",
        "/saml",
        "/oidc",
        "/connect/authorize",
        "/dialog/oauth",
        "/otp",
        "/totp",
        "/verify",
        "/2fa",
        "/2sv",
        "/mfa",
        "/challenge",
        "/webauthn",
        "/passkey",
        "/fido",
        "/fedcm"
    )

    private val googleTwoStepPathMarkers = listOf(
        "/challenge/",
        "/signin/v2/challenge",
        "/v3/signin/challenge",
        "/signinoptions/two-step-verification",
        "/signinoptions/passkeys",
        "/signin/challenge",
        "/speedbump/"
    )

    private val passkeyPathMarkers = listOf(
        "/webauthn",
        "/passkey",
        "/fido",
        "/challenge/pk",
        "/challenge/sk",
        "/signinoptions/passkeys"
    )

    private val popupAuthQueryParams = setOf(
        "client_id",
        "redirect_uri",
        "response_type",
        "code_challenge",
        "oauth_token",
        "samlrequest",
        "authuser"
    )

    private val loopbackHosts = setOf("localhost", "127.0.0.1", "10.0.2.2", "::1", "[::1]")

    /**
     * Returns true when the URL targets a Google OAuth or Google Accounts interactive sign-in flow.
     *
     * Intentionally ignores passive background endpoints like CheckConnection or non-login Google pages.
     */
    fun isGoogleOAuthOrSignInUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = try {
            Uri.parse(rawUrl)
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https" && scheme != "http") return false

        val host = uri.host?.lowercase() ?: return false
        val path = uri.path?.lowercase().orEmpty()

        if (host in googleAccountHosts || host.endsWith(".accounts.google.com")) {
            if (path.contains("checkconnection") || path.contains("listaccounts") || path.contains("rotatecookies")) {
                return false
            }
            if (googleAuthPathPrefixes.any { path.startsWith(it) } || path == "/" || path.isBlank()) {
                return true
            }
            val hasOAuthParam = !uri.getQueryParameter("client_id").isNullOrBlank() ||
                !uri.getQueryParameter("continue").isNullOrBlank() ||
                !uri.getQueryParameter("service").isNullOrBlank()
            if (hasOAuthParam) return true
        }

        return false
    }

    /**
     * Returns true when the URL belongs to a Google Two-Step Verification (2SV) flow
     * (Google Passkeys, Authenticator TOTP, Google Prompt, FIDO2 security key, SMS, or backup codes).
     */
    fun isGoogleTwoStepVerificationUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        val isGoogleHost = host in googleAccountHosts ||
            host == "myaccount.google.com" ||
            host.endsWith(".accounts.google.com")
        if (!isGoogleHost) return false
        val path = uri.path?.lowercase().orEmpty()
        return googleTwoStepPathMarkers.any { path.contains(it) }
    }

    /**
     * Returns true when the URL appears to belong to a WebAuthn / FIDO2 / Passkey authentication step.
     */
    fun isWebAuthnOrPasskeyFlowUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        val path = uri.path?.lowercase().orEmpty()
        return passkeyPathMarkers.any { path.contains(it) }
    }

    /**
     * Detects whether a Google Sign-In request originated from YouTube (e.g., service=youtube or parent youtube.com).
     */
    fun isYouTubeSignIn(oauthUrl: String?, parentUrl: String?): Boolean {
        val oauthUri = try { oauthUrl?.let { Uri.parse(it) } } catch (_: Exception) { null }
        if (oauthUri?.getQueryParameter("service")?.equals("youtube", ignoreCase = true) == true) {
            return true
        }
        val continueParam = oauthUri?.getQueryParameter("continue").orEmpty().lowercase()
        if (continueParam.contains("youtube.com")) return true
        val parentHost = try { parentUrl?.let { Uri.parse(it).host?.lowercase() } } catch (_: Exception) { null }
        return parentHost != null && (parentHost == "youtube.com" || parentHost.endsWith(".youtube.com"))
    }

    /**
     * Resolves the best website URL to open in a Chrome Custom Tab so the user gets a consistent
     * browser session and cookie store (e.g. YouTube or the parent site initiating Google Sign-In).
     */
    fun resolvePreferredCustomTabSiteUrl(oauthUrl: String, parentUrl: String?): String {
        val safeParent = parentUrl?.takeIf {
            OriginNormalizer.isSafeNavigationUrl(it) && !isGoogleOAuthOrSignInUrl(it)
        }
        if (safeParent != null) return safeParent

        val oauthUri = try { Uri.parse(oauthUrl) } catch (_: Exception) { null }
        val continueUrl = oauthUri?.getQueryParameter("continue")
        if (!continueUrl.isNullOrBlank() && OriginNormalizer.isSafeNavigationUrl(continueUrl) && !isGoogleOAuthOrSignInUrl(continueUrl)) {
            return continueUrl
        }
        return oauthUrl
    }

    /**
     * Returns true if the URL appears to be an authentication, OAuth, SSO, 2SV, passkey, or OTP popup flow.
     */
    fun isLikelyAuthFlowUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        if (isGoogleOAuthOrSignInUrl(rawUrl) || isGoogleTwoStepVerificationUrl(rawUrl) || isWebAuthnOrPasskeyFlowUrl(rawUrl)) {
            return true
        }
        val uri = try { Uri.parse(rawUrl) } catch (_: Exception) { return false }
        val path = uri.path?.lowercase().orEmpty()
        if (popupAuthPathKeywords.any { path.contains(it) }) return true
        val queryNames = try { uri.queryParameterNames } catch (_: Exception) { emptySet() }
        if (queryNames.any { it.lowercase() in popupAuthQueryParams }) return true
        return false
    }

    /**
     * Returns true if the URI is VEYRA Browser's registered OAuth callback redirect URI.
     */
    fun isAppOAuthCallbackUri(uri: Uri?): Boolean {
        if (uri == null) return false
        val scheme = uri.scheme?.lowercase()
        return (scheme == "veyrabrowser" || scheme == OAUTH_CALLBACK_SCHEME) &&
            uri.host.equals(OAUTH_CALLBACK_HOST, ignoreCase = true) &&
            uri.path.orEmpty().startsWith(OAUTH_CALLBACK_PATH)
    }

    /**
     * Returns true if host is localhost/loopback (exempt from forced HTTPS-Only upgrades during local testing).
     */
    fun isLocalOrLoopbackHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        return host.lowercase() in loopbackHosts
    }

    /**
     * Safely extracts an http(s) browser_fallback_url from an Android intent:// URL if present.
     * Never allows javascript:, file:, content:, or arbitrary intent execution.
     */
    fun extractSafeIntentFallbackUrl(rawIntentUrl: String?): String? {
        if (rawIntentUrl.isNullOrBlank() || !rawIntentUrl.startsWith("intent://", ignoreCase = true)) {
            return null
        }
        val marker = "S.browser_fallback_url="
        val idx = rawIntentUrl.indexOf(marker)
        if (idx == -1) return null
        val start = idx + marker.length
        val end = rawIntentUrl.indexOf(';', startIndex = start).let { if (it == -1) rawIntentUrl.length else it }
        val encoded = rawIntentUrl.substring(start, end)
        val decoded = try {
            Uri.decode(encoded)
        } catch (_: Exception) {
            return null
        }
        return decoded.takeIf { OriginNormalizer.isSafeNavigationUrl(it) }
    }
}
