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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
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
import com.example.privatestorage.VeyraPrivateDocumentsProvider
import com.example.premium.PremiumFeature
import com.example.premium.PremiumViewModel
import com.example.premium.RazorpayCheckoutLauncher
import com.example.ui.ghost.GhostControlCenterScreen
import com.example.ui.ghost.GhostSecurityLockOverlay
import com.example.ui.ghost.formatStorageBytes
import com.example.ui.premium.VeyraPremiumScreen
import com.example.ui.privatestorage.PrivateStorageScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.splash.VeyraSplashScreen
import com.example.ui.tabs.TabManagerScreen
import com.example.ui.theme.VeyraBrowserTheme
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : FragmentActivity(), PaymentResultWithDataListener {

    private var activeViewModel: BrowserViewModel? = null
    private var activePremiumViewModel: PremiumViewModel? = null
    private val pcModeActivationManager = PcModeActivationManager()
    private var pcModeHardwareKeyHandler: ((KeyEvent) -> Boolean)? = null
    private var mobileHardwareKeyHandler: ((KeyEvent) -> Boolean)? = null
    private val pendingNotificationUrl = MutableStateFlow<String?>(null)
    private val pendingOAuthCallbackUri = MutableStateFlow<Uri?>(null)
    private val pendingExternalWebUrl = MutableStateFlow<String?>(null)
    private val pendingDownloadDeepLink = MutableStateFlow<Pair<Long, Boolean>?>(null)
    private val pendingOpenPrivateStorageUnlock = MutableStateFlow(false)

    private lateinit var webAuthnIntentSenderLauncher: ActivityResultLauncher<IntentSenderRequest>
    private var webAuthnBridgeLauncher: GeckoWebAuthnActivityDelegate.IntentSenderLauncher? = null
    private lateinit var defaultBrowserRoleLauncher: ActivityResultLauncher<Intent>
    private lateinit var firstLaunchNotificationPermissionLauncher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Preload official Razorpay Checkout SDK assets cleanly on app start
        RazorpayCheckoutLauncher.preloadSafely(applicationContext)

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
            val openPrivateStorageUnlock by pendingOpenPrivateStorageUnlock.collectAsStateWithLifecycle()

            VeyraBrowserApp(
                initialPcMode = initialPcMode,
                playUbuntuBootSplash = playUbuntuBootSplash,
                pcModeActivationManager = pcModeActivationManager,
                pendingNotificationUrl = notifUrl,
                onConsumeNotificationUrl = { pendingNotificationUrl.value = null },
                pendingOAuthCallbackUri = oauthCallback,
                onConsumeOAuthCallbackUri = { pendingOAuthCallbackUri.value = null },
                pendingExternalWebUrl = externalUrl,
                onConsumeExternalWebUrl = { pendingExternalWebUrl.value = null },
                pendingDownloadDeepLink = downloadDeepLink,
                onConsumeDownloadDeepLink = { pendingDownloadDeepLink.value = null },
                pendingOpenPrivateStorageUnlock = openPrivateStorageUnlock,
                onConsumePrivateStorageUnlock = { pendingOpenPrivateStorageUnlock.value = false },
                onBindViewModel = { vm -> activeViewModel = vm },
                onBindPremiumViewModel = { pvm -> activePremiumViewModel = pvm },
                onRegisterPcHardwareKeyHandler = { handler -> pcModeHardwareKeyHandler = handler },
                onRegisterMobileHardwareKeyHandler = { handler -> mobileHardwareKeyHandler = handler },
                onApplyPcModeWindowState = { enabled -> applyPcModeSystemWindowState(enabled) }
            )
        }

        scheduleFirstLaunchPromptsIfNeeded()
    }

    override fun onPaymentSuccess(razorpayPaymentId: String?, paymentData: PaymentData?) {
        val pvm = activePremiumViewModel ?: return
        val callback = RazorpayCheckoutLauncher.parseSuccessCallback(
            razorpayPaymentId = razorpayPaymentId,
            paymentData = paymentData,
            expectedSubscriptionId = pvm.currentExpectedCheckoutSubscriptionId()
        )
        pvm.handleRazorpayCallback(callback)
    }

    override fun onPaymentError(code: Int, response: String?, paymentData: PaymentData?) {
        val pvm = activePremiumViewModel ?: return
        val callback = RazorpayCheckoutLauncher.parseErrorCallback(
            code = code,
            rawResponse = response
        )
        pvm.handleRazorpayCallback(callback)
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

    private fun scheduleFirstLaunchPromptsIfNeeded() {
        val prefs = getSharedPreferences(PREFS_FIRST_LAUNCH, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_FIRST_LAUNCH_PROMPTS_SHOWN, false)) return

        // Mark immediately so configuration changes or future launches never repeat first-launch popups
        prefs.edit().putBoolean(KEY_FIRST_LAUNCH_PROMPTS_SHOWN, true).apply()

        window.decorView.post {
            if (!isFinishing && !isDestroyed) {
                launchDefaultBrowserRolePromptOrContinue()
            }
        }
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
        activeViewModel?.tabManager?.onResume()
        activeViewModel?.refreshAndroidPermissionStatus()
        activeViewModel?.refreshApkInstallPermissionState()
    }

    override fun onDestroy() {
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
    pendingNotificationUrl: String?,
    onConsumeNotificationUrl: () -> Unit,
    pendingOAuthCallbackUri: Uri?,
    onConsumeOAuthCallbackUri: () -> Unit,
    pendingExternalWebUrl: String?,
    onConsumeExternalWebUrl: () -> Unit,
    pendingDownloadDeepLink: Pair<Long, Boolean>?,
    onConsumeDownloadDeepLink: () -> Unit,
    pendingOpenPrivateStorageUnlock: Boolean,
    onConsumePrivateStorageUnlock: () -> Unit,
    onBindViewModel: (BrowserViewModel?) -> Unit,
    onBindPremiumViewModel: (PremiumViewModel?) -> Unit,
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

    DisposableEffect(viewModel) {
        onBindViewModel(viewModel)
        onDispose { onBindViewModel(null) }
    }

    DisposableEffect(premiumViewModel) {
        onBindPremiumViewModel(premiumViewModel)
        onDispose { onBindPremiumViewModel(null) }
    }

    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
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
    val isSearchSubmitting by viewModel.isSearchSubmitting.collectAsStateWithLifecycle()
    val searchError by viewModel.searchError.collectAsStateWithLifecycle()
    val faviconStates by viewModel.faviconStates.collectAsStateWithLifecycle()

    val authSessionState by authViewModel.sessionState.collectAsStateWithLifecycle()
    val isAuthBusy by authViewModel.isBusy.collectAsStateWithLifecycle()
    val authFormError by authViewModel.formError.collectAsStateWithLifecycle()
    val authStatusBanner by authViewModel.statusBanner.collectAsStateWithLifecycle()
    val requiresRecentLogin by authViewModel.requiresRecentLoginForDelete.collectAsStateWithLifecycle()
    val signedInUser = (authSessionState as? AuthSessionState.Authenticated)?.user

    val activePermissionPrompt by viewModel.activePermissionPrompt.collectAsStateWithLifecycle()
    val androidPermissionStatus by viewModel.androidPermissionStatus.collectAsStateWithLifecycle()
    val savedWebsitePermissions by viewModel.allWebsitePermissions.collectAsStateWithLifecycle()
    val websiteNotifications by viewModel.websiteNotifications.collectAsStateWithLifecycle()
    val unreadNotificationCount by viewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val isSiteSettingsSheetOpen by viewModel.isSiteSettingsSheetOpen.collectAsStateWithLifecycle()
    val activeSitePermissions by viewModel.activeSitePermissions.collectAsStateWithLifecycle()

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
    val premiumUiState by premiumViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(signedInUser?.uid) {
        premiumViewModel.syncForUser(signedInUser)
    }

    LaunchedEffect(pendingOpenPrivateStorageUnlock, premiumUiState.isPremiumActive) {
        if (pendingOpenPrivateStorageUnlock) {
            onConsumePrivateStorageUnlock()
            if (premiumUiState.isPremiumActive) {
                viewModel.openPrivateStorage()
            } else {
                premiumViewModel.setHighlightedFeature(PremiumFeature.PRIVATE_STORAGE)
                viewModel.navigateTo(AuraDestination.Premium(PremiumFeature.PRIVATE_STORAGE))
            }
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
                viewModel.submitQueryOrUrl(spoken)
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

    val isPrivateActive = activeTab?.isIncognito == true
    val incognitoTabCount = remember(tabs) { tabs.count { it.isIncognito } }
    val hostActivity = PcModeActivationManager.findValidHostActivity(context)

    LaunchedEffect(premiumUiState.pendingCheckoutLaunch, hostActivity) {
        val launchRequest = premiumUiState.pendingCheckoutLaunch ?: return@LaunchedEffect
        premiumViewModel.consumePendingCheckoutLaunch()
        val activity = hostActivity
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            premiumViewModel.onCheckoutLaunchFailed(
                "Unable to open Razorpay Checkout because the browser screen is no longer active."
            )
            return@LaunchedEffect
        }
        RazorpayCheckoutLauncher.openCheckout(activity, launchRequest).onFailure { err ->
            premiumViewModel.onCheckoutLaunchFailed(
                err.message ?: "Unable to start Razorpay LIVE Checkout."
            )
        }
    }

    fun openPremiumScreen(highlightedFeature: PremiumFeature? = null) {
        premiumViewModel.setHighlightedFeature(highlightedFeature)
        viewModel.navigateTo(AuraDestination.Premium(highlightedFeature))
    }

    fun requirePremiumOrRun(feature: PremiumFeature, action: () -> Unit) {
        if (premiumUiState.isPremiumActive) {
            action()
        } else {
            openPremiumScreen(feature)
        }
    }

    val shouldFlagSecure = (isPrivateActive && ghostSecurityConfig.flagSecureEnabled) ||
        destination == AuraDestination.PrivateStorage ||
        destination == AuraDestination.GhostControlCenter
    val shouldHideFromRecents = (isPrivateActive && ghostSecurityConfig.hideFromRecents) ||
        destination == AuraDestination.PrivateStorage ||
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
                                    isSearchSubmitting = isSearchSubmitting,
                                    searchError = searchError,
                                    accountTitle = signedInUser?.displayName?.ifBlank { signedInUser.email },
                                    accountInitials = signedInUser?.initials,
                                    onClearSearchError = { viewModel.clearSearchError() },
                                    onSearchEngineSelected = { viewModel.updateSearchEngine(it) },
                                    onOpenAccount = openAccountDestination,
                                    onSearchSubmit = { viewModel.submitQueryOrUrl(it) },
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
                                    onTogglePcMode = ::requestPcModeToggle,
                                    incognitoTabCount = incognitoTabCount,
                                    onTogglePrivateMode = { enabled -> viewModel.setPrivateIncognitoMode(enabled) },
                                    onEndIncognitoSession = { viewModel.endIncognitoSession() },
                                    ghostSession = ghostSession,
                                    ghostShield = ghostShield,
                                    privateStorageFileCount = privateStorageUsage.totalFileCount,
                                    onOpenGhostControlCenter = {
                                        requirePremiumOrRun(PremiumFeature.GHOST_CONTROL_CENTER) {
                                            viewModel.openGhostControlCenter()
                                        }
                                    },
                                    onExecuteGhostPanic = { viewModel.executeGhostPanic() },
                                    onOpenPrivateStorage = {
                                        requirePremiumOrRun(PremiumFeature.PRIVATE_STORAGE) {
                                            viewModel.openPrivateStorage()
                                        }
                                    },
                                    premiumEntitlement = premiumUiState.entitlement,
                                    onOpenPremium = { feature -> openPremiumScreen(feature) }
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
                                        onSubmitUrl = { viewModel.submitQueryOrUrl(it) },
                                        onGoBack = { viewModel.goBack() },
                                        onGoHome = { viewModel.goHomeInActiveTab() },
                                        onReloadOrStop = { viewModel.reloadOrStop() },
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
                                        onResolveSslError = { viewModel.resolveSslError(it) },
                                        onOpenInCustomTab = { viewModel.openActiveTabInCustomTab(context) },
                                        onOpenShortcutSheet = { viewModel.openShortcutSheet() },
                                        adBlockerMenuSummary = when {
                                            !adBlockerUiState.config.isProtectionActive -> "Off"
                                            adBlockerUiState.stats.totalBlocked > 0L -> "${adBlockerUiState.stats.totalBlocked} blocked"
                                            else -> adBlockerUiState.config.mode.displayName
                                        },
                                        onOpenPrivateDnsAdBlocker = {
                                            requirePremiumOrRun(PremiumFeature.PRIVATE_DNS_AD_BLOCKER) {
                                                viewModel.navigateTo(AuraDestination.PrivateDnsAdBlocker)
                                            }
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
                                        onOpenGhostControlCenter = {
                                            requirePremiumOrRun(PremiumFeature.GHOST_CONTROL_CENTER) {
                                                viewModel.openGhostControlCenter()
                                            }
                                        },
                                        onExecuteGhostPanic = { viewModel.executeGhostPanic() },
                                        onSavePageToPrivateStorage = {
                                            requirePremiumOrRun(PremiumFeature.PRIVATE_STORAGE) {
                                                viewModel.saveActiveWebpageToPrivateStorage()
                                            }
                                        },
                                        onSaveBookmarkToPrivateStorage = {
                                            requirePremiumOrRun(PremiumFeature.PRIVATE_STORAGE) {
                                                viewModel.saveActiveBookmarkToPrivateStorage()
                                            }
                                        },
                                        onOpenPrivateStorage = {
                                            requirePremiumOrRun(PremiumFeature.PRIVATE_STORAGE) {
                                                viewModel.openPrivateStorage()
                                            }
                                        },
                                        onLockGhostNow = { viewModel.lockGhostModeManually() },
                                        premiumEntitlement = premiumUiState.entitlement,
                                        onOpenPremium = { feature -> openPremiumScreen(feature) }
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
                                    onBack = { viewModel.returnToMainView() }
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
                                        requirePremiumOrRun(PremiumFeature.PRIVATE_STORAGE) {
                                            viewModel.saveNormalDownloadToPrivateStorage(item)
                                        }
                                    }
                                )
                            }

                            AuraDestination.Settings -> {
                                SettingsScreen(
                                    preferences = preferences,
                                    engineInfo = viewModel.getEngineInfo(),
                                    passkeyCapabilities = viewModel.getPasskeyCapabilities(),
                                    unreadNotificationCount = unreadNotificationCount,
                                    accountTitle = signedInUser?.displayName?.ifBlank { signedInUser.email },
                                    accountSubtitle = signedInUser?.let { "${it.email} • ${it.provider.displayLabel}" },
                                    onOpenAccount = {
                                        authViewModel.clearFormError()
                                        if (signedInUser != null) {
                                            viewModel.navigateTo(AuraDestination.AccountProfile)
                                        } else {
                                            viewModel.navigateTo(AuraDestination.Login)
                                        }
                                    },
                                    onSearchEngineSelected = { viewModel.updateSearchEngine(it) },
                                    onStartupBehaviorSelected = { viewModel.updateStartupBehavior(it) },
                                    onDefaultHomepageSaved = { viewModel.updateDefaultHomepage(it) },
                                    onOpenLinksInNewTabChanged = { viewModel.updateOpenLinksInNewTab(it) },
                                    onThemeModeSelected = { viewModel.updateThemeMode(it) },
                                    onAccentPresetSelected = { viewModel.updateAccentPreset(it) },
                                    onHomeWallpaperSelected = { viewModel.updateHomeWallpaper(it) },
                                    onShowShortcutsChanged = { viewModel.updateShowShortcuts(it) },
                                    onShowBookmarksOnHomeChanged = { viewModel.updateShowBookmarksOnHome(it) },
                                    onTrackingProtectionChanged = { viewModel.updateTrackingProtection(it) },
                                    onHttpsOnlyChanged = { viewModel.updateHttpsOnly(it) },
                                    onAcceptCookiesChanged = { viewModel.updateAcceptCookies(it) },
                                    onBlockThirdPartyCookiesChanged = { viewModel.updateBlockThirdPartyCookies(it) },
                                    onDesktopModeDefaultChanged = { viewModel.updateDesktopModeDefault(it) },
                                    onPcModeToggled = ::requestPcModeToggle,
                                    onInputModeSelected = ::selectBrowserInputMode,
                                    onPcPointerModeSelected = { viewModel.updatePcPointerMode(it) },
                                    onPcCursorSizePxChanged = { viewModel.updatePcCursorSizePx(it) },
                                    onPcCursorSensitivityChanged = { viewModel.updatePcCursorSensitivity(it) },
                                    onPageZoomChanged = { viewModel.updatePageZoomPercent(it) },
                                    onAskBeforeDownloadChanged = { viewModel.updateAskBeforeDownload(it) },
                                    onAutoplayAllowedChanged = { viewModel.updateAutoplayAllowed(it) },
                                    onDefaultDownloadLocationSelected = { viewModel.updateDefaultDownloadLocation(it) },
                                    onPickCustomDownloadFolder = {
                                        runCatching { customFolderPickerLauncher.launch(null) }
                                    },
                                    onAskWhereToSaveChanged = { viewModel.updateAskWhereToSave(it) },
                                    onMaxSimultaneousDownloadsChanged = { viewModel.updateMaxSimultaneousDownloads(it) },
                                    onDownloadOverMobileDataChanged = { viewModel.updateDownloadOverMobileData(it) },
                                    onWifiOnlyDownloadsChanged = { viewModel.updateWifiOnlyDownloads(it) },
                                    onAutoRetryDownloadsChanged = { viewModel.updateAutoRetryDownloads(it) },
                                    onDownloadNotificationsChanged = { viewModel.updateDownloadNotificationsEnabled(it) },
                                    onDownloadCompletionNotificationsChanged = { viewModel.updateDownloadCompletionNotificationsEnabled(it) },
                                    onPauseDownloadsOnBatterySaverChanged = { viewModel.updatePauseDownloadsOnBatterySaver(it) },
                                    onAskBeforeLargeDownloadChanged = { viewModel.updateAskBeforeLargeDownload(it) },
                                    onLargeFileThresholdMbChanged = { viewModel.updateLargeFileThresholdMb(it) },
                                    onClearCompletedDownloads = { viewModel.clearCompletedDownloads() },
                                    onClearBrowsingData = { viewModel.clearBrowsingData(it) },
                                    onClearCacheOnly = { viewModel.clearCacheOnly() },
                                    onOpenNewPrivateTab = { viewModel.openNewTab(isIncognito = true) },
                                    isPrivateModeActive = isPrivateActive,
                                    incognitoTabCount = incognitoTabCount,
                                    onTogglePrivateMode = { enabled -> viewModel.setPrivateIncognitoMode(enabled) },
                                    onEndIncognitoSession = { viewModel.endIncognitoSession() },
                                    onOpenSystemDownloads = { viewModel.openSystemDownloads() },
                                    onOpenAutofillSettings = { viewModel.openSystemAutofillSettings() },
                                    onOpenWebsitePermissions = { viewModel.navigateTo(AuraDestination.WebsitePermissions) },
                                    onOpenNotificationSettings = { viewModel.navigateTo(AuraDestination.NotificationSettings) },
                                    onOpenNotificationCenter = { viewModel.navigateTo(AuraDestination.NotificationCenter) },
                                    adBlockerStatusSummary = if (adBlockerUiState.config.isProtectionActive) {
                                        "${adBlockerUiState.health.activeProviderName} • ${adBlockerUiState.stats.totalBlocked} blocked"
                                    } else {
                                        "Off • Built-in DNS and request ad blocking disabled"
                                    },
                                    adBlockerTrailingBadge = if (adBlockerUiState.config.isProtectionActive) {
                                        adBlockerUiState.config.mode.displayName
                                    } else {
                                        "Off"
                                    },
                                    onOpenPrivateDnsAdBlocker = {
                                        requirePremiumOrRun(PremiumFeature.PRIVATE_DNS_AD_BLOCKER) {
                                            viewModel.navigateTo(AuraDestination.PrivateDnsAdBlocker)
                                        }
                                    },
                                    ghostModeSummary = if (ghostSession.isActive) {
                                        "Active • ${ghostShield.sessionTrackersBlocked} blocked • ${ghostSession.identities.size} identity"
                                    } else {
                                        "Ghost Shield • Self-Destruct • Isolated Identities • Ghost Lock"
                                    },
                                    privateStorageSummary = if (privateStorageUsage.totalFileCount > 0) {
                                        "${privateStorageUsage.totalFileCount} encrypted files • ${formatStorageBytes(privateStorageUsage.totalUsedBytes)} • Android Files integrated"
                                    } else {
                                        "Permanent AES-256 encrypted storage • Android Files integrated"
                                    },
                                    onOpenGhostControlCenter = {
                                        requirePremiumOrRun(PremiumFeature.GHOST_CONTROL_CENTER) {
                                            viewModel.openGhostControlCenter()
                                        }
                                    },
                                    onOpenPrivateStorage = {
                                        requirePremiumOrRun(PremiumFeature.PRIVATE_STORAGE) {
                                            viewModel.openPrivateStorage()
                                        }
                                    },
                                    premiumEntitlement = premiumUiState.entitlement,
                                    onOpenPremium = { feature -> openPremiumScreen(feature) },
                                    onBack = { viewModel.returnToMainView() }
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
                                WebsitePermissionsScreen(
                                    androidStatus = androidPermissionStatus,
                                    savedPermissions = savedWebsitePermissions,
                                    onRequestAndroidPermissions = { viewModel.requestAndroidPermissionsManually(it) },
                                    onOpenAndroidAppSettings = { viewModel.openAndroidAppSettings() },
                                    onUpdateWebsitePermission = { origin, type, state ->
                                        viewModel.setSitePermission(origin, type, state, isIncognito = false)
                                    },
                                    onResetOriginPermissions = { origin ->
                                        viewModel.resetSitePermissions(origin, isIncognito = false)
                                    },
                                    onResetAllPermissions = { viewModel.resetAllWebsitePermissions() },
                                    onBack = { viewModel.navigateTo(AuraDestination.Settings) }
                                )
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
                                AuthLoginScreen(
                                    isBusy = isAuthBusy,
                                    errorMessage = authFormError,
                                    onClearError = { authViewModel.clearFormError() },
                                    onContinueWithGoogle = {
                                        authViewModel.continueWithGoogle(context) {
                                            viewModel.navigateTo(AuraDestination.AccountProfile)
                                        }
                                    },
                                    onLoginWithEmail = { email, password ->
                                        authViewModel.loginWithEmail(email, password) {
                                            viewModel.navigateTo(AuraDestination.AccountProfile)
                                        }
                                    },
                                    onNavigateToSignup = { viewModel.navigateTo(AuraDestination.Signup) },
                                    onNavigateToForgotPassword = { viewModel.navigateTo(AuraDestination.ForgotPassword) },
                                    onContinueAsGuest = { viewModel.returnToMainView() },
                                    onBack = { viewModel.returnToMainView() }
                                )
                            }

                            AuraDestination.Signup -> {
                                AuthSignupScreen(
                                    isBusy = isAuthBusy,
                                    errorMessage = authFormError,
                                    onClearError = { authViewModel.clearFormError() },
                                    onContinueWithGoogle = {
                                        authViewModel.continueWithGoogle(context) {
                                            viewModel.navigateTo(AuraDestination.AccountProfile)
                                        }
                                    },
                                    onSignUpWithEmail = { fullName, email, password, confirmPassword ->
                                        authViewModel.signUpWithEmail(fullName, email, password, confirmPassword) {
                                            viewModel.navigateTo(AuraDestination.AccountProfile)
                                        }
                                    },
                                    onNavigateToLogin = { viewModel.navigateTo(AuraDestination.Login) },
                                    onContinueAsGuest = { viewModel.returnToMainView() },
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
                                val user = signedInUser
                                if (user != null) {
                                    AccountProfileScreen(
                                        user = user,
                                        isBusy = isAuthBusy,
                                        errorMessage = authFormError,
                                        requiresRecentLogin = requiresRecentLogin,
                                        onLogout = {
                                            authViewModel.logout {
                                                viewModel.returnToMainView()
                                            }
                                        },
                                        onDeleteAccount = {
                                            authViewModel.deleteAccount {
                                                viewModel.returnToMainView()
                                            }
                                        },
                                        onBack = { viewModel.returnToMainView() },
                                        premiumEntitlement = premiumUiState.entitlement,
                                        onOpenPremium = { openPremiumScreen(null) }
                                    )
                                } else {
                                    AuthLoginScreen(
                                        isBusy = isAuthBusy,
                                        errorMessage = authFormError,
                                        onClearError = { authViewModel.clearFormError() },
                                        onContinueWithGoogle = {
                                            authViewModel.continueWithGoogle(context) {
                                                viewModel.navigateTo(AuraDestination.AccountProfile)
                                            }
                                        },
                                        onLoginWithEmail = { email, password ->
                                            authViewModel.loginWithEmail(email, password) {
                                                viewModel.navigateTo(AuraDestination.AccountProfile)
                                            }
                                        },
                                        onNavigateToSignup = { viewModel.navigateTo(AuraDestination.Signup) },
                                        onNavigateToForgotPassword = { viewModel.navigateTo(AuraDestination.ForgotPassword) },
                                        onContinueAsGuest = { viewModel.returnToMainView() },
                                        onBack = { viewModel.returnToMainView() }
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

                            is AuraDestination.Premium -> {
                                VeyraPremiumScreen(
                                    uiState = premiumUiState,
                                    signedInUser = signedInUser,
                                    onBack = { viewModel.returnToMainView() },
                                    onSelectPlan = { plan -> premiumViewModel.selectPlan(plan) },
                                    onRequestSubscribe = { plan ->
                                        premiumViewModel.requestSubscribeConfirmation(plan, signedInUser)
                                    },
                                    onConfirmLiveSubscribe = {
                                        premiumViewModel.confirmAndCreateLiveSubscription(signedInUser)
                                    },
                                    onDismissSubscribeConfirmation = {
                                        premiumViewModel.dismissCheckoutConfirmation()
                                    },
                                    onCheckOrRestoreStatus = {
                                        premiumViewModel.refreshSubscriptionAndPlans(
                                            user = signedInUser,
                                            userInitiated = true
                                        )
                                    },
                                    onOpenSignIn = {
                                        authViewModel.clearFormError()
                                        viewModel.navigateTo(AuraDestination.Login)
                                    },
                                    onClearNotice = { premiumViewModel.clearStatusNotice() }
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
                val currentTab = activeTab
                if (isSiteSettingsSheetOpen && currentTab != null && !currentTab.isHomePage && currentTab.url.isNotBlank()) {
                    val origin = OriginNormalizer.normalizeOrigin(currentTab.url) ?: currentTab.url
                    SiteSettingsSheet(
                        tab = currentTab,
                        sitePermissions = activeSitePermissions,
                        androidStatus = androidPermissionStatus,
                        onChangePermission = { type, state ->
                            viewModel.setSitePermission(
                                origin = origin,
                                type = type,
                                state = state,
                                isIncognito = currentTab.isIncognito
                            )
                        },
                        onResetSitePermissions = {
                            viewModel.resetSitePermissions(origin, isIncognito = currentTab.isIncognito)
                        },
                        onBlockAllSitePermissions = {
                            viewModel.blockAllSitePermissions(origin, isIncognito = currentTab.isIncognito)
                        },
                        onClearSiteCookies = { viewModel.clearSiteCookies(origin) },
                        onClearSiteData = { viewModel.clearSiteData(origin) },
                        onOpenGlobalPermissions = { viewModel.navigateTo(AuraDestination.WebsitePermissions) },
                        isAdBlockerEnabled = adBlockerUiState.config.isProtectionActive,
                        siteWhitelistEntry = viewModel.privateDnsController.getWhitelistEntryForUrl(currentTab.url),
                        onPauseAdBlockForSite = { viewModel.pauseAdBlockForSite(currentTab.url) },
                        onAllowlistSite = { viewModel.addAdBlockWhitelistDomain(currentTab.url) },
                        onRestoreAdBlockForSite = { viewModel.restoreAdBlockForSite(currentTab.url) },
                        onOpenPrivateDnsSettings = {
                            viewModel.closeSiteSettingsSheet()
                            requirePremiumOrRun(PremiumFeature.PRIVATE_DNS_AD_BLOCKER) {
                                viewModel.navigateTo(AuraDestination.PrivateDnsAdBlocker)
                            }
                        },
                        onDismiss = { viewModel.closeSiteSettingsSheet() }
                    )
                }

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
            }
        }
    }
}
