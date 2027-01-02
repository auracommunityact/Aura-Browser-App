package com.example.tabs

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.SslErrorHandler
import com.example.security.CertificateDetails
import com.example.security.SiteSecurityState
import com.example.security.WebErrorCategory
import com.example.shortcuts.WebAppManifestInfo
import org.mozilla.geckoview.GeckoSession
import java.util.UUID

data class WebErrorState(
    val errorCode: Int,
    val description: String,
    val failingUrl: String,
    val category: WebErrorCategory = WebErrorCategory.GENERIC_NETWORK,
    val title: String = "Page Could Not Be Loaded",
    val technicalDetails: String = "",
    val threatType: String? = null,
    val certificate: CertificateDetails? = null
)

data class PendingSslError(
    val url: String,
    val errorSummary: String,
    val handler: SslErrorHandler
)

data class PendingGoogleOAuthPrompt(
    val id: String = UUID.randomUUID().toString(),
    val tabId: String,
    val oauthUrl: String,
    val parentUrl: String?,
    val preferredSiteUrl: String,
    val siteDisplayHost: String,
    val isYouTube: Boolean,
    val isFromPopup: Boolean
)

/**
 * Live child popup [GeckoSession] opened via `NavigationDelegate.onNewSession`.
 * Keeps `window.opener` and `window.postMessage` intact for OAuth, SSO, and login popups.
 */
data class ActivePopupWindow(
    val id: String = UUID.randomUUID().toString(),
    val parentTabId: String,
    val session: GeckoSession,
    val url: String = "",
    val title: String = "Sign-In Window",
    val progress: Int = 0,
    val isLoading: Boolean = true,
    val isSecure: Boolean = false,
    val canGoBack: Boolean = false
)

/**
 * Represents a website `<input type="file">` request from GeckoView's `PromptDelegate.onFilePrompt`.
 */
data class PendingFileUploadRequest(
    val id: String = UUID.randomUUID().toString(),
    val mimeTypes: List<String>,
    val allowMultiple: Boolean,
    val onFilesSelected: (Array<Uri>?) -> Unit
)

data class GeckoChoiceOption(
    val id: String,
    val label: String,
    val selected: Boolean,
    val disabled: Boolean,
    val isSeparator: Boolean = false
)

data class FedCmProviderOption(
    val id: Int,
    val name: String,
    val domain: String
)

data class FedCmAccountOption(
    val id: Int,
    val name: String,
    val email: String
)

/**
 * Unified model for GeckoView `PromptDelegate` dialogs (alerts, confirmations, JS prompts,
 * HTML `<select>` dropdowns, before-unload/repost confirmations, and HTTP basic auth).
 * All callback lambdas are single-resolution safe.
 */
sealed class PendingGeckoPrompt {
    abstract val id: String
    abstract val originHost: String
    abstract val title: String
    abstract val message: String
    abstract fun dismiss()

    data class Alert(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val title: String,
        override val message: String,
        val onDismissCallback: () -> Unit
    ) : PendingGeckoPrompt() {
        override fun dismiss() = onDismissCallback()
    }

    data class Confirm(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val title: String,
        override val message: String,
        val positiveLabel: String = "OK",
        val negativeLabel: String = "Cancel",
        val onResult: (Boolean) -> Unit
    ) : PendingGeckoPrompt() {
        override fun dismiss() = onResult(false)
    }

    data class TextInput(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val title: String,
        override val message: String,
        val defaultValue: String,
        val onResult: (String?) -> Unit
    ) : PendingGeckoPrompt() {
        override fun dismiss() = onResult(null)
    }

    data class Choice(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val title: String,
        override val message: String,
        val options: List<GeckoChoiceOption>,
        val isMultiple: Boolean,
        val onConfirmIds: (List<String>) -> Unit,
        val onDismissCallback: () -> Unit
    ) : PendingGeckoPrompt() {
        override fun dismiss() = onDismissCallback()
    }

    data class BasicAuth(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val title: String,
        override val message: String,
        val passwordOnly: Boolean,
        val initialUsername: String,
        val onConfirmCredentials: (username: String, password: String) -> Unit,
        val onDismissCallback: () -> Unit
    ) : PendingGeckoPrompt() {
        override fun dismiss() = onDismissCallback()
    }

    data class FedCmProviderSelector(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val title: String,
        override val message: String,
        val providers: List<FedCmProviderOption>,
        val onSelectProvider: (Int) -> Unit,
        val onDismissCallback: () -> Unit
    ) : PendingGeckoPrompt() {
        override fun dismiss() = onDismissCallback()
    }

    data class FedCmAccountSelector(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val title: String,
        override val message: String,
        val providerName: String,
        val providerDomain: String,
        val accounts: List<FedCmAccountOption>,
        val onSelectAccount: (Int) -> Unit,
        val onDismissCallback: () -> Unit
    ) : PendingGeckoPrompt() {
        override fun dismiss() = onDismissCallback()
    }

    data class FedCmPrivacyPolicy(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val title: String,
        override val message: String,
        val providerDomain: String,
        val privacyPolicyUrl: String?,
        val termsOfServiceUrl: String?,
        val onDecision: (Boolean) -> Unit
    ) : PendingGeckoPrompt() {
        override fun dismiss() = onDecision(false)
    }
}

/**
 * Rich web element metadata reported by GeckoView `ContentDelegate.onContextMenu`
 * when the user long-presses or right-clicks a link, image, or media element.
 */
data class WebContextMenuRequest(
    val tabId: String,
    val screenX: Int,
    val screenY: Int,
    val linkUri: String? = null,
    val linkTitle: String? = null,
    val mediaUri: String? = null,
    val isImage: Boolean = false,
    val pageUri: String = ""
)

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = "",
    val title: String = "New Tab",
    val isIncognito: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val isSecure: Boolean = false,
    val securityState: SiteSecurityState = SiteSecurityState(),
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isHomePage: Boolean = true,
    val isSuspended: Boolean = false,
    val favicon: Bitmap? = null,
    val previewBitmap: Bitmap? = null,
    val previewUpdatedAt: Long = 0L,
    val errorState: WebErrorState? = null,
    val pendingSslError: PendingSslError? = null,
    val webAppManifest: WebAppManifestInfo? = null,
    val ghostIdentityId: String? = null,
    val ghostContextId: String? = null,
    val lastValidUrl: String = "",
    val faviconUrl: String? = null,
    val sessionStatePath: String? = null,
    val scrollY: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val lastAccessedAt: Long = System.currentTimeMillis()
)
