package com.example

import com.example.tabs.BrowserTab
import com.example.ui.pcmode.DesktopSpoofInjector
import com.example.ui.pcmode.SmartTabMemoryPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying:
 * 1. Persistent PC Mode Desktop Chrome User-Agent & 1280px pinch-zoom-capable viewport lock.
 * 2. Automatic mobile-subdomain rewriting (`m.`, `mobile.`, `en.m.wikipedia.org`, etc.) while
 *    preserving auth/login/API endpoints untouched.
 * 3. Smart Tab Memory Management (>5 live sessions automatically selects oldest idle background
 *    tabs to freeze while strictly protecting active, loading, and split-view tabs).
 */
class VeyraPcModePersistenceAndPerformanceTest {

    @Test
    fun desktopUserAgent_locksWindowsDesktopChrome131WithoutMobileTokens() {
        val ua = DesktopSpoofInjector.DESKTOP_CHROME_USER_AGENT
        assertTrue(ua.contains("Windows NT 10.0; Win64; x64"))
        assertTrue(ua.contains("Chrome/131.0.0.0"))
        assertFalse(ua.contains("Android", ignoreCase = true))
        assertFalse(ua.contains("Mobile", ignoreCase = true))
    }

    @Test
    fun desktopViewportMeta_locks1280pxWidthAndAllowsPinchZoom() {
        val meta = DesktopSpoofInjector.DESKTOP_SPOOF_VIEWPORT_META
        assertTrue(meta.contains("width=1280"))
        assertTrue(meta.contains("user-scalable=yes"))
        assertTrue(meta.contains("maximum-scale=5.0"))
        assertEquals(listOf(75, 100, 125), DesktopSpoofInjector.DESKTOP_ZOOM_PRESETS)
    }

    @Test
    fun rewriteMobileSubdomainToDesktop_rewritesCommonMobileDomainsPreservingPathAndQuery() {
        assertEquals(
            "https://www.youtube.com/watch?v=abc123&t=42s",
            DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("https://m.youtube.com/watch?v=abc123&t=42s")
        )
        assertEquals(
            "https://www.facebook.com/groups/dev?ref=share",
            DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("https://m.facebook.com/groups/dev?ref=share")
        )
        assertEquals(
            "https://x.com/home",
            DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("https://mobile.twitter.com/home")
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/Windows",
            DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("https://en.m.wikipedia.org/wiki/Windows")
        )
        assertEquals(
            "https://www.reddit.com/r/androiddev",
            DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("https://m.reddit.com/r/androiddev")
        )
        assertEquals(
            "https://news.example.com/article",
            DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("https://mobile.news.example.com/article")
        )
    }

    @Test
    fun rewriteMobileSubdomainToDesktop_skipsDesktopUrlsAndAuthEndpoints() {
        assertNull(DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("https://www.youtube.com/watch?v=123"))
        assertNull(DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("https://github.com/explore"))
        assertNull(DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("https://m.example.com/oauth/authorize"))
        assertNull(DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("https://mobile.example.com/login"))
        assertNull(DesktopSpoofInjector.rewriteMobileSubdomainToDesktop("about:blank"))
    }

    @Test
    fun smartTabMemoryPolicy_suspendsOldestIdleTabsWhenOverFiveLiveSessions() {
        val now = 1_000_000L
        val candidates = (1..8).map { i ->
            SmartTabMemoryPolicy.TabSessionCandidate(
                tabId = "tab_$i",
                lastAccessedAt = now + i * 1_000L, // tab_1 is oldest, tab_8 is newest
                isActive = (i == 8),
                isLoading = (i == 2), // tab_2 is actively loading -> protected
                isProtected = (i == 3) // e.g., Split-View secondary pane -> protected
            )
        }

        val toSuspend = SmartTabMemoryPolicy.selectTabIdsToSuspend(
            openSessions = candidates,
            maxWarmSessions = 5
        )

        // 8 live sessions - 5 max = 3 tabs should be suspended:
        // Oldest eligible order is: tab_1 (1000), [tab_2 loading skipped], [tab_3 protected skipped], tab_4 (4000), tab_5 (5000)
        assertEquals(listOf("tab_1", "tab_4", "tab_5"), toSuspend)
    }

    @Test
    fun smartTabMemoryPolicy_doesNothingAtOrBelowFiveLiveSessions() {
        val candidates = (1..5).map { i ->
            SmartTabMemoryPolicy.TabSessionCandidate(
                tabId = "tab_$i",
                lastAccessedAt = i * 100L,
                isActive = (i == 5),
                isLoading = false
            )
        }
        val toSuspend = SmartTabMemoryPolicy.selectTabIdsToSuspend(
            openSessions = candidates,
            maxWarmSessions = 5
        )
        assertTrue(toSuspend.isEmpty())
    }
}
