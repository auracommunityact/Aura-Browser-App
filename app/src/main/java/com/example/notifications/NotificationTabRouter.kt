package com.example.notifications

import com.example.permissions.OriginNormalizer

/**
 * Lightweight descriptor of an open normal-mode tab used by [NotificationTabRouter]
 * to route notification taps without duplicating tabs or causing unnecessary reloads.
 */
data class NotificationRoutableTab(
    val id: String,
    val url: String,
    val isIncognito: Boolean,
    val isHomePage: Boolean
)

sealed interface NotificationRouteAction {
    data object BlockUnsafe : NotificationRouteAction
    data class FocusExistingNoReload(val tabId: String) : NotificationRouteAction
    data class NavigateExistingTab(val tabId: String, val url: String) : NotificationRouteAction
    data class OpenNewTab(val url: String) : NotificationRouteAction
}

object NotificationTabRouter {
    /**
     * Resolves how tapping a website notification should navigate in the browser:
     * 1. Reject unsafe/non-http(s) URLs (`javascript:`, `file:`, `content:`, etc.).
     * 2. Ignore Incognito tabs completely (never cross normal notifications into private tabs).
     * 3. If the exact URL is already open in a normal tab, focus it with zero reload/duplicate.
     * 4. If a normal tab shares the same origin (`scheme + host + port`), reuse it instead of duplicating.
     * 5. If a blank normal Home tab is open, reuse it.
     * 6. Otherwise open exactly one new normal tab.
     */
    fun resolve(
        rawUrl: String?,
        openTabs: List<NotificationRoutableTab>
    ): NotificationRouteAction {
        if (rawUrl.isNullOrBlank() || !OriginNormalizer.isSafeNavigationUrl(rawUrl)) {
            return NotificationRouteAction.BlockUnsafe
        }
        val cleanUrl = rawUrl.trim()
        val normalTabs = openTabs.filter { !it.isIncognito }

        val exactMatch = normalTabs.firstOrNull {
            !it.isHomePage && it.url.trimEnd('/') == cleanUrl.trimEnd('/')
        }
        if (exactMatch != null) {
            return NotificationRouteAction.FocusExistingNoReload(exactMatch.id)
        }

        val sameOriginMatch = normalTabs.firstOrNull {
            !it.isHomePage && OriginNormalizer.isSameOrigin(it.url, cleanUrl)
        }
        if (sameOriginMatch != null) {
            return NotificationRouteAction.NavigateExistingTab(sameOriginMatch.id, cleanUrl)
        }

        val homeTab = normalTabs.firstOrNull { it.isHomePage }
        if (homeTab != null) {
            return NotificationRouteAction.NavigateExistingTab(homeTab.id, cleanUrl)
        }

        return NotificationRouteAction.OpenNewTab(cleanUrl)
    }
}
