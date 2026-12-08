package com.example.ui.pcmode

import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings

/**
 * Desktop Environment Spoofing & WebView Tuning configuration for VEYRA PC Mode.
 *
 * Ensures heavy desktop-first web apps (such as Photopea, Figma, VS Code Web, and WebGL editors)
 * always serve their full desktop UI with fine-pointer mouse interactions instead of downgrading
 * to mobile/touch layouts:
 * - Modern Desktop Chrome User-Agent (`Windows NT 10.0; Win64; x64; Chrome/131.0.0.0`)
 * - Wide desktop viewport scaling (`VIEWPORT_MODE_DESKTOP`, 1280px minimum desktop width)
 * - Early `document_start` capability spoofing via the built-in PC Mode WebExtension:
 *   `navigator.maxTouchPoints = 0`, `navigator.platform = "Win32"`, `navigator.userAgentData`
 *   with `mobile = false`, and `window.matchMedia` reporting `(pointer: fine)` and `(hover: hover)`.
 */
object DesktopSpoofInjector {

    const val DESKTOP_CHROME_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    const val DESKTOP_VIEWPORT_WIDTH_PX = 1280

    const val DESKTOP_SPOOF_VIEWPORT_META =
        "width=1280, initial-scale=1.0, minimum-scale=1.0, maximum-scale=1.0, user-scalable=no"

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
     * Live-updates an already-open [GeckoSession] when toggling between Desktop PC Mode and Mobile Mode.
     */
    fun applyToLiveSession(session: GeckoSession, isDesktopMode: Boolean) {
        session.settings.userAgentMode = if (isDesktopMode) {
            GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        }
        session.settings.viewportMode = if (isDesktopMode) {
            GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        }
        session.settings.userAgentOverride = if (isDesktopMode) {
            DESKTOP_CHROME_USER_AGENT
        } else {
            null
        }
    }
}
