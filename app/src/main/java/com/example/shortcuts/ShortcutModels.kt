package com.example.shortcuts

import android.graphics.Bitmap

/**
 * Parsed W3C Web App Manifest metadata discovered via GeckoView's `onWebAppManifest`
 * or fetched from the website's `<link rel="manifest">` declaration.
 */
data class WebAppManifestInfo(
    val name: String,
    val shortName: String,
    val startUrl: String,
    val scopeUrl: String,
    val display: String,
    val themeColor: Int?,
    val backgroundColor: Int?,
    val iconUrl: String?,
    val manifestUrl: String?,
    val pageUrl: String
) {
    val displayLabel: String
        get() = shortName.ifBlank { name }.ifBlank { "Web App" }

    val isStandaloneDisplay: Boolean
        get() = display.lowercase() in INSTALLABLE_DISPLAY_MODES

    companion object {
        val INSTALLABLE_DISPLAY_MODES = setOf(
            "standalone",
            "fullscreen",
            "minimal-ui",
            "window-controls-overlay"
        )
    }
}

/**
 * Installation eligibility state evaluated for the current website.
 */
sealed class PwaInstallEligibility {
    data object Checking : PwaInstallEligibility()

    data class Eligible(
        val manifest: WebAppManifestInfo,
        val iconBitmap: Bitmap? = null,
        val alreadyPinned: Boolean = false
    ) : PwaInstallEligibility()

    data class NotSupported(
        val reason: String
    ) : PwaInstallEligibility()
}

/**
 * State powering the "Shortcut" bottom sheet for the active browser tab.
 */
data class ShortcutSheetUiState(
    val isVisible: Boolean = false,
    val pageUrl: String = "",
    val pageTitle: String = "",
    val displayHost: String = "",
    val editableShortcutName: String = "",
    val faviconBitmap: Bitmap? = null,
    val faviconLocalPath: String? = null,
    val pwaEligibility: PwaInstallEligibility = PwaInstallEligibility.Checking,
    val isShortcutAlreadyPinned: Boolean = false,
    val isPinSupportedByLauncher: Boolean = true,
    val isSubmitting: Boolean = false
)

enum class ShortcutKind {
    INSTALLED_WEB_APP,
    HOME_SCREEN_SHORTCUT
}

/**
 * Outcome returned synchronously from [VeyraShortcutManager] when requesting a pinned shortcut.
 */
sealed class ShortcutPinOutcome {
    data class PinRequested(val label: String, val kind: ShortcutKind) : ShortcutPinOutcome()
    data class AlreadyPinnedUpdated(val label: String, val kind: ShortcutKind) : ShortcutPinOutcome()
    data class UnsupportedLauncher(val message: String) : ShortcutPinOutcome()
    data class Failed(val message: String) : ShortcutPinOutcome()
}

/**
 * Confirmation event broadcast by Android when the user accepts the system pin dialog.
 */
data class ShortcutPinnedEvent(
    val label: String,
    val kind: ShortcutKind
)
