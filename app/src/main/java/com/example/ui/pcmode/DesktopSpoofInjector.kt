package com.example.ui.pcmode

import android.net.Uri
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import java.util.Locale

/**
 * Desktop Environment Spoofing, Mobile-Subdomain Guard, and Smart Tab Memory Policy
 * for VEYRA Browser PC Mode.
 *
 * Guarantees that while PC Mode is active (`isPcModeEnabled == true`):
 * - Every tab, redirect, cross-domain navigation, and spawned `target="_blank"` / `window.open()`
 *   window locks the modern Windows Desktop Chrome User-Agent and Desktop Viewport.
 * - Mobile subdomain redirects (`m.`, `mobile.`, `touch.`, `*.m.wikipedia.org`) are rewritten
 *   to their desktop equivalents with loop protection.
 * - Background tabs beyond [SmartTabMemoryPolicy.MAX_ACTIVE_SESSIONS] are automatically suspended
 *   to keep RAM low and tab switching instant.
 */
object DesktopSpoofInjector {

    const val DESKTOP_CHROME_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    const val DESKTOP_VIEWPORT_WIDTH_PX = 1280

    const val DESKTOP_SPOOF_VIEWPORT_META =
        "width=1280, initial-scale=1.0, maximum-scale=5.0, user-scalable=yes"

    val DESKTOP_ZOOM_PRESETS: List<Int> = listOf(75, 100, 125)

    private val MOBILE_PREFIX_EXACT_REWRITES = mapOf(
        "m.youtube.com" to "www.youtube.com",
        "m.facebook.com" to "www.facebook.com",
        "mbasic.facebook.com" to "www.facebook.com",
        "touch.facebook.com" to "www.facebook.com",
        "mobile.twitter.com" to "x.com",
        "m.twitter.com" to "x.com",
        "mobile.x.com" to "x.com",
        "m.reddit.com" to "www.reddit.com",
        "m.twitch.tv" to "www.twitch.tv",
        "m.imdb.com" to "www.imdb.com",
        "m.aliexpress.com" to "www.aliexpress.com",
        "m.ebay.com" to "www.ebay.com",
        "m.yelp.com" to "www.yelp.com",
        "m.soundcloud.com" to "soundcloud.com",
        "m.vimeo.com" to "vimeo.com"
    )

    private val SKIP_MOBILE_REWRITE_HOST_TOKENS = listOf(
        "auth", "login", "signin", "oauth", "sso", "accounts.", "id.", "api.", "mail.", "maps.", "music."
    )

    private val SKIP_MOBILE_REWRITE_PATH_TOKENS = listOf(
        "/oauth", "/login", "/signin", "/sign-in", "/sso", "/auth/"
    )

    /**
     * Rewrites known mobile subdomains (`m.`, `mobile.`, `touch.`, `<lang>.m.wikipedia.org`)
     * to their desktop host equivalents when PC Mode is active.
     *
     * Returns `null` when the URL is already a desktop URL, non-HTTP(S), or an auth/API endpoint.
     */
    fun rewriteMobileSubdomainToDesktop(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }

        val parsed = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return null
        val host = parsed.host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: return null
        val pathLower = parsed.rawPath?.lowercase(Locale.US).orEmpty()

        // Never rewrite sensitive auth/login/API endpoints
        if (SKIP_MOBILE_REWRITE_HOST_TOKENS.any { token ->
                host.startsWith(token) || host.contains(".$token")
            } || SKIP_MOBILE_REWRITE_PATH_TOKENS.any { token ->
                pathLower == token || pathLower.startsWith("$token/") || pathLower.contains(token)
            }
        ) {
            return null
        }

        // 1. Exact high-traffic mobile host mappings
        val exactDesktopHost = MOBILE_PREFIX_EXACT_REWRITES[host]
        if (exactDesktopHost != null && exactDesktopHost != host) {
            return replaceHostSafely(parsed, exactDesktopHost)
        }

        // 2. Wikipedia / Wikimedia mobile pattern: e.g. en.m.wikipedia.org -> en.wikipedia.org
        if (host.contains(".m.wikipedia.org") || host.contains(".m.wiktionary.org") || host.contains(".m.wikibooks.org")) {
            val desktopWikiHost = host.replaceFirst(".m.", ".")
            if (desktopWikiHost != host) {
                return replaceHostSafely(parsed, desktopWikiHost)
            }
        }

        // 3. Generic m.<domain>.<tld> or mobile.<domain>.<tld> or touch.<domain>.<tld>
        val labels = host.split('.')
        if (labels.size >= 3) {
            val first = labels.first()
            if (first == "m" || first == "mobile" || first == "touch") {
                val remainderLabels = labels.drop(1)
                val remainder = remainderLabels.joinToString(".")
                // Ensure remainder still has at least domain.tld (avoid rewriting m.co -> co)
                if (remainderLabels.size >= 2) {
                    val desktopHost = if (remainderLabels.size == 2) "www.$remainder" else remainder
                    return replaceHostSafely(parsed, desktopHost)
                }
            }
        }

