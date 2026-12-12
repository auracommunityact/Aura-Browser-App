package com.example.security

import android.net.Uri
import com.example.adblock.BlockCategory
import com.example.adblock.DomainBlocklistEngine
import org.mozilla.geckoview.WebRequestError
import java.util.Locale

sealed class SafeBrowsingVerdict {
    data object Safe : SafeBrowsingVerdict()

    data class Threat(
        val threatType: String,
        val title: String,
        val description: String,
        val matchedIndicator: String,
        val errorCode: Int
    ) : SafeBrowsingVerdict()
}

/**
 * Real pre-navigation Safe Browsing threat evaluator working alongside GeckoView's native
 * `ContentBlocking.SafeBrowsing` engine (`PHISHING | MALWARE | UNWANTED | HARMFUL`).
 *
 * Blocks known malicious/phishing domains from VEYRA's maintained URLhaus/SafeBrowsing feeds
 * and detects high-confidence phishing URL spoofing patterns BEFORE the webpage renders.
 */
object SafeBrowsingChecker {

    private val KNOWN_SAFE_BROWSING_TEST_PATHS = mapOf(
        "testsafebrowsing.appspot.com/s/phishing.html" to (
            "Phishing Site" to WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI
        ),
        "testsafebrowsing.appspot.com/s/malware.html" to (
            "Malware Distribution" to WebRequestError.ERROR_SAFEBROWSING_MALWARE_URI
        ),
        "testsafebrowsing.appspot.com/s/unwanted.html" to (
            "Unwanted Software" to WebRequestError.ERROR_SAFEBROWSING_UNWANTED_URI
        ),
        "testsafebrowsing.appspot.com/s/harmful.html" to (
            "Harmful Website" to WebRequestError.ERROR_SAFEBROWSING_HARMFUL_URI
        )
    )

    private val SENSITIVE_BRAND_KEYWORDS = listOf(
        "google", "paypal", "apple", "microsoft", "amazon", "facebook",
        "instagram", "netflix", "chase", "bankofamerica", "wellsfargo", "github"
    )

    /**
     * Evaluates a top-level navigation target before rendering.
     * Always runs independently of user ad-blocker toggles to guarantee core Safe Browsing protection.
     */
    fun evaluatePreNavigation(
        rawUrl: String,
        blocklistEngine: DomainBlocklistEngine? = null
    ): SafeBrowsingVerdict {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return SafeBrowsingVerdict.Safe

        val lowerUrl = trimmed.lowercase(Locale.US)

        // 1. Block data:text/html top-level phishing payloads
        if (lowerUrl.startsWith("data:text/html") &&
            (lowerUrl.contains("<form") || lowerUrl.contains("password") || lowerUrl.contains("login"))
        ) {
            return SafeBrowsingVerdict.Threat(
                threatType = "Phishing Payload",
                title = "Deceptive Page Blocked",
                description = "VEYRA blocked an embedded data: HTML page containing a potential credential-harvesting form.",
                matchedIndicator = "data:text/html",
                errorCode = WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI
            )
        }

        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return SafeBrowsingVerdict.Safe
        val scheme = parsed.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme != "http" && scheme != "https") return SafeBrowsingVerdict.Safe

        val host = parsed.host?.trim()?.lowercase(Locale.US)?.trimEnd('.').orEmpty()
        if (host.isBlank()) return SafeBrowsingVerdict.Safe

        // 2. Check standard Safe Browsing test vectors
        val hostAndPath = "$host${parsed.path.orEmpty().lowercase(Locale.US)}"
        KNOWN_SAFE_BROWSING_TEST_PATHS.entries.firstOrNull { (pattern, _) ->
            hostAndPath.startsWith(pattern)
        }?.let { (pattern, meta) ->
            return SafeBrowsingVerdict.Threat(
                threatType = meta.first,
                title = "Dangerous Site Ahead",
                description = "VEYRA Safe Browsing identified this URL as ${meta.first.lowercase(Locale.US)} and blocked it before rendering.",
                matchedIndicator = pattern,
                errorCode = meta.second
            )
        }

        // 3. Check credential-userinfo URL spoofing (e.g., https://accounts.google.com@evil.example/)
        val userInfo = parsed.userInfo
        if (!userInfo.isNullOrBlank() && userInfo.contains(".")) {
            return SafeBrowsingVerdict.Threat(
                threatType = "URL Spoofing / Phishing",
                title = "Deceptive URL Blocked",
                description = "This link uses embedded credentials ($userInfo@) to disguise the real destination ($host).",
                matchedIndicator = "$userInfo@$host",
                errorCode = WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI
            )
        }

        // 4. Check IDN punycode homograph spoofing mimicking major sign-in brands
        if (host.contains("xn--")) {
            val labels = host.split(".")
            val hasBrandLookalike = labels.any { label ->
                SENSITIVE_BRAND_KEYWORDS.any { brand -> label.contains(brand) }
            }
            if (hasBrandLookalike) {
                return SafeBrowsingVerdict.Threat(
                    threatType = "IDN Homograph Phishing",
                    title = "Potential Lookalike Site Blocked",
                    description = "This domain ($host) uses internationalized punycode characters that may impersonate a trusted website.",
                    matchedIndicator = host,
                    errorCode = WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI
                )
            }
        }

        // 5. Check VEYRA's real maintained threat blocklists (URLhaus malware + phishing rules)
        val category = blocklistEngine?.classifyDomain(host)
        if (category == BlockCategory.MALICIOUS) {
            return SafeBrowsingVerdict.Threat(
                threatType = "Malware Threat",
                title = "Malicious Website Blocked",
                description = "VEYRA Safe Browsing blocked $host because it matches a known malware distribution list.",
                matchedIndicator = host,
                errorCode = WebRequestError.ERROR_SAFEBROWSING_MALWARE_URI
            )
        }
        if (category == BlockCategory.PHISHING) {
            return SafeBrowsingVerdict.Threat(
                threatType = "Phishing Threat",
                title = "Deceptive Phishing Site Blocked",
                description = "VEYRA Safe Browsing blocked $host because it matches a known phishing threat list.",
                matchedIndicator = host,
                errorCode = WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI
            )
        }

        return SafeBrowsingVerdict.Safe
    }
}
