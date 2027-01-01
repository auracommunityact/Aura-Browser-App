package com.example

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.assistant.AiAssistantViewModel
import com.example.ai.download.AiDownloadCenterViewModel
import com.example.ai.ui.AiAssistantDestinationHost
import com.example.ai.ui.AiDownloadCenterDestinationHost
import com.example.ai.ui.AiWebpageTextDialogHost
import com.example.ai.ui.WebpageTextAiMode
import com.example.auth.AuthSessionState
import com.example.auth.AuthViewModel
import com.example.auth.FirebaseAuthRepository
import com.example.browser.GeckoRuntimeProvider
import com.example.browser.GeckoWebAuthnActivityDelegate
import com.example.browser.WebAuthDetector
import com.example.downloads.DownloadNotificationManager
import com.example.downloads.PendingDownloadConfirmation
import com.example.navigation.AuraDestination
import com.example.notifications.WebsiteNotificationManager
import com.example.permissions.OriginNormalizer
import com.example.permissions.WebsitePermissionType
import com.example.privacy.IncognitoSessionPrivacy
import com.example.privacy.PrivacyManager
import com.example.settings.BrowserInputMode
import com.example.settings.PcModeStore
import com.example.shortcuts.VeyraShortcutManager
import com.example.tabs.PendingFileUploadRequest
import com.example.ui.BrowserViewModel
import com.example.ui.adblock.PrivateDnsAdBlockerScreen
import com.example.admin.AdminViewModel
import com.example.ui.admin.AdminControlCenterScreen
import com.example.ui.auth.AccountProfileScreen
import com.example.ui.auth.AuthLoginScreen
import com.example.ui.auth.AuthSignupScreen
import com.example.ui.auth.ForgotPasswordScreen
import com.example.ui.browser.BrowserScreen
import com.example.ui.browser.GeckoPromptDialog
import com.example.ui.browser.GoogleOAuthPromptDialog
import com.example.ui.browser.PopupGeckoOverlay
import com.example.ui.browser.ShortcutBottomSheet
import com.example.ui.downloads.ApkSecurityInstallDialog
import com.example.ui.downloads.PendingDownloadConfirmationDialog
import com.example.ui.home.HomeFeedViewModel
import com.example.ui.home.HomeScreen
import com.example.ui.library.LibraryScreen
import com.example.ui.notifications.NotificationCenterScreen
import com.example.ui.notifications.NotificationSettingsScreen
import com.example.ui.onboarding.VeyraOnboardingScreen
import com.example.ui.pcmode.DesktopWindowClosePolicy
import com.example.ui.pcmode.PcModeActivationManager
import com.example.ui.pcmode.PcModeCrashLogger
import com.example.ui.pcmode.PcModeLogContext
import com.example.ui.pcmode.PcModeRelaunchDialog
import com.example.ui.pcmode.UbuntuBootSplashScreen
import com.example.ui.pcmode.UbuntuDesktopShell
import com.example.ui.pcmode.VeyraKeyboardShortcutResolver
import com.example.ui.pcmode.VeyraShortcutAction
import com.example.ui.permissions.SiteSettingsSheet
import com.example.ui.permissions.WebsitePermissionDialog
import com.example.ui.permissions.WebsitePermissionsScreen
import com.example.premium.PremiumViewModel
import com.example.premium.RazorpayCheckoutLauncher
import com.example.privatestorage.VeyraPrivateDocumentsProvider
import com.example.ui.ghost.GhostControlCenterScreen
import com.example.ui.ghost.GhostSecurityLockOverlay
import com.example.ui.ghost.formatStorageBytes
import com.example.ui.premium.VeyraPremiumScreen
import com.example.ui.privatestorage.PrivateStorageScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.VeyraSettingsDestinationHost
import com.example.ui.settings.VeyraSiteSettingsSheetHost
import com.example.ui.settings.VeyraWebsitePermissionsDestinationHost
import com.example.ui.splash.VeyraSplashScreen
import com.example.ui.tabs.TabManagerScreen
import com.example.ui.theme.VeyraBrowserTheme
import com.example.ui.update.FlexibleUpdateProgressBanner
import com.example.ui.update.UpdateReadyDialog
import com.example.update.InAppUpdateManager
import com.example.update.InAppUpdateUiState
import com.example.BuildConfig
import com.example.search.SearchEngineType
import com.example.search.SearchManager
import com.example.search.SearchResolutionResult
import com.example.veyrasearch.data.AccountAdminClient
import com.example.veyrasearch.data.DeveloperGatewayClient
import com.example.veyrasearch.data.FirestoreWebmasterRepository
import com.example.veyrasearch.data.HttpVeyraSearchApiClient
import com.example.veyrasearch.data.Phase1LocalWebmasterRepository
import com.example.veyrasearch.data.UnconfiguredVeyraSearchApiClient
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchTab
import com.example.veyrasearch.ui.VeyraSearchDestinationHost
import com.example.veyrasearch.viewmodel.VeyraSearchViewModel
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

class MainActivity : FragmentActivity() {

    private var activeViewModel: BrowserViewModel? = null
    private var activePremiumViewModel: PremiumViewModel? = null
    private var activeSignedInUser: com.example.auth.AuthUserProfile? = null
    private val pcModeActivationManager = PcModeActivationManager()
    private var pcModeHardwareKeyHandler: ((KeyEvent) -> Boolean)? = null
    private var mobileHardwareKeyHandler: ((KeyEvent) -> Boolean)? = null
    private val pendingNotificationUrl = MutableStateFlow<String?>(null)
    private val pendingOAuthCallbackUri = MutableStateFlow<Uri?>(null)
    private val pendingExternalWebUrl = MutableStateFlow<String?>(null)
    private val pendingDownloadDeepLink = MutableStateFlow<Pair<Long, Boolean>?>(null)
    private val pendingOpenAiDownloadCenter = MutableStateFlow(false)
    private val pendingOpenPrivateStorageUnlock = MutableStateFlow(false)

    private lateinit var webAuthnIntentSenderLauncher: ActivityResultLauncher<IntentSenderRequest>
    private var webAuthnBridgeLauncher: GeckoWebAuthnActivityDelegate.IntentSenderLauncher? = null
    private lateinit var defaultBrowserRoleLauncher: ActivityResultLauncher<Intent>
    private lateinit var firstLaunchNotificationPermissionLauncher: ActivityResultLauncher<String>
    private lateinit var inAppUpdateLauncher: ActivityResultLauncher<IntentSenderRequest>
    private var inAppUpdateManager: InAppUpdateManager? = null
    private var skipFirstResumeUpdateCheck: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Bind reusable Google Play In-App Updates manager (no-op in Amazon builds)
        inAppUpdateManager = (application as? VeyraApplication)?.inAppUpdateManager
        inAppUpdateLauncher = registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            inAppUpdateManager?.onUpdateFlowResult(result.resultCode)
        }
        inAppUpdateManager?.attachLauncher(inAppUpdateLauncher)

        // Register first-launch native permission/role launchers before STARTED
        firstLaunchNotificationPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { _ ->
            activeViewModel?.refreshAndroidPermissionStatus()
        }
        defaultBrowserRoleLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { _ ->
            // Immediately trigger Android 13+ POST_NOTIFICATIONS popup after Default Browser action
            requestFirstLaunchNotificationPermission()
        }

        // Bind Mozilla GeckoView WebAuthn / FIDO2 ActivityDelegate before content loads
        webAuthnIntentSenderLauncher = registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            GeckoRuntimeProvider.webAuthnActivityDelegate.onActivityResult(result)
        }
        val bridgeLauncher = GeckoWebAuthnActivityDelegate.IntentSenderLauncher { request ->
            webAuthnIntentSenderLauncher.launch(request)
        }
        webAuthnBridgeLauncher = bridgeLauncher
        GeckoRuntimeProvider.webAuthnActivityDelegate.bindActivity(this, bridgeLauncher)
        GeckoRuntimeProvider.ensureActivityDelegateAttached()

        handleIncomingIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        val initialPcMode = if (FeatureFlags.isPcModeEnabled) {
            PcModeStore.isPcModeEnabled(this)
        } else {
            false
        }
        val playUbuntuBootSplash = if (FeatureFlags.isPcModeEnabled) {
            PcModeStore.consumePendingBootSplash(this) || initialPcMode
        } else {
            false
        }
        applyPcModeSystemWindowState(initialPcMode)

        setContent {
            val notifUrl by pendingNotificationUrl.collectAsStateWithLifecycle()
            val oauthCallback by pendingOAuthCallbackUri.collectAsStateWithLifecycle()
            val externalUrl by pendingExternalWebUrl.collectAsStateWithLifecycle()
            val downloadDeepLink by pendingDownloadDeepLink.collectAsStateWithLifecycle()
            val openAiDownloadCenter by pendingOpenAiDownloadCenter.collectAsStateWithLifecycle()
            val openPrivateStorageUnlock by pendingOpenPrivateStorageUnlock.collectAsStateWithLifecycle()

            VeyraBrowserApp(
                initialPcMode = initialPcMode,
                playUbuntuBootSplash = playUbuntuBootSplash,
                pcModeActivationManager = pcModeActivationManager,
                inAppUpdateManager = inAppUpdateManager,
                pendingNotificationUrl = notifUrl,
                onConsumeNotificationUrl = { pendingNotificationUrl.value = null },
                pendingOAuthCallbackUri = oauthCallback,
                onConsumeOAuthCallbackUri = { pendingOAuthCallbackUri.value = null },
                pendingExternalWebUrl = externalUrl,
                onConsumeExternalWebUrl = { pendingExternalWebUrl.value = null },
                pendingDownloadDeepLink = downloadDeepLink,
                onConsumeDownloadDeepLink = { pendingDownloadDeepLink.value = null },
                pendingOpenAiDownloadCenter = openAiDownloadCenter,
                onConsumeOpenAiDownloadCenter = { pendingOpenAiDownloadCenter.value = false },
                pendingOpenPrivateStorageUnlock = openPrivateStorageUnlock,
                onConsumePrivateStorageUnlock = { pendingOpenPrivateStorageUnlock.value = false },
                onBindViewModel = { vm -> activeViewModel = vm },
                onBindPremiumViewModel = { vm -> activePremiumViewModel = vm },
                onBindSignedInUser = { user -> activeSignedInUser = user },
                onRegisterPcHardwareKeyHandler = { handler -> pcModeHardwareKeyHandler = handler },
                onRegisterMobileHardwareKeyHandler = { handler -> mobileHardwareKeyHandler = handler },
                onApplyPcModeWindowState = { enabled -> applyPcModeSystemWindowState(enabled) }
            )
        }

        val triggeredFirstLaunchPrompts = scheduleFirstLaunchPromptsIfNeeded()
        if (savedInstanceState == null) {
            skipFirstResumeUpdateCheck = true
            if (!triggeredFirstLaunchPrompts) {
                window.decorView.post {
                    if (!isFinishing && !isDestroyed) {
                        inAppUpdateManager?.checkForUpdates(
                            activity = this,
                            isColdLaunch = true
                        )
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (FeatureFlags.isPcModeEnabled && pcModeHardwareKeyHandler?.invoke(event) == true) {
            return true
        }
        if (mobileHardwareKeyHandler?.invoke(event) == true) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val pcActive = FeatureFlags.isPcModeEnabled && PcModeStore.isPcModeEnabled(this)
        PcModeCrashLogger.logInfo(
            phase = "activity_config_changed",
            message = "Configuration changed (orientation=${newConfig.orientation}, sw=${newConfig.smallestScreenWidthDp}dp, pcMode=$pcActive, touchpadOverride=${pcModeActivationManager.isFullScreenTouchpadOrientationOverrideActive})",
            logContext = PcModeLogContext.from(
                context = this,
                isMultiWindow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) isInMultiWindowMode else false,
                activeTabCount = activeViewModel?.tabs?.value?.size ?: 0
            )
        )
        applyPcModeSystemWindowState(pcActive)
    }

    private fun applyPcModeSystemWindowState(enabled: Boolean) {
        val effectiveEnabled = FeatureFlags.isPcModeEnabled && enabled
        PcModeActivationManager.applySystemWindowState(
            activity = this,
            pcModeEnabled = effectiveEnabled,
            fullScreenTouchpadActive = effectiveEnabled &&
                pcModeActivationManager.isFullScreenTouchpadOrientationOverrideActive
        )
    }

    private fun scheduleFirstLaunchPromptsIfNeeded(): Boolean {
        val prefs = getSharedPreferences(PREFS_FIRST_LAUNCH, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_FIRST_LAUNCH_PROMPTS_SHOWN, false)) return false

        // Mark immediately so configuration changes or future launches never repeat first-launch popups
        prefs.edit().putBoolean(KEY_FIRST_LAUNCH_PROMPTS_SHOWN, true).apply()

        window.decorView.post {
            if (!isFinishing && !isDestroyed) {
                launchDefaultBrowserRolePromptOrContinue()
            }
        }
        return true
    }

    private fun launchDefaultBrowserRolePromptOrContinue() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)
            ) {
                val roleIntent = runCatching {
                    roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
                }.getOrNull()

                if (roleIntent != null) {
                    val launched = runCatching {
                        defaultBrowserRoleLauncher.launch(roleIntent)
                        true
                    }.getOrDefault(false)
                    if (launched) return
                }
            }
        }

        // If already default browser, RoleManager unavailable, or pre-Android 10, proceed to notifications check
        requestFirstLaunchNotificationPermission()
    }

    private fun requestFirstLaunchNotificationPermission() {
        if (isFinishing || isDestroyed) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val alreadyGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

        if (alreadyGranted) {
            activeViewModel?.refreshAndroidPermissionStatus()
            return
        }

        runCatching {
            firstLaunchNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        extractSafeNotificationUrl(intent)?.let { pendingNotificationUrl.value = it }
        extractOAuthCallbackUri(intent)?.let { pendingOAuthCallbackUri.value = it }
        extractExternalHttpUrl(intent)?.let { pendingExternalWebUrl.value = it }
        if (intent?.action == DownloadNotificationManager.ACTION_OPEN_DOWNLOAD_DETAILS) {
            val downloadId = intent.getLongExtra(DownloadNotificationManager.EXTRA_DOWNLOAD_ID, -1L)
            val triggerApk = intent.getBooleanExtra(DownloadNotificationManager.EXTRA_TRIGGER_APK_REVIEW, false)
            pendingDownloadDeepLink.value = downloadId to triggerApk
        }
        if (intent?.action == DownloadNotificationManager.ACTION_OPEN_AI_DOWNLOAD_CENTER) {
            pendingOpenAiDownloadCenter.value = true
        }
        if (intent?.getBooleanExtra(VeyraPrivateDocumentsProvider.EXTRA_UNLOCK_PRIVATE_STORAGE, false) == true) {
            pendingOpenPrivateStorageUnlock.value = true
        }
    }

    override fun onStart() {
        super.onStart()
        activeViewModel?.tabManager?.onResume()
    }

    override fun onPause() {
        super.onPause()
        // Do NOT call GeckoSession.setActive(false) in onPause(): Android's translucent
        // Credential Manager / FIDO2 passkey bottom sheet triggers onPause() on MainActivity
        // while the WebAuthn JavaScript transaction is still active in GeckoView.
    }

    override fun onStop() {
        super.onStop()
        if (!GeckoRuntimeProvider.webAuthnActivityDelegate.hasPendingRequest()) {
            activeViewModel?.tabManager?.onPause()
        }
        if (!isChangingConfigurations) {
            activeViewModel?.onAppEnteredBackground()
        } else {
            activeViewModel?.flushTabSessionNow(wasCleanExit = false)
        }
        PrivacyManager.flushCookies()
    }

    override fun onResume() {
        super.onResume()
        applyPcModeSystemWindowState(PcModeStore.isPcModeEnabled(this))
        webAuthnBridgeLauncher?.let {
            GeckoRuntimeProvider.webAuthnActivityDelegate.bindActivity(this, it)
        }
        GeckoRuntimeProvider.ensureActivityDelegateAttached()
        inAppUpdateManager?.attachLauncher(inAppUpdateLauncher)
        if (skipFirstResumeUpdateCheck) {
            skipFirstResumeUpdateCheck = false
        } else {
            inAppUpdateManager?.checkForUpdates(
                activity = this,
                isColdLaunch = false
            )
        }
        activeViewModel?.tabManager?.onResume()
        activeViewModel?.refreshAndroidPermissionStatus()
        activeViewModel?.refreshApkInstallPermissionState()
        activePremiumViewModel?.checkAutomaticExpiry()
        activePremiumViewModel?.onReturnedFromPaymentLink(activeSignedInUser)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level == android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                // App simply moved to background: persist session immediately while preserving
                // all warm GeckoSession instances so returning via Recent Apps never reloads pages.
                activeViewModel?.flushTabSessionNow(wasCleanExit = false)
            }
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE -> {
                val isCritical = level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                    level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
                activeViewModel?.onMemoryPressure(isCritical = isCritical)
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        super.onLowMemory()
        activeViewModel?.onMemoryPressure(isCritical = true)
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) {
            activeViewModel?.flushTabSessionNow(wasCleanExit = true)
        }
        inAppUpdateManager?.detachLauncher(
            launcher = inAppUpdateLauncher,
            unregisterListener = !isChangingConfigurations
        )
        inAppUpdateManager = null
        GeckoRuntimeProvider.webAuthnActivityDelegate.unbindLauncher(
            launcher = webAuthnBridgeLauncher,
            cancelInFlight = !isChangingConfigurations
        )
        webAuthnBridgeLauncher = null
        super.onDestroy()
    }

    private fun extractSafeNotificationUrl(intent: Intent?): String? {
        if (intent?.action != WebsiteNotificationManager.ACTION_OPEN_WEBSITE_NOTIFICATION) return null
        val candidate = intent.getStringExtra(WebsiteNotificationManager.EXTRA_NOTIFICATION_URL)
        return candidate?.takeIf { OriginNormalizer.isSafeNavigationUrl(it) }
    }

    private fun extractOAuthCallbackUri(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val data = intent.data ?: return null
        return data.takeIf { WebAuthDetector.isAppOAuthCallbackUri(it) }
    }

    private fun extractExternalHttpUrl(intent: Intent?): String? {
        if (intent == null) return null
        if (intent.action == VeyraShortcutManager.ACTION_OPEN_SHORTCUT) {
            val shortcutUrl = intent.getStringExtra(VeyraShortcutManager.EXTRA_SHORTCUT_URL)
                ?.takeIf { it.isNotBlank() }
                ?: intent.dataString
            return shortcutUrl?.trim()?.takeIf { OriginNormalizer.isSafeNavigationUrl(it) }
        }
        if (intent.action != Intent.ACTION_VIEW) return null
        val data = intent.data ?: return null
        val scheme = data.scheme?.lowercase()
        return if (scheme == "http" || scheme == "https") data.toString() else null
    }

    companion object {
        internal const val PREFS_FIRST_LAUNCH = "veyra_first_launch_prefs"
        internal const val KEY_FIRST_LAUNCH_PROMPTS_SHOWN = "first_launch_prompts_shown"
    }
}

