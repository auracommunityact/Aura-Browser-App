package com.example.ui.pcmode

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.browser.GeckoViewAuthConfigurator
import com.example.database.BookmarkEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraErrorState
import com.example.designsystem.VeyraFaviconIcon
import com.example.designsystem.VeyraLoadingIndicator
import com.example.designsystem.VeyraLogoMark
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.navigation.LibrarySection
import com.example.settings.BrowserPreferences
import com.example.settings.PcPointerMode
import com.example.tabs.BrowserTab
import com.example.ui.browser.ChromeStyleUrlSearchOverlay
import com.example.ui.browser.UrlLongPressBottomSheet
import com.example.ui.browser.copyUrlWithToast
import com.example.ui.browser.shareUrlViaAndroidSheet
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay
import org.mozilla.geckoview.GeckoView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full Ubuntu / Xfce Desktop Environment Shell for VEYRA PC Mode:
 * - Powered by [CursorEngineController] (`LocalCursorEngine`), [TouchpadGestureRecognizer],
 *   and [PcModeInputEngine] for zero-leak touch interception and 60fps cursor control across
 *   the Top System Panel, Left Dock, Desktop Tabs, Address Bar, Modals/Menus, AND [GeckoView].
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun UbuntuDesktopShell(
    tabs: List<BrowserTab>,
    activeTab: BrowserTab?,
    preferences: BrowserPreferences,
    recentSearches: List<String>,
    history: List<HistoryEntity>,
    bookmarks: List<BookmarkEntity>,
    faviconStates: Map<String, FaviconState>,
    adBlockerSummary: String,
    pointerMode: PcPointerMode,
    cursorSensitivity: Float,
    onSelectPointerMode: (PcPointerMode) -> Unit,
    onCursorSensitivityChanged: (Float) -> Unit,
    onAttachGeckoView: (String, GeckoView) -> Unit,
    onDetachGeckoView: (GeckoView) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onGoBack: () -> Boolean,
    onGoForward: () -> Boolean,
    onReloadOrStop: () -> Unit,
    onGoHome: () -> Unit,
    onOpenLibrary: (LibrarySection) -> Unit,
    onOpenSettings: () -> Unit,
    onVoiceSearchClick: () -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onRequestExitPcMode: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val rootView = LocalView.current
    val haptic = LocalHapticFeedback.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var isWindowMinimized by remember { mutableStateOf(false) }
    var isWindowMaximized by remember { mutableStateOf(true) }
    var isSplitScreen by remember { mutableStateOf(false) }
    var isTerminalOpen by remember { mutableStateOf(false) }
    var isApplicationsOpen by remember { mutableStateOf(false) }
    var isSensitivityOpen by remember { mutableStateOf(false) }
    var isSearchOverlayOpen by remember { mutableStateOf(false) }
    var isUrlLongPressSheetOpen by remember { mutableStateOf(false) }
    var isContextMenuOpen by remember { mutableStateOf(false) }

    var attachedGeckoView by remember { mutableStateOf<GeckoView?>(null) }
    var rootWindowPos by remember { mutableStateOf(Offset.Zero) }

    val cursorEngine = remember {
        CursorEngineController(
            initialMode = pointerMode,
            initialSensitivity = cursorSensitivity
        )
    }

    val currentTab = activeTab
    val showWebContent = currentTab != null && !currentTab.isHomePage && !isWindowMinimized
    val isViewportOccluded = isApplicationsOpen ||
        isSensitivityOpen ||
        isContextMenuOpen ||
        isSearchOverlayOpen ||
        isUrlLongPressSheetOpen

    SideEffect {
        cursorEngine.syncConfig(newMode = pointerMode, newSensitivity = cursorSensitivity)
        cursorEngine.syncHostTargets(
            rootView = rootView,
            geckoView = if (showWebContent) attachedGeckoView else null,
            rootWindowPos = rootWindowPos,
            isViewportOccluded = isViewportOccluded
        )
    }

    val latestSearchOverlayOpen by rememberUpdatedState(isSearchOverlayOpen)
    val latestLongPressSheetOpen by rememberUpdatedState(isUrlLongPressSheetOpen)

    val advanceRecognizer = remember(cursorEngine) {
        TouchpadGestureRecognizer(
            callbacks = object : TouchpadGestureCallbacks {
                override fun onMoveCursor(rawDelta: Offset, dtMs: Long) {
                    cursorEngine.moveByRawDelta(rawDelta, dtMs)
                }

                override fun onLeftClick() {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    cursorEngine.triggerLeftClick()
                }

                override fun onDoubleClick() {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cursorEngine.triggerDoubleClick()
                }

                override fun onRightClick() {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cursorEngine.triggerRightClick {
                        isApplicationsOpen = false
                        isSensitivityOpen = false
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
            }
        )
    }

    LaunchedEffect(pointerMode, isSearchOverlayOpen, isUrlLongPressSheetOpen) {
        if (pointerMode != PcPointerMode.ADVANCE || isSearchOverlayOpen || isUrlLongPressSheetOpen) {
            advanceRecognizer.reset()
            cursorEngine.cancelDrag()
            cursorEngine.endContinuousScroll()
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

    BackHandler {
        when {
            cursorEngine.isDragging -> cursorEngine.cancelDrag()
            isContextMenuOpen -> isContextMenuOpen = false
            isApplicationsOpen -> isApplicationsOpen = false
            isSensitivityOpen -> isSensitivityOpen = false
            isUrlLongPressSheetOpen -> isUrlLongPressSheetOpen = false
            isSearchOverlayOpen -> isSearchOverlayOpen = false
            isTerminalOpen -> isTerminalOpen = false
            showWebContent -> onGoBack()
            isWindowMinimized -> isWindowMinimized = false
            else -> onRequestExitPcMode()
        }
    }

    CompositionLocalProvider(LocalCursorEngine provides cursorEngine) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF2C001E), Color(0xFF4A153B), Color(0xFF1D0D1A))
                    )
                )
                .onGloballyPositioned { coords ->
                    rootWindowPos = coords.positionInWindow()
                }
                .testTag("pc_mode_ubuntu_desktop")
        ) {
            val containerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(8f)
            val containerHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(8f)

            SideEffect {
                cursorEngine.updateViewportBounds(containerWidthPx, containerHeightPx)
            }

            // Full-Screen Advance Gesture Capture Layer on PointerEventPass.Initial:
            // - Consumes ALL raw finger touches so zero native taps or scrolls leak to Compose UI.
            // - Passes through ALL synthetic clicks, double-clicks, drags & scrolls cleanly via
            //   SyntheticPointerDispatch.isActive.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(pointerMode, isSearchOverlayOpen, isUrlLongPressSheetOpen, advanceRecognizer) {
                        if (pointerMode != PcPointerMode.ADVANCE || isSearchOverlayOpen || isUrlLongPressSheetOpen) {
                            return@pointerInput
                        }
                        awaitEachGesture {
                            val firstEvent = awaitPointerEvent(PointerEventPass.Initial)
                            if (SyntheticPointerDispatch.isActive) return@awaitEachGesture

                            val firstTouchChanges = firstEvent.changes.filter { it.type == PointerType.Touch }
                            if (firstTouchChanges.none { it.pressed }) return@awaitEachGesture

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
                    // 1. TOP SYSTEM PANEL (30dp height)
                    UbuntuTopSystemPanel(
                        windowTitle = if (showWebContent) {
                            currentTab?.title?.ifBlank { "VEYRA Desktop" } ?: "VEYRA Desktop"
                        } else {
                            "Xfce4 Desktop • VEYRA"
                        },
                        isPrivate = currentTab?.isIncognito == true,
                        pointerMode = pointerMode,
                        isApplicationsOpen = isApplicationsOpen,
                        isNetworkOnline = isNetworkOnline,
                        batteryPercent = batteryPercent,
                        timeLabel = currentTimeLabel,
                        onToggleApplicationsMenu = {
                            isSensitivityOpen = false
                            isContextMenuOpen = false
                            isApplicationsOpen = !isApplicationsOpen
                        },
                        onSelectPointerMode = { mode ->
                            isContextMenuOpen = false
                            onSelectPointerMode(mode)
                        },
                        onExitPcMode = onRequestExitPcMode
                    )

                    // 2. BODY: LEFT VERTICAL DOCK (52dp) + DESKTOP WORKSPACE
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        UbuntuLeftDock(
                            tabs = tabs,
                            activeTabId = currentTab?.id,
                            faviconStates = faviconStates,
                            isSplitScreen = isSplitScreen,
                            isSensitivityOpen = isSensitivityOpen,
                            cursorSensitivity = cursorSensitivity,
                            onNewTab = {
                                isWindowMinimized = false
                                onNewTab(false)
                            },
                            onSelectTab = { tabId ->
                                isWindowMinimized = false
                                onSelectTab(tabId)
                            },
                            onOpenBookmarks = { onOpenLibrary(LibrarySection.BOOKMARKS) },
                            onOpenDownloads = { onOpenLibrary(LibrarySection.DOWNLOADS) },
                            onOpenHistory = { onOpenLibrary(LibrarySection.HISTORY) },
                            onToggleSplitScreen = { isSplitScreen = !isSplitScreen },
                            onOpenSettings = onOpenSettings,
                            onToggleSensitivityPanel = {
                                isApplicationsOpen = false
                                isSensitivityOpen = !isSensitivityOpen
                            }
                        )

                        // DESKTOP WINDOW AREA
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(if (isWindowMaximized || !showWebContent) 0.dp else 10.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(if (isWindowMaximized) 0.dp else 10.dp))
                                    .border(
                                        width = if (isWindowMaximized) 0.dp else 1.dp,
                                        color = if (isWindowMaximized) Color.Transparent else Color.White.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(if (isWindowMaximized) 0.dp else 10.dp)
                                    )
                            ) {
                                // Desktop Browser Window Frame
                                UbuntuBrowserWindowChrome(
                                    tabs = tabs,
                                    activeTab = currentTab,
                                    faviconStates = faviconStates,
                                    isMaximized = isWindowMaximized,
                                    isTerminalOpen = isTerminalOpen,
                                    onSelectTab = { tabId ->
                                        isWindowMinimized = false
                                        onSelectTab(tabId)
                                    },
                                    onCloseTab = onCloseTab,
                                    onNewTab = {
                                        isWindowMinimized = false
                                        onNewTab(false)
                                    },
                                    onMinimizeWindow = { isWindowMinimized = !isWindowMinimized },
                                    onMaximizeWindow = {
                                        isWindowMinimized = false
                                        isWindowMaximized = !isWindowMaximized
                                    },
                                    onCloseWindow = {
                                        if (currentTab != null && tabs.size > 1) {
                                            onCloseTab(currentTab.id)
                                        } else {
                                            isWindowMinimized = true
                                        }
                                    },
                                    onGoBack = { onGoBack() },
                                    onGoForward = { onGoForward() },
                                    onReloadOrStop = onReloadOrStop,
                                    onGoHome = {
                                        isWindowMinimized = false
                                        onGoHome()
                                    },
                                    onAddressClick = {
                                        isContextMenuOpen = false
                                        isApplicationsOpen = false
                                        isSensitivityOpen = false
                                        isSearchOverlayOpen = true
                                    },
                                    onAddressLongPress = {
                                        if (!currentTab?.url.isNullOrBlank()) {
                                            isUrlLongPressSheetOpen = true
                                        }
                                    },
                                    onToggleTerminal = { isTerminalOpen = !isTerminalOpen }
                                )

                                // Main Content + Optional Split-Screen Side Workspace
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    ) {
                                        if (showWebContent && currentTab != null) {
                                            Box(modifier = Modifier.fillMaxSize()) {
                                                AndroidView(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .testTag("pc_mode_geckoview_surface"),
                                                    factory = { ctx ->
                                                        GeckoView(ctx).also { gv ->
                                                            attachedGeckoView = gv
                                                            gv.setOnTouchListener { _, ev ->
                                                                if (SyntheticPointerDispatch.isActive) {
                                                                    false
                                                                } else if (cursorEngine.mode == PcPointerMode.ADVANCE &&
                                                                    !latestSearchOverlayOpen &&
                                                                    !latestLongPressSheetOpen
                                                                ) {
                                                                    advanceRecognizer.onAndroidMotionEvent(ev)
                                                                    true
                                                                } else {
                                                                    false
                                                                }
                                                            }
                                                            GeckoViewAuthConfigurator.configureForAuthAndAutofill(gv, ctx)
                                                            onAttachGeckoView(currentTab.id, gv)
                                                        }
                                                    },
                                                    update = { gv ->
                                                        attachedGeckoView = gv
                                                        gv.setOnTouchListener { _, ev ->
                                                            if (SyntheticPointerDispatch.isActive) {
                                                                false
                                                            } else if (cursorEngine.mode == PcPointerMode.ADVANCE &&
                                                                !latestSearchOverlayOpen &&
                                                                !latestLongPressSheetOpen
                                                            ) {
                                                                advanceRecognizer.onAndroidMotionEvent(ev)
                                                                true
                                                            } else {
                                                                false
                                                            }
                                                        }
                                                        GeckoViewAuthConfigurator.configureForAuthAndAutofill(gv, context)
                                                        onAttachGeckoView(currentTab.id, gv)
                                                    },
                                                    onRelease = { gv ->
                                                        gv.setOnTouchListener(null)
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
                                            }
                                        } else {
                                            UbuntuDesktopHomeSurface(
                                                preferences = preferences,
                                                faviconStates = faviconStates,
                                                isMinimizedNotice = isWindowMinimized,
                                                onOpenUrl = { url ->
                                                    isWindowMinimized = false
                                                    onOpenUrl(url)
                                                },
                                                onOpenSearchBar = { isSearchOverlayOpen = true }
                                            )
                                        }
                                    }

                                    if (isSplitScreen) {
                                        UbuntuSplitWorkspacePane(
                                            tabs = tabs,
                                            activeTabId = currentTab?.id,
                                            bookmarks = bookmarks,
                                            faviconStates = faviconStates,
                                            onSelectTab = {
                                                isWindowMinimized = false
                                                onSelectTab(it)
                                            },
                                            onOpenUrl = {
                                                isWindowMinimized = false
                                                onOpenUrl(it)
                                            },
                                            onCloseSplit = { isSplitScreen = false }
                                        )
                                    }
                                }

                                // Collapsible Xfce4 Terminal / DevTools Drawer
                                AnimatedVisibility(visible = isTerminalOpen) {
                                    XfceTerminalDevToolsPanel(
                                        currentUrl = currentTab?.url.orEmpty(),
                                        currentTitle = currentTab?.title.orEmpty(),
                                        adBlockerSummary = adBlockerSummary,
                                        viewportInfo = "1280px Desktop (${pointerMode.label} Pointer)",
                                        onReload = onReloadOrStop,
                                        onNavigateUrl = { url ->
                                            isWindowMinimized = false
                                            onSubmitUrl(url)
                                        },
                                        onClose = { isTerminalOpen = false }
                                    )
                                }
                            }
                        }
                    }
                }

                // Inline Overlay Popups (Applications Launcher & Cursor Sensitivity Slider)
                if (isApplicationsOpen) {
                    ApplicationsLauncherMenu(
                        isSplitScreen = isSplitScreen,
                        isTerminalOpen = isTerminalOpen,
                        onNewTab = {
                            isWindowMinimized = false
                            onNewTab(false)
                        },
                        onNewPrivateTab = {
                            isWindowMinimized = false
                            onNewTab(true)
                        },
                        onOpenBookmarks = { onOpenLibrary(LibrarySection.BOOKMARKS) },
                        onOpenDownloads = { onOpenLibrary(LibrarySection.DOWNLOADS) },
                        onOpenHistory = { onOpenLibrary(LibrarySection.HISTORY) },
                        onToggleSplitScreen = { isSplitScreen = !isSplitScreen },
                        onToggleTerminal = { isTerminalOpen = !isTerminalOpen },
                        onOpenSettings = onOpenSettings,
                        onExitPcMode = onRequestExitPcMode,
                        onDismiss = { isApplicationsOpen = false }
                    )
                }

                if (isSensitivityOpen) {
                    DockSensitivityPopover(
                        cursorSensitivity = cursorSensitivity,
                        onSensitivityChanged = onCursorSensitivityChanged,
                        onDismiss = { isSensitivityOpen = false }
                    )
                }

                // Right-Click Custom Context Menu smartly clamped inside viewport bounds
                if (isContextMenuOpen) {
                    PcContextMenuPopup(
                        cursorPosPx = cursorEngine.pos,
                        containerWidthPx = containerWidthPx,
                        containerHeightPx = containerHeightPx,
                        canGoBack = currentTab?.canGoBack == true,
                        canGoForward = currentTab?.canGoForward == true,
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
                                isWindowMinimized = false
                                onSubmitUrl(clipText)
                            } else {
                                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onOpenNewTab = {
                            isWindowMinimized = false
                            onNewTab(false)
                        },
                        onInspect = { isTerminalOpen = !isTerminalOpen },
                        onDismiss = { isContextMenuOpen = false }
                    )
                }

                // Mode 2 (Classic): Floating Glassmorphic Virtual Trackpad Widget
                if (pointerMode == PcPointerMode.CLASSIC) {
                    VirtualTrackpadWidget(
                        cursorEngine = cursorEngine,
                        containerWidthPx = containerWidthPx,
                        containerHeightPx = containerHeightPx,
                        onOpenContextMenu = {
                            isApplicationsOpen = false
                            isSensitivityOpen = false
                            isContextMenuOpen = !isContextMenuOpen
                        },
                        onMinimizeToNormal = {
                            isContextMenuOpen = false
                            onSelectPointerMode(PcPointerMode.NORMAL)
                        }
                    )
                }

                // Mode 2 (Classic) & Mode 3 (Advance): Hardware-Accelerated 60fps Virtual Arrow Pointer
                VirtualMouseCursorOverlay(
                    cursorEngine = cursorEngine,
                    visible = pointerMode != PcPointerMode.NORMAL
                )
            }

            // Chrome-Style Full-Screen Search / URL Edit Overlay
            AnimatedVisibility(
                visible = isSearchOverlayOpen,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                ChromeStyleUrlSearchOverlay(
                    currentUrl = currentTab?.url.orEmpty(),
                    currentTitle = currentTab?.title.orEmpty(),
                    isPrivate = currentTab?.isIncognito == true,
                    searchEngineName = preferences.searchEngine.displayName,
                    recentSearches = recentSearches,
                    history = history,
                    bookmarks = bookmarks,
                    faviconStates = faviconStates,
                    onSubmitQueryOrUrl = { query ->
                        isWindowMinimized = false
                        onSubmitUrl(query)
                    },
                    onVoiceSearchClick = onVoiceSearchClick,
                    onRemoveRecentSearch = onRemoveRecentSearch,
                    onClearRecentSearches = onClearRecentSearches,
                    onDismiss = { isSearchOverlayOpen = false }
                )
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
private fun UbuntuSplitWorkspacePane(
    tabs: List<BrowserTab>,
    activeTabId: String?,
    bookmarks: List<BookmarkEntity>,
    faviconStates: Map<String, FaviconState>,
    onSelectTab: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onCloseSplit: () -> Unit
) {
    Surface(
        color = Color(0xFF17171E),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .width(240.dp)
            .fillMaxHeight()
            .testTag("pc_mode_split_pane")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(Color(0xFF23232D))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Split Workspace",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close split pane",
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier
                        .size(14.dp)
                        .clickable(onClick = onCloseSplit)
                )
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    Text(
                        text = "OPEN TABS (${tabs.size})",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = UbuntuOrange,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
                items(tabs, key = { "split_tab_${it.id}" }) { tab ->
                    val isSelected = tab.id == activeTabId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) UbuntuOrange.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                            .clickable { onSelectTab(tab.id) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val domainKey = FaviconDomainKey.normalize(tab.url)
                        if (tab.url.isNotBlank() && !tab.isHomePage) {
                            VeyraFaviconIcon(
                                siteUrl = tab.url,
                                siteTitle = tab.title,
                                faviconState = domainKey?.let { faviconStates[it] },
                                size = 16.dp,
                                iconPadding = 2.dp,
                                cornerRadius = 4.dp
                            )
                        } else {
                            VeyraLogoMark(size = 16.dp, cornerRadius = 4.dp, showBorder = false)
                        }
                        Text(
                            text = tab.title.ifBlank { "New Tab" },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (bookmarks.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "QUICK BOOKMARKS",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = UbuntuOrange,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    items(bookmarks.take(12), key = { "split_bm_${it.id}" }) { bm ->
                        val domainKey = FaviconDomainKey.normalize(bm.url)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.04f))
                                .clickable { onOpenUrl(bm.url) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VeyraFaviconIcon(
                                siteUrl = bm.url,
                                siteTitle = bm.title,
                                faviconState = domainKey?.let { faviconStates[it] },
                                fallbackIconUrl = bm.faviconUrl,
                                size = 16.dp,
                                iconPadding = 2.dp,
                                cornerRadius = 4.dp
                            )
                            Text(
                                text = bm.title.ifBlank { bm.url },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UbuntuDesktopHomeSurface(
    preferences: BrowserPreferences,
    faviconStates: Map<String, FaviconState>,
    isMinimizedNotice: Boolean,
    onOpenUrl: (String) -> Unit,
    onOpenSearchBar: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VeyraLogoMark(size = 34.dp, cornerRadius = 10.dp, showBorder = true)
                Column {
                    Text(
                        text = if (isMinimizedNotice) "Ubuntu Xfce Desktop" else "VEYRA Desktop Workspace",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Text(
                        text = "1280px Desktop Simulation • GeckoView Engine • 60fps Virtual Mouse Engine",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }
            Surface(
                onClick = onOpenSearchBar,
                shape = RoundedCornerShape(18.dp),
                color = Color.White.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
            ) {
                Text(
                    text = "Search or Enter Desktop URL…",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 108.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(preferences.customShortcuts, key = { it.url }) { shortcut ->
                val domainKey = FaviconDomainKey.normalize(shortcut.url)
                Surface(
                    onClick = { onOpenUrl(shortcut.url) },
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Black.copy(alpha = 0.24f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.height(94.dp)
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
                            size = 38.dp,
                            iconPadding = 6.dp,
                            cornerRadius = 10.dp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = shortcut.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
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
private fun XfceTerminalDevToolsPanel(
    currentUrl: String,
    currentTitle: String,
    adBlockerSummary: String,
    viewportInfo: String,
    onReload: () -> Unit,
    onNavigateUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    var cmdInput by remember { mutableStateOf("") }
    var terminalLog by remember(currentUrl, viewportInfo) {
        mutableStateOf(
            listOf(
                "veyra@ubuntu-xfce:~$ session status",
                "  viewport : $viewportInfo",
                "  adblock  : $adBlockerSummary",
                "  page     : ${currentTitle.ifBlank { "Desktop" }} (${currentUrl.ifBlank { "about:home" }})",
                "  commands : help | reload | open <url> | clear"
            )
        )
    }

    fun executeCommand(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        cmdInput = ""
        val lower = trimmed.lowercase()
        when {
            lower == "clear" -> terminalLog = listOf("veyra@ubuntu-xfce:~$ # cleared")
            lower == "reload" -> {
                terminalLog = terminalLog + "veyra@ubuntu-xfce:~$ reload" + "  Reloading active GeckoSession..."
                onReload()
            }
            lower == "help" -> {
                terminalLog = terminalLog + "veyra@ubuntu-xfce:~$ help" +
                    "  Available: help, reload, open <url>, status, clear"
            }
            lower == "status" -> {
                terminalLog = terminalLog + "veyra@ubuntu-xfce:~$ status" +
                    "  URL=$currentUrl | Viewport=$viewportInfo | AdBlock=$adBlockerSummary"
            }
            lower.startsWith("open ") -> {
                val target = trimmed.removePrefix("open ").removePrefix("OPEN ").trim()
                if (target.isNotEmpty()) {
                    terminalLog = terminalLog + "veyra@ubuntu-xfce:~$ open $target"
                    onNavigateUrl(target)
                }
            }
            else -> {
                terminalLog = terminalLog + "veyra@ubuntu-xfce:~$ $trimmed" +
                    "  Unknown command. Type 'help' or 'open <url>'."
            }
        }
    }

    Surface(
        color = Color(0xFF130B14),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(126.dp)
            .testTag("pc_mode_terminal_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(Color(0xFF261425))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "xfce4-terminal • VEYRA DevTools",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp
                    ),
                    color = Color(0xFFE0E0E0)
                )
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close terminal",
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
                    .background(Color(0xFF1A101B))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "veyra@xfce:~$ ",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp
                    ),
                    color = UbuntuOrange
                )
                BasicTextField(
                    value = cmdInput,
                    onValueChange = { cmdInput = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = Color.White
                    ),
                    cursorBrush = SolidColor(UbuntuOrange),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { executeCommand(cmdInput) }),
                    modifier = Modifier.weight(1f)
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
