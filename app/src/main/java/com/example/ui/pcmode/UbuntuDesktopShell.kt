package com.example.ui.pcmode

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.GeckoRuntimeProvider
import com.example.browser.GeckoViewAuthConfigurator
import com.example.database.BookmarkEntity
import com.example.database.ClosedTabEntity
import com.example.database.DownloadEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraErrorState
import com.example.designsystem.VeyraFaviconIcon
import com.example.designsystem.VeyraLoadingIndicator
import com.example.designsystem.VeyraLogoMark
import com.example.downloads.DownloadProgressSnapshot
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.search.SearchEngineType
import com.example.settings.BrowserInputMode
import com.example.settings.BrowserPreferences
import com.example.settings.PcPointerMode
import com.example.settings.ThemeMode
import com.example.settings.TouchpadSettings
import com.example.tabs.BrowserTab
import com.example.tabs.WebContextMenuRequest
import com.example.ui.browser.UrlLongPressBottomSheet
import com.example.ui.browser.copyUrlWithToast
import com.example.ui.browser.shareUrlViaAndroidSheet
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import org.mozilla.geckoview.GeckoView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Genuine Desktop Chrome / Edge style PC Mode Shell for VEYRA Browser:
 * - Zero side toolbar: full-width landscape web viewport below the clean desktop browser chrome.
 * - Top Tab Strip + Navigation & Synced Omnibox + Three-Line Hamburger Menu (`☰`) right of URL bar.
 * - Top-right floating Hamburger Dropdown Menu with keyboard-shortcut hints and virtual mouse hover.
 * - Centered New Tab Home Page with prominent Search Bar synced live with the top URL address bar.
 * - Floating Desktop Modal Windows for Settings (with Mouse & Cursor Settings), History, Downloads,
 *   Saves/Bookmarks, and Tab Switcher — never opening full-screen mobile Android pages in PC Mode.
 * - Clean Z-Index stack keeping Virtual Mouse Cursor (`2147483647f`) strictly above all menus,
 *   modals, trackpad widget, and full-screen GeckoView webviews.
 */