        return null
    }

    private fun replaceHostSafely(parsed: java.net.URI, newHost: String): String? {
        val scheme = parsed.scheme ?: return null
        val rebuilt = buildString {
            append(scheme).append("://")
            if (!parsed.rawUserInfo.isNullOrEmpty()) {
                append(parsed.rawUserInfo).append('@')
            }
            append(newHost)
            if (parsed.port != -1) {
                append(':').append(parsed.port)
            }
            if (!parsed.rawPath.isNullOrEmpty()) {
                append(parsed.rawPath)
            }
            if (!parsed.rawQuery.isNullOrEmpty()) {
                append('?').append(parsed.rawQuery)
            }
            if (!parsed.rawFragment.isNullOrEmpty()) {
                append('#').append(parsed.rawFragment)
            }
        }
        return rebuilt.takeIf { it != parsed.toString() }
    }

    /**
     * Applies Desktop Chrome UA + Desktop Viewport settings directly onto a [GeckoSessionSettings.Builder].
     */
    fun applyToSessionSettingsBuilder(
        builder: GeckoSessionSettings.Builder,
        isDesktopMode: Boolean
    ): GeckoSessionSettings.Builder {
        builder
            .userAgentMode(
                if (isDesktopMode) {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                }
            )
            .viewportMode(
                if (isDesktopMode) {
                    GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                }
            )
        if (isDesktopMode) {
            builder.userAgentOverride(DESKTOP_CHROME_USER_AGENT)
        }
        return builder
    }

    /**
     * Live-updates an already-open [GeckoSession] when toggling between Desktop PC Mode and Mobile Mode,
     * or re-asserts Desktop Chrome UA + Desktop Viewport before every navigation/redirect in PC Mode.
     */
    fun applyToLiveSession(session: GeckoSession, isDesktopMode: Boolean) {
        val targetUaMode = if (isDesktopMode) {
            GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        }
        val targetViewportMode = if (isDesktopMode) {
            GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        }
        val targetUaOverride = if (isDesktopMode) DESKTOP_CHROME_USER_AGENT else null

        runCatching {
            val settings = session.settings
            if (settings.userAgentMode != targetUaMode) {
                settings.userAgentMode = targetUaMode
            }
            if (settings.viewportMode != targetViewportMode) {
                settings.viewportMode = targetViewportMode
            }
            if (settings.userAgentOverride != targetUaOverride) {
                settings.userAgentOverride = targetUaOverride
            }
        }
    }
}

/**
 * Smart Tab Memory Management policy for ultra-fast PC Mode performance:
 * Keeps up to [MAX_WARM_SESSIONS] most recently used tabs warm in memory and identifies
 * older background tabs to freeze/suspend automatically so RAM stays low and switching is instant.
 */
object SmartTabMemoryPolicy {

    const val MAX_WARM_SESSIONS = 5
    const val DEFAULT_IDLE_SUSPEND_MS = 5L * 60L * 1000L // 5 minutes inactive

    data class TabSessionCandidate(
        val tabId: String,
        val lastAccessedAt: Long,
        val isActive: Boolean,
        val isLoading: Boolean,
        val isProtected: Boolean = false
    )

    /**
     * Returns the list of background tab IDs that should be suspended/frozen to stay
     * within [maxWarmSessions] or when inactive longer than [idleThresholdMs].
     * Never suspends the active tab, currently loading tabs, or explicitly protected tabs.
     */
    fun selectTabIdsToSuspend(
        openSessions: List<TabSessionCandidate>,
        maxWarmSessions: Int = MAX_WARM_SESSIONS,
        nowMs: Long = System.currentTimeMillis(),
        idleThresholdMs: Long = Long.MAX_VALUE
    ): List<String> {
        val eligible = openSessions
            .filter { !it.isActive && !it.isLoading && !it.isProtected }
            .sortedBy { it.lastAccessedAt }

        val toSuspend = LinkedHashSet<String>()

        // 1. Suspend tabs that have been idle in the background past the idle threshold
        if (idleThresholdMs < Long.MAX_VALUE) {
            eligible.forEach { candidate ->
                if ((nowMs - candidate.lastAccessedAt) >= idleThresholdMs) {
                    toSuspend.add(candidate.tabId)
                }
            }
        }

        // 2. Enforce strict warm session cap for RAM efficiency
        val remainingOpen = openSessions.size - toSuspend.size
        if (remainingOpen > maxWarmSessions) {
            val excessCount = remainingOpen - maxWarmSessions
            eligible
                .filter { it.tabId !in toSuspend }
                .take(excessCount)
                .forEach { toSuspend.add(it.tabId) }
        }

        return toSuspend.toList()
    }
}