@Composable
private fun VeyraBrowserApp(
    initialPcMode: Boolean,
    playUbuntuBootSplash: Boolean,
    pcModeActivationManager: PcModeActivationManager,
    inAppUpdateManager: InAppUpdateManager? = null,
    pendingNotificationUrl: String?,
    onConsumeNotificationUrl: () -> Unit,
    pendingOAuthCallbackUri: Uri?,
    onConsumeOAuthCallbackUri: () -> Unit,
    pendingExternalWebUrl: String?,
    onConsumeExternalWebUrl: () -> Unit,
    pendingDownloadDeepLink: Pair<Long, Boolean>?,
    onConsumeDownloadDeepLink: () -> Unit,
    pendingOpenAiDownloadCenter: Boolean,
    onConsumeOpenAiDownloadCenter: () -> Unit,
    pendingOpenPrivateStorageUnlock: Boolean,
    onConsumePrivateStorageUnlock: () -> Unit,
    onBindViewModel: (BrowserViewModel?) -> Unit,
    onBindPremiumViewModel: (PremiumViewModel?) -> Unit,
    onBindSignedInUser: (com.example.auth.AuthUserProfile?) -> Unit,
    onRegisterPcHardwareKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit,
    onRegisterMobileHardwareKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit,
    onApplyPcModeWindowState: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val viewModel: BrowserViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                BrowserViewModel(appContext = context.applicationContext)
            }
        }
    )

    val authViewModel: AuthViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                AuthViewModel(repository = FirebaseAuthRepository(context.applicationContext))
            }
        }
    )

    val premiumViewModel: PremiumViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                PremiumViewModel(appContext = context.applicationContext)
            }
        }
    )

    val adminViewModel: AdminViewModel = viewModel(
        factory = AdminViewModel.Factory()
    )

    val homeFeedViewModel: HomeFeedViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                HomeFeedViewModel(application = context.applicationContext as android.app.Application)
            }
        }
    )

    val aiAssistantViewModel: AiAssistantViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                AiAssistantViewModel(appContext = context.applicationContext)
            }
        }
    )

    val aiDownloadCenterViewModel: AiDownloadCenterViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                AiDownloadCenterViewModel(appContext = context.applicationContext)
            }
        }
    )

    val veyraSearchViewModel: VeyraSearchViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val workerBaseUrl = BuildConfig.VEYRA_WEBMASTER_API_URL.trim()
                val searchApiClient = if (workerBaseUrl.isNotEmpty()) {
                    HttpVeyraSearchApiClient(baseUrl = workerBaseUrl)
                } else {
                    UnconfiguredVeyraSearchApiClient()
                }
                VeyraSearchViewModel(
                    searchApiClient = searchApiClient,
                    webmasterRepository = Phase1LocalWebmasterRepository(),
                    cloudWebmasterRepository = FirestoreWebmasterRepository(context.applicationContext),
                    onRecordRecentSearch = { query -> viewModel.recordRecentSearch(query) },
                    onRemoveRecentSearch = { query -> viewModel.removeRecentSearch(query) },
                    onClearRecentSearches = { viewModel.clearRecentSearches() },
                    isOnlineCheck = { SearchManager.isNetworkAvailable(context.applicationContext) },
                    developerGatewayClient = DeveloperGatewayClient(baseUrl = workerBaseUrl),
                    accountAdminClient = AccountAdminClient(baseUrl = workerBaseUrl),
                    idTokenProvider = {
                        runCatching {
                            FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                        }.getOrNull()
                    },
                    freshIdTokenProvider = { forceRefresh ->
                        runCatching {
                            FirebaseAuth.getInstance().currentUser?.getIdToken(forceRefresh)?.await()?.token
                        }.getOrNull()
                    }
                )
            }
        }
    )

    DisposableEffect(viewModel) {
        onBindViewModel(viewModel)
        onDispose { onBindViewModel(null) }
    }

    DisposableEffect(premiumViewModel) {
        onBindPremiumViewModel(premiumViewModel)
        onDispose { onBindPremiumViewModel(null) }
    }

    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val networkSnapshot by viewModel.networkSnapshot.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val preferencesLoaded by viewModel.preferencesLoaded.collectAsStateWithLifecycle()
    val destination by viewModel.currentDestination.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val history by viewModel.historyList.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val pendingDownloadConfirmation by viewModel.pendingDownloadConfirmation.collectAsStateWithLifecycle()
    val pendingApkInspection by viewModel.pendingApkInspection.collectAsStateWithLifecycle()
    val isLaunchingApkInstaller by viewModel.isLaunchingApkInstaller.collectAsStateWithLifecycle()
    val highlightedDownloadId by viewModel.highlightedDownloadId.collectAsStateWithLifecycle()
    val shouldPromptNotificationPermission by viewModel.shouldPromptNotificationPermission.collectAsStateWithLifecycle()
    val closedTabs by viewModel.closedTabs.collectAsStateWithLifecycle()
    val isBookmarked by viewModel.isCurrentUrlBookmarked.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val isFindVisible by viewModel.isFindInPageVisible.collectAsStateWithLifecycle()
    val findMatchState by viewModel.findMatchState.collectAsStateWithLifecycle()
    val activeTabScrollY by viewModel.activeTabScrollY.collectAsStateWithLifecycle()
    val isSearchSubmitting by viewModel.isSearchSubmitting.collectAsStateWithLifecycle()
    val searchError by viewModel.searchError.collectAsStateWithLifecycle()
    val faviconStates by viewModel.faviconStates.collectAsStateWithLifecycle()

    val authSessionState by authViewModel.sessionState.collectAsStateWithLifecycle()
    val isAuthBusy by authViewModel.isBusy.collectAsStateWithLifecycle()
    val authFormError by authViewModel.formError.collectAsStateWithLifecycle()
    val authStatusBanner by authViewModel.statusBanner.collectAsStateWithLifecycle()
    val requiresRecentLogin by authViewModel.requiresRecentLoginForDelete.collectAsStateWithLifecycle()
    val signedInUser = (authSessionState as? AuthSessionState.Authenticated)?.user
    val premiumUiState by premiumViewModel.uiState.collectAsStateWithLifecycle()
    val adminUiState by adminViewModel.uiState.collectAsStateWithLifecycle()
    var returnToVeyraSearchProfileAfterAuth by remember { mutableStateOf(false) }
    var homeVeyraQuery by remember { mutableStateOf("") }
    var homeVeyraSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var omniboxVeyraQuery by remember { mutableStateOf("") }
    var omniboxVeyraSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(recentSearches) {
        veyraSearchViewModel.syncExternalRecentSearches(recentSearches)
    }

    LaunchedEffect(preferences.searchEngine, homeVeyraQuery) {
        if (preferences.searchEngine != SearchEngineType.VEYRA || homeVeyraQuery.trim().length < 2) {
            homeVeyraSuggestions = emptyList()
        } else {
            delay(200)
            homeVeyraSuggestions = veyraSearchViewModel.fetchSuggestionsForOmnibox(homeVeyraQuery)
        }
    }

    LaunchedEffect(preferences.searchEngine, omniboxVeyraQuery) {
        if (preferences.searchEngine != SearchEngineType.VEYRA || omniboxVeyraQuery.trim().length < 2) {
            omniboxVeyraSuggestions = emptyList()
        } else {
            omniboxVeyraSuggestions = veyraSearchViewModel.fetchSuggestionsForOmnibox(omniboxVeyraQuery)
        }
    }

    fun routeUnifiedQuery(rawInput: String, openInNewTab: Boolean = false): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return false
        if (preferences.searchEngine == SearchEngineType.VEYRA) {
            val resolved = SearchManager.resolveSearchOrUrl(
                rawInput = trimmed,
                engineConfig = SearchEngineType.VEYRA.config,
                preferHttps = preferences.httpsOnly
            )
            return when (resolved) {
                is SearchResolutionResult.Empty -> false
                is SearchResolutionResult.Invalid -> {
                    viewModel.showMessage(resolved.userMessage)
                    false
                }
                is SearchResolutionResult.Resolved -> {
                    if (resolved.isDirectUrl) {
                        viewModel.submitQueryOrUrl(trimmed, openInNewTab = openInNewTab)
                    } else {
                        val isIncognito = activeTab?.isIncognito == true
                        homeVeyraQuery = ""
                        homeVeyraSuggestions = emptyList()
                        omniboxVeyraQuery = ""
                        omniboxVeyraSuggestions = emptyList()
                        veyraSearchViewModel.submitSearch(
                            rawQuery = resolved.normalizedInput,
                            category = VeyraSearchCategory.WEB,
                            page = 1,
                            recordHistory = !isIncognito
                        )
                        viewModel.navigateTo(
                            AuraDestination.VeyraSearch(
                                initialTab = VeyraSearchTab.SEARCH,
                                initialQuery = resolved.normalizedInput
                            )
                        )
                        true
                    }
                }
            }
        }
        return viewModel.submitQueryOrUrl(trimmed, openInNewTab = openInNewTab)
    }

    LaunchedEffect(signedInUser?.uid) {
        onBindSignedInUser(signedInUser)
        premiumViewModel.syncForUser(signedInUser)
        adminViewModel.syncSignedInUser(signedInUser?.uid)
    }

    LaunchedEffect(premiumUiState.pendingPaymentLinkLaunch) {
        val launchRequest = premiumUiState.pendingPaymentLinkLaunch ?: return@LaunchedEffect
        premiumViewModel.consumePendingPaymentLinkLaunch()
        val activity = PcModeActivationManager.findValidHostActivity(context)
        if (activity == null) {
            premiumViewModel.onPaymentLinkLaunchFailed(
                "Unable to open Razorpay Payment Link because no active screen context was found."
            )
            return@LaunchedEffect
        }
        RazorpayCheckoutLauncher.openPaymentLink(activity, launchRequest).onFailure { err ->
            premiumViewModel.onPaymentLinkLaunchFailed(
                err.message ?: "Unable to open Razorpay Payment Link."
            )
        }
    }

    val activePermissionPrompt by viewModel.activePermissionPrompt.collectAsStateWithLifecycle()
    val androidPermissionStatus by viewModel.androidPermissionStatus.collectAsStateWithLifecycle()
    val savedWebsitePermissions by viewModel.allWebsitePermissions.collectAsStateWithLifecycle()
    val websiteNotifications by viewModel.websiteNotifications.collectAsStateWithLifecycle()
    val unreadNotificationCount by viewModel.unreadNotificationCount.collectAsStateWithLifecycle()

    val activePopupWindow by viewModel.activePopupWindow.collectAsStateWithLifecycle()
    val activeWebContextMenu by viewModel.activeWebContextMenu.collectAsStateWithLifecycle()
    val pendingGoogleOAuthPrompt by viewModel.pendingGoogleOAuthPrompt.collectAsStateWithLifecycle()
    val pendingGeckoPrompt by viewModel.pendingGeckoPrompt.collectAsStateWithLifecycle()
    val shortcutSheetState by viewModel.shortcutSheetState.collectAsStateWithLifecycle()
    val adBlockerUiState by viewModel.adBlockerUiState.collectAsStateWithLifecycle()
    val ghostSession by viewModel.ghostSession.collectAsStateWithLifecycle()
    val ghostShield by viewModel.ghostShield.collectAsStateWithLifecycle()
    val ghostSecurityConfig by viewModel.ghostSecurityConfig.collectAsStateWithLifecycle()
    val isPrivateStorageUnlocked by viewModel.isPrivateStorageUnlocked.collectAsStateWithLifecycle()
    val privateStorageNodes by viewModel.privateStorageNodes.collectAsStateWithLifecycle()
    val privateStorageUsage by viewModel.privateStorageUsage.collectAsStateWithLifecycle()
    val readingModeState by viewModel.readingModeState.collectAsStateWithLifecycle()
    val weatherUiState by homeFeedViewModel.weatherUiState.collectAsStateWithLifecycle()
    val cityPickerState by homeFeedViewModel.cityPickerState.collectAsStateWithLifecycle()
    val discoverUiState by homeFeedViewModel.discoverUiState.collectAsStateWithLifecycle()
    val homeFeedNotice by homeFeedViewModel.noticeMessage.collectAsStateWithLifecycle()
    var pendingWebpageTextAiDialog by remember {
        mutableStateOf<Pair<WebpageTextAiMode, String>?>(null)
    }

    LaunchedEffect(homeFeedNotice) {
        val msg = homeFeedNotice ?: return@LaunchedEffect
        homeFeedViewModel.consumeNotice()
        viewModel.showMessage(msg)
    }

    LaunchedEffect(pendingOpenPrivateStorageUnlock) {
        if (pendingOpenPrivateStorageUnlock) {
            onConsumePrivateStorageUnlock()
            viewModel.openPrivateStorage()
        }
    }

    var splashDone by remember { mutableStateOf(false) }
    var pendingPcModeRelaunchTarget by remember { mutableStateOf<Boolean?>(null) }
    var isPcModeSession by remember { mutableStateOf(FeatureFlags.isPcModeEnabled && initialPcMode) }
    var activePcInputModeOverride by remember { mutableStateOf<BrowserInputMode?>(null) }
    val consumedMobileShortcutKeys = remember { mutableSetOf<Int>() }

    LaunchedEffect(preferences.pcModeEnabled, preferences.inputMode, isPcModeSession) {
        if (!isPcModeSession) {
            activePcInputModeOverride = null
        } else if (preferences.pcModeEnabled && preferences.inputMode.requiresPcMode) {
            activePcInputModeOverride = null
        }
    }

    LaunchedEffect(isPcModeSession) {
        onApplyPcModeWindowState(isPcModeSession)
    }

    // Physical Bluetooth / USB keyboard shortcuts when running outside PC Mode
    val latestMobileKeyHandler by rememberUpdatedState<(KeyEvent) -> Boolean> { event ->
        if (isPcModeSession) return@rememberUpdatedState false
        if (event.action == KeyEvent.ACTION_UP) {
            return@rememberUpdatedState consumedMobileShortcutKeys.remove(event.keyCode)
        }
        if (event.action != KeyEvent.ACTION_DOWN) return@rememberUpdatedState false
        val action = VeyraKeyboardShortcutResolver.resolveFromAndroidKeyEvent(
            event = event,
            isEditingTextField = false,
            devToolsSupported = false
        ) ?: return@rememberUpdatedState false
        if (VeyraKeyboardShortcutResolver.isTextEditingAction(action)) {
            return@rememberUpdatedState false
        }
        val handled = if (event.repeatCount == 0) {
            when (action) {
                VeyraShortcutAction.NEW_TAB -> {
                    viewModel.openNewTab(isIncognito = false)
                    true
                }
                VeyraShortcutAction.CLOSE_TAB -> {
                    activeTab?.id?.let { viewModel.closeTab(it) }
                    true
                }
                VeyraShortcutAction.REOPEN_CLOSED_TAB -> {
                    viewModel.restoreLatestClosedTab()
                    true
                }
                VeyraShortcutAction.FIND_IN_PAGE -> {
                    if (destination == AuraDestination.Browser) {
                        viewModel.toggleFindInPage(true)
                        true
                    } else false
                }
                VeyraShortcutAction.RELOAD_PAGE -> {
                    viewModel.reloadOrStop()
                    true
                }
                VeyraShortcutAction.NEXT_TAB -> {
                    if (tabs.size > 1) {
                        val idx = tabs.indexOfFirst { it.id == activeTab?.id }.coerceAtLeast(0)
                        viewModel.selectTab(tabs[(idx + 1) % tabs.size].id)
                    }
                    true
                }
                VeyraShortcutAction.PREVIOUS_TAB -> {
                    if (tabs.size > 1) {
                        val idx = tabs.indexOfFirst { it.id == activeTab?.id }.coerceAtLeast(0)
                        viewModel.selectTab(tabs[(idx - 1 + tabs.size) % tabs.size].id)
                    }
                    true
                }
                VeyraShortcutAction.GO_BACK -> {
                    viewModel.goBack()
                    true
                }
                VeyraShortcutAction.GO_FORWARD -> {
                    viewModel.goForward()
                    true
                }
                VeyraShortcutAction.GO_HOME -> {
                    viewModel.goHomeInActiveTab()
                    true
                }
                VeyraShortcutAction.CLOSE_WINDOW_SAFE -> {
                    val host = PcModeActivationManager.findValidHostActivity(context)
                    if (DesktopWindowClosePolicy.canSafelyCloseActivity(host)) {
                        host?.finishAndRemoveTask()
                    } else {
                        Toast.makeText(
                            context,
                            "Alt+F4 window close is only active in Android multi-window mode",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    true
                }
                else -> false
            }
        } else {
            true
        }
        if (handled) {
            consumedMobileShortcutKeys.add(event.keyCode)
        }
        handled
    }

    DisposableEffect(onRegisterMobileHardwareKeyHandler) {
        val bridge: (KeyEvent) -> Boolean = { ev -> latestMobileKeyHandler(ev) }
        onRegisterMobileHardwareKeyHandler(bridge)
        onDispose {
            consumedMobileShortcutKeys.clear()
            onRegisterMobileHardwareKeyHandler(null)
        }
    }

    fun fallbackToMobileBrowserSafely(userMessage: String) {
        activePcInputModeOverride = null
        pcModeActivationManager.setFullScreenTouchpadOrientationOverride(false)
        isPcModeSession = false
        onApplyPcModeWindowState(false)
        viewModel.showMessage(userMessage)
    }

    fun switchPcModeSeamlessly(targetEnabled: Boolean) {
        pendingPcModeRelaunchTarget = null
        if (targetEnabled && !FeatureFlags.isPcModeEnabled) return
        pcModeActivationManager.executeTransition(
            context = context,
            targetEnabled = targetEnabled,
            currentPcModeActive = isPcModeSession,
            requestedInputMode = null,
            activeTabId = activeTab?.id,
            activeTabIsHomePage = activeTab?.isHomePage ?: true,
            tabCount = tabs.size,
            currentDestination = destination,
            onPersistAndSyncEngine = { enabled, resolvedInputMode ->
                viewModel.setPcModeInstant(enabled, resolvedInputMode)
            },
            onApplyWindowState = { act, enabled, caps ->
                PcModeActivationManager.applySystemWindowState(
                    activity = act,
                    pcModeEnabled = enabled,
                    fullScreenTouchpadActive = pcModeActivationManager.isFullScreenTouchpadOrientationOverrideActive,
                    capabilities = caps
                )
            },
            onCommitUiState = { enabled, resolvedInputMode ->
                activePcInputModeOverride = if (enabled) resolvedInputMode else null
                isPcModeSession = enabled
                viewModel.returnToMainView()
            },
            onFallbackToMobileUi = ::fallbackToMobileBrowserSafely
        )
    }

    fun selectBrowserInputMode(mode: BrowserInputMode) {
        pendingPcModeRelaunchTarget = null
        if (mode.requiresPcMode && !FeatureFlags.isPcModeEnabled) return
        val targetPc = mode.requiresPcMode
        if (isPcModeSession == targetPc) {
            runCatching {
                activePcInputModeOverride = if (targetPc) mode else null
                viewModel.selectInputMode(mode)
            }.onFailure { err ->
                pcModeActivationManager.reportRuntimeFailureAndFallback(
                    context = context,
                    phase = "select_input_mode",
                    throwable = err,
                    tabCount = tabs.size,
                    onFallbackToMobileUi = ::fallbackToMobileBrowserSafely
                )
            }
            return
        }
        pcModeActivationManager.executeTransition(
            context = context,
            targetEnabled = targetPc,
            currentPcModeActive = isPcModeSession,
            requestedInputMode = mode,
            activeTabId = activeTab?.id,
            activeTabIsHomePage = activeTab?.isHomePage ?: true,
            tabCount = tabs.size,
            currentDestination = destination,
            onPersistAndSyncEngine = { _, resolvedMode ->
                viewModel.selectInputMode(resolvedMode)
            },
            onApplyWindowState = { act, enabled, caps ->
                PcModeActivationManager.applySystemWindowState(
                    activity = act,
                    pcModeEnabled = enabled,
                    fullScreenTouchpadActive = pcModeActivationManager.isFullScreenTouchpadOrientationOverrideActive,
                    capabilities = caps
                )
            },
            onCommitUiState = { enabled, resolvedMode ->
                activePcInputModeOverride = if (enabled) resolvedMode else null
                isPcModeSession = enabled
                viewModel.returnToMainView()
            },
            onFallbackToMobileUi = ::fallbackToMobileBrowserSafely
        )
    }

    fun requestPcModeToggle(targetEnabled: Boolean) {
        switchPcModeSeamlessly(targetEnabled)
    }

    fun confirmPcModeRelaunch(targetEnabled: Boolean) {
        switchPcModeSeamlessly(targetEnabled)
    }

    // Non-intrusive silent Google auto-login for returning authorized accounts only
    LaunchedEffect(splashDone, preferences.onboardingCompleted) {
        if (splashDone && preferences.onboardingCompleted && signedInUser == null) {
            authViewModel.attemptSilentGoogleSignInIfNeeded(context)
        }
    }

    LaunchedEffect(pendingNotificationUrl) {
        if (!pendingNotificationUrl.isNullOrBlank()) {
            viewModel.openNotificationTargetUrl(pendingNotificationUrl)
            onConsumeNotificationUrl()
        }
    }

    LaunchedEffect(pendingOAuthCallbackUri) {
        if (pendingOAuthCallbackUri != null) {
            viewModel.handleOAuthCallbackUri(pendingOAuthCallbackUri)
            onConsumeOAuthCallbackUri()
        }
    }

    LaunchedEffect(pendingExternalWebUrl, splashDone) {
        if (splashDone && !pendingExternalWebUrl.isNullOrBlank()) {
            viewModel.openExternalLink(pendingExternalWebUrl)
            onConsumeExternalWebUrl()
        }
    }

    LaunchedEffect(pendingDownloadDeepLink, splashDone) {
        val deepLink = pendingDownloadDeepLink
        if (splashDone && deepLink != null) {
            viewModel.openDownloadFromNotification(deepLink.first, deepLink.second)
            onConsumeDownloadDeepLink()
        }
    }

    LaunchedEffect(pendingOpenAiDownloadCenter, splashDone) {
        if (splashDone && pendingOpenAiDownloadCenter) {
            viewModel.navigateTo(AuraDestination.AiDownloadCenter)
            onConsumeOpenAiDownloadCenter()
        }
    }

    val downloadNotificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshAndroidPermissionStatus()
    }

    LaunchedEffect(shouldPromptNotificationPermission) {
        if (shouldPromptNotificationPermission) {
            viewModel.consumeNotificationPermissionPrompt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching {
                    downloadNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    // SAF custom download destination launchers (zero broad storage permissions)
    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            viewModel.confirmPendingDownload(customDestinationUri = uri.toString())
        } else {
            viewModel.dismissPendingDownloadConfirmation()
        }
    }

    val customFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.updateDefaultDownloadLocation("custom", treeUri.toString())
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val resolvedInAppUpdateManager = remember(inAppUpdateManager, context) {
        inAppUpdateManager ?: (context.applicationContext as? VeyraApplication)?.inAppUpdateManager
    }
    val emptyUpdateStateFlow = remember { MutableStateFlow<InAppUpdateUiState>(InAppUpdateUiState.Idle) }
    val emptyUpdateMessageFlow = remember { MutableStateFlow<String?>(null) }
    val inAppUpdateState by (resolvedInAppUpdateManager?.uiState ?: emptyUpdateStateFlow)
        .collectAsStateWithLifecycle()
    val inAppUpdateStatusMessage by (resolvedInAppUpdateManager?.statusMessage ?: emptyUpdateMessageFlow)
        .collectAsStateWithLifecycle()

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    LaunchedEffect(authStatusBanner) {
        val msg = authStatusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            authViewModel.consumeStatusBanner()
        }
    }

    LaunchedEffect(inAppUpdateStatusMessage) {
        val msg = inAppUpdateStatusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            resolvedInAppUpdateManager?.consumeStatusMessage()
        }
    }

    // Real Android Runtime Permissions Launcher (Level A)
    var pendingAndroidPermCallback by remember { mutableStateOf<((Map<String, Boolean>) -> Unit)?>(null) }
    val androidPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val cb = pendingAndroidPermCallback
        pendingAndroidPermCallback = null
        viewModel.refreshAndroidPermissionStatus()
        cb?.invoke(result)
    }

    DisposableEffect(viewModel, androidPermissionsLauncher) {
        viewModel.registerAndroidPermissionRequester { permissions, callback ->
            pendingAndroidPermCallback?.invoke(emptyMap())
            pendingAndroidPermCallback = callback
            try {
                androidPermissionsLauncher.launch(permissions.toTypedArray())
            } catch (_: Exception) {
                pendingAndroidPermCallback = null
                callback(emptyMap())
            }
        }
        onDispose {
            pendingAndroidPermCallback?.invoke(emptyMap())
            pendingAndroidPermCallback = null
            viewModel.registerAndroidPermissionRequester(null)
        }
    }

    // Real Website File Upload Support via Android SAF (zero storage permissions)
    var pendingFileUploadRequest by remember { mutableStateOf<PendingFileUploadRequest?>(null) }
    val fileUploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val req = pendingFileUploadRequest
        pendingFileUploadRequest = null
        if (req != null) {
            val uris = if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val clipData = data?.clipData
                when {
                    clipData != null && clipData.itemCount > 0 -> {
                        Array(clipData.itemCount) { idx -> clipData.getItemAt(idx).uri }
                    }
                    data?.data != null -> arrayOf(data.data!!)
                    else -> null
                }
            } else {
                null
            }
            req.onFilesSelected(uris)
        }
    }

    DisposableEffect(viewModel, fileUploadLauncher) {
        viewModel.registerFileUploadHandler { request ->
            pendingFileUploadRequest?.onFilesSelected(null)
            pendingFileUploadRequest = request
            val chooserIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = if (request.mimeTypes.size == 1) request.mimeTypes.first() else "*/*"
                if (request.mimeTypes.size > 1) {
                    putExtra(Intent.EXTRA_MIME_TYPES, request.mimeTypes.toTypedArray())
                }
                if (request.allowMultiple) {
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
            }
            try {
                fileUploadLauncher.launch(Intent.createChooser(chooserIntent, "Choose file to upload"))
                true
            } catch (_: Exception) {
                pendingFileUploadRequest = null
                request.onFilesSelected(null)
                false
            }
        }
        onDispose {
            pendingFileUploadRequest?.onFilesSelected(null)
            pendingFileUploadRequest = null
            viewModel.registerFileUploadHandler(null)
        }
    }

    // Voice Search via Android RecognizerIntent
    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                routeUnifiedQuery(spoken)
            }
        }
    }

    fun launchVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search in VEYRA Browser")
        }
        try {
            voiceSearchLauncher.launch(intent)
        } catch (_: Exception) {
            viewModel.showMessage("Voice search is not available on this device")
        }
    }

    fun launchSummarizeActivePage() {
        coroutineScope.launch {
            val extracted = viewModel.extractActiveWebpageForAi()
            if (extracted == null) {
                viewModel.showMessage("Open a webpage with readable text to summarize offline")
                return@launch
            }
            val (tab, article) = extracted
            aiAssistantViewModel.summarizeWebpage(
                pageUrl = tab.url,
                pageTitle = tab.title.ifBlank { article.title },
                article = article
            )
            viewModel.navigateTo(AuraDestination.AiAssistant)
        }
    }

    fun launchAskAboutActivePage() {
        coroutineScope.launch {
            val extracted = viewModel.extractActiveWebpageForAi()
            if (extracted == null) {
                viewModel.showMessage("Open a webpage with readable text to ask AI locally")
                return@launch
            }
            val (tab, article) = extracted
            aiAssistantViewModel.prepareAskAboutPage(
                pageUrl = tab.url,
                pageTitle = tab.title.ifBlank { article.title },
                article = article
            )
            viewModel.navigateTo(AuraDestination.AiAssistant)
        }
    }

    fun launchExplainActiveSelection() {
        coroutineScope.launch {
            val selected = viewModel.extractActiveSelectionForAi()?.trim().orEmpty()
            if (selected.isNotEmpty()) {
                val tab = activeTab
                aiAssistantViewModel.explainSelectedText(
                    selectedText = selected,
                    pageUrl = tab?.url,
                    pageTitle = tab?.title
                )
                viewModel.navigateTo(AuraDestination.AiAssistant)
            } else {
                pendingWebpageTextAiDialog = WebpageTextAiMode.EXPLAIN to ""
            }
        }
    }

    fun launchTranslateActiveSelection() {
        coroutineScope.launch {
            val selected = viewModel.extractActiveSelectionForAi()?.trim().orEmpty()
            pendingWebpageTextAiDialog = WebpageTextAiMode.TRANSLATE to selected
        }
    }

    fun openAiHelperFromBrowser() {
        val tab = activeTab
        viewModel.navigateTo(AuraDestination.AiAssistant)
        if (tab != null &&
            !tab.isHomePage &&
            !tab.isIncognito &&
            tab.errorState == null &&
            (tab.url.startsWith("http://", ignoreCase = true) ||
                tab.url.startsWith("https://", ignoreCase = true))
        ) {
            val targetTabId = tab.id
            val targetUrl = tab.url
            val targetTitle = tab.title
            coroutineScope.launch {
                val extracted = viewModel.extractActiveWebpageForAi()
                val article = extracted?.takeIf { it.first.id == targetTabId }?.second
                aiAssistantViewModel.attachActiveWebpageContext(
                    pageUrl = targetUrl,
                    pageTitle = targetTitle,
                    article = article
                )
            }
        }
    }

    val isPrivateActive = activeTab?.isIncognito == true
    val incognitoTabCount = remember(tabs) { tabs.count { it.isIncognito } }
    val hostActivity = PcModeActivationManager.findValidHostActivity(context)

    val shouldFlagSecure = (isPrivateActive && ghostSecurityConfig.flagSecureEnabled) ||
        destination == AuraDestination.PrivateStorage ||
        destination == AuraDestination.SavedPasswords ||
        destination == AuraDestination.GhostControlCenter
    val shouldHideFromRecents = (isPrivateActive && ghostSecurityConfig.hideFromRecents) ||
        destination == AuraDestination.PrivateStorage ||
        destination == AuraDestination.SavedPasswords ||
        destination == AuraDestination.GhostControlCenter

    LaunchedEffect(hostActivity, shouldFlagSecure, shouldHideFromRecents) {
        IncognitoSessionPrivacy.applyGhostScreenProtection(
            activity = hostActivity,
            flagSecure = shouldFlagSecure,
            hideFromRecents = shouldHideFromRecents
        )
    }

    VeyraBrowserTheme(
        themeMode = preferences.themeMode,
        accentPreset = preferences.accentPreset,
        isPrivate = isPrivateActive
    ) {
        when {
            !splashDone || !preferencesLoaded -> {
                if (FeatureFlags.isPcModeEnabled && (playUbuntuBootSplash || isPcModeSession)) {
                    UbuntuBootSplashScreen(onFinished = { splashDone = true })
                } else {
                    VeyraSplashScreen(onFinished = { splashDone = true })
                }
            }

            !preferences.onboardingCompleted -> {
                VeyraOnboardingScreen(onComplete = { viewModel.completeOnboarding() })
            }

            else -> {
                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .navigationBarsPadding()
                                .imePadding()
                        )
                    }
                ) { _ ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        val dest = destination
                        if (FeatureFlags.isPcModeEnabled && isPcModeSession && (dest == AuraDestination.Home || dest == AuraDestination.Browser)) {
                            val effectivePcInputMode = activePcInputModeOverride
                                ?.takeIf { it.requiresPcMode }
                                ?: preferences.inputMode.takeIf { it.requiresPcMode }
                                ?: PcModeStore.getLastPcInputMode(context)
                            UbuntuDesktopShell(
                                tabs = tabs,
                                activeTab = activeTab,
                                preferences = preferences.copy(
                                    pcModeEnabled = true,
                                    inputMode = effectivePcInputMode
                                ),
                                isBookmarked = isBookmarked,
                                recentSearches = recentSearches,
                                history = history,
                                bookmarks = bookmarks,
                                downloads = downloads,
                                downloadProgress = downloadProgress,
                                closedTabs = closedTabs,
                                faviconStates = faviconStates,
                                adBlockerSummary = if (adBlockerUiState.config.isProtectionActive) {
                                    "${adBlockerUiState.health.activeProviderName} • ${adBlockerUiState.stats.totalBlocked} blocked"
                                } else {
                                    "Off"
                                },
                                pointerMode = preferences.pcPointerMode,
                                inputMode = effectivePcInputMode,
                                touchpadSettings = preferences.touchpadSettings,
                                cursorSensitivity = preferences.pcCursorSensitivity,
                                cursorSizePx = preferences.pcCursorSizePx,
                                onSelectInputMode = ::selectBrowserInputMode,
                                onUpdateTouchpadSettings = { viewModel.updateTouchpadSettings(it) },
                                onToggleVirtualMouse = { viewModel.setPcVirtualMouseEnabled(it) },
                                onSelectPointerMode = { viewModel.updatePcPointerMode(it) },
                                onCursorSensitivityChanged = { viewModel.updatePcCursorSensitivity(it) },
                                onCursorSizePxChanged = { viewModel.updatePcCursorSizePx(it) },
                                onSearchEngineSelected = { viewModel.updateSearchEngine(it) },
                                onThemeModeSelected = { viewModel.updateThemeMode(it) },
                                onTrackingProtectionChanged = { viewModel.updateTrackingProtection(it) },
                                onHttpsOnlyChanged = { viewModel.updateHttpsOnly(it) },
                                onPageZoomChanged = { viewModel.updatePageZoomPercent(it) },
                                onClearCacheOnly = { viewModel.clearCacheOnly() },
                                onAttachGeckoView = viewModel::attachGeckoView,
                                onDetachGeckoView = viewModel::detachGeckoView,
                                onSubmitUrl = { viewModel.submitQueryOrUrl(it) },
                                onOpenUrl = { viewModel.openUrl(it) },
                                onSelectTab = { viewModel.selectTab(it) },
                                onCloseTab = { viewModel.closeTab(it) },
                                onNewTab = { priv -> viewModel.openNewTab(isIncognito = priv) },
                                onRestoreLastClosedTab = { viewModel.restoreLatestClosedTab() },
                                onGoBack = { viewModel.goBack() },
                                onGoForward = {
                                    viewModel.goForward()
                                    true
                                },
                                onReloadOrStop = { viewModel.reloadOrStop() },
                                onGoHome = { viewModel.goHomeInActiveTab() },
                                onToggleBookmark = { viewModel.toggleCurrentPageBookmark() },
                                onDeleteBookmark = { viewModel.deleteBookmark(it) },
                                onDeleteHistory = { viewModel.deleteHistoryEntry(it) },
                                onClearAllHistory = { viewModel.clearAllHistory() },
                                onOpenDownload = { viewModel.openDownload(it) },
                                onShareDownload = { viewModel.shareDownload(it) },
                                onPauseDownload = { viewModel.pauseDownload(it.id) },
                                onResumeDownload = { viewModel.resumeDownload(it.id) },
                                onRetryDownload = { viewModel.retryDownload(it.id) },
                                onDeleteDownload = { viewModel.deleteDownload(it) },
                                onOpenSystemDownloads = { viewModel.openSystemDownloads() },
                                onVoiceSearchClick = ::launchVoiceSearch,
                                onRequestExitPcMode = { switchPcModeSeamlessly(false) },
                                isFindInPageVisible = isFindVisible,
                                onToggleFindInPage = { viewModel.toggleFindInPage(it) },
                                onUpdateFindQuery = { viewModel.updateFindQuery(it) },
                                onFindNext = { viewModel.findNextMatch(it) },
                                onRegisterHardwareKeyHandler = onRegisterPcHardwareKeyHandler,
                                isSpeedBoostEnabled = preferences.trackingProtectionEnabled &&
                                    adBlockerUiState.config.isProtectionActive,
                                onToggleSpeedBoost = { viewModel.togglePcSpeedBoost() },
                                webContextMenu = activeWebContextMenu,
                                onDismissWebContextMenu = { viewModel.dismissWebContextMenu() },
                                onOpenUrlInNewTab = { targetUrl ->
                                    viewModel.openUrl(targetUrl, inNewTab = true)
                                },
                                onSaveImageUrl = { imgUrl -> viewModel.saveImageFromUrl(imgUrl) },
                                onViewPageSource = { viewModel.openViewSourceForActiveTab() },
                                onSetProtectedSplitTab = { splitId ->
                                    viewModel.setProtectedSplitTabId(splitId)
                                },
                                onTogglePrivateMode = { enabled ->
                                    viewModel.setPrivateIncognitoMode(enabled)
                                },
                                onEndIncognitoSession = {
                                    viewModel.endIncognitoSession()
                                },
                                onOpenGhostControlCenter = { viewModel.openGhostControlCenter() },
                                onExecuteGhostPanic = { viewModel.executeGhostPanic() },
                                onOpenPrivateStorage = { viewModel.openPrivateStorage() },
                                onSavePageToPrivateStorage = { viewModel.saveActiveWebpageToPrivateStorage() },
                                onFullScreenTouchpadActiveChanged = { touchpadActive ->
                                    pcModeActivationManager.setFullScreenTouchpadOrientationOverride(touchpadActive)
                                    onApplyPcModeWindowState(isPcModeSession)
                                },
                                onPcModeFatalError = { phase, err ->
                                    pcModeActivationManager.reportRuntimeFailureAndFallback(
                                        context = context,
                                        phase = phase,
                                        throwable = err,
                                        tabCount = tabs.size,
                                        onFallbackToMobileUi = ::fallbackToMobileBrowserSafely
                                    )
                                },
                                onCompletePcOnboarding = { selectedMode ->
                                    activePcInputModeOverride = selectedMode
                                    viewModel.completePcOnboarding(selectedMode)
                                },
                                onResetPcOnboarding = {
                                    viewModel.resetPcOnboarding()
                                }
                            )
                        } else when (dest) {

                            AuraDestination.Home -> {
                                val openAccountDestination = {
                                    authViewModel.clearFormError()
                                    if (signedInUser != null) {
                                        viewModel.navigateTo(AuraDestination.AccountProfile)
                                    } else {
                                        viewModel.navigateTo(AuraDestination.Login)
                                    }
                                }
                                HomeScreen(
                                    preferences = preferences,
                                    isPrivate = isPrivateActive,
                                    tabCount = tabs.size,
                                    recentHistory = recentHistory,
                                    bookmarks = bookmarks,
                                    unreadNotificationCount = unreadNotificationCount,
                                    faviconStates = faviconStates,
                                    recentSearches = recentSearches,
                                    isSearchSubmitting = isSearchSubmitting,
                                    searchError = searchError,
                                    accountTitle = signedInUser?.displayName?.ifBlank { signedInUser.email },
                                    accountInitials = signedInUser?.initials,
                                    onClearSearchError = { viewModel.clearSearchError() },
                                    onSearchEngineSelected = { viewModel.updateSearchEngine(it) },
                                    onOpenAccount = openAccountDestination,
                                    onSearchSubmit = { routeUnifiedQuery(it) },
                                    onVoiceSearchClick = ::launchVoiceSearch,
                                    onOpenUrl = { viewModel.openUrl(it) },
                                    onNewTab = { priv -> viewModel.openNewTab(isIncognito = priv) },
                                    onOpenTabs = { viewModel.navigateTo(AuraDestination.Tabs) },
                                    onOpenLibrary = { section -> viewModel.navigateTo(AuraDestination.Library(section)) },
                                    onOpenNotificationCenter = { viewModel.navigateTo(AuraDestination.NotificationCenter) },
                                    onOpenWebsitePermissions = { viewModel.navigateTo(AuraDestination.WebsitePermissions) },
                                    onOpenSettings = { viewModel.navigateTo(AuraDestination.Settings) },
                                    onAddCustomShortcut = { title, url -> viewModel.addCustomShortcut(title, url) },
                                    onRemoveCustomShortcut = { viewModel.removeCustomShortcut(it) },
                                    onEditCustomShortcut = { original, title, url ->
                                        viewModel.editCustomShortcut(original, title, url)
                                    },
                                    onTogglePcMode = ::requestPcModeToggle,
                                    incognitoTabCount = incognitoTabCount,
                                    onTogglePrivateMode = { enabled -> viewModel.setPrivateIncognitoMode(enabled) },
                                    onEndIncognitoSession = { viewModel.endIncognitoSession() },
                                    ghostSession = ghostSession,
                                    ghostShield = ghostShield,
                                    privateStorageFileCount = privateStorageUsage.totalFileCount,
                                    onOpenGhostControlCenter = { viewModel.openGhostControlCenter() },
                                    onExecuteGhostPanic = { viewModel.executeGhostPanic() },
                                    onOpenPrivateStorage = { viewModel.openPrivateStorage() },
                                    weatherUiState = weatherUiState,
                                    cityPickerState = cityPickerState,
                                    discoverUiState = discoverUiState,
                                    onHomepageOpened = { homeFeedViewModel.onHomepageOpened() },
                                    onLocationPermissionResult = { granted ->
                                        homeFeedViewModel.onLocationPermissionResult(granted)
                                    },
                                    onRefreshWeather = { homeFeedViewModel.refreshWeather(force = true) },
                                    onCitySearchQueryChange = { homeFeedViewModel.onCitySearchQueryChanged(it) },
                                    onSelectManualCity = { homeFeedViewModel.selectManualCity(it) },
                                    onUseDeviceLocationForWeather = { homeFeedViewModel.useDeviceLocationForWeather() },
                                    onClearCityPicker = { homeFeedViewModel.clearCityPickerState() },
                                    onRefreshDiscover = { homeFeedViewModel.refreshDiscover(force = true) },
                                    onSelectDiscoverFilter = { homeFeedViewModel.selectFilter(it) },
                                    onLoadMoreDiscover = { homeFeedViewModel.loadMoreArticles() },
                                    onDiscoverArticleClick = { homeFeedViewModel.onArticleClicked(it) },
                                    onToggleSaveDiscoverArticle = { homeFeedViewModel.onToggleSaveArticle(it) },
                                    onHideDiscoverStory = { homeFeedViewModel.onHideStory(it) },
                                    onNotInterestedDiscoverTopic = { homeFeedViewModel.onNotInterestedInTopic(it) },
                                    onLessFromDiscoverSource = { homeFeedViewModel.onLessFromSource(it) },
                                    onMoreFromDiscoverTopic = { homeFeedViewModel.onMoreFromTopic(it) },
                                    onReportDiscoverContent = { homeFeedViewModel.onReportContent(it) },
                                    onToggleDiscoverInterest = { cat, selected ->
                                        homeFeedViewModel.onToggleInterest(cat, selected)
                                    },
                                    onToggleDiscoverLanguage = { lang, selected ->
                                        homeFeedViewModel.onToggleLanguage(lang, selected)
                                    },
                                    onResetDiscoverPersonalization = {
                                        homeFeedViewModel.onResetPersonalization()
                                    },
                                    onOpenAiAssistant = {
                                        viewModel.navigateTo(AuraDestination.AiAssistant)
                                    },
                                    onOpenVeyraSection = { tab ->
                                        if (tab == VeyraSearchTab.HOME) {
                                            viewModel.navigateTo(AuraDestination.Home)
                                        } else {
                                            veyraSearchViewModel.selectTab(tab)
                                            viewModel.navigateTo(AuraDestination.VeyraSearch(initialTab = tab))
                                        }
                                    },
                                    veyraSearchSuggestions = homeVeyraSuggestions,
                                    onVeyraHomeQueryChanged = { homeVeyraQuery = it }
                                )
                            }

                            AuraDestination.Browser -> {
                                val currentTab = activeTab
                                if (currentTab != null) {
                                    BrowserScreen(
                                        tab = currentTab,
                                        tabCount = tabs.size,
                                        isBookmarked = isBookmarked,
                                        isFindInPageVisible = isFindVisible,
                                        unreadNotificationCount = unreadNotificationCount,
                                        accountTitle = signedInUser?.displayName?.ifBlank { signedInUser.email },
                                        onOpenAccount = {
                                            authViewModel.clearFormError()
                                            if (signedInUser != null) {
                                                viewModel.navigateTo(AuraDestination.AccountProfile)
                                            } else {
                                                viewModel.navigateTo(AuraDestination.Login)
                                            }
                                        },
                                        onAttachGeckoView = viewModel::attachGeckoView,
                                        onDetachGeckoView = viewModel::detachGeckoView,
                                        onSubmitUrl = { routeUnifiedQuery(it) },
                                        onGoBack = { viewModel.goBack() },
                                        onGoForward = { viewModel.goForward() },
                                        onGoHome = { viewModel.goHomeInActiveTab() },
                                        onReloadOrStop = { viewModel.reloadOrStop() },
                                        onDownloadCurrentPage = { viewModel.downloadCurrentPage() },
                                        onToggleBookmark = { viewModel.toggleCurrentPageBookmark() },
                                        onToggleDesktopMode = { viewModel.toggleDesktopMode() },
                                        onOpenTabs = { viewModel.navigateTo(AuraDestination.Tabs) },
                                        onNewTab = { priv -> viewModel.openNewTab(priv) },
                                        onOpenLibrary = { section -> viewModel.navigateTo(AuraDestination.Library(section)) },
                                        onOpenSettings = { viewModel.navigateTo(AuraDestination.Settings) },
                                        onOpenSiteSettings = { viewModel.openSiteSettingsSheet() },
                                        onOpenNotificationCenter = { viewModel.navigateTo(AuraDestination.NotificationCenter) },
                                        onToggleFindInPage = { viewModel.toggleFindInPage(it) },
                                        onUpdateFindQuery = { viewModel.updateFindQuery(it) },
                                        onFindNext = { viewModel.findNextMatch(it) },
                                        findMatchState = findMatchState,
                                        activeTabScrollY = activeTabScrollY,
                                        showHomeButton = preferences.showHomeButton,
                                        toolbarShortcut = preferences.toolbarShortcut,
                                        onResolveSslError = { viewModel.resolveSslError(it) },
                                        onOpenInCustomTab = { viewModel.openActiveTabInCustomTab(context) },
                                        onOpenShortcutSheet = { viewModel.openShortcutSheet() },
                                        adBlockerMenuSummary = when {
                                            !adBlockerUiState.config.isProtectionActive -> "Off"
                                            adBlockerUiState.stats.totalBlocked > 0L -> "${adBlockerUiState.stats.totalBlocked} blocked"
                                            else -> adBlockerUiState.config.mode.displayName
                                        },
                                        onOpenPrivateDnsAdBlocker = {
                                            viewModel.navigateTo(AuraDestination.PrivateDnsAdBlocker)
                                        },
                                        searchEngineName = preferences.searchEngine.displayName,
                                        recentSearches = recentSearches,
                                        history = history,
                                        bookmarks = bookmarks,
                                        faviconStates = faviconStates,
                                        onVoiceSearchClick = ::launchVoiceSearch,
                                        onRemoveRecentSearch = { viewModel.removeRecentSearch(it) },
                                        onClearRecentSearches = { viewModel.clearRecentSearches() },
                                        isPcModeEnabled = isPcModeSession,
                                        onTogglePcMode = ::requestPcModeToggle,
                                        incognitoTabCount = incognitoTabCount,
                                        onTogglePrivateMode = { enabled -> viewModel.setPrivateIncognitoMode(enabled) },
                                        onEndIncognitoSession = { viewModel.endIncognitoSession() },
                                        ghostSession = ghostSession,
                                        ghostShield = ghostShield,
                                        onOpenGhostControlCenter = { viewModel.openGhostControlCenter() },
                                        onExecuteGhostPanic = { viewModel.executeGhostPanic() },
                                        onSavePageToPrivateStorage = { viewModel.saveActiveWebpageToPrivateStorage() },
                                        onSaveBookmarkToPrivateStorage = { viewModel.saveActiveBookmarkToPrivateStorage() },
                                        onOpenPrivateStorage = { viewModel.openPrivateStorage() },
                                        onLockGhostNow = { viewModel.lockGhostModeManually() },
                                        networkSnapshot = networkSnapshot,
                                        onRetryWithConnectivityCheck = { viewModel.retryActivePageWithConnectivityCheck() },
                                        onOpenCaptivePortalLogin = { viewModel.openCaptivePortalLogin() },
                                        onGoBackToSafety = { viewModel.goBackToSafety() },
                                        readingModeState = readingModeState,
                                        readingModeAppearance = preferences.readingModeAppearance,
                                        onToggleReadingMode = { viewModel.toggleReadingMode() },
                                        onExitReadingMode = { viewModel.exitReadingMode() },
                                        onRetryReadingMode = { viewModel.enterReadingMode() },
                                        onUpdateReadingModeTheme = { viewModel.updateReadingModeTheme(it) },
                                        onUpdateReadingModeFontFamily = { viewModel.updateReadingModeFontFamily(it) },
                                        onUpdateReadingModeFontSizePercent = { viewModel.updateReadingModeFontSizePercent(it) },
                                        onUpdateReadingModeLineSpacing = { viewModel.updateReadingModeLineSpacing(it) },
                                        onOpenAiAssistant = ::openAiHelperFromBrowser,
                                        onSummarizePageWithAi = ::launchSummarizeActivePage,
                                        onAskAiAboutPage = ::launchAskAboutActivePage,
                                        onExplainSelectedTextWithAi = ::launchExplainActiveSelection,
                                        onTranslateSelectedTextWithAi = ::launchTranslateActiveSelection,
                                        liveSearchSuggestions = omniboxVeyraSuggestions,
                                        onLiveSearchQueryChanged = { omniboxVeyraQuery = it }
                                    )
                                }
                            }

                            AuraDestination.Tabs -> {
                                TabManagerScreen(
                                    tabs = tabs,
                                    activeTabId = activeTabId,
                                    hasClosedTabs = closedTabs.isNotEmpty(),
                                    onSelectTab = { viewModel.selectTab(it) },
                                    onCloseTab = { viewModel.closeTab(it) },
                                    onCloseAllTabs = { priv -> viewModel.closeAllTabs(priv) },
                                    onCreateNewTab = { priv -> viewModel.openNewTab(priv) },
                                    onRestoreLastClosedTab = { viewModel.restoreLatestClosedTab() },
                                    onOpenHome = { viewModel.navigateTo(AuraDestination.Home) },
                                    onOpenLibrary = { section -> viewModel.navigateTo(AuraDestination.Library(section)) },
                                    onOpenSettings = { viewModel.navigateTo(AuraDestination.Settings) },
                                    onBack = { viewModel.returnToMainView() },
                                    faviconStates = faviconStates,
                                    onCloseMultipleTabs = { ids -> viewModel.closeMultipleTabs(ids) }
                                )
                            }

                            is AuraDestination.Library -> {
                                LibraryScreen(
                                    initialSection = dest.initialSection,
                                    tabCount = tabs.size,
                                    history = history,
                                    bookmarks = bookmarks,
                                    downloads = downloads,
                                    downloadProgress = downloadProgress,
                                    highlightedDownloadId = highlightedDownloadId,
                                    onConsumeHighlightedDownload = { viewModel.consumeHighlightedDownload() },
                                    closedTabs = closedTabs,
                                    faviconStates = faviconStates,
                                    onOpenUrl = { viewModel.openUrl(it) },
                                    onDeleteHistory = { viewModel.deleteHistoryEntry(it) },
                                    onClearHistory = { viewModel.clearAllHistory() },
                                    onAddBookmark = { t, u, f -> viewModel.saveCustomBookmark(t, u, f) },
                                    onUpdateBookmark = { id, t, u, f -> viewModel.updateBookmark(id, t, u, f) },
                                    onDeleteBookmark = { viewModel.deleteBookmark(it) },
                                    onPauseDownload = { viewModel.pauseDownload(it) },
                                    onResumeDownload = { viewModel.resumeDownload(it) },
                                    onRetryDownload = { viewModel.retryDownload(it) },
                                    onCancelDownload = { viewModel.cancelDownload(it) },
                                    onDeleteDownload = { viewModel.deleteDownload(it) },
                                    onClearCompletedDownloads = { viewModel.clearCompletedDownloads() },
                                    onOpenDownload = { viewModel.openDownload(it) },
                                    onShareDownload = { viewModel.shareDownload(it) },
                                    onInstallApkDownload = { viewModel.inspectApkForInstall(it) },
                                    onOpenSystemDownloads = { viewModel.openSystemDownloads() },
                                    onRestoreClosedTab = { viewModel.restoreClosedTab(it) },
                                    onClearClosedTabs = { viewModel.clearClosedTabs() },
                                    onOpenHome = { viewModel.navigateTo(AuraDestination.Home) },
                                    onOpenTabs = { viewModel.navigateTo(AuraDestination.Tabs) },
                                    onOpenSettings = { viewModel.navigateTo(AuraDestination.Settings) },
                                    onBack = { viewModel.returnToMainView() },
                                    onSaveDownloadToPrivateStorage = { item ->
                                        viewModel.saveNormalDownloadToPrivateStorage(item)
                                    }
                                )
                            }

                            AuraDestination.Settings -> {
                                VeyraSettingsDestinationHost(
                                    viewModel = viewModel,
                                    authViewModel = authViewModel,
                                    premiumViewModel = premiumViewModel,
                                    premiumUiState = premiumUiState,
                                    signedInUser = signedInUser,
                                    isPrivateActive = isPrivateActive,
                                    incognitoTabCount = incognitoTabCount,
                                    customFolderPickerLauncher = customFolderPickerLauncher,
                                    onPcModeToggled = ::requestPcModeToggle,
                                    onInputModeSelected = ::selectBrowserInputMode,
                                    aiAssistantViewModel = aiAssistantViewModel
                                )
                            }

                            AuraDestination.PrivateDnsAdBlocker -> {
                                PrivateDnsAdBlockerScreen(
                                    uiState = adBlockerUiState,
                                    currentSiteUrl = activeTab?.takeIf { !it.isHomePage }?.url,
                                    onMasterToggle = { viewModel.setAdBlockerMasterEnabled(it) },
                                    onModeSelected = { viewModel.setPrivateDnsMode(it) },
                                    onPresetSelected = { viewModel.selectPrivateDnsPreset(it) },
                                    onSaveCustomProvider = { viewModel.saveCustomPrivateDnsProvider(it) },
                                    onTestConnectivity = { viewModel.testPrivateDnsConnectivity(it) },
                                    onCategoryToggled = { cat, enabled -> viewModel.setAdBlockCategoryEnabled(cat, enabled) },
                                    onStrictDohToggled = { viewModel.setPrivateDnsStrictDohOnly(it) },
                                    onAddWhitelistDomain = { viewModel.addAdBlockWhitelistDomain(it) },
                                    onPauseSite = { viewModel.pauseAdBlockForSite(it) },
                                    onRemoveWhitelistDomain = { viewModel.restoreAdBlockForSite(it) },
                                    onRestoreAllTemporary = { viewModel.restoreAllTemporarilyPausedSites() },
                                    onRefreshBlocklists = { viewModel.refreshAdBlockLists() },
                                    onResetStats = { viewModel.resetAdBlockStatistics() },
                                    onBack = { viewModel.returnToMainView() }
                                )
                            }

                            AuraDestination.WebsitePermissions -> {
                                VeyraWebsitePermissionsDestinationHost(viewModel = viewModel)
                            }

                            AuraDestination.NotificationCenter -> {
                                NotificationCenterScreen(
                                    notifications = websiteNotifications,
                                    unreadCount = unreadNotificationCount,
                                    onOpenNotification = { item ->
                                        viewModel.openNotificationTargetUrl(item.targetUrl, item.id)
                                    },
                                    onMarkRead = { viewModel.markNotificationRead(it) },
                                    onMarkAllRead = { viewModel.markAllNotificationsRead() },
                                    onDeleteNotification = { viewModel.deleteNotification(it) },
                                    onClearAll = { viewModel.clearAllNotifications() },
                                    onOpenNotificationSettings = { viewModel.navigateTo(AuraDestination.NotificationSettings) },
                                    onBack = { viewModel.returnToMainView() }
                                )
                            }

                            AuraDestination.NotificationSettings -> {
                                NotificationSettingsScreen(
                                    preferences = preferences,
                                    androidStatus = androidPermissionStatus,
                                    capabilities = viewModel.webNotificationCapabilities,
                                    savedPermissions = savedWebsitePermissions,
                                    onToggleWebsiteNotifications = { viewModel.updateWebsiteNotificationsEnabled(it) },
                                    onToggleSound = { viewModel.updateNotificationSoundEnabled(it) },
                                    onToggleVibration = { viewModel.updateNotificationVibrationEnabled(it) },
                                    onSelectLockScreenVisibility = { viewModel.updateNotificationLockScreenVisibility(it) },
                                    onRequestAndroidNotificationPermission = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            viewModel.requestAndroidPermissionsManually(listOf(Manifest.permission.POST_NOTIFICATIONS))
                                        } else {
                                            viewModel.openAndroidAppSettings()
                                        }
                                    },
                                    onOpenNotificationChannelSettings = { viewModel.openNotificationChannelSettings() },
                                    onUpdateSiteNotificationPermission = { origin, state ->
                                        viewModel.setSitePermission(
                                            origin = origin,
                                            type = WebsitePermissionType.NOTIFICATIONS,
                                            state = state,
                                            isIncognito = false
                                        )
                                    },
                                    onClearNotificationHistory = { viewModel.clearAllNotifications() },
                                    onOpenNotificationCenter = { viewModel.navigateTo(AuraDestination.NotificationCenter) },
                                    onBack = { viewModel.navigateTo(AuraDestination.Settings) }
                                )
                            }

                            AuraDestination.Login -> {
                                val navigateBackAfterAuth = {
                                    if (returnToVeyraSearchProfileAfterAuth) {
                                        returnToVeyraSearchProfileAfterAuth = false
                                        veyraSearchViewModel.selectTab(VeyraSearchTab.PROFILE)
                                        viewModel.navigateTo(AuraDestination.VeyraSearch(VeyraSearchTab.PROFILE))
                                    } else {
                                        viewModel.returnToMainView()
                                    }
                                }
                                val navigateSuccessAfterAuth = {
                                    if (returnToVeyraSearchProfileAfterAuth) {
                                        returnToVeyraSearchProfileAfterAuth = false
                                        veyraSearchViewModel.selectTab(VeyraSearchTab.PROFILE)
                                        viewModel.navigateTo(AuraDestination.VeyraSearch(VeyraSearchTab.PROFILE))
                                    } else {
                                        viewModel.navigateTo(AuraDestination.AccountProfile)
                                    }
                                }
                                AuthLoginScreen(
                                    isBusy = isAuthBusy,
                                    errorMessage = authFormError,
                                    onClearError = { authViewModel.clearFormError() },
                                    onContinueWithGoogle = {
                                        authViewModel.continueWithGoogle(context) {
                                            navigateSuccessAfterAuth()
                                        }
                                    },
                                    onLoginWithEmail = { email, password ->
                                        authViewModel.loginWithEmail(email, password) {
                                            navigateSuccessAfterAuth()
                                        }
                                    },
                                    onNavigateToSignup = { viewModel.navigateTo(AuraDestination.Signup) },
                                    onNavigateToForgotPassword = { viewModel.navigateTo(AuraDestination.ForgotPassword) },
                                    onContinueAsGuest = navigateBackAfterAuth,
                                    onBack = navigateBackAfterAuth
                                )
                            }

                            AuraDestination.Signup -> {
                                val navigateBackAfterAuth = {
                                    if (returnToVeyraSearchProfileAfterAuth) {
                                        returnToVeyraSearchProfileAfterAuth = false
                                        veyraSearchViewModel.selectTab(VeyraSearchTab.PROFILE)
                                        viewModel.navigateTo(AuraDestination.VeyraSearch(VeyraSearchTab.PROFILE))
                                    } else {
                                        viewModel.returnToMainView()
                                    }
                                }
                                val navigateSuccessAfterAuth = {
                                    if (returnToVeyraSearchProfileAfterAuth) {
                                        returnToVeyraSearchProfileAfterAuth = false
                                        veyraSearchViewModel.selectTab(VeyraSearchTab.PROFILE)
                                        viewModel.navigateTo(AuraDestination.VeyraSearch(VeyraSearchTab.PROFILE))
                                    } else {
                                        viewModel.navigateTo(AuraDestination.AccountProfile)
                                    }
                                }
                                AuthSignupScreen(
                                    isBusy = isAuthBusy,
                                    errorMessage = authFormError,
                                    onClearError = { authViewModel.clearFormError() },
                                    onContinueWithGoogle = {
                                        authViewModel.continueWithGoogle(context) {
                                            navigateSuccessAfterAuth()
                                        }
                                    },
                                    onSignUpWithEmail = { fullName, email, password, confirmPassword ->
                                        authViewModel.signUpWithEmail(fullName, email, password, confirmPassword) {
                                            navigateSuccessAfterAuth()
                                        }
                                    },
                                    onNavigateToLogin = { viewModel.navigateTo(AuraDestination.Login) },
                                    onContinueAsGuest = navigateBackAfterAuth,
                                    onBack = { viewModel.navigateTo(AuraDestination.Login) }
                                )
                            }

                            AuraDestination.ForgotPassword -> {
                                ForgotPasswordScreen(
                                    isBusy = isAuthBusy,
                                    errorMessage = authFormError,
                                    onClearError = { authViewModel.clearFormError() },
                                    onSendResetEmail = { email, onSent ->
                                        authViewModel.sendPasswordReset(email, onSent)
                                    },
                                    onBackToLogin = { viewModel.navigateTo(AuraDestination.Login) }
                                )
                            }

                            AuraDestination.AccountProfile -> {
                                val navigateBackFromProfile = {
                                    if (returnToVeyraSearchProfileAfterAuth) {
                                        returnToVeyraSearchProfileAfterAuth = false
                                        veyraSearchViewModel.selectTab(VeyraSearchTab.PROFILE)
                                        viewModel.navigateTo(AuraDestination.VeyraSearch(VeyraSearchTab.PROFILE))
                                    } else {
                                        viewModel.returnToMainView()
                                    }
                                }
                                val user = signedInUser
                                LaunchedEffect(user?.uid) {
                                    adminViewModel.retryIfUnverified(user?.uid)
                                    premiumViewModel.loadCustomerInvoices(user)
                                }
                                if (user != null) {
                                    AccountProfileScreen(
                                        user = user,
                                        isBusy = isAuthBusy,
                                        errorMessage = authFormError,
                                        requiresRecentLogin = requiresRecentLogin,
                                        onLogout = {
                                            adminViewModel.clearSession()
                                            authViewModel.logout {
                                                if (returnToVeyraSearchProfileAfterAuth) {
                                                    navigateBackFromProfile()
                                                }
                                            }
                                        },
                                        onDeleteAccount = {
                                            com.example.links.VeyraAppLinks.openDeleteAccountPage(context) { url ->
                                                viewModel.openUrl(url, inNewTab = true)
                                            }.onFailure {
                                                viewModel.showMessage("Unable to open the account deletion page.")
                                            }
                                        },
                                        onBack = navigateBackFromProfile,
                                        premiumEntitlement = premiumUiState.entitlement,
                                        onOpenPremium = {
                                            viewModel.navigateTo(AuraDestination.Premium())
                                        },
                                        isSuperAdmin = adminUiState.isSuperAdmin,
                                        onOpenAdminControlCenter = {
                                            viewModel.navigateTo(AuraDestination.AdminControlCenter)
                                        },
                                        invoices = premiumUiState.invoices,
                                        isLoadingInvoices = premiumUiState.isLoadingInvoices,
                                        downloadingInvoiceId = premiumUiState.downloadingInvoiceId,
                                        invoiceErrorMessage = premiumUiState.invoiceErrorMessage,
                                        onRefreshInvoices = {
                                            premiumViewModel.loadCustomerInvoices(user)
                                        },
                                        onDownloadInvoicePdf = { invoice ->
                                            premiumViewModel.downloadInvoicePdf(invoice, user) { bytes, fileName ->
                                                com.example.premium.InvoicePdfHelper
                                                    .saveAndOpenPdf(context, bytes, fileName)
                                                    .onSuccess { msg -> viewModel.showMessage(msg) }
                                                    .onFailure {
                                                        viewModel.showMessage("Invoice downloaded, but no PDF viewer is available.")
                                                    }
                                            }
                                        }
                                    )
                                } else {
                                    AuthLoginScreen(
                                        isBusy = isAuthBusy,
                                        errorMessage = authFormError,
                                        onClearError = { authViewModel.clearFormError() },
                                        onContinueWithGoogle = {
                                            authViewModel.continueWithGoogle(context) {
                                                if (returnToVeyraSearchProfileAfterAuth) {
                                                    returnToVeyraSearchProfileAfterAuth = false
                                                    veyraSearchViewModel.selectTab(VeyraSearchTab.PROFILE)
                                                    viewModel.navigateTo(AuraDestination.VeyraSearch(VeyraSearchTab.PROFILE))
                                                } else {
                                                    viewModel.navigateTo(AuraDestination.AccountProfile)
                                                }
                                            }
                                        },
                                        onLoginWithEmail = { email, password ->
                                            authViewModel.loginWithEmail(email, password) {
                                                if (returnToVeyraSearchProfileAfterAuth) {
                                                    returnToVeyraSearchProfileAfterAuth = false
                                                    veyraSearchViewModel.selectTab(VeyraSearchTab.PROFILE)
                                                    viewModel.navigateTo(AuraDestination.VeyraSearch(VeyraSearchTab.PROFILE))
                                                } else {
                                                    viewModel.navigateTo(AuraDestination.AccountProfile)
                                                }
                                            }
                                        },
                                        onNavigateToSignup = { viewModel.navigateTo(AuraDestination.Signup) },
                                        onNavigateToForgotPassword = { viewModel.navigateTo(AuraDestination.ForgotPassword) },
                                        onContinueAsGuest = navigateBackFromProfile,
                                        onBack = navigateBackFromProfile
                                    )
                                }
                            }

                            AuraDestination.GhostControlCenter -> {
                                GhostControlCenterScreen(
                                    session = ghostSession,
                                    shield = ghostShield,
                                    securityConfig = ghostSecurityConfig,
                                    privateStorageUsage = privateStorageUsage,
                                    onToggleGhostMode = { enabled -> viewModel.setPrivateIncognitoMode(enabled) },
                                    onExecuteGhostPanic = { viewModel.executeGhostPanic() },
                                    onLockGhostNow = { viewModel.lockGhostModeManually() },
                                    onSelectSelfDestruct = { duration -> viewModel.setGhostSelfDestructDuration(duration) },
                                    onCreateIsolatedIdentity = { viewModel.openNewIsolatedGhostIdentityTab() },
                                    onToggleGhostShield = { enabled -> viewModel.ghostController.setGhostShieldEnabled(enabled) },
                                    onToggleSiteShield = { viewModel.ghostController.toggleGhostShieldForActiveSite() },
                                    onRefreshFilterLists = { viewModel.ghostController.refreshGhostShieldFilterLists() },
                                    onToggleBiometricLock = { enabled -> viewModel.ghostController.setBiometricLockEnabled(enabled) },
                                    onToggleAutoLockBackground = { enabled -> viewModel.ghostController.setAutoLockOnBackground(enabled) },
                                    onToggleFlagSecure = { enabled -> viewModel.ghostController.setFlagSecureEnabled(enabled) },
                                    onToggleHideRecents = { enabled -> viewModel.ghostController.setHideFromRecentsEnabled(enabled) },
                                    onSavePin = { pin -> viewModel.securityAuthManager.setPin(pin) },
                                    onClearPin = { viewModel.securityAuthManager.clearPin() },
                                    onOpenGhostDownload = { entry ->
                                        coroutineScope.launch {
                                            viewModel.ghostController.prepareAuthenticatedGhostDownloadOpenIntent(entry)
                                                .onSuccess { intent ->
                                                    runCatching { context.startActivity(intent) }
                                                        .onFailure { viewModel.showMessage("No compatible viewer app found") }
                                                }
                                                .onFailure { err ->
                                                    viewModel.showMessage(err.message ?: "Could not decrypt temporary download")
                                                }
                                        }
                                    },
                                    onExportGhostDownload = { entry, uri ->
                                        viewModel.exportGhostDownloadToUri(entry, uri)
                                    },
                                    onPromoteGhostDownloadToPrivateStorage = { entry ->
                                        viewModel.promoteGhostDownloadToPrivateStorage(entry)
                                    },
                                    onDeleteGhostDownload = { id ->
                                        coroutineScope.launch {
                                            viewModel.ghostController.deleteGhostDownload(id)
                                        }
                                    },
                                    onOpenPrivateStorage = { viewModel.openPrivateStorage() },
                                    onBack = { viewModel.returnToMainView() }
                                )
                            }

                            AuraDestination.PrivateStorage -> {
                                PrivateStorageScreen(
                                    repository = viewModel.privateStorageRepo,
                                    authManager = viewModel.securityAuthManager,
                                    securityConfig = ghostSecurityConfig,
                                    isUnlocked = isPrivateStorageUnlocked,
                                    nodesMap = privateStorageNodes,
                                    usageSummary = privateStorageUsage,
                                    onUnlocked = {
                                        viewModel.unlockPrivateStorage()
                                        hostActivity?.setResult(Activity.RESULT_OK)
                                    },
                                    onLockVault = { viewModel.lockPrivateStorage() },
                                    onImportUris = { uris, targetFolderId ->
                                        viewModel.importUrisToPrivateStorage(uris, targetFolderId)
                                    },
                                    onExportNodeToUri = { docId, uri ->
                                        viewModel.exportPrivateNodeToUri(docId, uri)
                                    },
                                    onPrepareAuthorizedIntent = { docId, forShare ->
                                        viewModel.prepareAuthorizedPrivateFileIntent(docId, forShare)
                                    },
                                    onOpenUrlInGhostMode = { targetUrl ->
                                        viewModel.openUrlInGhostMode(targetUrl)
                                    },
                                    onShowMessage = { msg -> viewModel.showMessage(msg) },
                                    onBack = { viewModel.returnToMainView() }
                                )
                            }

                            AuraDestination.SavedPasswords -> {
                                com.example.ui.settings.VeyraSavedPasswordsDestinationHost(
                                    viewModel = viewModel
                                )
                            }

                            is AuraDestination.Premium -> {
                                PremiumDestinationHost(
                                    highlightedFeature = dest.highlightedFeature,
                                    premiumUiState = premiumUiState,
                                    premiumViewModel = premiumViewModel,
                                    viewModel = viewModel,
                                    authViewModel = authViewModel,
                                    signedInUser = signedInUser,
                                    themeMode = preferences.themeMode
                                )
                            }

                            AuraDestination.AdminControlCenter -> {
                                AdminControlCenterDestinationHost(
                                    adminUiState = adminUiState,
                                    adminViewModel = adminViewModel,
                                    viewModel = viewModel
                                )
                            }

                            AuraDestination.AiAssistant -> {
                                AiAssistantDestinationHost(
                                    viewModel = viewModel,
                                    aiAssistantViewModel = aiAssistantViewModel,
                                    onSummarizeActivePage = ::launchSummarizeActivePage,
                                    onAskAboutActivePage = ::launchAskAboutActivePage
                                )
                            }

                            AuraDestination.AiDownloadCenter -> {
                                AiDownloadCenterDestinationHost(
                                    viewModel = viewModel,
                                    aiDownloadCenterViewModel = aiDownloadCenterViewModel
                                )
                            }

                            is AuraDestination.VeyraSearch -> {
                                VeyraSearchDestinationHost(
                                    destination = dest,
                                    browserViewModel = viewModel,
                                    authViewModel = authViewModel,
                                    veyraSearchViewModel = veyraSearchViewModel,
                                    authSessionState = authSessionState,
                                    isAuthBusy = isAuthBusy,
                                    authFormError = authFormError,
                                    onSetReturnToVeyraSearchProfileAfterAuth = {
                                        returnToVeyraSearchProfileAfterAuth = it
                                    },
                                    homeFeedViewModel = homeFeedViewModel,
                                    subscriptionStatusLabel = if (premiumUiState.entitlement.isPremiumUnlocked()) "Premium" else "Free",
                                    isSuperAdmin = adminUiState.isSuperAdmin,
                                    onEnsureAdminRoleChecked = {
                                        adminViewModel.retryIfUnverified(signedInUser?.uid)
                                    }
                                )
                            }
                        }

                        // Ghost Lock Full-Screen Security Gate (preserves open Ghost web tabs without unloading
                        // and also protects GhostControlCenter temporary downloads/identities when locked)
                        if (ghostSession.isActive &&
                            ghostSession.isLocked &&
                            (isPrivateActive || dest == AuraDestination.GhostControlCenter) &&
                            dest != AuraDestination.PrivateStorage
                        ) {
                            GhostSecurityLockOverlay(
                                title = "VEYRA Ghost Mode Locked",
                                subtitle = "Authenticate to resume your active private session without reloading pages.",
                                authManager = viewModel.securityAuthManager,
                                biometricEnabled = ghostSecurityConfig.biometricLockEnabled,
                                pinConfigured = ghostSecurityConfig.pinConfigured,
                                showGhostPanicAction = true,
                                secondaryActionLabel = "Switch to Normal Mode",
                                onAuthenticated = { viewModel.unlockGhostMode() },
                                onGhostPanic = { viewModel.executeGhostPanic() },
                                onSecondaryAction = {
                                    viewModel.setPrivateIncognitoMode(false)
                                }
                            )
                        }

                        // Non-blocking progress pill during background flexible Play updates
                        FlexibleUpdateProgressBanner(
                            state = inAppUpdateState,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }
                }

                // Website Permission Prompt Dialog (Level B)
                activePermissionPrompt?.let { prompt ->
                    WebsitePermissionDialog(
                        prompt = prompt,
                        onDecision = { decision ->
                            viewModel.submitPermissionDecision(prompt.id, decision)
                        }
                    )
                }

                // Site Information & Permissions Sheet
                VeyraSiteSettingsSheetHost(
                    viewModel = viewModel,
                    activeTab = activeTab
                )

                // Live Popup GeckoView Overlay
                activePopupWindow?.let { popup ->
                    PopupGeckoOverlay(
                        popup = popup,
                        onNavigateBack = { viewModel.navigateBackInPopup() },
                        onClose = { viewModel.closeActivePopup() }
                    )
                }

                // Optional Chrome Custom Tab Handoff Dialog
                pendingGoogleOAuthPrompt?.let { oauthPrompt ->
                    GoogleOAuthPromptDialog(
                        prompt = oauthPrompt,
                        onOpenWebsiteInCustomTab = {
                            viewModel.openGoogleOAuthInCustomTab(context, openWebsiteRoot = true)
                        },
                        onOpenAuthUrlInCustomTab = {
                            viewModel.openGoogleOAuthInCustomTab(context, openWebsiteRoot = false)
                        },
                        onDismiss = { viewModel.dismissGoogleOAuthPrompt() }
                    )
                }

                // GeckoView Prompt Dialogs
                pendingGeckoPrompt?.let { prompt ->
                    GeckoPromptDialog(
                        prompt = prompt,
                        onPromptResolved = { resolvedId ->
                            viewModel.clearPendingGeckoPromptAfterResolve(resolvedId)
                        }
                    )
                }

                // Shortcut Bottom Sheet (Install App + Create Home Screen Shortcut)
                ShortcutBottomSheet(
                    state = shortcutSheetState,
                    onShortcutNameChanged = { viewModel.updateShortcutSheetName(it) },
                    onInstallWebApp = { viewModel.installCurrentWebApp() },
                    onCreateShortcut = { viewModel.createCurrentWebsiteShortcut() },
                    onDismiss = { viewModel.dismissShortcutSheet() }
                )

                // Duplicate / Large File / Ask-Where-To-Save Download Confirmation Dialog
                pendingDownloadConfirmation?.let { confirmation ->
                    PendingDownloadConfirmationDialog(
                        confirmation = confirmation,
                        onConfirmProceed = { viewModel.confirmPendingDownload() },
                        onChooseCustomLocation = {
                            if (confirmation is PendingDownloadConfirmation.AskWhereToSave) {
                                runCatching { saveAsLauncher.launch(confirmation.resolvedFileName) }
                                    .onFailure { viewModel.confirmPendingDownload() }
                            } else {
                                viewModel.confirmPendingDownload()
                            }
                        },
                        onOpenExisting = { existing ->
                            viewModel.dismissPendingDownloadConfirmation()
                            viewModel.openDownload(existing)
                        },
                        onDismiss = { viewModel.dismissPendingDownloadConfirmation() }
                    )
                }

                // Official Android APK / APKS / XAPK Security Warning & Installer Dialog
                pendingApkInspection?.let { inspection ->
                    ApkSecurityInstallDialog(
                        inspection = inspection,
                        isLaunchingInstaller = isLaunchingApkInstaller,
                        onOpenUnknownSourcesSettings = { viewModel.openUnknownSourcesInstallSettings() },
                        onConfirmInstall = { viewModel.confirmAndLaunchApkInstaller() },
                        onDismiss = { viewModel.dismissApkInstallDialog() }
                    )
                }

                // Relaunch Browser Confirmation Dialog for Ubuntu PC Mode toggle
                if (FeatureFlags.isPcModeEnabled) {
                    pendingPcModeRelaunchTarget?.let { enablingTarget ->
                        PcModeRelaunchDialog(
                            enablingPcMode = enablingTarget,
                            onConfirmRelaunch = { confirmPcModeRelaunch(enablingTarget) },
                            onDismiss = { pendingPcModeRelaunchTarget = null }
                        )
                    }
                }

                // Explain / Translate Webpage Text Offline Dialog
                AiWebpageTextDialogHost(
                    pendingDialog = pendingWebpageTextAiDialog,
                    viewModel = viewModel,
                    aiAssistantViewModel = aiAssistantViewModel,
                    onDismiss = { pendingWebpageTextAiDialog = null }
                )

                // Official Google Play Flexible Update Ready Dialog
                if (inAppUpdateState is InAppUpdateUiState.Downloaded) {
                    UpdateReadyDialog(
                        onRestartAndInstall = { resolvedInAppUpdateManager?.completeUpdate() },
                        onLater = { resolvedInAppUpdateManager?.dismissReadyDialog() }
                    )
                }
            }
        }
    }
}

