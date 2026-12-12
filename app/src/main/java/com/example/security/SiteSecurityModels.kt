package com.example.security

import android.net.Uri
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebRequestError
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Locale

/**
 * Real connection & page security classification derived strictly from GeckoView TLS
 * verification (`ProgressDelegate.onSecurityChange`), mixed-content status, SSL errors,
 * and Safe Browsing verdicts.
 *
 * CRITICAL: A URL starting with `https://` MUST NEVER be marked [VERIFIED_HTTPS] until
 * GeckoView confirms the TLS handshake and certificate via `onSecurityChange`.
 */
enum class SiteSecurityLevel {
    VERIFIED_HTTPS,
    VERIFYING,
    MIXED_CONTENT_PASSIVE,
    MIXED_CONTENT_ACTIVE,
    INSECURE_HTTP,
    SSL_ERROR_UNTRUSTED,
    SAFE_BROWSING_THREAT,
    INTERNAL_PAGE
}

/**
 * Categorized load failure classification separating security blocks from connectivity failures.
 */
enum class WebErrorCategory {
    SSL_CERTIFICATE_ERROR,
    SAFE_BROWSING_THREAT,
    OFFLINE,
    CAPTIVE_PORTAL_OR_UNSTABLE,
    NETWORK_TIMEOUT,
    DNS_NOT_FOUND,
    GENERIC_NETWORK,
    CONTENT_OR_URI;

    val isSecurityBlock: Boolean
        get() = this == SSL_CERTIFICATE_ERROR || this == SAFE_BROWSING_THREAT

    val isRecoverableNetworkError: Boolean
        get() = this == OFFLINE ||
            this == CAPTIVE_PORTAL_OR_UNSTABLE ||
            this == NETWORK_TIMEOUT ||
            this == DNS_NOT_FOUND ||
            this == GENERIC_NETWORK
}

/**
 * Genuine X.509 certificate metadata extracted strictly from a real [X509Certificate]
 * delivered by Mozilla GeckoView. Never fabricated or guessed.
 */
data class CertificateDetails(
    val subjectCommonName: String,
    val subjectDistinguishedName: String,
    val issuerCommonName: String,
    val issuerOrganization: String,
    val validFromMs: Long,
    val validUntilMs: Long,
    val sha256Fingerprint: String,
    val serialNumberHex: String
) {
    fun isCurrentlyValid(nowMs: Long = System.currentTimeMillis()): Boolean {
        return nowMs in validFromMs..validUntilMs
    }

    companion object {
        fun fromX509Certificate(cert: X509Certificate?): CertificateDetails? {
            if (cert == null) return null
            return runCatching {
                val subjectDn = cert.subjectX500Principal?.name.orEmpty()
                val issuerDn = cert.issuerX500Principal?.name.orEmpty()
                val sha256 = MessageDigest.getInstance("SHA-256")
                    .digest(cert.encoded)
                    .joinToString(":") { b -> "%02X".format(Locale.US, b) }
                CertificateDetails(
                    subjectCommonName = extractDnAttribute(subjectDn, "CN").ifBlank { subjectDn },
                    subjectDistinguishedName = subjectDn,
                    issuerCommonName = extractDnAttribute(issuerDn, "CN").ifBlank {
                        extractDnAttribute(issuerDn, "O").ifBlank { issuerDn }
                    },
                    issuerOrganization = extractDnAttribute(issuerDn, "O").ifBlank {
                        extractDnAttribute(issuerDn, "CN")
                    },
                    validFromMs = cert.notBefore?.time ?: 0L,
                    validUntilMs = cert.notAfter?.time ?: 0L,
                    sha256Fingerprint = sha256,
                    serialNumberHex = cert.serialNumber?.toString(16)?.uppercase(Locale.US).orEmpty()
                )
            }.getOrNull()
        }

        internal fun extractDnAttribute(dn: String, key: String): String {
            if (dn.isBlank()) return ""
            val prefix = "$key="
            // Parse RFC 2253 comma-separated RDN attributes while respecting escaped commas
            val parts = dn.split(Regex("(?<!\\\\),"))
            for (rawPart in parts) {
                val trimmed = rawPart.trim()
                if (trimmed.startsWith(prefix, ignoreCase = true)) {
                    return trimmed.substring(prefix.length)
                        .replace("\\,", ",")
                        .replace("\\\"", "\"")
                        .trim()
                }
            }
            return ""
        }
    }
}

/**
 * Complete real-time security state of a browser tab.
 */
