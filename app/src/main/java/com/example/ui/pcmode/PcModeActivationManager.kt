package com.example.ui.pcmode

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.hardware.input.InputManager
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.FeatureFlags
import com.example.navigation.AuraDestination
import com.example.settings.BrowserInputMode
import com.example.settings.PcModeStore
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Snapshot of browser session state captured immediately before entering or exiting PC Mode
 * so tabs, active page, destination, and previous Activity window settings are always preserved
 * and can be restored cleanly if any activation step fails.
 */
data class PcModeBrowserSnapshot(
    val capturedAtMs: Long,
    val wasPcModeActive: Boolean,
    val previousInputMode: BrowserInputMode,
    val activeTabId: String?,
    val activeTabIsHomePage: Boolean,
    val tabCount: Int,
    val destination: AuraDestination,
    val previousRequestedOrientation: Int?
)

/**
 * Runtime device capability probe for PC Mode (including Android 16 / API 36 large-screen
 * orientation-resizability rules, multi-window detection, and hardware input availability).
 */
data class PcModeDeviceCapabilities(
    val apiLevel: Int,
    val smallestScreenWidthDp: Int,
    val isInMultiWindowMode: Boolean,
    val canRequestOrientationLock: Boolean,
    val hasInputManager: Boolean,
    val hasWindowDecor: Boolean
)

/**
 * Outcome returned by [PcModeActivationManager.executeTransition].
 */
sealed class PcModeTransitionResult {
    data class Success(
        val pcModeEnabled: Boolean,
        val resolvedInputMode: BrowserInputMode,
        val snapshot: PcModeBrowserSnapshot,
        val capabilities: PcModeDeviceCapabilities
    ) : PcModeTransitionResult()

    data class IgnoredDuplicate(
        val reason: String
    ) : PcModeTransitionResult()

    data class FallbackToMobile(
        val userMessage: String,
        val cause: Throwable
    ) : PcModeTransitionResult()
}

/**
 * Safe PC Mode Activation, Orientation Coordination & Recovery Manager for VEYRA Browser.
 *
 * Enforces the 8-step safe activation sequence:
 * 1. Validate Activity, Window, Context, and Browser state.
 * 2. Prevent duplicate / re-entrant initialization via an atomic transition lock & debounce.
 * 3. Probe device capabilities & Android 16 (`targetSdk = 36`) large-screen / multi-window rules.
 * 4. Snapshot and save browser state (active tab, destination, input mode, orientation).
 * 5. Initialize PC Mode state safely (non-blocking persistence + immediate resolved input mode).
 * 6. Activate fullscreen & orientation safely without conflicting with Full-Screen Touchpad.
 * 7. Hand off to Desktop Shell / Full-Screen Virtual Touchpad preserving active session & scroll.
 * 8. On any exception at any step, log the complete stack trace via [PcModeCrashLogger] and
 *    automatically fall back cleanly to normal mobile browser UI without crashing the app.
 */