@OptIn(ExperimentalComposeUiApi::class)
@SuppressLint("ClickableViewAccessibility")
@Composable
fun UbuntuDesktopShell(
    tabs: List<BrowserTab>,
    activeTab: BrowserTab?,
    preferences: BrowserPreferences,
    isBookmarked: Boolean,
    recentSearches: List<String>,
    history: List<HistoryEntity>,
    bookmarks: List<BookmarkEntity>,
    downloads: List<DownloadEntity>,
    downloadProgress: Map<Long, DownloadProgressSnapshot>,
    closedTabs: List<ClosedTabEntity>,
    faviconStates: Map<String, FaviconState>,
    adBlockerSummary: String,
    pointerMode: PcPointerMode,
    inputMode: BrowserInputMode = preferences.inputMode,
    touchpadSettings: TouchpadSettings = preferences.touchpadSettings,
    cursorSensitivity: Float,
    cursorSizePx: Int,
    onSelectInputMode: (BrowserInputMode) -> Unit = {},
    onUpdateTouchpadSettings: (TouchpadSettings) -> Unit = {},
    onToggleVirtualMouse: (Boolean) -> Unit,
    onSelectPointerMode: (PcPointerMode) -> Unit,
    onCursorSensitivityChanged: (Float) -> Unit,
    onCursorSizePxChanged: (Int) -> Unit,
    onSearchEngineSelected: (SearchEngineType) -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onTrackingProtectionChanged: (Boolean) -> Unit,
    onHttpsOnlyChanged: (Boolean) -> Unit,
    onPageZoomChanged: (Int) -> Unit,
    onClearCacheOnly: () -> Unit,
    onAttachGeckoView: (String, GeckoView) -> Unit,
    onDetachGeckoView: (GeckoView) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onRestoreLastClosedTab: () -> Unit,
    onGoBack: () -> Boolean,
    onGoForward: () -> Boolean,
    onReloadOrStop: () -> Unit,
    onGoHome: () -> Unit,
    onToggleBookmark: () -> Unit,
    onDeleteBookmark: (BookmarkEntity) -> Unit,
    onDeleteHistory: (HistoryEntity) -> Unit,
    onClearAllHistory: () -> Unit,
    onOpenDownload: (DownloadEntity) -> Unit,
    onShareDownload: (DownloadEntity) -> Unit,
    onPauseDownload: (DownloadEntity) -> Unit,
    onResumeDownload: (DownloadEntity) -> Unit,
    onRetryDownload: (DownloadEntity) -> Unit,
    onDeleteDownload: (DownloadEntity) -> Unit,
    onOpenSystemDownloads: () -> Unit,
    onVoiceSearchClick: () -> Unit,
    onRequestExitPcMode: () -> Unit,
    isFindInPageVisible: Boolean = false,
    onToggleFindInPage: (Boolean) -> Unit = {},
    onUpdateFindQuery: (String) -> Unit = {},
    onFindNext: (Boolean) -> Unit = {},
    onRegisterHardwareKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit = {},
    isSpeedBoostEnabled: Boolean = true,
    onToggleSpeedBoost: () -> Unit = {},
    webContextMenu: WebContextMenuRequest? = null,
    onDismissWebContextMenu: () -> Unit = {},
    onOpenUrlInNewTab: (String) -> Unit = onOpenUrl,
    onSaveImageUrl: (String) -> Unit = {},
    onViewPageSource: () -> Unit = {},
    onSetProtectedSplitTab: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val rootView = LocalView.current
    val focusManager = LocalFocusManager.current
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val hostActivity = remember(context) { context.findHostActivity() }

    var isHamburgerMenuOpen by remember { mutableStateOf(false) }
    var isFloatingBallMenuOpen by remember { mutableStateOf(false) }
    var isVirtualKeyboardOpen by remember { mutableStateOf(false) }
    var isMouseRailOpen by remember { mutableStateOf(pointerMode != PcPointerMode.NORMAL) }
    var pcKeyboardModifiers by remember { mutableStateOf(PcKeyboardModifierState()) }
    var isSpaceHeld by remember { mutableStateOf(false) }
    var isOverwriteMode by remember { mutableStateOf(false) }
    var isPcFullscreen by remember { mutableStateOf(false) }
    var isTaskbarPinned by remember { mutableStateOf(true) }
    var isSplitViewEnabled by remember { mutableStateOf(false) }
    var splitSecondaryTabId by remember { mutableStateOf<String?>(null) }
    var activeModal by remember { mutableStateOf(DesktopModalType.NONE) }
    var isTerminalOpen by remember { mutableStateOf(false) }
    var isUrlLongPressSheetOpen by remember { mutableStateOf(false) }
    var isContextMenuOpen by remember { mutableStateOf(false) }

    // Two-way synchronized search / URL state shared by Top Omnibox AND New Tab Center Search Bar
    val omniboxFocusRequester = remember { FocusRequester() }
    val homeSearchFocusRequester = remember { FocusRequester() }
    val findFocusRequester = remember { FocusRequester() }
    val devToolsFocusRequester = remember { FocusRequester() }

    var isOmniboxFocused by remember { mutableStateOf(false) }
    var isHomeSearchFocused by remember { mutableStateOf(false) }
    var isFindFocused by remember { mutableStateOf(false) }
    var isDevToolsFocused by remember { mutableStateOf(false) }

    var omniboxValue by remember(activeTab?.id, activeTab?.url, activeTab?.isHomePage) {
        val initial = if (activeTab == null || activeTab.isHomePage) "" else activeTab.url
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    val omniboxHistory = remember(activeTab?.id) { VeyraEditableFieldHistory() }

    var findQueryValue by remember(activeTab?.id) { mutableStateOf(TextFieldValue("")) }
    val findHistory = remember(activeTab?.id) { VeyraEditableFieldHistory() }

    var devToolsCmdValue by remember { mutableStateOf(TextFieldValue("")) }
    val devToolsHistory = remember { VeyraEditableFieldHistory() }
    var devToolsSubmitCounter by remember { mutableIntStateOf(0) }

    val keyDeduplicator = remember { KeyEventDeduplicator() }
    val consumedVirtualShortcutKeyCodes = remember { mutableSetOf<Int>() }
    val consumedHardwareShortcutKeyCodes = remember { mutableSetOf<Int>() }

    var attachedGeckoView by remember { mutableStateOf<GeckoView?>(null) }
    var rootWindowPos by remember { mutableStateOf(Offset.Zero) }

    val webCursorType by GeckoPcModeBridge.webCursorType.collectAsStateWithLifecycle()
    val isTaskbarAutoHidden by GeckoPcModeBridge.isTaskbarAutoHidden.collectAsStateWithLifecycle()

    // Real Android InputManager detector for physical USB & Bluetooth mice (never auto-switches mode)
    val externalMouseDetector = remember(context) { ExternalMouseDetector(context) }
    DisposableEffect(externalMouseDetector) {
        externalMouseDetector.start()
        onDispose { externalMouseDetector.stop() }
    }
    val connectedExternalMice by externalMouseDetector.connectedMice.collectAsStateWithLifecycle()
    val hasExternalMouseConnected by externalMouseDetector.hasExternalMouse.collectAsStateWithLifecycle()

    // Unified Four-Mode Input Coordinator
    val inputCoordinator = remember {
        VeyraInputCoordinator(
            initialInputMode = inputMode,
            initialPointerMode = pointerMode,
            initialTouchpadSettings = touchpadSettings
        )
    }

    val cursorEngine = remember {
        CursorEngineController(
            initialMode = pointerMode,
            initialSensitivity = touchpadSettings.pointerSensitivity,
            initialCursorSizePx = cursorSizePx,
            initialPointerSpeed = touchpadSettings.pointerSpeed
        )
    }

    val currentTab = activeTab
    val showWebContent = currentTab != null && !currentTab.isHomePage
    val isAnyContextMenuOpen = isContextMenuOpen || webContextMenu != null
    val suspendedTabCount = remember(tabs) { tabs.count { it.isSuspended } }
    val splitSecondaryTab = remember(isSplitViewEnabled, splitSecondaryTabId, tabs, currentTab?.id) {
        if (!isSplitViewEnabled) null
        else tabs.firstOrNull { it.id == splitSecondaryTabId && it.id != currentTab?.id }
            ?: tabs.firstOrNull { it.id != currentTab?.id }
    }

    LaunchedEffect(currentTab?.id) {
        GeckoPcModeBridge.resetTaskbarAutoHide()
    }

    LaunchedEffect(isSplitViewEnabled, splitSecondaryTab?.id) {
        if (isSplitViewEnabled) {
            splitSecondaryTabId = splitSecondaryTab?.id
            onSetProtectedSplitTab(splitSecondaryTab?.id)
        } else {
            splitSecondaryTabId = null
            onSetProtectedSplitTab(null)
        }
    }

    val activeTopLayer = when {
        isAnyContextMenuOpen -> CursorUiLayer.CONTEXT_MENU
        isHamburgerMenuOpen -> CursorUiLayer.DROPDOWN_MENU
        activeModal != DesktopModalType.NONE -> CursorUiLayer.MODAL
        else -> CursorUiLayer.BASE_CONTENT
    }
    val isViewportOccluded = isHamburgerMenuOpen ||
        isFloatingBallMenuOpen ||
        activeModal != DesktopModalType.NONE ||
        isAnyContextMenuOpen ||
        isUrlLongPressSheetOpen

    fun hideSoftKeyboardStrictly() {
        softwareKeyboardController?.hide()
        val window = hostActivity?.window
        if (window != null) {
            runCatching {
                WindowCompat.getInsetsController(window, rootView)
                    .hide(WindowInsetsCompat.Type.ime())
            }
        }
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        runCatching { imm?.hideSoftInputFromWindow(rootView.windowToken, 0) }
    }

    fun releaseModifierKeyEvents(
        previous: PcKeyboardModifierState,
        next: PcKeyboardModifierState
    ) {
        val gv = if (showWebContent) attachedGeckoView else null
        if (gv == null) return
        val nextMeta = next.toAndroidMetaState()
        if (previous.ctrl.isActive && !next.ctrl.isActive) {
            PcModeInputEngine.dispatchNativeKeyEvent(
                geckoView = gv,
                action = KeyEvent.ACTION_UP,
                keyCode = KeyEvent.KEYCODE_CTRL_LEFT,
                metaState = nextMeta
            )
        }
        if (previous.shift.isActive && !next.shift.isActive) {
            PcModeInputEngine.dispatchNativeKeyEvent(
                geckoView = gv,
                action = KeyEvent.ACTION_UP,
                keyCode = KeyEvent.KEYCODE_SHIFT_LEFT,
                metaState = nextMeta
            )
        }
        if (previous.alt.isActive && !next.alt.isActive) {
            PcModeInputEngine.dispatchNativeKeyEvent(
                geckoView = gv,
                action = KeyEvent.ACTION_UP,
                keyCode = KeyEvent.KEYCODE_ALT_LEFT,
                metaState = nextMeta
            )
        }
    }

    fun consumeStickyModifiersAndSync() {
        if (!pcKeyboardModifiers.hasAnyStickyOrLocked) return
        val previous = pcKeyboardModifiers
        val next = previous.consumeSticky()
        if (next != previous) {
            pcKeyboardModifiers = next
            releaseModifierKeyEvents(previous, next)
        }
    }

    fun handleVirtualModifierTap(modKey: StickyModifierKey) {
        val previous = pcKeyboardModifiers
        val next = previous.onModifierTapped(modKey, SystemClock.uptimeMillis())
        pcKeyboardModifiers = next
        val gv = if (showWebContent) attachedGeckoView else null
        if (gv != null) {
            val wasActive = previous.stateOf(modKey).isActive
            val nowActive = next.stateOf(modKey).isActive
            val keyCode = when (modKey) {
                StickyModifierKey.CTRL -> KeyEvent.KEYCODE_CTRL_LEFT
                StickyModifierKey.SHIFT -> KeyEvent.KEYCODE_SHIFT_LEFT
                StickyModifierKey.ALT -> KeyEvent.KEYCODE_ALT_LEFT
            }
            if (!wasActive && nowActive) {
                PcModeInputEngine.dispatchNativeKeyEvent(
                    geckoView = gv,
                    action = KeyEvent.ACTION_DOWN,
                    keyCode = keyCode,
                    metaState = next.toAndroidMetaState()
                )
            } else if (wasActive && !nowActive) {
                PcModeInputEngine.dispatchNativeKeyEvent(
                    geckoView = gv,
                    action = KeyEvent.ACTION_UP,
                    keyCode = keyCode,
                    metaState = next.toAndroidMetaState()
                )
            }
        }
    }

    fun handleVirtualCapsLockToggle() {
        val next = pcKeyboardModifiers.toggleCapsLock()
        pcKeyboardModifiers = next
        val gv = if (showWebContent) attachedGeckoView else null
        if (gv != null) {
            PcModeInputEngine.dispatchNativeKeyTap(
                geckoView = gv,
                keyCode = KeyEvent.KEYCODE_CAPS_LOCK,
                metaState = next.toAndroidMetaState()
            )
        }
    }

    fun resetStuckModifiers() {
        isSpaceHeld = false
        consumedVirtualShortcutKeyCodes.clear()
        consumedHardwareShortcutKeyCodes.clear()
        keyDeduplicator.reset()
        PcModeInputEngine.clearActiveKeyDownTimes()
        if (pcKeyboardModifiers.hasAnyStickyOrLocked) {
            val previous = pcKeyboardModifiers
            val next = previous.resetTransientModifiers()
            pcKeyboardModifiers = next
            releaseModifierKeyEvents(previous, next)
        }
    }

    // Permanent ZERO System Keyboard (IME) enforcement + WebExtension PC Mode bridge sync
    DisposableEffect(hostActivity) {
        val window = hostActivity?.window
        val previousSoftInputMode = window?.attributes?.softInputMode
        window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        )
        hideSoftKeyboardStrictly()
        GeckoPcModeBridge.onWebClipboardCopy = { copied ->
            writeClipboardText(context, copied)
        }
        GeckoPcModeBridge.syncWithRuntime(
            runtime = GeckoRuntimeProvider.getRuntimeOrNull(),
            enabled = true,
            isKeyboardUnlocked = false
        )
        onDispose {
            resetStuckModifiers()
            GeckoPcModeBridge.onWebClipboardCopy = null
            GeckoPcModeBridge.lockWebKeyboard()
            GeckoPcModeBridge.syncWithRuntime(
                runtime = GeckoRuntimeProvider.getRuntimeOrNull(),
                enabled = false,
                isKeyboardUnlocked = false
            )
            if (window != null && previousSoftInputMode != null) {
                window.setSoftInputMode(previousSoftInputMode)
            }
        }
    }

    // Lifecycle safety: reset any held/stuck modifier state on pause/stop or keyboard dismiss
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                resetStuckModifiers()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isVirtualKeyboardOpen) {
        if (!isVirtualKeyboardOpen) {
            resetStuckModifiers()
        }
    }

    LaunchedEffect(isFindInPageVisible) {
        if (!isFindInPageVisible) {
            isFindFocused = false
        }
    }

    // Real-time Android IME visibility guard: NEVER allow system soft keyboard to stay visible in PC Mode
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val isImeCurrentlyVisible = imeBottomPx > 0
    LaunchedEffect(isImeCurrentlyVisible) {
        if (isImeCurrentlyVisible) {
            hideSoftKeyboardStrictly()
        }
    }

    LaunchedEffect(isOmniboxFocused, isHomeSearchFocused, isFindFocused, isDevToolsFocused) {
        if (isOmniboxFocused || isHomeSearchFocused || isFindFocused || isDevToolsFocused) {
            hideSoftKeyboardStrictly()
        }
    }

    // Sync active keyboard modifiers to WebExtension bridge
    LaunchedEffect(pcKeyboardModifiers) {
        GeckoPcModeBridge.syncStickyModifiers(pcKeyboardModifiers.toStickyModifiersState())
    }

    SideEffect {
        inputCoordinator.syncFromPreferences(
            newInputMode = inputMode,
            newPointerMode = pointerMode,
            newTouchpadSettings = touchpadSettings
        )
        inputCoordinator.syncConnectedMice(connectedExternalMice)
        val policy = inputCoordinator.currentPolicy()
        cursorEngine.syncConfig(
            newMode = if (policy.showSimulatedVirtualCursor) pointerMode else PcPointerMode.NORMAL,
            newSensitivity = touchpadSettings.pointerSensitivity,
            newCursorSizePx = cursorSizePx,
            newPointerSpeed = touchpadSettings.pointerSpeed
        )
        cursorEngine.syncActiveMetaState(pcKeyboardModifiers.toAndroidMetaState())
        cursorEngine.onMouseActionConsumedStickyModifiers = {
            consumeStickyModifiersAndSync()
        }
        cursorEngine.syncWebCursorType(if (showWebContent) webCursorType else PcCursorType.DEFAULT)
        cursorEngine.syncHostTargets(
            rootView = rootView,
            geckoView = if (showWebContent) attachedGeckoView else null,
            rootWindowPos = rootWindowPos,
            isViewportOccluded = isViewportOccluded,
            topLayer = activeTopLayer
        )
    }

    val routingPolicy = inputCoordinator.currentPolicy()
    val latestLongPressSheetOpen by rememberUpdatedState(isUrlLongPressSheetOpen)
    val latestFloatingBallMenuOpen by rememberUpdatedState(isFloatingBallMenuOpen)

    val advanceRecognizer = remember(cursorEngine, inputCoordinator) {
        TouchpadGestureRecognizer(
            callbacks = object : TouchpadGestureCallbacks {
                override fun onMoveCursor(rawDelta: Offset, dtMs: Long) {
                    cursorEngine.moveByRawDelta(rawDelta, dtMs)
                }

                override fun onLeftClick() {
                    if (!inputCoordinator.shouldAcceptClick(InputClickSource.VIRTUAL_TOUCHPAD, SystemClock.uptimeMillis())) {
                        return
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    cursorEngine.triggerLeftClick()
                }

                override fun onDoubleClick() {
                    if (!inputCoordinator.shouldAcceptClick(InputClickSource.VIRTUAL_TOUCHPAD, SystemClock.uptimeMillis())) {
                        return
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cursorEngine.triggerDoubleClick()
                }

                override fun onRightClick() {
                    if (!inputCoordinator.shouldAcceptClick(InputClickSource.VIRTUAL_TOUCHPAD, SystemClock.uptimeMillis())) {
                        return
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cursorEngine.triggerRightClick {
                        isHamburgerMenuOpen = false
                        isContextMenuOpen = true
                    }
                }

                override fun onDragStart() {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cursorEngine.beginDrag()
                }

                override fun onDragEnd() {
                    cursorEngine.endDrag()
                }

                override fun onTwoFingerScroll(deltaX: Float, deltaY: Float) {
                    cursorEngine.scrollContinuous(deltaX, deltaY)
                }

                override fun onTwoFingerScrollEnd() {
                    cursorEngine.endContinuousScroll()
                }

                override fun onPinchZoom(scaleFactor: Float) {
                    cursorEngine.triggerPinchZoom(scaleFactor)
                }
            },
            initialSettings = touchpadSettings
        )
    }

    LaunchedEffect(touchpadSettings) {
        advanceRecognizer.updateSettings(touchpadSettings)
    }

    LaunchedEffect(inputMode, pointerMode, isUrlLongPressSheetOpen) {
        val policyNow = inputCoordinator.currentPolicy()
        if (!policyNow.interceptFullscreenTouchAsTouchpad || isUrlLongPressSheetOpen) {
            inputCoordinator.handlePointerCancel(cursorEngine, listOf(advanceRecognizer))
        }
        if (inputMode != BrowserInputMode.PC_VIRTUAL_TOUCHPAD) {
            isMouseRailOpen = false
        }
    }

    DisposableEffect(advanceRecognizer, cursorEngine) {
        onDispose {
            advanceRecognizer.reset()
            cursorEngine.cancelDrag()
            cursorEngine.endContinuousScroll()
        }
    }

    // Live system Wi-Fi, battery & clock polling
    var currentTimeLabel by remember { mutableStateOf(formatCurrentTime()) }
    var batteryPercent by remember { mutableIntStateOf(readBatteryPercent(context)) }
    var isNetworkOnline by remember { mutableStateOf(readNetworkOnline(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            currentTimeLabel = formatCurrentTime()
            batteryPercent = readBatteryPercent(context)
            isNetworkOnline = readNetworkOnline(context)
            delay(15_000L)
        }
    }

    fun submitQuery(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        hideSoftKeyboardStrictly()
        focusManager.clearFocus()
        isOmniboxFocused = false
        isHomeSearchFocused = false
        isHamburgerMenuOpen = false
        isFloatingBallMenuOpen = false
        activeModal = DesktopModalType.NONE
        onSubmitUrl(trimmed)
    }

    fun executeBrowserShortcut(action: VeyraShortcutAction): Boolean {
        return when (action) {
            VeyraShortcutAction.FOCUS_ADDRESS_BAR -> {
                isPcFullscreen = false
                isHamburgerMenuOpen = false
                isFloatingBallMenuOpen = false
                isContextMenuOpen = false
                activeModal = DesktopModalType.NONE
                val currentText = omniboxValue.text
                omniboxValue = TextFieldValue(currentText, TextRange(0, currentText.length))
                mainHandler.post { runCatching { omniboxFocusRequester.requestFocus() } }
                true
            }
            VeyraShortcutAction.FIND_IN_PAGE -> {
                isHamburgerMenuOpen = false
                isFloatingBallMenuOpen = false
                isContextMenuOpen = false
                activeModal = DesktopModalType.NONE
                if (showWebContent) {
                    onToggleFindInPage(true)
                    val currentQuery = findQueryValue.text
                    findQueryValue = TextFieldValue(currentQuery, TextRange(0, currentQuery.length))
                    mainHandler.post { runCatching { findFocusRequester.requestFocus() } }
                } else {
                    val currentText = omniboxValue.text
                    omniboxValue = TextFieldValue(currentText, TextRange(0, currentText.length))
                    mainHandler.post { runCatching { homeSearchFocusRequester.requestFocus() } }
                }
                true
            }
            VeyraShortcutAction.NEW_TAB -> {
                isPcFullscreen = false
                isHamburgerMenuOpen = false
                isFloatingBallMenuOpen = false
                isContextMenuOpen = false
                activeModal = DesktopModalType.NONE
                onToggleFindInPage(false)
                omniboxValue = TextFieldValue("")
                onNewTab(false)
                mainHandler.post { runCatching { omniboxFocusRequester.requestFocus() } }
                true
            }
            VeyraShortcutAction.CLOSE_TAB -> {
                val targetId = currentTab?.id ?: return false
                onToggleFindInPage(false)
                onCloseTab(targetId)
                true
            }
            VeyraShortcutAction.REOPEN_CLOSED_TAB -> {
                onRestoreLastClosedTab()
                true
            }
            VeyraShortcutAction.RELOAD_PAGE -> {
                onReloadOrStop()
                true
            }
            VeyraShortcutAction.NEXT_TAB -> {
                if (tabs.size <= 1) return true
                val currentIdx = tabs.indexOfFirst { it.id == currentTab?.id }.coerceAtLeast(0)
                val nextTab = tabs[(currentIdx + 1) % tabs.size]
                focusManager.clearFocus()
                onSelectTab(nextTab.id)
                true
            }
            VeyraShortcutAction.PREVIOUS_TAB -> {
                if (tabs.size <= 1) return true
                val currentIdx = tabs.indexOfFirst { it.id == currentTab?.id }.coerceAtLeast(0)
                val prevTab = tabs[(currentIdx - 1 + tabs.size) % tabs.size]
                focusManager.clearFocus()
                onSelectTab(prevTab.id)
                true
            }
            VeyraShortcutAction.GO_BACK -> {
                onGoBack()
                true
            }
            VeyraShortcutAction.GO_FORWARD -> {
                onGoForward()
                true
            }
            VeyraShortcutAction.GO_HOME -> {
                focusManager.clearFocus()
                isHamburgerMenuOpen = false
                activeModal = DesktopModalType.NONE
                onToggleFindInPage(false)
                omniboxValue = TextFieldValue("")
                onGoHome()
                true
            }
            VeyraShortcutAction.TOGGLE_FULLSCREEN -> {
                isPcFullscreen = !isPcFullscreen
                hostActivity?.window?.let { win ->
                    val controller = WindowCompat.getInsetsController(win, win.decorView)
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                }
                true
            }
            VeyraShortcutAction.TOGGLE_DEVTOOLS -> {
                isTerminalOpen = !isTerminalOpen
                true
            }
            VeyraShortcutAction.CLOSE_WINDOW_SAFE -> {
                if (DesktopWindowClosePolicy.canSafelyCloseActivity(hostActivity)) {
                    hostActivity?.finishAndRemoveTask()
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
    }

    fun applyResultToComposeField(
        spec: PcVirtualKeySpec,
        currentValue: TextFieldValue,
        history: VeyraEditableFieldHistory,
        onValueChanged: (TextFieldValue) -> Unit,
        onSubmit: () -> Unit,
        onDismissFocus: () -> Unit
    ) {
        when (
            val result = VeyraTextFieldKeyProcessor.applyKey(
                current = currentValue,
                spec = spec,
                modifiers = pcKeyboardModifiers,
                clipboardText = readClipboardText(context),
                overwriteMode = isOverwriteMode,
                history = history
            )
        ) {
            is VeyraTextFieldKeyProcessor.ProcessResult.Updated -> {
                onValueChanged(result.value)
                result.clipboardWrite?.let { writeClipboardText(context, it) }
                result.overwriteModeToggled?.let { isOverwriteMode = it }
            }
            is VeyraTextFieldKeyProcessor.ProcessResult.CopyOnly -> {
                writeClipboardText(context, result.clipboardWrite)
            }
            VeyraTextFieldKeyProcessor.ProcessResult.Submit -> onSubmit()
            VeyraTextFieldKeyProcessor.ProcessResult.DismissFocus -> onDismissFocus()
            VeyraTextFieldKeyProcessor.ProcessResult.MoveFocusNext -> {
                focusManager.moveFocus(FocusDirection.Next)
            }
            VeyraTextFieldKeyProcessor.ProcessResult.MoveFocusPrevious -> {
                focusManager.moveFocus(FocusDirection.Previous)
            }
            VeyraTextFieldKeyProcessor.ProcessResult.NoOp -> Unit
        }
    }

    fun dispatchWebEditingFallbackIfNeeded(action: VeyraShortcutAction) {
        val command = when (action) {
            VeyraShortcutAction.SELECT_ALL -> "selectAll"
            VeyraShortcutAction.COPY -> "copy"
            VeyraShortcutAction.CUT -> "cut"
            VeyraShortcutAction.PASTE -> "paste"
            VeyraShortcutAction.UNDO -> "undo"
            VeyraShortcutAction.REDO -> "redo"
            else -> return
        }
        val pasteText = if (action == VeyraShortcutAction.PASTE) readClipboardText(context).orEmpty() else ""
        mainHandler.postDelayed({
            GeckoPcModeBridge.dispatchWebEditCommand(command = command, text = pasteText)
        }, 35L)
    }

    fun handleVirtualKeyDown(spec: PcVirtualKeySpec, repeatCount: Int) {
        val metaState = pcKeyboardModifiers.toAndroidMetaState()
        val nowMs = SystemClock.uptimeMillis()
        if (!keyDeduplicator.shouldProcess(
                keyCode = spec.androidKeyCode,
                action = KeyEvent.ACTION_DOWN,
                metaState = metaState,
                repeatCount = repeatCount,
                nowMs = nowMs
            )
        ) {
            return
        }

        val isComposeFieldFocused = isOmniboxFocused || isHomeSearchFocused || isFindFocused || isDevToolsFocused
        val shortcut = VeyraKeyboardShortcutResolver.resolve(
            keyCode = spec.androidKeyCode,
            ctrl = pcKeyboardModifiers.isCtrlEffective,
            alt = pcKeyboardModifiers.isAltEffective,
            shift = pcKeyboardModifiers.isShiftEffective,
            meta = false,
            isEditingTextField = isComposeFieldFocused,
            devToolsSupported = true
        )

        if (shortcut != null && !VeyraKeyboardShortcutResolver.isTextEditingAction(shortcut)) {
            if (repeatCount == 0) {
                executeBrowserShortcut(shortcut)
            }
            consumedVirtualShortcutKeyCodes.add(spec.androidKeyCode)
            return
        }

        if (isFindFocused) {
            applyResultToComposeField(
                spec = spec,
                currentValue = findQueryValue,
                history = findHistory,
                onValueChanged = { next ->
                    findQueryValue = next
                    onUpdateFindQuery(next.text)
                },
                onSubmit = { onFindNext(!pcKeyboardModifiers.isShiftEffective) },
                onDismissFocus = {
                    focusManager.clearFocus()
                    isFindFocused = false
                    onToggleFindInPage(false)
                }
            )
            return
        }

        if (isDevToolsFocused) {
            applyResultToComposeField(
                spec = spec,
                currentValue = devToolsCmdValue,
                history = devToolsHistory,
                onValueChanged = { devToolsCmdValue = it },
                onSubmit = { devToolsSubmitCounter++ },
                onDismissFocus = {
                    focusManager.clearFocus()
                    isDevToolsFocused = false
                }
            )
            return
        }

        if (isOmniboxFocused || isHomeSearchFocused) {
            applyResultToComposeField(
                spec = spec,
                currentValue = omniboxValue,
                history = omniboxHistory,
                onValueChanged = { omniboxValue = it },
                onSubmit = { submitQuery(omniboxValue.text) },
                onDismissFocus = {
                    focusManager.clearFocus()
                    isOmniboxFocused = false
                    isHomeSearchFocused = false
                }
            )
            return
        }

        // Unmodified Esc closes active desktop overlays/find bar/fullscreen cleanly before falling through to webpage
        if (spec.androidKeyCode == KeyEvent.KEYCODE_ESCAPE && !pcKeyboardModifiers.hasAnyStickyOrLocked) {
            val handledOverlay = when {
                isFindInPageVisible -> {
                    onToggleFindInPage(false)
                    true
                }
                isContextMenuOpen -> {
                    isContextMenuOpen = false
                    true
                }
                isHamburgerMenuOpen -> {
                    isHamburgerMenuOpen = false
                    true
                }
                activeModal != DesktopModalType.NONE -> {
                    activeModal = DesktopModalType.NONE
                    true
                }
                isPcFullscreen -> {
                    isPcFullscreen = false
                    true
                }
                else -> false
            }
            if (handledOverlay) {
                consumedVirtualShortcutKeyCodes.add(spec.androidKeyCode)
                return
            }
        }

        if (spec.id == "space") {
            isSpaceHeld = true
        }
        val gv = if (showWebContent) attachedGeckoView else null
        if (gv != null) {
            PcModeInputEngine.dispatchNativeKeyEvent(
                geckoView = gv,
                action = KeyEvent.ACTION_DOWN,
                keyCode = spec.androidKeyCode,
                metaState = metaState,
                repeatCount = repeatCount
            )
            if (shortcut != null && VeyraKeyboardShortcutResolver.isTextEditingAction(shortcut) && repeatCount == 0) {
                dispatchWebEditingFallbackIfNeeded(shortcut)
            }
        }
    }

    fun handleVirtualKeyUp(spec: PcVirtualKeySpec) {
        if (spec.id == "space") {
            isSpaceHeld = false
        }
        if (consumedVirtualShortcutKeyCodes.remove(spec.androidKeyCode)) {
            consumeStickyModifiersAndSync()
            return
        }
        val isComposeFieldFocused = isOmniboxFocused || isHomeSearchFocused || isFindFocused || isDevToolsFocused
        if (!isComposeFieldFocused) {
            val gv = if (showWebContent) attachedGeckoView else null
            if (gv != null) {
                PcModeInputEngine.dispatchNativeKeyEvent(
                    geckoView = gv,
                    action = KeyEvent.ACTION_UP,
                    keyCode = spec.androidKeyCode,
                    metaState = pcKeyboardModifiers.toAndroidMetaState(),
                    repeatCount = 0
                )
            }
        }
        consumeStickyModifiersAndSync()
    }

    // Physical Bluetooth / USB hardware keyboard shortcut integration for PC Mode
    val latestHardwareKeyHandler by rememberUpdatedState<(KeyEvent) -> Boolean> { event ->
        if (event.action == KeyEvent.ACTION_UP) {
            consumedHardwareShortcutKeyCodes.remove(event.keyCode)
        } else if (event.action == KeyEvent.ACTION_DOWN) {
            val isComposeFieldFocused = isOmniboxFocused || isHomeSearchFocused || isFindFocused || isDevToolsFocused
            val shortcut = VeyraKeyboardShortcutResolver.resolveFromAndroidKeyEvent(
                event = event,
                isEditingTextField = isComposeFieldFocused,
                devToolsSupported = true
            )
            if (shortcut != null && !VeyraKeyboardShortcutResolver.isTextEditingAction(shortcut)) {
                if (event.repeatCount == 0) {
                    executeBrowserShortcut(shortcut)
                }
                consumedHardwareShortcutKeyCodes.add(event.keyCode)
                true
            } else if (event.keyCode == KeyEvent.KEYCODE_ESCAPE &&
                !event.isCtrlPressed && !event.isAltPressed && !event.isShiftPressed && !event.isMetaPressed
            ) {
                val handled = when {
                    isFindInPageVisible -> {
                        onToggleFindInPage(false)
                        true
                    }
                    isContextMenuOpen -> {
                        isContextMenuOpen = false
                        true
                    }
                    isHamburgerMenuOpen -> {
                        isHamburgerMenuOpen = false
                        true
                    }
                    activeModal != DesktopModalType.NONE -> {
                        activeModal = DesktopModalType.NONE
                        true
                    }
                    isPcFullscreen -> {
                        isPcFullscreen = false
                        true
                    }
                    else -> false
                }
                if (handled) {
                    consumedHardwareShortcutKeyCodes.add(event.keyCode)
                }
                handled
            } else {
                false
            }
        } else {
            false
        }
    }

    DisposableEffect(onRegisterHardwareKeyHandler) {
        val bridge: (KeyEvent) -> Boolean = { ev -> latestHardwareKeyHandler(ev) }
        onRegisterHardwareKeyHandler(bridge)
        onDispose {
            onRegisterHardwareKeyHandler(null)
        }
    }

    BackHandler {
        when {
            cursorEngine.isDragLocked -> cursorEngine.releaseDragLock()
            cursorEngine.isDragging -> cursorEngine.cancelDrag()
            isVirtualKeyboardOpen -> isVirtualKeyboardOpen = false
            isAnyContextMenuOpen -> {
                isContextMenuOpen = false
                onDismissWebContextMenu()
            }
            isFloatingBallMenuOpen -> isFloatingBallMenuOpen = false
            isHamburgerMenuOpen -> isHamburgerMenuOpen = false
            isFindInPageVisible -> onToggleFindInPage(false)
            isPcFullscreen -> isPcFullscreen = false
            activeModal != DesktopModalType.NONE -> activeModal = DesktopModalType.NONE
            isUrlLongPressSheetOpen -> isUrlLongPressSheetOpen = false
            isOmniboxFocused || isHomeSearchFocused || isFindFocused || isDevToolsFocused -> focusManager.clearFocus()
            isTerminalOpen -> isTerminalOpen = false
            showWebContent -> onGoBack()
            else -> onRequestExitPcMode()
        }
    }

    // InterceptPlatformTextInput guarantees ZERO Android soft keyboard popup across every Compose
    // text field in PC Mode while preserving full focus and cursor blinking.
    InterceptPlatformTextInput(
        interceptor = { _, _ -> awaitCancellation() }
    ) {
        CompositionLocalProvider(LocalCursorEngine provides cursorEngine) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF141722), Color(0xFF0E111A), Color(0xFF0B0D14))
                        )
                    )
                    .onGloballyPositioned { coords ->
                        rootWindowPos = coords.positionInWindow()
                    }
                    .testTag("pc_mode_desktop_shell")
            ) {
                val containerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(8f)
                val containerHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(8f)

                SideEffect {
                    cursorEngine.updateViewportBounds(containerWidthPx, containerHeightPx)
                }

                // Full-Screen Advance Mode Gesture Capture Layer on PointerEventPass.Initial
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(routingPolicy.interceptFullscreenTouchAsTouchpad, isUrlLongPressSheetOpen, advanceRecognizer) {
                            if (!routingPolicy.interceptFullscreenTouchAsTouchpad || isUrlLongPressSheetOpen) {
                                return@pointerInput
                            }
                            awaitEachGesture {
                                val firstEvent = awaitPointerEvent(PointerEventPass.Initial)
                                if (SyntheticPointerDispatch.isActive) return@awaitEachGesture

                                // Never intercept real USB/Bluetooth physical mouse pointer events
                                if (firstEvent.changes.any { it.type == PointerType.Mouse }) {
                                    inputCoordinator.onPhysicalMouseEventObserved(SystemClock.uptimeMillis())
                                    return@awaitEachGesture
                                }

                                val firstTouchChanges = firstEvent.changes.filter { it.type == PointerType.Touch }
                                if (firstTouchChanges.none { it.pressed }) return@awaitEachGesture

                                // Direct Finger Touch Exclusion: NEVER intercept physical finger touches aimed at
                                // the Virtual PC Keyboard, Floating Mouse Rail, or Veyra Floating Ball / Menu!
                                val firstDownPos = firstTouchChanges.firstOrNull { it.pressed }?.position
                                if (latestFloatingBallMenuOpen ||
                                    (firstDownPos != null && cursorEngine.isPointOverDirectTouchOverlay(firstDownPos))
                                ) {
                                    return@awaitEachGesture
                                }

                            firstTouchChanges.forEach { it.consume() }
                            val firstPressed = firstTouchChanges
                                .filter { it.pressed }
                                .map { TouchPointSample(it.id.value, it.position) }
                            advanceRecognizer.onFrame(firstPressed, SystemClock.uptimeMillis())

                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (SyntheticPointerDispatch.isActive) continue

                                val touchChanges = event.changes.filter { it.type == PointerType.Touch }
                                if (touchChanges.isEmpty()) break
                                touchChanges.forEach { it.consume() }

                                val pressedNow = touchChanges
                                    .filter { it.pressed }
                                    .map { TouchPointSample(it.id.value, it.position) }
                                advanceRecognizer.onFrame(pressedNow, SystemClock.uptimeMillis())
                                if (pressedNow.isEmpty()) break
                            }
                        }
                    }
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // 1. WINDOWS 12 FLUENT GLASS TOP CHROME (Hidden cleanly in F11 Fullscreen)
                    if (!isPcFullscreen) {
                        DesktopBrowserTopChrome(
                            tabs = tabs,
                            activeTab = currentTab,
                            faviconStates = faviconStates,
                            omniboxValue = omniboxValue,
                            isOmniboxFocused = isOmniboxFocused || isHomeSearchFocused,
                            omniboxFocusRequester = omniboxFocusRequester,
                            isBookmarked = isBookmarked,
                            isHamburgerMenuOpen = isHamburgerMenuOpen,
                            isVirtualKeyboardOpen = isVirtualKeyboardOpen,
                            pointerMode = pointerMode,
                            inputMode = inputMode,
                            hasExternalMouseConnected = hasExternalMouseConnected,
                            isTouchpadPanelActive = inputCoordinator.isTouchpadPanelOpen,
                            isNetworkOnline = isNetworkOnline,
                            batteryPercent = batteryPercent,
                            timeLabel = currentTimeLabel,
                            pageZoomPercent = preferences.pageZoomPercent,
                            isSpeedBoostEnabled = isSpeedBoostEnabled,
                            isSplitViewEnabled = isSplitViewEnabled,
                            isFullscreen = isPcFullscreen,
                            isTaskbarVisible = isTaskbarPinned && !isTaskbarAutoHidden,
                            onPageZoomChanged = onPageZoomChanged,
                            onToggleSpeedBoost = onToggleSpeedBoost,
                            onToggleSplitView = {
                                if (!isSplitViewEnabled && tabs.size < 2) {
                                    onNewTab(false)
                                }
                                isSplitViewEnabled = !isSplitViewEnabled
                            },
                            onToggleFullscreen = {
                                executeBrowserShortcut(VeyraShortcutAction.TOGGLE_FULLSCREEN)
                            },
                            onToggleTaskbarVisibility = {
                                isTaskbarPinned = !isTaskbarPinned
                                if (isTaskbarPinned) GeckoPcModeBridge.resetTaskbarAutoHide()
                            },
                            onToggleTouchpadPanel = {
                                if (inputMode != BrowserInputMode.PC_VIRTUAL_TOUCHPAD) {
                                    onSelectInputMode(BrowserInputMode.PC_VIRTUAL_TOUCHPAD)
                                    inputCoordinator.restoreTouchpadPanel()
                                } else {
                                    inputCoordinator.toggleTouchpadPanelFromToolbar()
                                }
                            },
                            onOmniboxValueChange = { omniboxValue = it },
                            onOmniboxFocusChanged = { focused -> isOmniboxFocused = focused },
                            onOmniboxSubmit = ::submitQuery,
                            onAddressLongPress = {
                                if (!currentTab?.url.isNullOrBlank()) {
                                    isUrlLongPressSheetOpen = true
                                }
                            },
                            onSelectTab = { tabId ->
                                focusManager.clearFocus()
                                isHamburgerMenuOpen = false
                                activeModal = DesktopModalType.NONE
                                onSelectTab(tabId)
                            },
                            onCloseTab = onCloseTab,
                            onNewTab = {
                                focusManager.clearFocus()
                                isHamburgerMenuOpen = false
                                activeModal = DesktopModalType.NONE
                                onNewTab(false)
                            },
                            onOpenTabSwitcher = {
                                isHamburgerMenuOpen = false
                                activeModal = if (activeModal == DesktopModalType.TABS) {
                                    DesktopModalType.NONE
                                } else {
                                    DesktopModalType.TABS
                                }
                            },
                            onToggleVirtualKeyboard = {
                                isVirtualKeyboardOpen = !isVirtualKeyboardOpen
                            },
                            onOpenMouseSettings = {
                                isHamburgerMenuOpen = false
                                activeModal = if (activeModal == DesktopModalType.MOUSE_SETTINGS) {
                                    DesktopModalType.NONE
                                } else {
                                    DesktopModalType.MOUSE_SETTINGS
                                }
                            },
                            onGoBack = { onGoBack() },
                            onGoForward = { onGoForward() },
                            onReloadOrStop = onReloadOrStop,
                            onGoHome = {
                                focusManager.clearFocus()
                                isHamburgerMenuOpen = false
                                activeModal = DesktopModalType.NONE
                                omniboxValue = TextFieldValue("")
                                onGoHome()
                            },
                            onToggleBookmark = onToggleBookmark,
                            onToggleHamburgerMenu = {
                                isContextMenuOpen = false
                                onDismissWebContextMenu()
                                isHamburgerMenuOpen = !isHamburgerMenuOpen
                            },
                            onExitPcMode = onRequestExitPcMode
                        )
                    }

                    // 2. FULL-WIDTH LANDSCAPE CONTENT AREA (Supports Single Pane & Windows 12 Split-View)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            // PRIMARY DESKTOP PANE
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                            ) {
                                if (showWebContent && currentTab != null) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        AndroidView(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .testTag("pc_mode_geckoview_surface"),
                                            factory = { ctx ->
                                                PcModeGeckoView(ctx).also { gv ->
                                                    val policy = inputCoordinator.currentPolicy()
                                                    gv.suppressSystemIme = policy.suppressSystemIme
                                                    gv.allowPinchZoom = policy.allowNativePinchZoomOnWebpage
                                                    gv.allowDirectTouchLongPress = policy.allowDirectTouchOnWebpage
                                                    attachedGeckoView = gv
                                                    gv.setOnTouchListener { _, ev ->
                                                        if (ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                                                            inputCoordinator.handlePointerCancel(cursorEngine, listOf(advanceRecognizer))
                                                            return@setOnTouchListener false
                                                        }
                                                        if (inputCoordinator.shouldPassMotionEventNativelyToGecko(ev, ev.eventTime)) {
                                                            false
                                                        } else if (!latestLongPressSheetOpen) {
                                                            advanceRecognizer.onAndroidMotionEvent(ev)
                                                            true
                                                        } else {
                                                            false
                                                        }
                                                    }
                                                    gv.setOnGenericMotionListener { _, ev ->
                                                        if (ExternalMouseDetector.isPhysicalMouseMotionEvent(ev)) {
                                                            inputCoordinator.onPhysicalMouseEventObserved(ev.eventTime)
                                                            // Always pass physical USB/Bluetooth mouse hover, scroll wheel & Ctrl+Wheel natively!
                                                            false
                                                        } else {
                                                            !SyntheticPointerDispatch.isActive &&
                                                                ev.action == MotionEvent.ACTION_SCROLL &&
                                                                (ev.metaState and (KeyEvent.META_CTRL_ON or KeyEvent.META_META_ON)) != 0
                                                        }
                                                    }
                                                    GeckoViewAuthConfigurator.configureForAuthAndAutofill(gv, ctx)
                                                    onAttachGeckoView(currentTab.id, gv)
                                                }
                                            },
                                            update = { gv ->
                                                val policy = inputCoordinator.currentPolicy()
                                                gv.suppressSystemIme = policy.suppressSystemIme
                                                gv.allowPinchZoom = policy.allowNativePinchZoomOnWebpage
                                                gv.allowDirectTouchLongPress = policy.allowDirectTouchOnWebpage
                                                attachedGeckoView = gv
                                                gv.setOnTouchListener { _, ev ->
                                                    if (ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                                                        inputCoordinator.handlePointerCancel(cursorEngine, listOf(advanceRecognizer))
                                                        return@setOnTouchListener false
                                                    }
                                                    if (inputCoordinator.shouldPassMotionEventNativelyToGecko(ev, ev.eventTime)) {
                                                        false
                                                    } else if (!latestLongPressSheetOpen) {
                                                        advanceRecognizer.onAndroidMotionEvent(ev)
                                                        true
                                                    } else {
                                                        false
                                                    }
                                                }
                                                gv.setOnGenericMotionListener { _, ev ->
                                                    if (ExternalMouseDetector.isPhysicalMouseMotionEvent(ev)) {
                                                        inputCoordinator.onPhysicalMouseEventObserved(ev.eventTime)
                                                        false
                                                    } else {
                                                        !SyntheticPointerDispatch.isActive &&
                                                            ev.action == MotionEvent.ACTION_SCROLL &&
                                                            (ev.metaState and (KeyEvent.META_CTRL_ON or KeyEvent.META_META_ON)) != 0
                                                    }
                                                }
                                                GeckoViewAuthConfigurator.configureForAuthAndAutofill(gv, context)
                                                onAttachGeckoView(currentTab.id, gv)
                                            },
                                            onRelease = { gv ->
                                                gv.setOnTouchListener(null)
                                                gv.setOnGenericMotionListener(null)
                                                if (attachedGeckoView === gv) attachedGeckoView = null
                                                GeckoViewAuthConfigurator.clearActivityContextDelegate(gv)
                                                onDetachGeckoView(gv)
                                            }
                                        )

                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .fillMaxWidth()
                                        ) {
                                            VeyraLoadingIndicator(
                                                progress = currentTab.progress,
                                                visible = currentTab.isLoading
                                            )
                                        }

                                        currentTab.errorState?.let { err ->
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                VeyraErrorState(
                                                    title = "Page Could Not Be Loaded",
                                                    message = "${err.description}\n${err.failingUrl}",
                                                    retryLabel = "Reload Page",
                                                    onRetry = onReloadOrStop
                                                )
                                            }
                                        }

                                        // Desktop Find-in-Page Floating Bar (Ctrl+F)
                                        if (isFindInPageVisible) {
                                            DesktopFindInPageBar(
                                                queryValue = findQueryValue,
                                                focusRequester = findFocusRequester,
                                                onQueryValueChange = { next ->
                                                    findQueryValue = next
                                                    onUpdateFindQuery(next.text)
                                                },
                                                onFocusChanged = { isFindFocused = it },
                                                onFindPrevious = { onFindNext(false) },
                                                onFindNext = { onFindNext(true) },
                                                onClose = {
                                                    focusManager.clearFocus()
                                                    isFindFocused = false
                                                    onToggleFindInPage(false)
                                                },
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(top = 10.dp, end = 14.dp)
                                            )
                                        }
                                    }
                                } else {
                                    // Centered Desktop New Tab Home Page with Synced Search Bar
                                    DesktopNewTabHomePage(
                                        preferences = preferences,
                                        searchValue = omniboxValue,
                                        isSearchFocused = isHomeSearchFocused,
                                        searchFocusRequester = homeSearchFocusRequester,
                                        recentSearches = recentSearches,
                                        faviconStates = faviconStates,
                                        onSearchValueChange = { omniboxValue = it },
                                        onSearchFocusChanged = { focused -> isHomeSearchFocused = focused },
                                        onSubmitSearch = ::submitQuery,
                                        onVoiceSearchClick = onVoiceSearchClick,
                                        onOpenUrl = { url ->
                                            focusManager.clearFocus()
                                            onOpenUrl(url)
                                        }
                                    )
                                }
                            }

                            // SECONDARY WINDOWS 12 SPLIT-VIEW PANE
                            if (isSplitViewEnabled) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 1.dp, height = 10000.dp)
                                        .background(Win12GlassBorder)
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                        .background(Color(0xFF0E121B))
                                        .testTag("win12_split_view_secondary_pane")
                                ) {
                                    // Compact Fluent Split-View Pane Header
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(30.dp)
                                            .background(Win12MicaTopBg)
                                            .padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Split-View",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = JetBrainsMonoFamily
                                            ),
                                            color = Win12AccentBlue
                                        )
                                        Text(
                                            text = splitSecondaryTab?.title?.ifBlank { "New Tab" } ?: "Select a tab",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                            color = Color.White.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (splitSecondaryTab != null) {
                                            Surface(
                                                onClick = { onSelectTab(splitSecondaryTab.id) },
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color.White.copy(alpha = 0.08f)
                                            ) {
                                                Text(
                                                    text = "Focus",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                                    color = Win12AccentBlue,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .clickable { isSplitViewEnabled = false }
                                                .testTag("win12_split_view_close"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Close Split-View",
                                                tint = Color.White.copy(alpha = 0.78f),
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }

                                    val secondary = splitSecondaryTab
                                    if (secondary != null && !secondary.isHomePage && secondary.url.isNotBlank()) {
                                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                            AndroidView(
                                                modifier = Modifier.fillMaxSize(),
                                                factory = { ctx ->
                                                    PcModeGeckoView(ctx).also { gv ->
                                                        gv.suppressSystemIme = true
                                                        gv.allowPinchZoom = true
                                                        onAttachGeckoView(secondary.id, gv)
                                                    }
                                                },
                                                update = { gv ->
                                                    gv.suppressSystemIme = true
                                                    gv.allowPinchZoom = true
                                                    onAttachGeckoView(secondary.id, gv)
                                                },
                                                onRelease = { gv ->
                                                    onDetachGeckoView(gv)
                                                }
                                            )
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .padding(20.dp),
                                            verticalArrangement = Arrangement.Center,
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "Split-View Ready",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = Color.White
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = "Open another desktop tab or pick an existing site to browse side-by-side.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.65f),
                                                textAlign = TextAlign.Center
                                            )
                                            Spacer(Modifier.height(12.dp))
                                            val otherTabs = tabs.filter { it.id != currentTab?.id }
                                            if (otherTabs.isNotEmpty()) {
                                                otherTabs.take(4).forEach { candidate ->
                                                    Surface(
                                                        onClick = { splitSecondaryTabId = candidate.id },
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = Color.White.copy(alpha = 0.08f),
                                                        border = BorderStroke(1.dp, Win12GlassBorder),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 3.dp)
                                                    ) {
                                                        Text(
                                                            text = candidate.title.ifBlank { candidate.url.ifBlank { "New Tab" } },
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = Color.White,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Unobtrusive F11 Fullscreen Exit Pill
                        if (isPcFullscreen) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xCC121620),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 6.dp)
                                    .clickable { isPcFullscreen = false }
                                    .testTag("pc_mode_exit_fullscreen_pill")
                            ) {
                                Text(
                                    text = "Fullscreen • Press F11 or tap to exit",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Collapsible DevTools Console Drawer (F12)
                    AnimatedVisibility(visible = isTerminalOpen) {
                        DesktopDevToolsDrawer(
                            currentUrl = currentTab?.url.orEmpty(),
                            currentTitle = currentTab?.title.orEmpty(),
                            adBlockerSummary = adBlockerSummary,
                            viewportInfo = "1280px Desktop (${pointerMode.label} Pointer)",
                            cmdValue = devToolsCmdValue,
                            cmdFocusRequester = devToolsFocusRequester,
                            submitCounter = devToolsSubmitCounter,
                            onCmdValueChange = { devToolsCmdValue = it },
                            onCmdFocusChanged = { isDevToolsFocused = it },
                            onReload = onReloadOrStop,
                            onNavigateUrl = ::submitQuery,
                            onClose = { isTerminalOpen = false }
                        )
                    }
                }

                // 3. FLOATING DESKTOP MODAL WINDOWS (zIndex = 99800f, always below Virtual Cursor)
                DesktopFloatingModalContainer(
                    visible = activeModal == DesktopModalType.SETTINGS || activeModal == DesktopModalType.MOUSE_SETTINGS,
                    title = if (activeModal == DesktopModalType.MOUSE_SETTINGS) {
                        "Mouse & Cursor Settings"
                    } else {
                        "VEYRA Desktop Settings"
                    },
                    subtitle = "Configure virtual mouse, search, privacy & desktop preferences",
                    icon = if (activeModal == DesktopModalType.MOUSE_SETTINGS) Icons.Default.Mouse else Icons.Default.Settings,
                    testTag = "pc_modal_settings",
                    onDismiss = { activeModal = DesktopModalType.NONE }
                ) {
                    DesktopSettingsModalContent(
                        initialSection = if (activeModal == DesktopModalType.MOUSE_SETTINGS) {
                            DesktopSettingsSection.MOUSE_CURSOR
                        } else {
                            DesktopSettingsSection.MOUSE_CURSOR
                        },
                        preferences = preferences,
                        adBlockerSummary = adBlockerSummary,
                        connectedExternalMice = connectedExternalMice,
                        onSelectInputMode = { selectedMode ->
                            if (selectedMode == BrowserInputMode.TOUCH_MOBILE) {
                                activeModal = DesktopModalType.NONE
                            }
                            onSelectInputMode(selectedMode)
                        },
                        onTouchpadSettingsChanged = onUpdateTouchpadSettings,
                        onToggleVirtualMouse = onToggleVirtualMouse,
                        onSelectPointerMode = onSelectPointerMode,
                        onSensitivityChanged = onCursorSensitivityChanged,
                        onCursorSizePxChanged = onCursorSizePxChanged,
                        onSearchEngineSelected = onSearchEngineSelected,
                        onThemeModeSelected = onThemeModeSelected,
                        onTrackingProtectionChanged = onTrackingProtectionChanged,
                        onHttpsOnlyChanged = onHttpsOnlyChanged,
                        onPageZoomChanged = onPageZoomChanged,
                        onClearCacheOnly = onClearCacheOnly,
                        onRequestExitPcMode = {
                            activeModal = DesktopModalType.NONE
                            onRequestExitPcMode()
                        }
                    )
                }

                DesktopFloatingModalContainer(
                    visible = activeModal == DesktopModalType.HISTORY,
                    title = "Browsing History",
                    subtitle = "${history.size} visited page${if (history.size == 1) "" else "s"}",
                    icon = Icons.Default.History,
                    testTag = "pc_modal_history",
                    onDismiss = { activeModal = DesktopModalType.NONE }
                ) {
                    DesktopHistoryModalContent(
                        history = history,
                        faviconStates = faviconStates,
                        onOpenUrl = { url ->
                            activeModal = DesktopModalType.NONE
                            onOpenUrl(url)
                        },
                        onDeleteHistory = onDeleteHistory,
                        onClearAllHistory = onClearAllHistory
                    )
                }

                DesktopFloatingModalContainer(
                    visible = activeModal == DesktopModalType.DOWNLOADS,
                    title = "Downloads",
                    subtitle = "Saved files & active transfers",
                    icon = Icons.Default.Download,
                    testTag = "pc_modal_downloads",
                    onDismiss = { activeModal = DesktopModalType.NONE }
                ) {
                    DesktopDownloadsModalContent(
                        downloads = downloads,
                        downloadProgress = downloadProgress,
                        onOpenDownload = onOpenDownload,
                        onShareDownload = onShareDownload,
                        onPauseDownload = onPauseDownload,
                        onResumeDownload = onResumeDownload,
                        onRetryDownload = onRetryDownload,
                        onDeleteDownload = onDeleteDownload,
                        onOpenSystemDownloads = onOpenSystemDownloads
                    )
                }

                DesktopFloatingModalContainer(
                    visible = activeModal == DesktopModalType.SAVES,
                    title = "Saves & Bookmarks",
                    subtitle = "${bookmarks.size} saved item${if (bookmarks.size == 1) "" else "s"}",
                    icon = Icons.Default.Bookmark,
                    testTag = "pc_modal_saves",
                    onDismiss = { activeModal = DesktopModalType.NONE }
                ) {
                    DesktopSavesModalContent(
                        bookmarks = bookmarks,
                        activeTab = currentTab,
                        isCurrentBookmarked = isBookmarked,
                        faviconStates = faviconStates,
                        onToggleCurrentBookmark = onToggleBookmark,
                        onOpenUrl = { url ->
                            activeModal = DesktopModalType.NONE
                            onOpenUrl(url)
                        },
                        onDeleteBookmark = onDeleteBookmark
                    )
                }

                DesktopFloatingModalContainer(
                    visible = activeModal == DesktopModalType.TABS,
                    title = "Open Tabs",
                    subtitle = "${tabs.size} desktop tab${if (tabs.size == 1) "" else "s"} active",
                    icon = Icons.Default.Tab,
                    testTag = "pc_modal_tabs",
                    onDismiss = { activeModal = DesktopModalType.NONE }
                ) {
                    DesktopTabSwitcherModalContent(
                        tabs = tabs,
                        activeTabId = currentTab?.id,
                        closedTabs = closedTabs,
                        faviconStates = faviconStates,
                        onSelectTab = { id ->
                            activeModal = DesktopModalType.NONE
                            onSelectTab(id)
                        },
                        onCloseTab = onCloseTab,
                        onNewTab = { priv ->
                            activeModal = DesktopModalType.NONE
                            onNewTab(priv)
                        },
                        onRestoreLastClosedTab = {
                            activeModal = DesktopModalType.NONE
                            onRestoreLastClosedTab()
                        }
                    )
                }

                // 3.5 FLOATING WINDOWS 12 BOTTOM MINI-TASKBAR (Auto-hides cleanly on scroll down)
                Windows12FloatingTaskbar(
                    visible = isTaskbarPinned &&
                        !isTaskbarAutoHidden &&
                        !isPcFullscreen &&
                        !isVirtualKeyboardOpen &&
                        !isTerminalOpen &&
                        activeModal == DesktopModalType.NONE,
                    tabCount = tabs.size,
                    suspendedTabCount = suspendedTabCount,
                    isSplitViewEnabled = isSplitViewEnabled,
                    isSpeedBoostEnabled = isSpeedBoostEnabled,
                    pointerMode = pointerMode,
                    onOpenTabSwitcher = {
                        isHamburgerMenuOpen = false
                        activeModal = DesktopModalType.TABS
                    },
                    onToggleSplitView = {
                        if (!isSplitViewEnabled && tabs.size < 2) {
                            onNewTab(false)
                        }
                        isSplitViewEnabled = !isSplitViewEnabled
                    },
                    onToggleSpeedBoost = onToggleSpeedBoost,
                    onToggleVirtualCursor = {
                        val next = if (pointerMode == PcPointerMode.NORMAL) {
                            PcPointerMode.CLASSIC
                        } else {
                            PcPointerMode.NORMAL
                        }
                        onSelectPointerMode(next)
                    },
                    onOpenDownloads = {
                        isHamburgerMenuOpen = false
                        activeModal = DesktopModalType.DOWNLOADS
                    },
                    onOpenHistory = {
                        isHamburgerMenuOpen = false
                        activeModal = DesktopModalType.HISTORY
                    },
                    onExitPcMode = onRequestExitPcMode,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )

                // 4. TOP-RIGHT FLOATING THREE-LINE HAMBURGER POPUP MENU (zIndex = 99860f)
                DesktopHamburgerMenuPopup(
                    visible = isHamburgerMenuOpen,
                    tabCount = tabs.size,
                    isTerminalOpen = isTerminalOpen,
                    isSplitViewEnabled = isSplitViewEnabled,
                    isSpeedBoostEnabled = isSpeedBoostEnabled,
                    pageZoomPercent = preferences.pageZoomPercent,
                    onPageZoomChanged = onPageZoomChanged,
                    onToggleSplitView = {
                        if (!isSplitViewEnabled && tabs.size < 2) {
                            onNewTab(false)
                        }
                        isSplitViewEnabled = !isSplitViewEnabled
                    },
                    onToggleSpeedBoost = onToggleSpeedBoost,
                    onNewTab = { onNewTab(false) },
                    onNewPrivateTab = { onNewTab(true) },
                    onOpenTabSwitcher = { activeModal = DesktopModalType.TABS },
                    onOpenHistory = { activeModal = DesktopModalType.HISTORY },
                    onOpenDownloads = { activeModal = DesktopModalType.DOWNLOADS },
                    onOpenSavesBookmarks = { activeModal = DesktopModalType.SAVES },
                    onToggleTerminal = { isTerminalOpen = !isTerminalOpen },
                    onOpenMouseSettings = { activeModal = DesktopModalType.MOUSE_SETTINGS },
                    onOpenSettings = { activeModal = DesktopModalType.SETTINGS },
                    onExitPcMode = onRequestExitPcMode,
                    onDismiss = { isHamburgerMenuOpen = false }
                )

                // 5. WINDOWS 12 DESKTOP CONTEXT MENU (Virtual Right-Click OR Long-Press on Links/Images)
                val ctxAnchorX = if (webContextMenu != null && webContextMenu.screenX > 0) {
                    webContextMenu.screenX.toFloat()
                } else {
                    cursorEngine.pos.x
                }
                val ctxAnchorY = if (webContextMenu != null && webContextMenu.screenY > 0) {
                    webContextMenu.screenY.toFloat()
                } else {
                    cursorEngine.pos.y
                }
                Windows12ContextMenuPopup(
                    visible = isAnyContextMenuOpen,
                    anchorX = ctxAnchorX,
                    anchorY = ctxAnchorY,
                    viewportWidthPx = containerWidthPx,
                    viewportHeightPx = containerHeightPx,
                    webContextRequest = webContextMenu,
                    canGoBack = currentTab?.canGoBack == true,
                    canGoForward = currentTab?.canGoForward == true,
                    onOpenLinkInNewDesktopTab = { targetUrl -> onOpenUrlInNewTab(targetUrl) },
                    onCopyLinkAddress = { targetUrl -> copyUrlWithToast(context, targetUrl) },
                    onSaveImage = { imgUrl -> onSaveImageUrl(imgUrl) },
                    onBack = { onGoBack() },
                    onForward = { onGoForward() },
                    onReload = onReloadOrStop,
                    onCopy = {
                        val previousClip = readClipboardText(context)
                        val gv = if (showWebContent) attachedGeckoView else null
                        if (gv != null) {
                            PcModeInputEngine.dispatchCtrlShortcutToGecko(gv, KeyEvent.KEYCODE_C)
                            mainHandler.postDelayed({
                                val afterClip = readClipboardText(context)
                                if (!afterClip.isNullOrEmpty() && afterClip != previousClip) {
                                    Toast.makeText(context, "Selection copied", Toast.LENGTH_SHORT).show()
                                } else {
                                    val u = currentTab?.url.orEmpty()
                                    if (u.isNotBlank()) copyUrlWithToast(context, u)
                                }
                            }, 90L)
                        } else {
                            val u = currentTab?.url.orEmpty()
                            if (u.isNotBlank()) copyUrlWithToast(context, u)
                        }
                    },
                    onPaste = {
                        val clipText = readClipboardText(context)?.trim().orEmpty()
                        val gv = if (showWebContent) attachedGeckoView else null
                        if (gv != null) {
                            PcModeInputEngine.dispatchCtrlShortcutToGecko(gv, KeyEvent.KEYCODE_V)
                            Toast.makeText(context, "Pasted into page", Toast.LENGTH_SHORT).show()
                        } else if (clipText.isNotEmpty()) {
                            submitQuery(clipText)
                        } else {
                            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onViewSource = onViewPageSource,
                    onInspectDevTools = { isTerminalOpen = !isTerminalOpen },
                    onDismiss = {
                        isContextMenuOpen = false
                        onDismissWebContextMenu()
                    }
                )

                // 6. MODE 3 FLOATING LAPTOP-STYLE VIRTUAL TOUCHPAD WIDGET (zIndex = 99900f)
                if (inputMode == BrowserInputMode.PC_VIRTUAL_TOUCHPAD &&
                    (inputCoordinator.isTouchpadPanelOpen || inputCoordinator.isTouchpadPanelMinimized)
                ) {
                    VirtualTrackpadWidget(
                        cursorEngine = cursorEngine,
                        containerWidthPx = containerWidthPx,
                        containerHeightPx = containerHeightPx,
                        touchpadSettings = touchpadSettings,
                        isMinimized = inputCoordinator.isTouchpadPanelMinimized,
                        onMinimize = { inputCoordinator.minimizeTouchpadPanel() },
                        onRestore = { inputCoordinator.restoreTouchpadPanel() },
                        onPinchZoom = { scaleFactor -> cursorEngine.triggerPinchZoom(scaleFactor) },
                        onBeforeVirtualClick = {
                            inputCoordinator.shouldAcceptClick(
                                InputClickSource.VIRTUAL_TOUCHPAD,
                                SystemClock.uptimeMillis()
                            )
                        },
                        onOpenContextMenu = {
                            isHamburgerMenuOpen = false
                            isContextMenuOpen = !isContextMenuOpen
                        },
                        onMinimizeToNormal = {
                            isContextMenuOpen = false
                            inputCoordinator.closeTouchpadPanel()
                            onSelectInputMode(BrowserInputMode.PC_TOUCHSCREEN)
                        }
                    )
                }

                // 7. MOVABLE ONE-HAND FLOATING MOUSE RAIL (zIndex = 99920f — Only when Virtual Touchpad mode is active)
                VirtualMouseRailOverlay(
                    visible = isMouseRailOpen && inputMode == BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
                    cursorEngine = cursorEngine,
                    pointerMode = pointerMode,
                    sensitivity = cursorSensitivity,
                    isVirtualKeyboardOpen = isVirtualKeyboardOpen,
                    containerWidthPx = containerWidthPx,
                    containerHeightPx = containerHeightPx,
                    onOpenContextMenu = {
                        isHamburgerMenuOpen = false
                        isContextMenuOpen = !isContextMenuOpen
                    },
                    onSensitivityChanged = onCursorSensitivityChanged,
                    onToggleTrackpadVsDirectTouch = {
                        val next = when (pointerMode) {
                            PcPointerMode.NORMAL -> PcPointerMode.ADVANCE
                            PcPointerMode.ADVANCE -> PcPointerMode.CLASSIC
                            PcPointerMode.CLASSIC -> PcPointerMode.NORMAL
                        }
                        onSelectPointerMode(next)
                    },
                    onToggleVirtualKeyboard = {
                        isVirtualKeyboardOpen = !isVirtualKeyboardOpen
                    },
                    onDismiss = { isMouseRailOpen = false }
                )

                // 8. FULL 75% FLOATING / DOCKABLE IN-APP VIRTUAL PC KEYBOARD (zIndex = 99965f — Replaces Old Extra Keys & System IME!)
                VirtualPcKeyboardView(
                    visible = isVirtualKeyboardOpen,
                    containerWidthPx = containerWidthPx,
                    containerHeightPx = containerHeightPx,
                    modifierState = pcKeyboardModifiers,
                    isSpaceHeld = isSpaceHeld,
                    onModifierTap = ::handleVirtualModifierTap,
                    onToggleCapsLock = ::handleVirtualCapsLockToggle,
                    onKeyDown = ::handleVirtualKeyDown,
                    onKeyUp = ::handleVirtualKeyUp,
                    onClose = { isVirtualKeyboardOpen = false }
                )

                // 9. VEYRA DRAGGABLE FLOATING ACTION BALL & INWARD MENU (zIndex = 100100f — Direct Finger Touch Only)
                VeyraFloatingActionBallOverlay(
                    containerWidthPx = containerWidthPx,
                    containerHeightPx = containerHeightPx,
                    isMenuOpen = isFloatingBallMenuOpen,
                    isVirtualKeyboardOpen = isVirtualKeyboardOpen,
                    isMouseRailOpen = isMouseRailOpen,
                    pointerMode = pointerMode,
                    onMenuOpenChanged = { open ->
                        if (open) {
                            isHamburgerMenuOpen = false
                            isContextMenuOpen = false
                        }
                        isFloatingBallMenuOpen = open
                    },
                    onToggleVirtualKeyboard = {
                        isVirtualKeyboardOpen = !isVirtualKeyboardOpen
                    },
                    onToggleMouseRail = {
                        isMouseRailOpen = !isMouseRailOpen
                    },
                    onCyclePointerMode = {
                        val next = when (pointerMode) {
                            PcPointerMode.CLASSIC -> PcPointerMode.ADVANCE
                            PcPointerMode.ADVANCE -> PcPointerMode.NORMAL
                            PcPointerMode.NORMAL -> PcPointerMode.CLASSIC
                        }
                        onSelectPointerMode(next)
                    },
                    onOpenMouseSettings = {
                        isHamburgerMenuOpen = false
                        activeModal = DesktopModalType.MOUSE_SETTINGS
                    },
                    onReloadPage = onReloadOrStop,
                    onRequestExitPcMode = onRequestExitPcMode
                )

                // 10. HARDWARE-ACCELERATED 60–120FPS SIMULATED VIRTUAL MOUSE CURSOR (zIndex = 100000f)
                // Strictly hidden in Touch Mode, PC Mode – Touchscreen, and External Mouse Mode (OS pointer used).
                VirtualMouseCursorOverlay(
                    cursorEngine = cursorEngine,
                    visible = routingPolicy.showSimulatedVirtualCursor
                )
            }
        }
    }
    }

    if (isUrlLongPressSheetOpen && !currentTab?.url.isNullOrBlank()) {
        val url = currentTab?.url.orEmpty()
        val domainKey = FaviconDomainKey.normalize(url)
        UrlLongPressBottomSheet(
            url = url,
            title = currentTab?.title.orEmpty(),
            faviconState = domainKey?.let { faviconStates[it] },
            onDismiss = { isUrlLongPressSheetOpen = false },
            onCopy = {
                isUrlLongPressSheetOpen = false
                copyUrlWithToast(context, url)
            },
            onShare = {
                isUrlLongPressSheetOpen = false
                shareUrlViaAndroidSheet(context, url, currentTab?.title.orEmpty())
            }
        )
    }
}

@Composable
private fun DesktopFindInPageBar(
    queryValue: TextFieldValue,
    focusRequester: FocusRequester,
    onQueryValueChange: (TextFieldValue) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onFindPrevious: () -> Unit,
    onFindNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xF21A1F2B),
        border = BorderStroke(1.dp, DesktopAccentBlue.copy(alpha = 0.45f)),
        shadowElevation = 12.dp,
        modifier = modifier
            .widthIn(min = 240.dp, max = 320.dp)
            .testTag("pc_mode_find_in_page_bar")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Find in page",
                tint = DesktopAccentBlue,
                modifier = Modifier.size(16.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (queryValue.text.isEmpty()) {
                    Text(
                        text = "Find in page...",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.48f),
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = queryValue,
                    onValueChange = onQueryValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White),
                    cursorBrush = SolidColor(DesktopAccentBlue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onFindNext() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { onFocusChanged(it.isFocused) }
                        .testTag("pc_mode_find_in_page_input")
                )
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onFindPrevious)
                    .testTag("pc_mode_find_prev"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Previous match",
                    tint = Color.White.copy(alpha = 0.82f),
                    modifier = Modifier.size(16.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onFindNext)
                    .testTag("pc_mode_find_next"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Next match",
                    tint = Color.White.copy(alpha = 0.82f),
                    modifier = Modifier.size(16.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose)
                    .testTag("pc_mode_find_close"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close find bar",
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * Desktop Chrome / Edge style centered New Tab Home Page featuring a prominent Search Bar
 * right below the VEYRA logo/header that syncs live with the top URL address bar.
 */
@Composable
private fun DesktopNewTabHomePage(
    preferences: BrowserPreferences,
    searchValue: TextFieldValue,
    isSearchFocused: Boolean,
    searchFocusRequester: FocusRequester,
    recentSearches: List<String>,
    faviconStates: Map<String, FaviconState>,
    onSearchValueChange: (TextFieldValue) -> Unit,
    onSearchFocusChanged: (Boolean) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onVoiceSearchClick: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val searchText = searchValue.text
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(4.dp))

        // Centered Brand Logo & Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            VeyraLogoMark(size = 40.dp, cornerRadius = 12.dp, showBorder = true)
            Column {
                Text(
                    text = "VEYRA Browser",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    ),
                    color = Color.White
                )
                Text(
                    text = "Desktop Mode • ${preferences.searchEngine.displayName} Search",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.58f)
                )
            }
        }

        // Centered Desktop Search Bar (synced live with Top URL Address Bar)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF1A1E29),
                border = BorderStroke(
                    width = if (isSearchFocused) 1.5.dp else 1.dp,
                    color = if (isSearchFocused) DesktopAccentBlue else Color.White.copy(alpha = 0.18f)
                ),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .pcCursorZone(PcCursorType.TEXT)
                    .clickable { searchFocusRequester.requestFocus() }
                    .testTag("pc_mode_home_search_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search indicator",
                        tint = DesktopAccentBlue,
                        modifier = Modifier.size(20.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchText.isEmpty()) {
                            Text(
                                text = "Search the web or enter URL",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.50f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchValue,
                            onValueChange = onSearchValueChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                            cursorBrush = SolidColor(DesktopAccentBlue),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { onSubmitSearch(searchText) }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                                .onFocusChanged { onSearchFocusChanged(it.isFocused) }
                                .testTag("pc_mode_home_search_input")
                        )
                    }
                    if (searchText.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .pcCursorHoverHighlight(Color.White.copy(alpha = 0.16f), CircleShape)
                                .clickable { onSearchValueChange(TextFieldValue("")) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(DesktopAccentBlue)
                                .clickable { onSubmitSearch(searchText) }
                                .testTag("pc_mode_home_search_submit"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Go",
                                tint = Color(0xFF0A1420),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .pcCursorHoverHighlight(Color.White.copy(alpha = 0.14f), CircleShape)
                                .clickable(onClick = onVoiceSearchClick)
                                .testTag("pc_mode_home_voice_search"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Voice search",
                                tint = Color.White.copy(alpha = 0.76f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }

            // Compact recent search chips when focused or typing
            val suggestions = remember(searchText, recentSearches) {
                val q = searchText.trim().lowercase()
                if (q.isEmpty()) recentSearches.take(4)
                else recentSearches.filter { it.lowercase().contains(q) }.take(4)
            }
            if (isSearchFocused && suggestions.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    suggestions.forEach { query ->
                        val shape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .clip(shape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
                                .pcCursorHoverHighlight(Color.White.copy(alpha = 0.16f), shape)
                                .clickable { onSubmitSearch(query) }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                tint = DesktopAccentBlue,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = query,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Centered Desktop Speed Dial Shortcuts Grid
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 108.dp),
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 680.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(preferences.customShortcuts, key = { it.url }) { shortcut ->
                val domainKey = FaviconDomainKey.normalize(shortcut.url)
                val cardShape = RoundedCornerShape(14.dp)
                Surface(
                    onClick = { onOpenUrl(shortcut.url) },
                    shape = cardShape,
                    color = Color.White.copy(alpha = 0.05f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                    modifier = Modifier
                        .height(88.dp)
                        .pcCursorHoverHighlight(Color.White.copy(alpha = 0.13f), cardShape)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        VeyraFaviconIcon(
                            siteUrl = shortcut.url,
                            siteTitle = shortcut.title,
                            faviconState = domainKey?.let { faviconStates[it] },
                            fallbackIconUrl = shortcut.faviconUrl,
                            size = 36.dp,
                            iconPadding = 6.dp,
                            cornerRadius = 10.dp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = shortcut.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.90f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopDevToolsDrawer(
    currentUrl: String,
    currentTitle: String,
    adBlockerSummary: String,
    viewportInfo: String,
    cmdValue: TextFieldValue,
    cmdFocusRequester: FocusRequester,
    submitCounter: Int,
    onCmdValueChange: (TextFieldValue) -> Unit,
    onCmdFocusChanged: (Boolean) -> Unit,
    onReload: () -> Unit,
    onNavigateUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    var terminalLog by remember(currentUrl, viewportInfo) {
        mutableStateOf(
            listOf(
                "veyra@desktop:~$ session status",
                "  viewport : $viewportInfo",
                "  adblock  : $adBlockerSummary",
                "  page     : ${currentTitle.ifBlank { "New Tab" }} (${currentUrl.ifBlank { "about:home" }})",
                "  commands : help | reload | open <url> | clear"
            )
        )
    }

    fun executeCommand(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        onCmdValueChange(TextFieldValue(""))
        val lower = trimmed.lowercase()
        when {
            lower == "clear" -> terminalLog = listOf("veyra@desktop:~$ # cleared")
            lower == "reload" -> {
                terminalLog = terminalLog + "veyra@desktop:~$ reload" + "  Reloading active GeckoSession..."
                onReload()
            }
            lower == "help" -> {
                terminalLog = terminalLog + "veyra@desktop:~$ help" +
                    "  Available: help, reload, open <url>, status, clear"
            }
            lower == "status" -> {
                terminalLog = terminalLog + "veyra@desktop:~$ status" +
                    "  URL=$currentUrl | Viewport=$viewportInfo | AdBlock=$adBlockerSummary"
            }
            lower.startsWith("open ") -> {
                val target = trimmed.removePrefix("open ").removePrefix("OPEN ").trim()
                if (target.isNotEmpty()) {
                    terminalLog = terminalLog + "veyra@desktop:~$ open $target"
                    onNavigateUrl(target)
                }
            }
            else -> {
                terminalLog = terminalLog + "veyra@desktop:~$ $trimmed" +
                    "  Unknown command. Type 'help' or 'open <url>'."
            }
        }
    }

    LaunchedEffect(submitCounter) {
        if (submitCounter > 0) {
            executeCommand(cmdValue.text)
        }
    }

    Surface(
        color = Color(0xFF10131C),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(124.dp)
            .testTag("pc_mode_terminal_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(Color(0xFF1A1F2C))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "VEYRA DevTools Console",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp
                    ),
                    color = Color(0xFFE0E6F2)
                )
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close DevTools",
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier
                        .size(14.dp)
                        .clickable(onClick = onClose)
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                terminalLog.takeLast(14).forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp
                        ),
                        color = if (line.startsWith("veyra@")) Color(0xFF66E299) else Color(0xFFD5D2DC)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141824))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "veyra@desktop:~$ ",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp
                    ),
                    color = DesktopAccentBlue
                )
                BasicTextField(
                    value = cmdValue,
                    onValueChange = onCmdValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = Color.White
                    ),
                    cursorBrush = SolidColor(DesktopAccentBlue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { executeCommand(cmdValue.text) }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(cmdFocusRequester)
                        .onFocusChanged { onCmdFocusChanged(it.isFocused) }
                        .testTag("pc_mode_terminal_input")
                )
            }
        }
    }
}

private fun readClipboardText(context: Context): String? {
    return runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }.getOrNull()
}

private fun writeClipboardText(context: Context, text: String) {
    if (text.isEmpty()) return
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("VEYRA", text))
    }
}

private fun formatCurrentTime(): String {
    return runCatching {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }.getOrDefault("12:00")
}

private fun readBatteryPercent(context: Context): Int {
    return runCatching {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
    }.getOrDefault(-1)
}

private fun readNetworkOnline(context: Context): Boolean {
    return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching true
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