data class SiteSecurityState(
    val level: SiteSecurityLevel = SiteSecurityLevel.INTERNAL_PAGE,
    val protocol: String = "",
    val domain: String = "",
    val isGeckoVerified: Boolean = false,
    val isSecurityException: Boolean = false,
    val mixedContentActiveLoaded: Boolean = false,
    val mixedContentActiveBlocked: Boolean = false,
    val mixedContentPassiveLoaded: Boolean = false,
    val certificate: CertificateDetails? = null,
    val safeBrowsingStatus: String = "Protected by Safe Browsing",
    val errorReason: String? = null,
    val errorCode: Int? = null
) {
    /**
     * True ONLY when GeckoView verified an encrypted HTTPS connection with no active or passive
     * mixed content and no untrusted certificate exception.
     */
    val isVerifiedHttps: Boolean
        get() = level == SiteSecurityLevel.VERIFIED_HTTPS && isGeckoVerified && !isSecurityException

    val isDangerous: Boolean
        get() = level == SiteSecurityLevel.SSL_ERROR_UNTRUSTED ||
            level == SiteSecurityLevel.SAFE_BROWSING_THREAT ||
            level == SiteSecurityLevel.MIXED_CONTENT_ACTIVE

    val isWarning: Boolean
        get() = level == SiteSecurityLevel.INSECURE_HTTP ||
            level == SiteSecurityLevel.MIXED_CONTENT_PASSIVE

    val statusTitle: String
        get() = when (level) {
            SiteSecurityLevel.VERIFIED_HTTPS -> "Connection is Secure (Verified HTTPS)"
            SiteSecurityLevel.VERIFYING -> "Verifying TLS Certificate..."
            SiteSecurityLevel.MIXED_CONTENT_PASSIVE -> "Partially Encrypted (Mixed Content)"
            SiteSecurityLevel.MIXED_CONTENT_ACTIVE -> "Insecure Mixed Content Detected"
            SiteSecurityLevel.INSECURE_HTTP -> "Connection is Not Secure (HTTP)"
            SiteSecurityLevel.SSL_ERROR_UNTRUSTED -> "Certificate Error — Not Secure"
            SiteSecurityLevel.SAFE_BROWSING_THREAT -> "Dangerous Site Blocked"
            SiteSecurityLevel.INTERNAL_PAGE -> "VEYRA Browser Page"
        }

    val statusSummary: String
        get() = when (level) {
            SiteSecurityLevel.VERIFIED_HTTPS ->
                if (mixedContentActiveBlocked) {
                    "Verified TLS encryption active. Insecure active mixed-content requests were blocked."
                } else {
                    "Information sent to and from this site is encrypted and its TLS certificate was verified by GeckoView."
                }
            SiteSecurityLevel.VERIFYING ->
                "Establishing encrypted TLS handshake and validating the server certificate."
            SiteSecurityLevel.MIXED_CONTENT_PASSIVE ->
                "The main page uses HTTPS, but some passive elements (such as images) loaded over unencrypted HTTP."
            SiteSecurityLevel.MIXED_CONTENT_ACTIVE ->
                "Unencrypted active content was detected on this HTTPS page. Avoid entering passwords or payment info."
            SiteSecurityLevel.INSECURE_HTTP ->
                "This website uses unencrypted HTTP. Do not enter passwords, personal info, or payment details."
            SiteSecurityLevel.SSL_ERROR_UNTRUSTED ->
                errorReason ?: "This server's SSL/TLS certificate could not be trusted."
            SiteSecurityLevel.SAFE_BROWSING_THREAT ->
                errorReason ?: "VEYRA Safe Browsing blocked this page to protect you from phishing or malware."
            SiteSecurityLevel.INTERNAL_PAGE ->
                "Local VEYRA Browser interface."
        }
}

object SiteSecurityEvaluator {

    /**
     * Creates the honest initial security state before GeckoView reports TLS verification.
     * NEVER returns [SiteSecurityLevel.VERIFIED_HTTPS] from string inspection alone.
     */
    fun initialStateForNavigation(url: String): SiteSecurityState {
        val trimmed = url.trim()
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase(Locale.US).orEmpty()
        val host = parsed?.host?.trim().orEmpty()

        return when (scheme) {
            "https" -> SiteSecurityState(
                level = SiteSecurityLevel.VERIFYING,
                protocol = "HTTPS",
                domain = host,
                isGeckoVerified = false
            )
            "http" -> SiteSecurityState(
                level = SiteSecurityLevel.INSECURE_HTTP,
                protocol = "HTTP",
                domain = host,
                isGeckoVerified = false
            )
            else -> SiteSecurityState(
                level = SiteSecurityLevel.INTERNAL_PAGE,
                protocol = scheme.uppercase(Locale.US),
                domain = host,
                isGeckoVerified = false
            )
        }
    }