@Composable
private fun PremiumDestinationHost(
    highlightedFeature: com.example.premium.PremiumFeature?,
    premiumUiState: com.example.premium.PremiumUiState,
    premiumViewModel: PremiumViewModel,
    viewModel: BrowserViewModel,
    authViewModel: AuthViewModel,
    signedInUser: com.example.auth.AuthUserProfile?,
    themeMode: com.example.settings.ThemeMode
) {
    LaunchedEffect(highlightedFeature) {
        premiumViewModel.setHighlightedFeature(highlightedFeature)
    }
    VeyraPremiumScreen(
        uiState = premiumUiState,
        signedInUser = signedInUser,
        themeMode = themeMode,
        onThemeModeChange = { mode -> viewModel.updateThemeMode(mode) },
        onBack = { viewModel.returnToMainView() },
        onSelectPlan = { plan -> premiumViewModel.selectPlan(plan) },
        onRequestSubscribe = { plan ->
            premiumViewModel.requestSubscribeConfirmation(plan, signedInUser)
        },
        onConfirmLivePaymentLink = {
            premiumViewModel.confirmAndStartSubscription(signedInUser)
        },
        onDismissSubscribeConfirmation = {
            premiumViewModel.dismissPaymentConfirmation()
        },
        onCheckOrRestoreStatus = {
            premiumViewModel.refreshPremiumStatusAndPlans(
                user = signedInUser,
                userInitiated = true
            )
        },
        onOpenVerifyPaymentId = {
            premiumViewModel.openVerifyPaymentIdDialog()
        },
        onDismissVerifyPaymentId = {
            premiumViewModel.dismissVerifyPaymentIdDialog()
        },
        onSubmitVerifyPaymentId = { paymentId ->
            premiumViewModel.verifyPaymentIdOnServer(paymentId, signedInUser)
        },
        onOpenSignIn = {
            authViewModel.clearFormError()
            viewModel.navigateTo(AuraDestination.Login)
        },
        onClearNotice = { premiumViewModel.clearStatusNotice() },
        onUpgradeToYearly = {
            premiumViewModel.requestUpgradeToYearly(signedInUser)
        },
        onManageSubscription = {
            premiumViewModel.manageSubscription(signedInUser)
        },
        onRequestCancelSubscription = {
            premiumViewModel.openCancelConfirmationDialog()
        },
        onConfirmCancelSubscription = {
            premiumViewModel.cancelSubscriptionOnServer(signedInUser)
        },
        onDismissCancelSubscription = {
            premiumViewModel.dismissCancelConfirmationDialog()
        }
    )
}