class PcModeActivationManager(
    private val uptimeClockMs: () -> Long = { SystemClock.uptimeMillis() }
) {
    private val transitionInProgress = AtomicBoolean(false)

    @Volatile
    private var lastTransitionTimestampMs: Long = -10_000L

    @Volatile
    var lastSnapshot: PcModeBrowserSnapshot? = null
        private set

    /**
     * Tracks whether the Full-Screen Virtual Touchpad currently owns orientation freedom
     * (`SCREEN_ORIENTATION_FULL_SENSOR`) so `MainActivity.onResume()` NEVER clobbers it back
     * to landscape while the touchpad is open in portrait or landscape.
     */
    @Volatile
    var isFullScreenTouchpadOrientationOverrideActive: Boolean = false
        private set

    fun setFullScreenTouchpadOrientationOverride(active: Boolean) {
        isFullScreenTouchpadOrientationOverrideActive = active
    }

    /**
     * Executes a safe, idempotent, rollback-protected PC Mode activation or exit transition.
     */
    fun executeTransition(
        context: Context?,
        targetEnabled: Boolean,
        currentPcModeActive: Boolean,
        requestedInputMode: BrowserInputMode? = null,
        activeTabId: String?,
        activeTabIsHomePage: Boolean,
        tabCount: Int,
        currentDestination: AuraDestination,
        bypassDebounce: Boolean = false,
        onPersistAndSyncEngine: (enabled: Boolean, resolvedInputMode: BrowserInputMode) -> Unit,
        onApplyWindowState: (Activity, Boolean, PcModeDeviceCapabilities) -> Unit = { act, enabled, caps ->
            applySystemWindowState(
                activity = act,
                pcModeEnabled = enabled,
                fullScreenTouchpadActive = isFullScreenTouchpadOrientationOverrideActive,
                capabilities = caps
            )
        },
        onCommitUiState: (enabled: Boolean, resolvedInputMode: BrowserInputMode) -> Unit,
        onFallbackToMobileUi: (userMessage: String) -> Unit
    ): PcModeTransitionResult {
        // Step 0: Respect centralized v1.0.0 release feature flag (temporarily hidden PC Mode)
        if (targetEnabled && !FeatureFlags.isPcModeEnabled) {
            return PcModeTransitionResult.IgnoredDuplicate("PC Mode is temporarily disabled by feature flag")
        }

        // Step 1: Reject no-op transitions when mode & input mode already match
        if (targetEnabled == currentPcModeActive && requestedInputMode == null) {
            return PcModeTransitionResult.IgnoredDuplicate("PC Mode is already ${if (targetEnabled) "active" else "inactive"}")
        }

        // Step 2: Duplicate / re-entrant initialization guard
        val nowMs = uptimeClockMs()
        if (!bypassDebounce && (nowMs - lastTransitionTimestampMs) in 0L until RAPID_TOGGLE_DEBOUNCE_MS) {
            PcModeCrashLogger.logInfo(
                phase = "transition_debounced",
                message = "Ignored rapid duplicate PC Mode toggle (target=$targetEnabled, dt=${nowMs - lastTransitionTimestampMs}ms)"
            )
            return PcModeTransitionResult.IgnoredDuplicate("Rapid duplicate toggle debounced")
        }
        if (!transitionInProgress.compareAndSet(false, true)) {
            PcModeCrashLogger.logInfo(
                phase = "transition_reentrant",
                message = "Ignored overlapping PC Mode transition while another transition is running"
            )
            return PcModeTransitionResult.IgnoredDuplicate("Transition already in progress")
        }

        val activity = findValidHostActivity(context)
        val capabilities = inspectCapabilities(activity, context)
        val previousInputMode = runCatching {
            if (context != null) PcModeStore.getInputMode(context) else BrowserInputMode.TOUCH_MOBILE
        }.getOrDefault(BrowserInputMode.TOUCH_MOBILE)

        val logContext = PcModeLogContext.from(
            context = activity ?: context,
            isMultiWindow = capabilities.isInMultiWindowMode,
            activeTabCount = tabCount,
            inputMode = (requestedInputMode ?: previousInputMode).storageKey
        )

        // Step 3: Validate Activity / Context before activating PC Mode
        if (context == null || (targetEnabled && activity == null)) {
            val err = IllegalStateException(
                "Cannot activate PC Mode: host Activity or Context is unavailable, finishing, or destroyed"
            )
            PcModeCrashLogger.logError(
                phase = "validate_host",
                message = "PC Mode activation aborted because Activity/Context is invalid; falling back to mobile UI",
                throwable = err,
                logContext = logContext
            )
            transitionInProgress.set(false)
            runCatching { onFallbackToMobileUi("PC Mode unavailable right now. Returned to Mobile Mode.") }
            return PcModeTransitionResult.FallbackToMobile(
                userMessage = "PC Mode unavailable right now. Returned to Mobile Mode.",
                cause = err
            )
        }

        // Step 4: Save browser state snapshot before mutating anything
        val snapshot = PcModeBrowserSnapshot(
            capturedAtMs = nowMs,
            wasPcModeActive = currentPcModeActive,
            previousInputMode = previousInputMode,
            activeTabId = activeTabId,
            activeTabIsHomePage = activeTabIsHomePage,
            tabCount = tabCount,
            destination = currentDestination,
            previousRequestedOrientation = runCatching { activity?.requestedOrientation }.getOrNull()
        )
        lastSnapshot = snapshot

        return try {
            val resolvedInputMode = resolveTargetInputMode(
                context = context,
                targetEnabled = targetEnabled,
                requestedInputMode = requestedInputMode
            )

            PcModeCrashLogger.logInfo(
                phase = if (targetEnabled) "activate_start" else "exit_start",
                message = "Starting safe PC Mode transition (target=$targetEnabled, inputMode=${resolvedInputMode.storageKey}, canLockOrientation=${capabilities.canRequestOrientationLock})",
                logContext = logContext
            )

            if (!targetEnabled) {
                isFullScreenTouchpadOrientationOverrideActive = false
            }

            // Step 5: Persist & synchronize browser engine safely
            onPersistAndSyncEngine(targetEnabled, resolvedInputMode)

            // Step 6: Commit Compose UI state (switches Desktop Shell <-> Mobile Shell)
            onCommitUiState(targetEnabled, resolvedInputMode)

            // Step 7: Apply fullscreen & orientation safely (post-commit, lifecycle-checked)
            if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                onApplyWindowState(activity, targetEnabled, capabilities)
            }

            lastTransitionTimestampMs = uptimeClockMs()
            PcModeCrashLogger.logInfo(
                phase = if (targetEnabled) "activate_complete" else "exit_complete",
                message = "PC Mode transition completed cleanly (enabled=$targetEnabled)",
                logContext = logContext
            )
            PcModeTransitionResult.Success(
                pcModeEnabled = targetEnabled,
                resolvedInputMode = resolvedInputMode,
                snapshot = snapshot,
                capabilities = capabilities
            )
        } catch (t: Throwable) {
            // Step 8: Guaranteed graceful fallback to normal mobile browser UI + complete stack trace
            PcModeCrashLogger.logError(
                phase = "transition_failed_fallback",
                message = "PC Mode transition failed (target=$targetEnabled); rolling back safely to Mobile Mode",
                throwable = t,
                logContext = logContext
            )
            isFullScreenTouchpadOrientationOverrideActive = false
            runCatching {
                PcModeStore.setPcModeEnabledSeamlessly(context, false)
            }.onFailure { rollbackErr ->
                PcModeCrashLogger.logError(
                    phase = "fallback_store_rollback",
                    message = "Failed resetting PcModeStore during fallback",
                    throwable = rollbackErr,
                    logContext = logContext
                )
            }
            if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                applySystemWindowState(
                    activity = activity,
                    pcModeEnabled = false,
                    fullScreenTouchpadActive = false,
                    capabilities = capabilities
                )
            }
            val fallbackMsg = "PC Mode encountered an error and returned safely to Mobile Mode."
            runCatching { onFallbackToMobileUi(fallbackMsg) }.onFailure { uiErr ->
                PcModeCrashLogger.logError(
                    phase = "fallback_ui_callback",
                    message = "Fallback UI callback threw an exception",
                    throwable = uiErr,
                    logContext = logContext
                )
            }
            PcModeTransitionResult.FallbackToMobile(
                userMessage = fallbackMsg,
                cause = t
            )
        } finally {
            transitionInProgress.set(false)
        }
    }

    /**
     * Safely triggers an emergency fallback from inside a running PC Mode composable or surface
     * (e.g. if `PcModeGeckoView` creation or window controller throws unexpectedly).
     */
    fun reportRuntimeFailureAndFallback(
        context: Context?,
        phase: String,
        throwable: Throwable,
        tabCount: Int = 0,
        onFallbackToMobileUi: (String) -> Unit
    ) {
        val activity = findValidHostActivity(context)
        val caps = inspectCapabilities(activity, context)
        val logContext = PcModeLogContext.from(
            context = activity ?: context,
            isMultiWindow = caps.isInMultiWindowMode,
            activeTabCount = tabCount,
            inputMode = "fallback"
        )
        PcModeCrashLogger.logError(
            phase = phase,
            message = "Runtime PC Mode failure detected; recovering cleanly to Mobile Mode",
            throwable = throwable,
            logContext = logContext
        )
        isFullScreenTouchpadOrientationOverrideActive = false
        if (context != null) {
            runCatching { PcModeStore.setPcModeEnabledSeamlessly(context, false) }
        }
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            applySystemWindowState(
                activity = activity,
                pcModeEnabled = false,
                fullScreenTouchpadActive = false,
                capabilities = caps
            )
        }
        runCatching {
            onFallbackToMobileUi("PC Mode recovered safely to Mobile Mode.")
        }
    }

    companion object {
        const val RAPID_TOGGLE_DEBOUNCE_MS = 180L
        private const val ANDROID_16_API_LEVEL = 36
        private const val LARGE_SCREEN_MIN_SW_DP = 600

        /**
         * Safely unwraps any [ContextWrapper] chain (Compose theme wrappers, hilt/view wrappers)
         * and returns the host [Activity] only when it is alive (`!isFinishing && !isDestroyed`).
         */
        fun findValidHostActivity(context: Context?): Activity? {
            var current = context
            var depth = 0
            while (current is ContextWrapper && depth < 16) {
                if (current is Activity) {
                    return current.takeIf { !it.isFinishing && !it.isDestroyed }
                }
                current = current.baseContext
                depth++
            }
            return (current as? Activity)?.takeIf { !it.isFinishing && !it.isDestroyed }
        }

        /**
         * Probes device & Android 16 (`targetSdk = 36`) capabilities safely without throwing.
         *
         * On Android 16 (API 36+), displays with `smallestScreenWidthDp >= 600` (tablets, unfolded
         * foldables, desktop windowing) ignore `setRequestedOrientation()` locks, and multi-window
         * mode ignores orientation locks across all API levels.
         */
        fun inspectCapabilities(activity: Activity?, context: Context?): PcModeDeviceCapabilities {
            val resConfig = (activity ?: context)?.resources?.configuration
            val swDp = resConfig?.smallestScreenWidthDp ?: 0
            val isMultiWindow = if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { activity.isInMultiWindowMode }.getOrDefault(false)
            } else {
                false
            }
            val apiLevel = Build.VERSION.SDK_INT
            val ignoredByAndroid16LargeScreen =
                apiLevel >= ANDROID_16_API_LEVEL && swDp >= LARGE_SCREEN_MIN_SW_DP
            val canLockOrientation = activity != null &&
                !activity.isFinishing &&
                !activity.isDestroyed &&
                !isMultiWindow &&
                !ignoredByAndroid16LargeScreen
            val hasInputManager = runCatching {
                (activity ?: context)?.applicationContext
                    ?.getSystemService(Context.INPUT_SERVICE) is InputManager
            }.getOrDefault(false)
            val hasDecor = runCatching { activity?.window?.decorView != null }.getOrDefault(false)
            return PcModeDeviceCapabilities(
                apiLevel = apiLevel,
                smallestScreenWidthDp = swDp,
                isInMultiWindowMode = isMultiWindow,
                canRequestOrientationLock = canLockOrientation,
                hasInputManager = hasInputManager,
                hasWindowDecor = hasDecor
            )
        }

        fun resolveTargetInputMode(
            context: Context,
            targetEnabled: Boolean,
            requestedInputMode: BrowserInputMode?
        ): BrowserInputMode {
            if (!targetEnabled) return BrowserInputMode.TOUCH_MOBILE
            if (requestedInputMode != null && requestedInputMode.requiresPcMode) {
                return requestedInputMode
            }
            val restored = runCatching { PcModeStore.getLastPcInputMode(context) }
                .getOrDefault(BrowserInputMode.PC_TOUCHSCREEN)
            return if (restored.requiresPcMode) restored else BrowserInputMode.PC_TOUCHSCREEN
        }

        /**
         * Safely configures Activity orientation and immersive system bars for PC Mode, Normal Mode,
         * and Full-Screen Virtual Touchpad without crashing on Android 16, multi-window, or
         * detached decor views.
         */
        fun applySystemWindowState(
            activity: Activity?,
            pcModeEnabled: Boolean,
            fullScreenTouchpadActive: Boolean = false,
            capabilities: PcModeDeviceCapabilities = inspectCapabilities(activity, activity)
        ) {
            if (activity == null || activity.isFinishing || activity.isDestroyed) return

            val logContext = PcModeLogContext.from(
                context = activity,
                isMultiWindow = capabilities.isInMultiWindowMode,
                inputMode = if (fullScreenTouchpadActive) "fullscreen_touchpad" else if (pcModeEnabled) "pc" else "mobile"
            )

            // 1. Orientation management (respects Full-Screen Touchpad portrait+landscape freedom
            //    and Android 16 sw>=600dp / multi-window resizability rules).
            if (capabilities.canRequestOrientationLock) {
                val targetOrientation = when {
                    fullScreenTouchpadActive -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                    pcModeEnabled -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                try {
                    if (activity.requestedOrientation != targetOrientation) {
                        activity.requestedOrientation = targetOrientation
                    }
                } catch (t: Throwable) {
                    PcModeCrashLogger.logWarning(
                        phase = "window_orientation",
                        message = "Unable to update requestedOrientation=$targetOrientation; continuing with current orientation",
                        throwable = t,
                        logContext = logContext
                    )
                }
            }

            // 2. Immersive system bars configuration (lifecycle & window-safe).
            val win: Window = activity.window ?: return
            val decor: View = runCatching { win.decorView }.getOrNull() ?: return
            try {
                val controller = WindowCompat.getInsetsController(win, decor)
                if (pcModeEnabled || fullScreenTouchpadActive) {
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            } catch (t: Throwable) {
                PcModeCrashLogger.logWarning(
                    phase = "window_system_bars",
                    message = "Unable to update system bars visibility for pcMode=$pcModeEnabled",
                    throwable = t,
                    logContext = logContext
                )
            }
        }
    }
}
