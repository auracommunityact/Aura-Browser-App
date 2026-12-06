package com.example.browser

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import com.example.permissions.OriginNormalizer

/**
 * Launches secure Chrome Custom Tabs (or falls back to the device browser) styled in Aura Browser branding.
 *
 * Used for Google OAuth / YouTube Google Login and websites requiring a full browser session
 * outside embedded Android WebView.
 */
object CustomTabAuthLauncher {

    private val preferredCustomTabPackages = listOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.sec.android.app.sbrowser",
        "org.mozilla.firefox"
    )

    fun launchSecureTab(context: Context, rawUrl: String): Result<String> {
        if (!OriginNormalizer.isSafeNavigationUrl(rawUrl)) {
            WebAuthDiagnostics.logRedirectFailure("custom_tab", rawUrl, "Blocked unsafe URL for Custom Tab")
            return Result.failure(IllegalArgumentException("Only secure http(s) URLs can be opened in a Custom Tab."))
        }

        val uri = Uri.parse(rawUrl)
        val colorSchemeParams = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(Color.parseColor("#111827"))
            .setSecondaryToolbarColor(Color.parseColor("#1F2937"))
            .setNavigationBarColor(Color.parseColor("#111827"))
            .build()

        val customTabsIntent = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(colorSchemeParams)
            .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
            .setShowTitle(true)
            .setUrlBarHidingEnabled(false)
            .setShareState(CustomTabsIntent.SHARE_STATE_ON)
            .build()

        val providerPackage = try {
            CustomTabsClient.getPackageName(context, preferredCustomTabPackages, true)
                ?: CustomTabsClient.getPackageName(context, null)
        } catch (_: Exception) {
            null
        }

        if (providerPackage != null) {
            customTabsIntent.intent.setPackage(providerPackage)
        }
        if (context !is Activity) {
            customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            customTabsIntent.launchUrl(context, uri)
            Result.success(providerPackage ?: "custom_tabs")
        } catch (e: Exception) {
            WebAuthDiagnostics.logRedirectFailure("custom_tab", rawUrl, "CustomTabs launch failed; trying ACTION_VIEW")
            try {
                val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                Result.success("external_browser")
            } catch (e2: Exception) {
                WebAuthDiagnostics.logRedirectFailure("custom_tab", rawUrl, "No external browser available")
                Result.failure(e2)
            }
        }
    }
}