@Composable
private fun AdminControlCenterDestinationHost(
    adminUiState: com.example.admin.AdminUiState,
    adminViewModel: AdminViewModel,
    viewModel: BrowserViewModel
) {
    LaunchedEffect(Unit) {
        if (adminUiState.isSuperAdmin && adminUiState.dashboard == null) {
            adminViewModel.loadDashboard()
        }
    }

    val adminContext = androidx.compose.ui.platform.LocalContext.current
    AdminControlCenterScreen(
        uiState = adminUiState,
        onSelectSection = adminViewModel::selectSection,
        onRefreshCurrent = { adminViewModel.selectSection(adminUiState.currentSection) },
        onClearMessages = adminViewModel::clearMessages,
        onSubmitDomain = adminViewModel::submitDomain,
        onSubmitUrl = adminViewModel::submitUrl,
        onSubmitBulkUrls = adminViewModel::submitBulkUrls,
        onRetryFailedSubmissions = adminViewModel::retryFailedSubmissions,
        onReindexTarget = adminViewModel::reindexTarget,
        onRemoveTargetUrl = adminViewModel::removeTargetUrl,
        onSaveUpdateDraft = adminViewModel::saveUpdateDraft,
        onPublishUpdate = adminViewModel::publishUpdate,
        onUnpublishUpdate = adminViewModel::unpublishUpdate,
        onSaveNotificationDraft = adminViewModel::saveNotificationDraft,
        onPublishNotification = adminViewModel::publishNotification,
        onUserSearchQueryChange = adminViewModel::updateUserSearchQuery,
        onSearchUsers = adminViewModel::loadUsers,
        onInvoiceSearchQueryChange = adminViewModel::updateInvoiceSearchQuery,
        onSearchInvoices = { adminViewModel.loadInvoices() },
        onSelectInvoiceStatusFilter = adminViewModel::selectInvoiceStatusFilter,
        onOpenInvoiceDetail = adminViewModel::openInvoiceDetail,
        onDismissInvoiceDetail = adminViewModel::dismissInvoiceDetail,
        onDownloadInvoicePdf = { invoice ->
            adminViewModel.downloadInvoicePdf(invoice) { bytes, fileName ->
                com.example.premium.InvoicePdfHelper
                    .saveAndOpenPdf(adminContext, bytes, fileName)
                    .onSuccess { msg -> viewModel.showMessage(msg) }
                    .onFailure {
                        viewModel.showMessage("Invoice downloaded, but no PDF viewer is available.")
                    }
            }
        },
        onDownloadRefundPdf = { invoiceId, invoiceNumber, refundId ->
            adminViewModel.downloadRefundPdf(invoiceId, invoiceNumber, refundId) { bytes, fileName ->
                com.example.premium.InvoicePdfHelper
                    .saveAndOpenPdf(adminContext, bytes, fileName)
                    .onSuccess { msg -> viewModel.showMessage(msg) }
                    .onFailure {
                        viewModel.showMessage("Refund receipt downloaded, but no PDF viewer is available.")
                    }
            }
        },
        onResendInvoiceEmail = adminViewModel::resendInvoiceEmail,
        onBack = {
            viewModel.returnToMainView()
        }
    )
}

