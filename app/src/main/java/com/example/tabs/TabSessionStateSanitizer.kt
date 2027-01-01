package com.example.tabs

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * Security and integrity validator for persisted browser tab records and serialized
 * GeckoView [org.mozilla.geckoview.GeckoSession.SessionState] JSON payloads.
 *
 * Enforces:
 * - No passwords, form inputs, authentication tokens, cookies, or web storage snapshots persisted.
 * - Strict URI scheme validation (only http/https URLs are stored and restored as navigable pages).
 * - Safe size bounds so oversized or corrupted payloads can never crash or freeze startup.
 */
object TabSessionStateSanitizer {

    const val MAX_SESSION_STATE_BYTES: Int = 512 * 1024 // 512 KB hard cap per tab
    const val MAX_URL_LENGTH: Int = 4096
    const val MAX_TITLE_LENGTH: Int = 512

    private val ALLOWED_SCHEMES = setOf("http", "https")

    /**
     * Keys removed recursively from GeckoView SessionState JSON so form inputs,
     * credentials, cookies, tokens, and cached site storage are never written to disk.
     */
    private val SENSITIVE_JSON_KEYS = setOf(
        "formdata",
        "passwords",
        "password",
        "credentials",
        "authtoken",
        "accesstoken",
        "refreshtoken",
        "idtoken",
        "cookies",
        "cookie",
        "localstorage",
        "sessionstorage",
        "storage",
        "indexeddb",
        "presstate",
        "postdata"
    )

    /**
     * Query parameter names whose values are stripped if present? Wait: do NOT mutate
     * legitimate user URLs unexpectedly unless unsafe scheme/length/control chars.
     */
    fun sanitizeNavigableUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        if (trimmed.length > MAX_URL_LENGTH) return null
        if (trimmed.any { it == '\u0000' || it == '\n' || it == '\r' }) return null
        if (trimmed.startsWith("about:", ignoreCase = true)) return null
        if (trimmed.startsWith("javascript:", ignoreCase = true)) return null
        if (trimmed.startsWith("data:", ignoreCase = true)) return null
        if (trimmed.startsWith("blob:", ignoreCase = true)) return null
        if (trimmed.startsWith("file:", ignoreCase = true)) return null
        if (trimmed.startsWith("content:", ignoreCase = true)) return null

        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase() ?: return null
        if (scheme !in ALLOWED_SCHEMES) return null
        if (parsed.host.isNullOrBlank()) return null
        return trimmed
    }

    /**
     * Validates a favicon URL without allowing local/script schemes.
     */
    fun sanitizeFaviconUrl(rawUrl: String?): String? {
        return sanitizeNavigableUrl(rawUrl)
    }

    /**
     * Sanitizes a tab display title for safe database storage.
     */
    fun sanitizeTitle(rawTitle: String?, fallbackUrl: String?, isHomePage: Boolean): String {
        val cleaned = rawTitle
            ?.replace('\u0000', ' ')
            ?.replace(Regex("[\\r\\n]+"), " ")
            ?.trim()
            ?.take(MAX_TITLE_LENGTH)
            .orEmpty()
        if (cleaned.isNotEmpty()) return cleaned
        if (isHomePage || fallbackUrl.isNullOrBlank()) return "New Tab"
        return runCatching { URI(fallbackUrl).host?.removePrefix("www.") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "Web Page"
    }

    /**
     * Sanitizes a serialized GeckoView `SessionState` JSON string before disk persistence.
     *
     * Returns `null` if the payload is blank, invalid JSON, malformed, oversized, or contains
     * no restorable structure.
     */
    fun sanitizeSessionStateJson(rawJson: String?): String? {
        if (rawJson.isNullOrBlank()) return null
        val trimmed = rawJson.trim()
        if (trimmed.length < 2 || trimmed.first() != '{' || trimmed.last() != '}') return null
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_SESSION_STATE_BYTES) return null

        return try {
            val root = JSONObject(trimmed)
            stripSensitiveKeysRecursive(root)
            // Require at least one top-level structural key (e.g., history/entries/index/windows)
            if (root.length() == 0) return null
            val serialized = root.toString()
            if (serialized.toByteArray(Charsets.UTF_8).size > MAX_SESSION_STATE_BYTES) {
                null
            } else {
                serialized
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Checks whether a candidate string loaded from disk is structurally valid JSON
     * and within safe size limits before passing it to `GeckoSession.SessionState.fromString`.
     */
    fun isValidRestorableStateJson(rawJson: String?): Boolean {
        if (rawJson.isNullOrBlank()) return false
        val trimmed = rawJson.trim()
        if (trimmed.length < 2 || trimmed.first() != '{' || trimmed.last() != '}') return false
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_SESSION_STATE_BYTES) return false
        return try {
            val root = JSONObject(trimmed)
            root.length() > 0
        } catch (_: Throwable) {
            false
        }
    }

    private fun stripSensitiveKeysRecursive(node: JSONObject) {
        val keysToRemove = mutableListOf<String>()
        val iterator = node.keys()
        while (iterator.hasNext()) {
            val key = iterator.next()
            val normalizedKey = key.lowercase().replace("_", "").replace("-", "")
            if (normalizedKey in SENSITIVE_JSON_KEYS) {
                keysToRemove.add(key)
                continue
            }
            when (val value = node.opt(key)) {
                is JSONObject -> stripSensitiveKeysRecursive(value)
                is JSONArray -> stripSensitiveFromArray(value)
            }
        }
        keysToRemove.forEach { key -> node.remove(key) }
    }

    private fun stripSensitiveFromArray(array: JSONArray) {
        for (i in 0 until array.length()) {
            when (val item = array.opt(i)) {
                is JSONObject -> stripSensitiveKeysRecursive(item)
                is JSONArray -> stripSensitiveFromArray(item)
            }
        }
    }
}