    /**
     * Evaluates genuine TLS & mixed-content state from Mozilla GeckoView's
     * [GeckoSession.ProgressDelegate.SecurityInformation].
     */
    fun fromGeckoSecurityInfo(
        pageUrl: String,
        securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
    ): SiteSecurityState {
        return fromGeckoSecurityFields(
            pageUrl = pageUrl,
            isSecure = securityInfo.isSecure,
            securityMode = securityInfo.securityMode,
            isException = securityInfo.isException,
            mixedModeActive = securityInfo.mixedModeActive,
            mixedModePassive = securityInfo.mixedModePassive,
            host = securityInfo.host,
            origin = securityInfo.origin,
            certificate = securityInfo.certificate
        )
    }

    /**
     * Pure deterministic evaluator usable in both runtime delegates and Robolectric tests.
     */
    fun fromGeckoSecurityFields(
        pageUrl: String,
        isSecure: Boolean,
        securityMode: Int,
        isException: Boolean,
        mixedModeActive: Int,
        mixedModePassive: Int,
        host: String?,
        origin: String?,
        certificate: X509Certificate?
    ): SiteSecurityState {
        val parsedUrl = runCatching { Uri.parse(pageUrl.trim()) }.getOrNull()
        val parsedOrigin = origin?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val scheme = (parsedOrigin?.scheme ?: parsedUrl?.scheme).orEmpty().lowercase(Locale.US)
        val resolvedDomain = host?.takeIf { it.isNotBlank() }
            ?: parsedOrigin?.host?.takeIf { it.isNotBlank() }
            ?: parsedUrl?.host.orEmpty()
        val certDetails = CertificateDetails.fromX509Certificate(certificate)

        val activeLoaded = mixedModeActive == GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED
        val activeBlocked = mixedModeActive == GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_BLOCKED
        val passiveLoaded = mixedModePassive == GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED

        val hasVerifiedMode = securityMode == GeckoSession.ProgressDelegate.SecurityInformation.SECURITY_MODE_IDENTIFIED ||
            securityMode == GeckoSession.ProgressDelegate.SecurityInformation.SECURITY_MODE_VERIFIED

        val level = when {
            scheme != "https" && scheme != "http" && scheme.isNotBlank() ->
                SiteSecurityLevel.INTERNAL_PAGE
            isException ->
                SiteSecurityLevel.SSL_ERROR_UNTRUSTED
            activeLoaded ->
                SiteSecurityLevel.MIXED_CONTENT_ACTIVE
            scheme == "https" && isSecure && hasVerifiedMode && passiveLoaded ->
                SiteSecurityLevel.MIXED_CONTENT_PASSIVE
            scheme == "https" && isSecure && hasVerifiedMode ->
                SiteSecurityLevel.VERIFIED_HTTPS
            scheme == "http" ->
                SiteSecurityLevel.INSECURE_HTTP
            scheme == "https" && !isSecure ->
                SiteSecurityLevel.SSL_ERROR_UNTRUSTED
            else ->
                SiteSecurityLevel.INSECURE_HTTP
        }

        val verified = level == SiteSecurityLevel.VERIFIED_HTTPS

        return SiteSecurityState(
            level = level,
            protocol = when (scheme) {
                "https" -> "HTTPS"
                "http" -> "HTTP"
                else -> scheme.uppercase(Locale.US)
            },
            domain = resolvedDomain,
            isGeckoVerified = verified,
            isSecurityException = isException,
            mixedContentActiveLoaded = activeLoaded,
            mixedContentActiveBlocked = activeBlocked,
            mixedContentPassiveLoaded = passiveLoaded,
            certificate = certDetails,
            safeBrowsingStatus = "No threats detected",
            errorReason = when (level) {
                SiteSecurityLevel.SSL_ERROR_UNTRUSTED ->
                    if (isException) "Certificate exception active — connection is not fully verified."
                    else "TLS handshake or certificate verification did not pass."
                else -> null
            }
        )
    }

