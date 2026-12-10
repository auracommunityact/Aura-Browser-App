package com.example

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.navigation.AuraDestination
import com.example.settings.BrowserInputMode
import com.example.settings.BrowserPreferences
import com.example.settings.PcModeStore
import com.example.settings.PcPointerMode
import com.example.settings.TouchpadSettings
import com.example.tabs.BrowserTab
import com.example.ui.browser.BrowserScreen
import com.example.ui.pcmode.CursorEngineController
import com.example.ui.pcmode.PcModeActivationManager
import com.example.ui.pcmode.PcModeCrashLogger
import com.example.ui.pcmode.PcModeDeviceCapabilities
import com.example.ui.pcmode.PcModeDiagnosticEvent
import com.example.ui.pcmode.PcModeTransitionResult
import com.example.ui.pcmode.UbuntuDesktopShell
import com.example.ui.theme.VeyraBrowserTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive regression test suite for VEYRA Browser PC Mode crash fix,
 * safe activation flow, structured crash logging, Android 16 compatibility,
 * lifecycle preservation, and graceful Mobile UI fallback.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land")
class VeyraPcModeSafeActivationAndCrashFixTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        PcModeCrashLogger.clearEventsForTesting()
        PcModeStore.setPcModeEnabledSeamlessly(appContext, false)
        PcModeStore.consumePendingBootSplash(appContext)
    }

    // -------------------------------------------------------------------------
    // 1. Open PC Mode from normal browser + single-click menu toggle (no double-fire)
    // -------------------------------------------------------------------------

    @Test(timeout = 20_000L)
    fun openPcModeFromBrowserScreenMenu_firesSingleToggleWithoutDoubleTrigger() {
        val activeTab = BrowserTab(
            id = "tab_mobile_1",
            title = "Photopea",
            url = "https://www.photopea.com/",
            isHomePage = false,
            isDesktopMode = false
        )
        var toggleCalls = 0
        var lastRequestedValue: Boolean? = null

        composeRule.setContent {
            VeyraBrowserTheme {
                Box(modifier = Modifier.size(412.dp, 892.dp)) {
                    BrowserScreen(
                        tab = activeTab,
                        tabCount = 2,
                        isBookmarked = false,
                        isFindInPageVisible = false,
                        unreadNotificationCount = 0,
                        onAttachGeckoView = { _, _ -> },
                        onDetachGeckoView = {},
                        onSubmitUrl = {},
                        onGoBack = { false },
                        onGoHome = {},
                        onReloadOrStop = {},
                        onToggleBookmark = {},
                        onToggleDesktopMode = {},
                        onOpenTabs = {},
                        onNewTab = {},
                        onOpenLibrary = {},
                        onOpenSettings = {},
                        onOpenSiteSettings = {},
                        onOpenNotificationCenter = {},
                        onToggleFindInPage = {},
                        onUpdateFindQuery = {},
                        onFindNext = {},
                        onResolveSslError = {},
                        onOpenInCustomTab = {},
                        isPcModeEnabled = false,
                        onTogglePcMode = { enabled ->
                            toggleCalls++
                            lastRequestedValue = enabled
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Open the browser overflow menu and click the PC Mode row once
        composeRule.onNodeWithTag("browser_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browser_menu_pc_mode_row").performClick()
        composeRule.waitForIdle()

        // Must fire exactly ONCE (previous bug had nested Surface + Switch causing double firing)
        assertEquals(1, toggleCalls)
        assertEquals(true, lastRequestedValue)
    }

    // -------------------------------------------------------------------------
    // 2. Exit PC Mode and reopen PC Mode cleanly (no boot splash replay, state intact)
    // -------------------------------------------------------------------------

    @Test(timeout = 20_000L)
    fun exitAndReopenPcMode_preservesSessionAndDoesNotReplayBootSplash() {
        var fakeClockMs = 1_000L
        val manager = PcModeActivationManager(uptimeClockMs = { fakeClockMs })
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var isPcModeActive = false
        var committedMode = BrowserInputMode.TOUCH_MOBILE
        var fallbackCount = 0

        // Activate PC Mode
        val activateRes = manager.executeTransition(
            context = activity,
            targetEnabled = true,
            currentPcModeActive = isPcModeActive,
            requestedInputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
            activeTabId = "tab_42",
            activeTabIsHomePage = false,
            tabCount = 3,
            currentDestination = AuraDestination.Browser,
            onPersistAndSyncEngine = { enabled, resolved ->
                PcModeStore.setPcModeEnabledSeamlessly(activity, enabled, resolved)
            },
            onCommitUiState = { enabled, resolved ->
                isPcModeActive = enabled
                committedMode = resolved
            },
            onFallbackToMobileUi = { fallbackCount++ }
        )

        assertTrue(activateRes is PcModeTransitionResult.Success)
        assertTrue(isPcModeActive)
        assertEquals(BrowserInputMode.PC_VIRTUAL_TOUCHPAD, committedMode)
        assertTrue(PcModeStore.isPcModeEnabled(activity))
        assertFalse(PcModeStore.consumePendingBootSplash(activity))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)

        // Exit PC Mode after debounce window
        fakeClockMs += 500L
        val exitRes = manager.executeTransition(
            context = activity,
            targetEnabled = false,
            currentPcModeActive = isPcModeActive,
            activeTabId = "tab_42",
            activeTabIsHomePage = false,
            tabCount = 3,
            currentDestination = AuraDestination.Browser,
            onPersistAndSyncEngine = { enabled, resolved ->
                PcModeStore.setPcModeEnabledSeamlessly(activity, enabled, resolved)
            },
            onCommitUiState = { enabled, resolved ->
                isPcModeActive = enabled
                committedMode = resolved
            },
            onFallbackToMobileUi = { fallbackCount++ }
        )

        assertTrue(exitRes is PcModeTransitionResult.Success)
        assertFalse(isPcModeActive)
        assertEquals(BrowserInputMode.TOUCH_MOBILE, committedMode)
        assertFalse(PcModeStore.isPcModeEnabled(activity))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, activity.requestedOrientation)

        // Reopen PC Mode — restores last PC input mode (PC_VIRTUAL_TOUCHPAD) seamlessly
        fakeClockMs += 500L
        val reopenRes = manager.executeTransition(
            context = activity,
            targetEnabled = true,
            currentPcModeActive = isPcModeActive,
            requestedInputMode = null,
            activeTabId = "tab_42",
            activeTabIsHomePage = false,
            tabCount = 3,
            currentDestination = AuraDestination.Browser,
            onPersistAndSyncEngine = { enabled, resolved ->
                PcModeStore.setPcModeEnabledSeamlessly(activity, enabled, resolved)
            },
            onCommitUiState = { enabled, resolved ->
                isPcModeActive = enabled
                committedMode = resolved
            },
            onFallbackToMobileUi = { fallbackCount++ }
        )

        assertTrue(reopenRes is PcModeTransitionResult.Success)
        assertTrue(isPcModeActive)
        assertEquals(BrowserInputMode.PC_VIRTUAL_TOUCHPAD, committedMode)
        assertEquals("tab_42", manager.lastSnapshot?.activeTabId)
        assertEquals(3, manager.lastSnapshot?.tabCount)
        assertEquals(0, fallbackCount)
        assertFalse(PcModeStore.consumePendingBootSplash(activity))

        controller.pause().stop().destroy()
    }

    // -------------------------------------------------------------------------
    // 3. Repeated rapid toggling of PC Mode (debounce & re-entrancy guard)
    // -------------------------------------------------------------------------

    @Test(timeout = 20_000L)
    fun rapidRepeatedToggling_debouncesAndPreventsDuplicateInitialization() {
        var fakeClockMs = 5_000L
        val manager = PcModeActivationManager(uptimeClockMs = { fakeClockMs })
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var isPcModeActive = false
        var engineSyncCalls = 0
        var reentrantAttemptResult: PcModeTransitionResult? = null

        // First toggle: enters PC Mode and attempts a nested re-entrant call mid-transition
        val first = manager.executeTransition(
            context = activity,
            targetEnabled = true,
            currentPcModeActive = isPcModeActive,
            activeTabId = "t1",
            activeTabIsHomePage = true,
            tabCount = 1,
            currentDestination = AuraDestination.Home,
            onPersistAndSyncEngine = { enabled, resolved ->
                engineSyncCalls++
                // Simulate re-entrant click while transition is still running
                reentrantAttemptResult = manager.executeTransition(
                    context = activity,
                    targetEnabled = false,
                    currentPcModeActive = true,
                    activeTabId = "t1",
                    activeTabIsHomePage = true,
                    tabCount = 1,
                    currentDestination = AuraDestination.Home,
                    bypassDebounce = true,
                    onPersistAndSyncEngine = { _, _ -> engineSyncCalls++ },
                    onCommitUiState = { _, _ -> },
                    onFallbackToMobileUi = {}
                )
                PcModeStore.setPcModeEnabledSeamlessly(activity, enabled, resolved)
            },
            onCommitUiState = { enabled, _ -> isPcModeActive = enabled },
            onFallbackToMobileUi = {}
        )

        assertTrue(first is PcModeTransitionResult.Success)
        assertTrue(reentrantAttemptResult is PcModeTransitionResult.IgnoredDuplicate)
        assertEquals(1, engineSyncCalls)

        // Rapid double-tap 40ms later must be debounced safely
        fakeClockMs += 40L
        val rapidExit = manager.executeTransition(
            context = activity,
            targetEnabled = false,
            currentPcModeActive = isPcModeActive,
            activeTabId = "t1",
            activeTabIsHomePage = true,
            tabCount = 1,
            currentDestination = AuraDestination.Home,
            onPersistAndSyncEngine = { _, _ -> engineSyncCalls++ },
            onCommitUiState = { enabled, _ -> isPcModeActive = enabled },
            onFallbackToMobileUi = {}
        )
        assertTrue(rapidExit is PcModeTransitionResult.IgnoredDuplicate)
        assertTrue(isPcModeActive)
        assertEquals(1, engineSyncCalls)

        // Same-state no-op toggle must also be ignored
        fakeClockMs += 500L
        val duplicateEnable = manager.executeTransition(
            context = activity,
            targetEnabled = true,
            currentPcModeActive = isPcModeActive,
            activeTabId = "t1",
            activeTabIsHomePage = true,
            tabCount = 1,
            currentDestination = AuraDestination.Home,
            onPersistAndSyncEngine = { _, _ -> engineSyncCalls++ },
            onCommitUiState = { enabled, _ -> isPcModeActive = enabled },
            onFallbackToMobileUi = {}
        )
        assertTrue(duplicateEnable is PcModeTransitionResult.IgnoredDuplicate)
        assertEquals(1, engineSyncCalls)

        controller.pause().stop().destroy()
    }

    // -------------------------------------------------------------------------
    // 4. Portrait <-> Landscape switching & rotation while PC Mode / Full-Screen Touchpad active
    // -------------------------------------------------------------------------

    @Test(timeout = 20_000L)
    fun orientationSwitchAndTouchpadOverride_preservesFullSensorAndSessionState() {
        val manager = PcModeActivationManager()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        // Enter PC Mode -> landscape requested
        PcModeActivationManager.applySystemWindowState(
            activity = activity,
            pcModeEnabled = true,
            fullScreenTouchpadActive = false
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)

        // Activate Full-Screen Virtual Touchpad -> switches to FULL_SENSOR (portrait + landscape)
        manager.setFullScreenTouchpadOrientationOverride(true)
        PcModeActivationManager.applySystemWindowState(
            activity = activity,
            pcModeEnabled = true,
            fullScreenTouchpadActive = manager.isFullScreenTouchpadOrientationOverrideActive
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR, activity.requestedOrientation)

        // Simulate Activity onResume / onConfigurationChanged during portrait <-> landscape rotation:
        // Must NOT clobber FULL_SENSOR back to landscape while touchpad is active!
        PcModeActivationManager.applySystemWindowState(
            activity = activity,
            pcModeEnabled = true,
            fullScreenTouchpadActive = manager.isFullScreenTouchpadOrientationOverrideActive
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR, activity.requestedOrientation)

        // Exit Full-Screen Virtual Touchpad -> restores landscape PC Mode
        manager.setFullScreenTouchpadOrientationOverride(false)
        PcModeActivationManager.applySystemWindowState(
            activity = activity,
            pcModeEnabled = true,
            fullScreenTouchpadActive = manager.isFullScreenTouchpadOrientationOverrideActive
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)

        controller.pause().stop().destroy()
    }

    // -------------------------------------------------------------------------
    // 5 & 6. Opening/switching tabs, navigating webpages & rotation inside UbuntuDesktopShell
    // -------------------------------------------------------------------------

    @Test(timeout = 25_000L)
    fun pcModeShell_tabsNavigationTouchpadAndRotation_workWithoutCrash() {
        val tab1 = BrowserTab(
            id = "tab_1",
            title = "Start",
            url = "",
            isHomePage = true,
            isDesktopMode = true
        )
        val tab2 = BrowserTab(
            id = "tab_2",
            title = "Docs",
            url = "",
            isHomePage = true,
            isDesktopMode = true
        )
        var tabs by mutableStateOf(listOf(tab1, tab2))
        var activeTab by mutableStateOf<BrowserTab?>(tab1)
        var viewportW by mutableStateOf(960.dp)
        var viewportH by mutableStateOf(540.dp)
        var fullScreenTouchpadReported by mutableStateOf(false)
        var fatalFallbackCount = 0
        var exitRequestedCount = 0
        val submittedUrls = mutableListOf<String>()

        var backDispatcher: OnBackPressedDispatcher? = null
        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            VeyraBrowserTheme {
                Box(modifier = Modifier.size(viewportW, viewportH)) {
                    UbuntuDesktopShell(
                        tabs = tabs,
                        activeTab = activeTab,
                        preferences = BrowserPreferences(
                            pcModeEnabled = true,
                            inputMode = BrowserInputMode.PC_TOUCHSCREEN,
                            pcPointerMode = PcPointerMode.CLASSIC
                        ),
                        isBookmarked = false,
                        recentSearches = emptyList(),
                        history = emptyList(),
                        bookmarks = emptyList(),
                        downloads = emptyList(),
                        downloadProgress = emptyMap(),
                        closedTabs = emptyList(),
                        faviconStates = emptyMap(),
                        adBlockerSummary = "On",
                        pointerMode = PcPointerMode.CLASSIC,
                        inputMode = BrowserInputMode.PC_TOUCHSCREEN,
                        touchpadSettings = TouchpadSettings(),
                        cursorSensitivity = 1.6f,
                        cursorSizePx = 24,
                        onToggleVirtualMouse = {},
                        onSelectPointerMode = {},
                        onCursorSensitivityChanged = {},
                        onCursorSizePxChanged = {},
                        onSearchEngineSelected = {},
                        onThemeModeSelected = {},
                        onTrackingProtectionChanged = {},
                        onHttpsOnlyChanged = {},
                        onPageZoomChanged = {},
                        onClearCacheOnly = {},
                        onAttachGeckoView = { _, _ -> },
                        onDetachGeckoView = {},
                        onSubmitUrl = { url -> submittedUrls.add(url) },
                        onOpenUrl = { url -> submittedUrls.add(url) },
                        onSelectTab = { id -> activeTab = tabs.firstOrNull { it.id == id } },
                        onCloseTab = { id ->
                            val remaining = tabs.filterNot { it.id == id }
                            if (remaining.isNotEmpty()) {
                                tabs = remaining
                                activeTab = remaining.first()
                            }
                        },
                        onNewTab = {
                            val next = BrowserTab(
                                id = "tab_${tabs.size + 1}",
                                title = "New Tab",
                                url = "",
                                isHomePage = true,
                                isDesktopMode = true
                            )
                            tabs = tabs + next
                            activeTab = next
                        },
                        onRestoreLastClosedTab = {},
                        onGoBack = { false },
                        onGoForward = { false },
                        onReloadOrStop = {},
                        onGoHome = {},
                        onToggleBookmark = {},
                        onDeleteBookmark = {},
                        onDeleteHistory = {},
                        onClearAllHistory = {},
                        onOpenDownload = {},
                        onShareDownload = {},
                        onPauseDownload = {},
                        onResumeDownload = {},
                        onRetryDownload = {},
                        onDeleteDownload = {},
                        onOpenSystemDownloads = {},
                        onVoiceSearchClick = {},
                        onRequestExitPcMode = { exitRequestedCount++ },
                        onFullScreenTouchpadActiveChanged = { fullScreenTouchpadReported = it },
                        onPcModeFatalError = { _, _ -> fatalFallbackCount++ }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Switch tabs & open a new tab
        composeRule.onNodeWithTag("pc_window_tab_tab_2").performClick()
        composeRule.waitForIdle()
        assertEquals("tab_2", activeTab?.id)

        composeRule.onNodeWithTag("pc_window_new_tab").performClick()
        composeRule.waitForIdle()
        assertEquals(3, tabs.size)
        assertEquals("tab_3", activeTab?.id)

        // Open Full-Screen Virtual Touchpad -> verify callback notifies MainActivity orientation coordinator
        composeRule.onNodeWithTag("pc_mode_toolbar_touchpad_button").performClick()
        composeRule.waitForIdle()
        assertTrue(fullScreenTouchpadReported)
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_root").assertExists()

        // Rotate Portrait <-> Landscape while Full-Screen Virtual Touchpad is active
        viewportW = 412.dp
        viewportH = 915.dp
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_root").assertExists()

        viewportW = 915.dp
        viewportH = 412.dp
        composeRule.waitForIdle()

        // Exit Transparent Full-Screen Smart Touchpad cleanly via Android Back -> tabs & session remain intact
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_exit_btn").assertDoesNotExist()
        composeRule.runOnUiThread { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        assertFalse(fullScreenTouchpadReported)
        assertEquals(3, tabs.size)
        assertEquals("tab_3", activeTab?.id)

        // Exit PC Mode cleanly
        composeRule.onNodeWithTag("pc_mode_top_exit_power").performClick()
        composeRule.waitForIdle()
        assertEquals(1, exitRequestedCount)
        assertEquals(0, fatalFallbackCount)
    }

    // -------------------------------------------------------------------------
    // 7. Restricted capabilities, null/destroyed Activity, Android 16 large-screen & NaN safety
    // -------------------------------------------------------------------------

    @Test(timeout = 20_000L)
    fun invalidHostContexts_android16LargeScreen_andNanCursorCoordinates_handledSafely() {
        val manager = PcModeActivationManager()

        // Null context -> graceful FallbackToMobile + error logged
        var fallbackMessage: String? = null
        val nullCtxRes = manager.executeTransition(
            context = null,
            targetEnabled = true,
            currentPcModeActive = false,
            activeTabId = null,
            activeTabIsHomePage = true,
            tabCount = 0,
            currentDestination = AuraDestination.Home,
            onPersistAndSyncEngine = { _, _ -> },
            onCommitUiState = { _, _ -> },
            onFallbackToMobileUi = { fallbackMessage = it }
        )
        assertTrue(nullCtxRes is PcModeTransitionResult.FallbackToMobile)
        assertNotNull(fallbackMessage)
        assertNotNull(PcModeCrashLogger.getLastError())

        // ApplicationContext (not an Activity) -> findValidHostActivity returns null safely
        assertNull(PcModeActivationManager.findValidHostActivity(appContext))

        // Finishing/destroyed Activity -> findValidHostActivity returns null safely
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val wrapped = ContextWrapper(activity)
        assertEquals(activity, PcModeActivationManager.findValidHostActivity(wrapped))
        controller.pause().stop().destroy()
        assertNull(PcModeActivationManager.findValidHostActivity(wrapped))

        // Multi-window / Android 16 sw>=600dp capability disables forced orientation lock cleanly
        val android16LargeScreenCaps = PcModeDeviceCapabilities(
            apiLevel = 36,
            smallestScreenWidthDp = 640,
            isInMultiWindowMode = false,
            canRequestOrientationLock = false,
            hasInputManager = true,
            hasWindowDecor = true
        )
        val liveController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val liveActivity = liveController.get()
        liveActivity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        PcModeActivationManager.applySystemWindowState(
            activity = liveActivity,
            pcModeEnabled = true,
            fullScreenTouchpadActive = false,
            capabilities = android16LargeScreenCaps
        )
        // Orientation must NOT be forced when canRequestOrientationLock is false
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, liveActivity.requestedOrientation)
        liveController.pause().stop().destroy()

        // NaN / Infinity cursor math must never crash or produce NaN coordinates
        val clampedNan = CursorEngineController.clampPosition(
            candidate = Offset(Float.NaN, Float.POSITIVE_INFINITY),
            widthPx = Float.NaN,
            heightPx = 0f
        )
        assertTrue(clampedNan.x.isFinite())
        assertTrue(clampedNan.y.isFinite())

        val nanDelta = CursorEngineController.computeAcceleratedDelta(
            rawDelta = Offset(Float.NaN, 12f),
            dtMs = 0L,
            sensitivity = Float.NaN,
            pointerSpeed = Float.POSITIVE_INFINITY
        )
        assertEquals(Offset.Zero, nanDelta)
    }

    // -------------------------------------------------------------------------
    // 8. Backgrounding and reopening Activity while PC Mode is active
    // -------------------------------------------------------------------------

    @Test(timeout = 20_000L)
    fun backgroundAndReopenActivity_whilePcModeActive_doesNotCrashAndRestoresWindowState() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        PcModeStore.setPcModeEnabledSeamlessly(activity, true, BrowserInputMode.PC_VIRTUAL_TOUCHPAD)

        PcModeActivationManager.applySystemWindowState(activity, pcModeEnabled = true)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)

        // Simulate user switching apps (background) and returning (foreground)
        controller.pause().stop()
        controller.start().resume()

        // Re-apply window state on resume while PC Mode is still enabled
        PcModeActivationManager.applySystemWindowState(activity, pcModeEnabled = true)
        assertTrue(PcModeStore.isPcModeEnabled(activity))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)

        // Simulate Configuration change (landscape -> portrait -> landscape) without recreating Activity
        val portraitConfig = Configuration(activity.resources.configuration).apply {
            orientation = Configuration.ORIENTATION_PORTRAIT
        }
        activity.onConfigurationChanged(portraitConfig)
        assertFalse(activity.isFinishing)
        assertFalse(activity.isDestroyed)

        controller.pause().stop().destroy()
    }

    // -------------------------------------------------------------------------
    // 9. Exception during PC Mode activation or runtime -> structured log + safe Mobile UI fallback
    // -------------------------------------------------------------------------

    @Test(timeout = 20_000L)
    fun fatalErrorDuringActivationAndRuntime_logsFullStackTraceAndFallsBackToMobileUi() {
        val manager = PcModeActivationManager()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        PcModeStore.setPcModeEnabledSeamlessly(activity, true)
        var fallbackMessage: String? = null
        var committedPcMode = true

        val failureResult = manager.executeTransition(
            context = activity,
            targetEnabled = true,
            currentPcModeActive = false,
            activeTabId = "tab_err",
            activeTabIsHomePage = false,
            tabCount = 2,
            currentDestination = AuraDestination.Browser,
            onPersistAndSyncEngine = { _, _ ->
                throw IllegalStateException("Simulated native GeckoSession attach failure")
            },
            onCommitUiState = { enabled, _ -> committedPcMode = enabled },
            onFallbackToMobileUi = { msg ->
                committedPcMode = false
                fallbackMessage = msg
            }
        )

        assertTrue(failureResult is PcModeTransitionResult.FallbackToMobile)
        assertFalse(committedPcMode)
        assertNotNull(fallbackMessage)
        assertFalse(PcModeStore.isPcModeEnabled(activity))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, activity.requestedOrientation)

        val loggedError = PcModeCrashLogger.getLastError()
        assertNotNull(loggedError)
        assertEquals(PcModeDiagnosticEvent.Level.ERROR, loggedError?.level)
        assertEquals("transition_failed_fallback", loggedError?.phase)
        assertEquals(IllegalStateException::class.java.name, loggedError?.exceptionClass)
        assertTrue(
            "Stack trace must include failure message and call frame",
            loggedError?.stackTrace?.contains("Simulated native GeckoSession attach failure") == true
        )

        // Also verify runtime failure fallback path (e.g. PcModeGeckoView creation exception)
        var runtimeFallbackMsg: String? = null
        PcModeStore.setPcModeEnabledSeamlessly(activity, true)
        manager.reportRuntimeFailureAndFallback(
            context = activity,
            phase = "geckoview_factory",
            throwable = RuntimeException("Simulated WebGL surface allocation failure"),
            tabCount = 2,
            onFallbackToMobileUi = { runtimeFallbackMsg = it }
        )
        assertNotNull(runtimeFallbackMsg)
        assertFalse(PcModeStore.isPcModeEnabled(activity))
        val runtimeLogged = PcModeCrashLogger.getLastError()
        assertEquals("geckoview_factory", runtimeLogged?.phase)
        assertTrue(runtimeLogged?.stackTrace?.contains("Simulated WebGL surface allocation failure") == true)

        controller.pause().stop().destroy()
    }
}
