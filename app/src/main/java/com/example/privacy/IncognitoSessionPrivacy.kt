package com.example.privacy

import android.view.Window
import android.view.WindowManager

/**
 * Unified Private = Incognito session privacy policy and Android window security controller.
 *
 * In VEYRA Browser, Private Mode and Incognito Mode are strictly identical:
 * - Zero persistence of browsing history, recent searches, closed tabs, new bookmarks, or favicons.
 * - Zero tab preview bitmap capture in memory.
 * - OS autofill disabled on GeckoView surfaces so form inputs are never learned or saved.
 * - `FLAG_SECURE` enforced on the Activity window so screenshots and Android Recents previews
 *   cannot capture private browsing content.
 * - Dark-themed Incognito UI & `prefers-color-scheme: dark` forced regardless of Light theme setting.
 */
object IncognitoSessionPrivacy {

    data class PrivacyPolicySnapshot(
        val isIncognito: Boolean,
        val persistHistory: Boolean,
        val persistRecentSearches: Boolean,
        val persistClosedTabs: Boolean,
        val persistNewBookmarks: Boolean,
        val persistFavicons: Boolean,
        val captureTabPreview: Boolean,
        val enableAutofill: Boolean,
        val enforceWindowFlagSecure: Boolean,
        val forceDarkTheme: Boolean
    )

    fun policyFor(isIncognito: Boolean): PrivacyPolicySnapshot {
        return PrivacyPolicySnapshot(
            isIncognito = isIncognito,
            persistHistory = !isIncognito,
            persistRecentSearches = !isIncognito,
            persistClosedTabs = !isIncognito,
            persistNewBookmarks = !isIncognito,
            persistFavicons = !isIncognito,
            captureTabPreview = !isIncognito,
            enableAutofill = !isIncognito,
            enforceWindowFlagSecure = isIncognito,
            forceDarkTheme = isIncognito
        )
    }

    /**
     * Applies or clears [WindowManager.LayoutParams.FLAG_SECURE] on [window] based on whether
     * a Private / Incognito tab is currently active.
     */
    fun applyWindowPrivacyFlag(window: Window?, isPrivateIncognitoActive: Boolean): Boolean {
        if (window == null) return false
        return runCatching {
            if (isPrivateIncognitoActive) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Applies full Ghost Screen / Private Storage OS-level visual privacy:
     * - [WindowManager.LayoutParams.FLAG_SECURE] to block screenshots & screen recordings.
     * - [android.app.Activity.setRecentsScreenshotEnabled] (API 33+) to block Recents snapshots.
     * - [android.app.ActivityManager.AppTask.setExcludeFromRecents] when hide-from-recents is enabled.
     */
    fun applyGhostScreenProtection(
        activity: android.app.Activity?,
        flagSecure: Boolean,
        hideFromRecents: Boolean
    ): Boolean {
        if (activity == null || activity.isFinishing || activity.isDestroyed) return false
        val windowApplied = applyWindowPrivacyFlag(activity.window, flagSecure || hideFromRecents)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                activity.setRecentsScreenshotEnabled(!(flagSecure || hideFromRecents))
            }
        }
        runCatching {
            val am = activity.getSystemService(android.app.ActivityManager::class.java)
            am?.appTasks?.firstOrNull()?.setExcludeFromRecents(hideFromRecents)
        }
        return windowApplied
    }

    fun isWindowFlagSecureSet(window: Window?): Boolean {
        if (window == null) return false
        return (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
    }
}