    /**
     * Classifies a GeckoView [WebRequestError] into a precise [WebErrorCategory], user-friendly
     * explanation, and updated [SiteSecurityState] (for SSL / Safe Browsing blocks).
     */
    fun classifyWebRequestError(
        failingUrl: String,
        category: Int,
        code: Int,
        certificate: X509Certificate? = null
    ): Triple<WebErrorCategory, String, SiteSecurityState?> {
        val parsed = runCatching { Uri.parse(failingUrl.trim()) }.getOrNull()
        val host = parsed?.host.orEmpty()
        val scheme = parsed?.scheme?.uppercase(Locale.US).orEmpty()
        val certDetails = CertificateDetails.fromX509Certificate(certificate)

        return when (category) {
            WebRequestError.ERROR_CATEGORY_SECURITY -> {
                val reason = when (code) {
                    WebRequestError.ERROR_SECURITY_BAD_CERT ->
                        "The server's SSL/TLS certificate is invalid, expired, self-signed, or does not match $host."
                    WebRequestError.ERROR_BAD_HSTS_CERT ->
                        "Strict HTTPS security (HSTS) prevented connecting to $host because its certificate cannot be verified."
                    WebRequestError.ERROR_SECURITY_SSL ->
                        "A secure TLS/SSL handshake with $host failed due to an untrusted or incompatible protocol."
                    else ->
                        "A secure encrypted connection to $host could not be verified."
                }
                val secState = SiteSecurityState(
                    level = SiteSecurityLevel.SSL_ERROR_UNTRUSTED,
                    protocol = scheme.ifBlank { "HTTPS" },
                    domain = host,
                    isGeckoVerified = false,
                    certificate = certDetails,
                    safeBrowsingStatus = "TLS Certificate Rejected",
                    errorReason = reason,
                    errorCode = code
                )
                Triple(WebErrorCategory.SSL_CERTIFICATE_ERROR, reason, secState)
            }

            WebRequestError.ERROR_CATEGORY_SAFEBROWSING -> {
                val (threatLabel, reason) = when (code) {
                    WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI ->
                        "Deceptive / Phishing Site" to
                            "This page has been flagged as a deceptive phishing site attempting to steal passwords or personal data."
                    WebRequestError.ERROR_SAFEBROWSING_MALWARE_URI ->
                        "Malware Threat" to
                            "This website is reported to distribute malicious software that can harm your device."
                    WebRequestError.ERROR_SAFEBROWSING_UNWANTED_URI ->
                        "Unwanted Software Threat" to
                            "This site may trick you into installing harmful or deceptive software."
                    WebRequestError.ERROR_SAFEBROWSING_HARMFUL_URI ->
                        "Harmful Website" to
                            "This site has been identified as potentially harmful by Safe Browsing."
                    else ->
                        "Safe Browsing Warning" to
                            "VEYRA Safe Browsing blocked this page before rendering to protect your device."
                }
                val secState = SiteSecurityState(
                    level = SiteSecurityLevel.SAFE_BROWSING_THREAT,
                    protocol = scheme.ifBlank { "HTTPS" },
                    domain = host,
                    isGeckoVerified = false,
                    safeBrowsingStatus = threatLabel,
                    errorReason = reason,
                    errorCode = code
                )
                Triple(WebErrorCategory.SAFE_BROWSING_THREAT, reason, secState)
            }

            WebRequestError.ERROR_CATEGORY_NETWORK -> when (code) {
                WebRequestError.ERROR_OFFLINE ->
                    Triple(
                        WebErrorCategory.OFFLINE,
                        "No active internet connection. Reconnect and VEYRA will automatically reload this page.",
                        null
                    )
                WebRequestError.ERROR_NET_TIMEOUT ->
                    Triple(
                        WebErrorCategory.NETWORK_TIMEOUT,
                        "The connection timed out while waiting for $host to respond.",
                        null
                    )
                WebRequestError.ERROR_UNKNOWN_HOST ->
                    Triple(
                        WebErrorCategory.DNS_NOT_FOUND,
                        "Server DNS address for $host could not be found. Check the URL or your network connection.",
                        null
                    )
                WebRequestError.ERROR_CONNECTION_REFUSED ->
                    Triple(
                        WebErrorCategory.GENERIC_NETWORK,
                        "$host refused the connection.",
                        null
                    )
                WebRequestError.ERROR_REDIRECT_LOOP ->
                    Triple(
                        WebErrorCategory.GENERIC_NETWORK,
                        "This page redirected too many times. Clearing cookies for this site may fix it.",
                        null
                    )
                WebRequestError.ERROR_HTTPS_ONLY -> {
                    val reason = "HTTPS-Only Mode blocked an unencrypted connection to $host."
                    val secState = SiteSecurityState(
                        level = SiteSecurityLevel.INSECURE_HTTP,
                        protocol = "HTTP",
                        domain = host,
                        isGeckoVerified = false,
                        errorReason = reason,
                        errorCode = code
                    )
                    Triple(WebErrorCategory.SSL_CERTIFICATE_ERROR, reason, secState)
                }
                else ->
                    Triple(
                        WebErrorCategory.GENERIC_NETWORK,
                        "Network error while loading this page.",
                        null
                    )
            }

            WebRequestError.ERROR_CATEGORY_URI ->
                Triple(
                    WebErrorCategory.CONTENT_OR_URI,
                    "The web address format is invalid or unsupported.",
                    null
                )

            WebRequestError.ERROR_CATEGORY_CONTENT ->
                Triple(
                    WebErrorCategory.CONTENT_OR_URI,
                    "This page contains corrupted or unreadable content.",
                    null
                )

            else ->
                Triple(
                    WebErrorCategory.GENERIC_NETWORK,
                    "Unable to load this webpage right now.",
                    null
                )
        }
    }
}
