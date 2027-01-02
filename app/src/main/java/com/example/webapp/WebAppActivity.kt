package com.example.webapp

import android.app.ActivityManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.MainActivity
import com.example.R
import com.example.browser.GeckoRuntimeProvider
import com.example.browser.GeckoViewAuthConfigurator
import com.example.browser.GeckoWebAuthnActivityDelegate
import com.example.designsystem.VeyraLoadingIndicator
import com.example.permissions.OriginNormalizer
import com.example.search.SearchUrlResolver
import com.example.shortcuts.VeyraShortcutManager
import com.example.shortcuts.WebAppManifestInspector
import com.example.ui.theme.VeyraBrowserTheme
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView

/**
 * Standalone Progressive Web App (PWA) host Activity powered by VEYRA's shared Mozilla
 * [org.mozilla.geckoview.GeckoRuntime].
 *
 * Launching an installed web app from the Android Home Screen opens it in its own task
 * (with its own app title in Recents) without full browser chrome, while preserving VEYRA's
 * cookie jar, website logins, and WebAuthn/Passkey support. If the user navigates outside
 * the PWA's manifest scope (or when the manifest specifies `minimal-ui`), a slim origin bar
 * appears automatically with an "Open in VEYRA" action.
 */
class WebAppActivity : ComponentActivity() {

    private var geckoSession: GeckoSession? = null
    private var attachedGeckoView: GeckoView? = null

    private lateinit var webAuthnLauncher: ActivityResultLauncher<IntentSenderRequest>
    private var webAuthnBridge: GeckoWebAuthnActivityDelegate.IntentSenderLauncher? = null

    private var appTitle by mutableStateOf("Web App")
    private var currentUrl by mutableStateOf("")
    private var scopeUrl by mutableStateOf("")
    private var displayMode by mutableStateOf("standalone")
    private var isSecure by mutableStateOf(true)
    private var isLoading by mutableStateOf(true)
    private var loadProgress by mutableIntStateOf(15)
    private var canGoBack by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val targetUrl = extractValidatedStartUrl(intent)
        if (targetUrl == null) {
            finish()
            return
        }

