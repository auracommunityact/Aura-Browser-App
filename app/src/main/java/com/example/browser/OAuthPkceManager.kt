package com.example.browser

import android.net.Uri
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

data class PkceAuthRequest(
    val state: String,
    val codeVerifier: String,
    val codeChallenge: String,
    val codeChallengeMethod: String = "S256",
    val redirectUri: String = WebAuthDetector.OAUTH_REDIRECT_URI,
    val authorizationEndpoint: String,
    val returnPageUrl: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

sealed class OAuthCallbackResult {
    data class Success(
        val state: String,
        val authorizationCode: String,
        val codeVerifier: String,
        val returnPageUrl: String?
    ) : OAuthCallbackResult()

    data class Failure(
        val errorCode: String,
        val userMessage: String
    ) : OAuthCallbackResult()
}

/**
 * Implements RFC 7636 PKCE (S256) and cryptographic state validation for external Custom Tab OAuth flows.
 *
 * Security rules:
 * - Uses 256-bit SecureRandom state & PKCE verifier.
 * - Constant-time state verification via MessageDigest.isEqual.
 * - Single-use state consumption with 10-minute expiration.
 * - Never injects OAuth tokens into WebView cookies and never logs tokens or authorization codes.
 */
class OAuthPkceManager(
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val secureRandom = SecureRandom()
    private val pendingRequests = ConcurrentHashMap<String, PkceAuthRequest>()

    fun createAuthRequest(
        authorizationEndpoint: String,
        clientId: String,
        scopes: List<String>,
        returnPageUrl: String? = null,
        extraParams: Map<String, String> = emptyMap()
    ): Pair<PkceAuthRequest, String> {
        purgeExpired()
        val state = generateRandomUrlSafe(32)
        val verifier = generateRandomUrlSafe(48)
        val challenge = computeS256Challenge(verifier)

        val request = PkceAuthRequest(
            state = state,
            codeVerifier = verifier,
            codeChallenge = challenge,
            authorizationEndpoint = authorizationEndpoint,
            returnPageUrl = returnPageUrl,
            createdAtMs = nowProvider()
        )
        pendingRequests[state] = request

        val uriBuilder = Uri.parse(authorizationEndpoint).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", request.redirectUri)
            .appendQueryParameter("scope", scopes.joinToString(" "))
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", request.codeChallengeMethod)
        extraParams.forEach { (k, v) -> uriBuilder.appendQueryParameter(k, v) }

        return request to uriBuilder.build().toString()
    }

    /**
     * Validates an incoming OAuth redirect callback URI against stored state and expiration.
     */
    fun validateCallback(callbackUri: Uri): OAuthCallbackResult {
        purgeExpired()
        if (!WebAuthDetector.isAppOAuthCallbackUri(callbackUri)) {
            WebAuthDiagnostics.logRedirectFailure("oauth", callbackUri.toString(), "Unexpected callback URI")
            return OAuthCallbackResult.Failure(
                errorCode = "invalid_redirect_uri",
                userMessage = "Authentication callback URI is not recognized."
            )
        }

        val returnedError = callbackUri.getQueryParameter("error")
        val returnedState = callbackUri.getQueryParameter("state")

        if (returnedState.isNullOrBlank()) {
            WebAuthDiagnostics.logRedirectFailure("oauth", callbackUri.toString(), "Missing OAuth state parameter")
            return OAuthCallbackResult.Failure(
                errorCode = "missing_state",
                userMessage = "Authentication could not be verified (missing security state)."
            )
        }

        val matchedKey = pendingRequests.keys.firstOrNull { candidate ->
            MessageDigest.isEqual(candidate.toByteArray(Charsets.UTF_8), returnedState.toByteArray(Charsets.UTF_8))
        }
        val pending = matchedKey?.let { pendingRequests.remove(it) }
        if (pending == null) {
            WebAuthDiagnostics.logRedirectFailure("oauth", callbackUri.toString(), "State mismatch or expired")
            return OAuthCallbackResult.Failure(
                errorCode = "state_mismatch",
                userMessage = "Authentication session expired or failed state verification. Please try again."
            )
        }

        if (!returnedError.isNullOrBlank()) {
            val desc = WebAuthDiagnostics.sanitizeText(callbackUri.getQueryParameter("error_description"))
            WebAuthDiagnostics.logRedirectFailure("oauth", callbackUri.toString(), "Provider error=$returnedError")
            return OAuthCallbackResult.Failure(
                errorCode = returnedError,
                userMessage = desc.ifBlank { "Sign-in was canceled or rejected by the provider ($returnedError)." }
            )
        }

        val code = callbackUri.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            WebAuthDiagnostics.logRedirectFailure("oauth", callbackUri.toString(), "Missing authorization code")
            return OAuthCallbackResult.Failure(
                errorCode = "missing_code",
                userMessage = "Authentication callback did not include an authorization code."
            )
        }

        return OAuthCallbackResult.Success(
            state = returnedState,
            authorizationCode = code,
            codeVerifier = pending.codeVerifier,
            returnPageUrl = pending.returnPageUrl
        )
    }

    fun pendingCount(): Int {
        purgeExpired()
        return pendingRequests.size
    }

    private fun purgeExpired() {
        val now = nowProvider()
        val iterator = pendingRequests.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (now - entry.value.createdAtMs > MAX_STATE_LIFETIME_MS) {
                iterator.remove()
            }
        }
    }

    private fun generateRandomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    companion object {
        const val MAX_STATE_LIFETIME_MS = 10 * 60 * 1000L

        fun computeS256Challenge(codeVerifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
            return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        }
    }
}
