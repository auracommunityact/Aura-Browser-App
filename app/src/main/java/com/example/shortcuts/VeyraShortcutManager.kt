package com.example.shortcuts

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import com.example.MainActivity
import com.example.webapp.WebAppActivity
import java.security.MessageDigest

/**
 * Native Android Shortcut & Web App Installer for VEYRA Browser.
 *
 * Uses Android's official [ShortcutManagerCompat] API (`minSdk = 26`, API 26–36):
 * - **Option 1 (Install App):** Pins a standalone Web App launcher icon targeting [WebAppActivity]
 *   with the PWA's manifest name, start URL, scope, theme color, display mode, and adaptive icon.
 * - **Option 2 (Create Shortcut):** Pins a Home Screen shortcut targeting [MainActivity] with
 *   the exact preserved website URL, user-editable label, and website favicon so tapping it opens
 *   directly in VEYRA Browser.
 * - **Duplicate Prevention:** Computes deterministic SHA-256 IDs per `(kind, canonicalUrl)` and
 *   checks `ShortcutManager.pinnedShortcuts` before pinning. Existing pinned shortcuts are cleanly
 *   updated in place via `updateShortcuts` rather than creating duplicates.
 */
class VeyraShortcutManager(
    private val context: Context
) {
    private val appContext: Context = context.applicationContext

    fun isPinShortcutSupported(): Boolean {
        return runCatching {
            ShortcutManagerCompat.isRequestPinShortcutSupported(appContext)
        }.getOrDefault(false)
    }

    /**
     * Checks whether a pinned shortcut with the same deterministic ID already exists on the
     * user's Android Home Screen launcher.
     */
    fun isAlreadyPinned(url: String, kind: ShortcutKind): Boolean {
        val targetId = buildDeterministicShortcutId(url, kind)
        return getPinnedShortcutIds().contains(targetId)
    }

    /**
     * Installs an eligible PWA as a standalone VEYRA Web App on the Android Home Screen.
     */
    fun installWebApp(
        manifest: WebAppManifestInfo,
        iconBitmap: Bitmap?
    ): ShortcutPinOutcome {
        val startUrl = manifest.startUrl.trim()
        if (!WebAppManifestInspector.isSecurePwaOrigin(startUrl)) {
            return ShortcutPinOutcome.Failed("Web app installation requires a secure HTTPS URL.")
        }
        val cleanLabel = sanitizeShortcutLabel(manifest.displayLabel, fallback = "Web App")
        val shortcutId = buildDeterministicShortcutId(startUrl, ShortcutKind.INSTALLED_WEB_APP)
        val launchIntent = buildWebAppLaunchIntent(manifest, cleanLabel)

        val icon = ShortcutIconRenderer.buildAdaptiveShortcutIcon(
            context = appContext,
            sourceBitmap = iconBitmap,
            label = cleanLabel,
            accentColor = manifest.backgroundColor ?: manifest.themeColor
        )

        val shortcutInfo = ShortcutInfoCompat.Builder(appContext, shortcutId)
            .setShortLabel(cleanLabel)
            .setLongLabel(sanitizeShortcutLabel(manifest.name, fallback = cleanLabel, maxLen = 48))
            .setIcon(icon)
            .setIntent(launchIntent)
            .build()

        return pinOrUpdateShortcut(
            shortcutId = shortcutId,
            shortcutInfo = shortcutInfo,
            label = cleanLabel,
            kind = ShortcutKind.INSTALLED_WEB_APP
        )
    }

    /**
     * Creates a native Android Home Screen shortcut that opens [exactUrl] inside VEYRA Browser.
     */
    fun createWebsiteShortcut(
        exactUrl: String,
        customLabel: String,
        faviconBitmap: Bitmap?
    ): ShortcutPinOutcome {
        val safeUrl = exactUrl.trim()
        if (!WebAppManifestInspector.isHttpOrHttpsUrl(safeUrl)) {
            return ShortcutPinOutcome.Failed("Only HTTP and HTTPS websites can be pinned to the Home Screen.")
        }

        val hostFallback = runCatching { Uri.parse(safeUrl).host.orEmpty() }
            .getOrDefault("")
            .removePrefix("www.")
            .ifBlank { "Website" }
        val cleanLabel = sanitizeShortcutLabel(customLabel, fallback = hostFallback)
        val shortcutId = buildDeterministicShortcutId(safeUrl, ShortcutKind.HOME_SCREEN_SHORTCUT)
        val launchIntent = buildBrowserShortcutLaunchIntent(safeUrl)

        val icon = ShortcutIconRenderer.buildAdaptiveShortcutIcon(
            context = appContext,
            sourceBitmap = faviconBitmap,
            label = cleanLabel
        )

        val shortcutInfo = ShortcutInfoCompat.Builder(appContext, shortcutId)
            .setShortLabel(cleanLabel)
            .setLongLabel(cleanLabel)
            .setIcon(icon)
            .setIntent(launchIntent)
            .build()

        return pinOrUpdateShortcut(
            shortcutId = shortcutId,
            shortcutInfo = shortcutInfo,
            label = cleanLabel,
            kind = ShortcutKind.HOME_SCREEN_SHORTCUT
        )
    }

    private fun pinOrUpdateShortcut(
        shortcutId: String,
        shortcutInfo: ShortcutInfoCompat,
        label: String,
        kind: ShortcutKind
    ): ShortcutPinOutcome {
        if (!isPinShortcutSupported()) {
            return ShortcutPinOutcome.UnsupportedLauncher(
                "Your current Android home launcher does not support pinned shortcuts."
            )
        }

        // Prevent duplicate Home Screen shortcuts: update existing pinned shortcut cleanly in place
        if (getPinnedShortcutIds().contains(shortcutId)) {
            val updated = runCatching {
                ShortcutManagerCompat.updateShortcuts(appContext, listOf(shortcutInfo))
            }.getOrDefault(false)
            return if (updated) {
                ShortcutPinOutcome.AlreadyPinnedUpdated(label = label, kind = kind)
            } else {
                ShortcutPinOutcome.Failed("This shortcut is already on your Home Screen.")
            }
        }

        val callbackIntent = Intent(appContext, ShortcutPinResultReceiver::class.java).apply {
            action = ShortcutPinResultReceiver.ACTION_SHORTCUT_PINNED
            putExtra(ShortcutPinResultReceiver.EXTRA_PINNED_LABEL, label)
            putExtra(ShortcutPinResultReceiver.EXTRA_PINNED_KIND, kind.name)
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val successCallback = PendingIntent.getBroadcast(
            appContext,
            shortcutId.hashCode(),
            callbackIntent,
            pendingFlags
        )

        return try {
            val accepted = ShortcutManagerCompat.requestPinShortcut(
                appContext,
                shortcutInfo,
                successCallback.intentSender
            )
            if (accepted) {
                ShortcutPinOutcome.PinRequested(label = label, kind = kind)
            } else {
                ShortcutPinOutcome.UnsupportedLauncher(
                    "Unable to pin shortcut on this device launcher."
                )
            }
        } catch (sec: SecurityException) {
            ShortcutPinOutcome.Failed(
                "Home Screen shortcut permission was blocked by the device launcher."
            )
        } catch (t: Throwable) {
            ShortcutPinOutcome.Failed(
                "Could not create shortcut (${t.javaClass.simpleName})."
            )
        }
    }

    internal fun buildBrowserShortcutLaunchIntent(exactUrl: String): Intent {
        return Intent(appContext, MainActivity::class.java).apply {
            action = ACTION_OPEN_SHORTCUT
            data = Uri.parse(exactUrl)
            putExtra(EXTRA_SHORTCUT_URL, exactUrl)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    }

    internal fun buildWebAppLaunchIntent(
        manifest: WebAppManifestInfo,
        label: String
    ): Intent {
        return Intent(appContext, WebAppActivity::class.java).apply {
            action = ACTION_OPEN_WEB_APP
            data = Uri.parse(manifest.startUrl)
            putExtra(EXTRA_SHORTCUT_URL, manifest.startUrl)
            putExtra(EXTRA_WEB_APP_SCOPE, manifest.scopeUrl)
            putExtra(EXTRA_WEB_APP_TITLE, label)
            putExtra(EXTRA_WEB_APP_DISPLAY, manifest.display)
            manifest.themeColor?.let { putExtra(EXTRA_WEB_APP_THEME_COLOR, it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        }
    }

    private fun getPinnedShortcutIds(): Set<String> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = appContext.getSystemService(ShortcutManager::class.java)
                manager?.pinnedShortcuts?.mapNotNull { it.id }?.toSet().orEmpty()
            } else {
                emptySet()
            }
        }.getOrDefault(emptySet())
    }

    companion object {
        const val ACTION_OPEN_SHORTCUT = "com.veyra.aurastudio.action.OPEN_SHORTCUT"
        const val ACTION_OPEN_WEB_APP = "com.veyra.aurastudio.action.OPEN_WEB_APP"
        const val EXTRA_SHORTCUT_URL = "extra_shortcut_url"
        const val EXTRA_WEB_APP_SCOPE = "extra_web_app_scope"
        const val EXTRA_WEB_APP_TITLE = "extra_web_app_title"
        const val EXTRA_WEB_APP_DISPLAY = "extra_web_app_display"
        const val EXTRA_WEB_APP_THEME_COLOR = "extra_web_app_theme_color"

        /**
         * Builds a deterministic, collision-resistant Android shortcut ID from `(kind, url)`
         * so repeated attempts for the same page update the existing shortcut instead of creating
         * Home Screen duplicates.
         */
        fun buildDeterministicShortcutId(url: String, kind: ShortcutKind): String {
            val prefix = when (kind) {
                ShortcutKind.INSTALLED_WEB_APP -> "veyra_pwa_"
                ShortcutKind.HOME_SCREEN_SHORTCUT -> "veyra_shortcut_"
            }
            val normalized = url.trim()
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(normalized.toByteArray(Charsets.UTF_8))
                .take(12)
                .joinToString("") { "%02x".format(it) }
            return "$prefix$digest"
        }

        fun sanitizeShortcutLabel(
            rawLabel: String?,
            fallback: String,
            maxLen: Int = 28
        ): String {
            val cleaned = rawLabel.orEmpty()
                .replace(Regex("[\\r\\n\\t]+"), " ")
                .trim()
            val chosen = cleaned.ifBlank { fallback }
            return if (chosen.length > maxLen) {
                chosen.take(maxLen - 1).trimEnd() + "…"
            } else {
                chosen
            }
        }
    }
}