        currentUrl = targetUrl
        scopeUrl = intent.getStringExtra(VeyraShortcutManager.EXTRA_WEB_APP_SCOPE)
            ?.takeIf { OriginNormalizer.isSafeNavigationUrl(it) }
            ?: WebAppManifestInspector.extractOrigin(targetUrl)
            ?: targetUrl
        appTitle = intent.getStringExtra(VeyraShortcutManager.EXTRA_WEB_APP_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: SearchUrlResolver.extractHost(targetUrl).ifBlank { "Web App" }
        displayMode = intent.getStringExtra(VeyraShortcutManager.EXTRA_WEB_APP_DISPLAY)
            ?.lowercase()
            ?: "standalone"
        isSecure = SearchUrlResolver.isSecureUrl(targetUrl)

        applyTaskDescription(appTitle)

        // Bind WebAuthn / Passkey bridge so passkey sign-ins work inside installed web apps
        webAuthnLauncher = registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            GeckoRuntimeProvider.webAuthnActivityDelegate.onActivityResult(result)
        }
        val bridge = GeckoWebAuthnActivityDelegate.IntentSenderLauncher { request ->
            webAuthnLauncher.launch(request)
        }
        webAuthnBridge = bridge
        GeckoRuntimeProvider.webAuthnActivityDelegate.bindActivity(this, bridge)
        GeckoRuntimeProvider.ensureActivityDelegateAttached()

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )

        val session = createStandaloneSession(targetUrl)
        geckoSession = session
        session?.loadUri(targetUrl)

        setContent {
            VeyraBrowserTheme {
                val showMinimalHeader = displayMode == "minimal-ui" ||
                    !WebAppManifestInspector.isUrlInScope(currentUrl, scopeUrl)

                WebAppScreen(
                    appTitle = appTitle,
                    currentUrl = currentUrl,
                    isSecure = isSecure,
                    isLoading = isLoading,
                    progress = loadProgress,
                    showHeaderBar = showMinimalHeader,
                    canGoBack = canGoBack,
                    onAttachView = { gv ->
                        attachedGeckoView = gv
                        session?.let { s ->
                            if (gv.session !== s) {
                                if (gv.session != null) gv.releaseSession()
                                gv.setSession(s)
                            }
                            s.setActive(true)
                        }
                    },
                    onDetachView = { gv ->
                        if (gv.session != null) {
                            runCatching { gv.releaseSession() }
                        }
                        if (attachedGeckoView === gv) {
                            attachedGeckoView = null
                        }
                    },
                    onReload = { session?.reload() },
                    onOpenInVeyra = { openCurrentUrlInMainBrowser() },
                    onGoBackOrClose = {
                        if (canGoBack) {
                            session?.goBack()
                        } else {
                            finish()
                        }
                    },
                    onClose = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val nextUrl = extractValidatedStartUrl(intent) ?: return
        currentUrl = nextUrl
        geckoSession?.loadUri(nextUrl)
    }

    override fun onStart() {
        super.onStart()
        geckoSession?.let { runCatching { it.setActive(true) } }
    }

    override fun onResume() {
        super.onResume()
        webAuthnBridge?.let {
            GeckoRuntimeProvider.webAuthnActivityDelegate.bindActivity(this, it)
        }
        GeckoRuntimeProvider.ensureActivityDelegateAttached()
        geckoSession?.let { runCatching { it.setActive(true) } }
    }

    override fun onStop() {
        super.onStop()
        if (!GeckoRuntimeProvider.webAuthnActivityDelegate.hasPendingRequest()) {
            geckoSession?.let { runCatching { it.setActive(false) } }
        }
    }

    override fun onDestroy() {
        GeckoRuntimeProvider.webAuthnActivityDelegate.unbindLauncher(
            launcher = webAuthnBridge,
            cancelInFlight = !isChangingConfigurations
        )
        webAuthnBridge = null
        runCatching {
            attachedGeckoView?.releaseSession()
            geckoSession?.stop()
            geckoSession?.close()
        }
        attachedGeckoView = null
        geckoSession = null
        super.onDestroy()
    }

    private fun extractValidatedStartUrl(intent: Intent?): String? {
        val candidate = intent?.getStringExtra(VeyraShortcutManager.EXTRA_SHORTCUT_URL)
            ?.takeIf { it.isNotBlank() }
            ?: intent?.dataString
        return candidate?.trim()?.takeIf { OriginNormalizer.isSafeNavigationUrl(it) }
    }

    private fun createStandaloneSession(initialUrl: String): GeckoSession? {
        val runtime = GeckoRuntimeProvider.getRuntimeSafely(applicationContext).getOrNull()
            ?: return null
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(false)
            .useTrackingProtection(true)
            .allowJavascript(true)
            .build()
        val session = GeckoSession(settings)

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                val safeUrl = url.orEmpty()
                if (safeUrl.isNotBlank() && safeUrl != "about:blank") {
                    currentUrl = safeUrl
                    isSecure = SearchUrlResolver.isSecureUrl(safeUrl)
                }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                this@WebAppActivity.canGoBack = canGoBack
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                val scheme = runCatching { Uri.parse(request.uri).scheme?.lowercase() }.getOrNull()
                return if (scheme in setOf("http", "https", "about", "blob", "data")) {
                    GeckoResult.fromValue(AllowOrDeny.ALLOW)
                } else {
                    GeckoResult.fromValue(AllowOrDeny.DENY)
                }
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                callback.reject()
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int> {
                val deny = GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                return GeckoResult.fromValue(deny)
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback
            ) {
                callback.reject()
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                if (url.isNotBlank() && url != "about:blank") {
                    currentUrl = url
                    isLoading = true
                    loadProgress = 12
                }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                loadProgress = progress.coerceIn(0, 100)
                isLoading = loadProgress in 1..99
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                isLoading = false
                loadProgress = if (success) 100 else 0
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
            ) {
                isSecure = securityInfo.isSecure
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                val clean = title?.trim().orEmpty()
                if (clean.isNotBlank() && appTitle == SearchUrlResolver.extractHost(initialUrl)) {
                    appTitle = clean
                }
            }

            override fun onCloseRequest(session: GeckoSession) {
                finish()
            }
        }

        session.open(runtime)
        return session
    }

    private fun openCurrentUrlInMainBrowser() {
        val target = currentUrl.takeIf { OriginNormalizer.isSafeNavigationUrl(it) } ?: return
        val intent = Intent(this, MainActivity::class.java).apply {
            action = VeyraShortcutManager.ACTION_OPEN_SHORTCUT
            data = Uri.parse(target)
            putExtra(VeyraShortcutManager.EXTRA_SHORTCUT_URL, target)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    private fun applyTaskDescription(label: String) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setTaskDescription(ActivityManager.TaskDescription.Builder().setLabel(label).build())
            } else {
                @Suppress("DEPRECATION")
                setTaskDescription(ActivityManager.TaskDescription(label))
            }
        }
    }
}

@Composable
private fun WebAppScreen(
    appTitle: String,
    currentUrl: String,
    isSecure: Boolean,
    isLoading: Boolean,
    progress: Int,
    showHeaderBar: Boolean,
    canGoBack: Boolean,
    onAttachView: (GeckoView) -> Unit,
    onDetachView: (GeckoView) -> Unit,
    onReload: () -> Unit,
    onOpenInVeyra: () -> Unit,
    onGoBackOrClose: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    BackHandler(enabled = canGoBack) {
        onGoBackOrClose()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        AnimatedVisibility(visible = showHeaderBar) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("webapp_minimal_header")
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("webapp_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.webapp_close_desc)
                            )
                        }
                        Icon(
                            imageVector = if (isSecure) Icons.Rounded.Lock else Icons.Rounded.Public,
                            contentDescription = null,
                            tint = if (isSecure) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = appTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = SearchUrlResolver.extractHost(currentUrl).ifBlank { currentUrl },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = onReload,
                            modifier = Modifier.testTag("webapp_reload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.reload_desc)
                            )
                        }
                        IconButton(
                            onClick = onOpenInVeyra,
                            modifier = Modifier.testTag("webapp_open_in_browser_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInBrowser,
                                contentDescription = stringResource(R.string.webapp_open_in_veyra_desc)
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }

        if (!showHeaderBar) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
            )
        }

        VeyraLoadingIndicator(progress = progress, visible = isLoading)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("webapp_geckoview_surface"),
                factory = { ctx ->
                    GeckoView(ctx).also { gv ->
                        GeckoViewAuthConfigurator.configureForAuthAndAutofill(gv, ctx)
                        onAttachView(gv)
                    }
                },
                update = { gv ->
                    GeckoViewAuthConfigurator.configureForAuthAndAutofill(gv, context)
                    onAttachView(gv)
                },
                onRelease = { gv ->
                    GeckoViewAuthConfigurator.clearActivityContextDelegate(gv)
                    onDetachView(gv)
                }
            )
        }
    }
}
