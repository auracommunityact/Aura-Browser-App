package com.example.links

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import com.example.permissions.OriginNormalizer

/**
 * Central configuration and helpers for Android Verified App Links and the official
 * VEYRA account deletion flow.
 */
object VeyraAppLinks {
    const val OFFICIAL_HOST = "veyra.auracommunityact.me"
    const val OFFICIAL_WEBSITE_URL = "https://veyra.auracommunityact.me/"
    const val DELETE_ACCOUNT_URL = "https://veyra.auracommunityact.me/delete-account/"

    private val preferredExternalCustomTabPackages = listOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.sec.android.app.sbrowser",
        "org.mozilla.firefox"
    )

    /**
     * Returns true only for HTTPS URLs targeting the exact official VEYRA host
     * with no spoofed userinfo authority.
     */
    fun isOfficialVeyraUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank() || !OriginNormalizer.isSafeNavigationUrl(rawUrl)) {
            return false
        }
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (uri.userInfo != null) return false
        return scheme == "https" && host == OFFICIAL_HOST
    }

    /**
     * Checks Android 12+ DomainVerificationManager to confirm whether Android has
     * verified Digital Asset Links for [host] on this app package.
     */
    fun isDomainVerified(context: Context, host: String = OFFICIAL_HOST): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return runCatching {
            val manager = context.getSystemService(DomainVerificationManager::class.java)
                ?: return false
            val userState = manager.getDomainVerificationUserState(context.packageName)
                ?: return false
            val state = userState.hostToStateMap[host]
            state == DomainVerificationUserState.DOMAIN_STATE_VERIFIED
        }.getOrDefault(false)
    }

    /**
     * Opens the official VEYRA account deletion webpage without passing any user IDs or
     * tokens. Prefers opening directly inside VEYRA Browser when Android has verified
     * the domain association; otherwise opens a secure Custom Tab or external browser
     * (excluding this package to avoid redirect loops).
     */
    fun openDeleteAccountPage(
        context: Context,
        openInVeyraBrowser: (String) -> Unit
    ): Result<String> {
        if (isDomainVerified(context, OFFICIAL_HOST)) {
            return runCatching {
                openInVeyraBrowser(DELETE_ACCOUNT_URL)
                "veyra_browser_verified_app_link"
            }
        }
        return openInExternalCustomTabOrBrowser(
            context = context,
            url = DELETE_ACCOUNT_URL,
            fallbackToSelf = { openInVeyraBrowser(DELETE_ACCOUNT_URL) }
        )
    }

    private fun openInExternalCustomTabOrBrowser(
        context: Context,
        url: String,
        fallbackToSelf: () -> Unit
    ): Result<String> {
        val uri = Uri.parse(url)
        val selfPkg = context.packageName
        val candidatePackages = preferredExternalCustomTabPackages.filter { it != selfPkg }

        val customTabProvider = runCatching {
            CustomTabsClient.getPackageName(context, candidatePackages, true)
                ?.takeIf { it != selfPkg }
                ?: CustomTabsClient.getPackageName(context, null)
                    ?.takeIf { it != selfPkg }
        }.getOrNull()

        if (customTabProvider != null) {
            val colorSchemeParams = CustomTabColorSchemeParams.Builder()
                .setToolbarColor(Color.parseColor("#071522"))
                .setSecondaryToolbarColor(Color.parseColor("#0A2238"))
                .setNavigationBarColor(Color.parseColor("#071522"))
                .build()
            val customTabsIntent = CustomTabsIntent.Builder()
                .setDefaultColorSchemeParams(colorSchemeParams)
                .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
                .setShowTitle(true)
                .setUrlBarHidingEnabled(false)
                .setShareState(CustomTabsIntent.SHARE_STATE_ON)
                .build()
            customTabsIntent.intent.setPackage(customTabProvider)
            if (context !is Activity) {
                customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launchResult = runCatching {
                customTabsIntent.launchUrl(context, uri)
                customTabProvider
            }
            if (launchResult.isSuccess) return launchResult
        }

        // Fall back to another installed browser package (never firing an ACTION_VIEW back into self)
        val externalPkg = findExternalBrowserPackage(context, uri, selfPkg)
        if (externalPkg != null) {
            val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(externalPkg)
                addCategory(Intent.CATEGORY_BROWSABLE)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val extResult = runCatching {
                context.startActivity(viewIntent)
                externalPkg
            }
            if (extResult.isSuccess) return extResult
        }

        // No external browser installed: load directly inside VEYRA Browser without Intent loop
        return runCatching {
            fallbackToSelf()
            "veyra_browser_direct_fallback"
        }
    }

    private fun findExternalBrowserPackage(context: Context, uri: Uri, selfPkg: String): String? {
        val probe = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        val pm = context.packageManager
        val resolves = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    probe,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrDefault(emptyList())
        return resolves
            .mapNotNull { it.activityInfo?.packageName }
            .firstOrNull { it != selfPkg }
    }
}
