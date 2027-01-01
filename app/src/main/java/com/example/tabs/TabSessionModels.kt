package com.example.tabs

/**
 * Immutable local snapshot of a single normal (non-incognito) browser tab
 * prepared for persistent Room storage and automatic session restore.
 */
data class PersistedTabRecord(
    val tabId: String,
    val url: String,
    val lastValidUrl: String,
    val title: String,
    val faviconUrl: String? = null,
    val sessionStatePath: String? = null,
    val tabOrder: Int,
    val isHomePage: Boolean = false,
    val isDesktopMode: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val scrollY: Int = 0,
    val isSuspended: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val lastAccessedAt: Long = System.currentTimeMillis()
) {
    /**
     * Resolves the safest URL to load if serialized GeckoView session state cannot be restored.
     */
    fun resolveFallbackUrl(): String? {
        if (isHomePage) return null
        return TabSessionStateSanitizer.sanitizeNavigableUrl(url)
            ?: TabSessionStateSanitizer.sanitizeNavigableUrl(lastValidUrl)
    }
}

/**
 * Snapshot emitted by [TabManager] for debounced or immediate local persistence.
 * Never includes incognito / Ghost tabs.
 */
data class NormalSessionSnapshot(
    val tabs: List<PersistedTabRecord>,
    val activeTabId: String?,
    val capturedAt: Long = System.currentTimeMillis()
)

/**
 * Validated local session loaded on application startup.
 */
data class RestoredBrowserSession(
    val tabs: List<PersistedTabRecord>,
    val activeTabId: String?,
    val lastSavedAt: Long,
    val wasCleanExit: Boolean,
    val recoveredFromCorruption: Boolean = false
) {
    val hasRestorableTabs: Boolean
        get() = tabs.isNotEmpty()
}
