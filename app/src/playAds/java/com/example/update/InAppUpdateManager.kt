package com.example.update

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.example.BuildConfig
import com.example.R
import com.example.search.SearchManager
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallException
import com.google.android.play.core.install.InstallState
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.ActivityResult as PlayActivityResult
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.ktx.bytesDownloaded
import com.google.android.play.core.ktx.clientVersionStalenessDays
import com.google.android.play.core.ktx.installStatus
import com.google.android.play.core.ktx.isFlexibleUpdateAllowed
import com.google.android.play.core.ktx.isImmediateUpdateAllowed
import com.google.android.play.core.ktx.totalBytesToDownload
import com.google.android.play.core.ktx.updatePriority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reusable Google Play In-App Updates manager for Google Play build variants (`debug` / `release`).
 *
 * Uses the official Play Core `app-update:2.1.0` & `app-update-ktx:2.1.0` APIs exclusively —
 * no custom APK downloaders or sideloaded installers are used.
 *
 * Lifecycle safety:
 * - Retains only `applicationContext`, never a strong `Activity` reference.
 * - Uses Jetpack `ActivityResultLauncher<IntentSenderRequest>` attached from `MainActivity`.
 * - Registers [InstallStateUpdatedListener] while an Activity is active or a flexible update is
 *   downloading, and unregisters cleanly when no longer needed.
 * - Never crashes or blocks browsing when offline, when Play Store is unavailable, or when
 *   testing sideloaded builds outside Google Play testing tracks.
 */
class InAppUpdateManager(
    context: Context,
    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(context.applicationContext),
    private val cooldownStore: InAppUpdateCooldownStore = SharedPreferencesInAppUpdateStore(context.applicationContext),
    private val networkCheck: () -> Boolean = { SearchManager.isNetworkAvailable(context.applicationContext) },
    private val playStoreInstalledCheck: () -> Boolean = { isPlayStoreAvailable(context.applicationContext) },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private val appContext: Context = context.applicationContext

    private val _uiState = MutableStateFlow<InAppUpdateUiState>(InAppUpdateUiState.Idle)
    val uiState: StateFlow<InAppUpdateUiState> = _uiState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val isChecking = AtomicBoolean(false)
    private var listenerRegistered = false
    private var updateLauncher: ActivityResultLauncher<IntentSenderRequest>? = null

    private var activeFlowType: InAppUpdateFlowType? = null
    private var activeAvailableVersionCode: Int? = null
    private var lastLaunchAttemptElapsedMs: Long = 0L

    private val installStateListener = InstallStateUpdatedListener { state ->
        handleInstallState(state)
    }

    /**
     * Binds the Activity's pre-registered `StartIntentSenderForResult` launcher and attaches
     * the flexible-update state listener safely.
     */
    fun attachLauncher(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        updateLauncher = launcher
        registerListenerIfNeeded()
    }

    /**
     * Detaches the Activity launcher reference to prevent memory leaks. When
     * [unregisterListener] is true (e.g., Activity finishing permanently), also unregisters the
     * Play Core install-state listener.
     */
    fun detachLauncher(
        launcher: ActivityResultLauncher<IntentSenderRequest>?,
        unregisterListener: Boolean
    ) {
        if (launcher == null || updateLauncher === launcher) {
            updateLauncher = null
        }
        if (unregisterListener && !isFlexibleDownloadActive()) {
            unregisterListenerIfNeeded()
        }
    }

    /**
     * Checks Google Play for an available update and launches either the Flexible or Immediate
     * Play UI based on [InAppUpdatePolicy].
     *
     * Safe to invoke on cold launch and on `onResume()`. Duplicate checks and repeated prompts
     * are suppressed automatically while interrupted Immediate updates and downloaded Flexible
     * updates are always surfaced properly.
     */
    fun checkForUpdates(
        activity: Activity,
        isColdLaunch: Boolean,
        isUserInitiated: Boolean = false
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (activity is LifecycleOwner && !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            return
        }

        registerListenerIfNeeded()

        val nowMs = clockMs()
        val hasPendingOrActiveUpdate = activeFlowType == InAppUpdateFlowType.IMMEDIATE ||
            _uiState.value is InAppUpdateUiState.Downloading ||
            _uiState.value is InAppUpdateUiState.Downloaded ||
            _uiState.value is InAppUpdateUiState.Installing ||
            _uiState.value is InAppUpdateUiState.ImmediateUpdateInProgress

        if (!isUserInitiated && !InAppUpdatePolicy.shouldRunAutomaticCheck(
                isColdLaunch = isColdLaunch,
                hasPendingOrActiveUpdate = hasPendingOrActiveUpdate,
                lastCheckAtMs = cooldownStore.lastCheckAtMs,
                nowMs = nowMs
            )
        ) {
            return
        }

        if (!playStoreInstalledCheck()) {
            Log.i(TAG, "stage=check_skipped reason=play_store_unavailable pkg=${appContext.packageName}")
            if (_uiState.value !is InAppUpdateUiState.Downloaded) {
                _uiState.value = InAppUpdateUiState.Unavailable("Google Play Store is not available.")
            }
            return
        }

        if (!networkCheck()) {
            Log.i(TAG, "stage=check_skipped reason=offline")
            if (_uiState.value !is InAppUpdateUiState.Downloaded &&
                _uiState.value !is InAppUpdateUiState.Downloading
            ) {
                _uiState.value = InAppUpdateUiState.Unavailable("No internet connection.")
            }
            return
        }

        if (!isChecking.compareAndSet(false, true)) {
            return
        }

        if (_uiState.value is InAppUpdateUiState.Idle ||
            _uiState.value is InAppUpdateUiState.UpToDate ||
            _uiState.value is InAppUpdateUiState.Unavailable ||
            _uiState.value is InAppUpdateUiState.Failed
        ) {
            _uiState.value = InAppUpdateUiState.Checking
        }

        cooldownStore.lastCheckAtMs = nowMs

        runCatching {
            appUpdateManager.appUpdateInfo
                .addOnSuccessListener { appUpdateInfo ->
                    isChecking.set(false)
                    handleAppUpdateInfo(
                        activity = activity,
                        info = appUpdateInfo,
                        respectCooldowns = !isUserInitiated
                    )
                }
                .addOnFailureListener { error ->
                    isChecking.set(false)
                    handleCheckFailure(error)
                }
        }.onFailure { error ->
            isChecking.set(false)
            handleCheckFailure(error)
        }
    }

    /**
     * Handles the ActivityResult returned by Google Play's update flow sheet / full-screen UI.
     */
    fun onUpdateFlowResult(resultCode: Int) {
        val flowType = activeFlowType
        val versionCode = activeAvailableVersionCode ?: SharedPreferencesInAppUpdateStore.NO_VERSION
        lastLaunchAttemptElapsedMs = 0L

        when (resultCode) {
            Activity.RESULT_OK -> {
                Log.i(TAG, "stage=flow_result flow=$flowType result=OK ver=$versionCode")
                if (flowType == InAppUpdateFlowType.FLEXIBLE) {
                    registerListenerIfNeeded()
                }
            }

            Activity.RESULT_CANCELED -> {
                Log.i(TAG, "stage=flow_result flow=$flowType result=CANCELED ver=$versionCode")
                activeFlowType = null
                val nowMs = clockMs()
                if (versionCode > 0) {
                    when (flowType) {
                        InAppUpdateFlowType.IMMEDIATE -> {
                            cooldownStore.lastCancelledImmediateVersion = versionCode
                            cooldownStore.lastCancelledImmediateAtMs = nowMs
                        }
                        InAppUpdateFlowType.FLEXIBLE, null -> {
                            cooldownStore.lastDismissedFlexibleVersion = versionCode
                            cooldownStore.lastDismissedFlexibleAtMs = nowMs
                        }
                    }
                }
                if (_uiState.value !is InAppUpdateUiState.Downloading &&
                    _uiState.value !is InAppUpdateUiState.Downloaded
                ) {
                    _uiState.value = InAppUpdateUiState.Failed(
                        message = "Update cancelled.",
                        isUserCancelled = true
                    )
                }
            }

            PlayActivityResult.RESULT_IN_APP_UPDATE_FAILED -> {
                Log.w(TAG, "stage=flow_result flow=$flowType result=FAILED ver=$versionCode")
                activeFlowType = null
                val message = appContext.getString(R.string.in_app_update_failed)
                _uiState.value = InAppUpdateUiState.Failed(message = message, isUserCancelled = false)
                _statusMessage.value = message
            }

            else -> {
                Log.w(TAG, "stage=flow_result flow=$flowType result=UNKNOWN($resultCode) ver=$versionCode")
                activeFlowType = null
            }
        }
    }

    /**
     * Completes a downloaded flexible update by asking Google Play to restart and install.
     */
    fun completeUpdate() {
        val versionCode = activeAvailableVersionCode
        _uiState.value = InAppUpdateUiState.Installing
        Log.i(TAG, "stage=complete_update_start ver=${versionCode ?: "unknown"}")
        runCatching {
            appUpdateManager.completeUpdate()
                .addOnSuccessListener {
                    Log.i(TAG, "stage=complete_update_dispatched ver=${versionCode ?: "unknown"}")
                }
                .addOnFailureListener { error ->
                    handleCompleteUpdateFailure(error, versionCode)
                }
        }.onFailure { error ->
            handleCompleteUpdateFailure(error, versionCode)
        }
    }

    /**
     * Dismisses the "VEYRA update is ready" dialog when the user chooses "Later" and records a
     * cooldown for this version so the dialog does not reappear repeatedly.
     */
    fun dismissReadyDialog() {
        val versionCode = (uiState.value as? InAppUpdateUiState.Downloaded)?.availableVersionCode
            ?: activeAvailableVersionCode
            ?: SharedPreferencesInAppUpdateStore.NO_VERSION
        if (versionCode > 0) {
            cooldownStore.lastDismissedFlexibleVersion = versionCode
            cooldownStore.lastDismissedFlexibleAtMs = clockMs()
        }
        Log.i(TAG, "stage=ready_dialog_later ver=$versionCode")
        _uiState.value = InAppUpdateUiState.Idle
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }

    private fun handleAppUpdateInfo(
        activity: Activity,
        info: AppUpdateInfo,
        respectCooldowns: Boolean
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val availableVersionCode = info.availableVersionCode()
        if (availableVersionCode > 0) {
            activeAvailableVersionCode = availableVersionCode
        }

        // If a flexible update finished downloading in the background, surface the ready dialog
        // (respecting the "Later" cooldown for the same version).
        if (info.installStatus == InstallStatus.DOWNLOADED) {
            activeFlowType = InAppUpdateFlowType.FLEXIBLE
            if (!respectCooldowns || InAppUpdatePolicy.shouldShowDownloadedDialog(
                    availableVersionCode = availableVersionCode.takeIf { it > 0 },
                    nowMs = clockMs(),
                    store = cooldownStore
                )
            ) {
                _uiState.value = InAppUpdateUiState.Downloaded(
                    availableVersionCode = availableVersionCode.takeIf { it > 0 }
                )
            }
            return
        }

        if (info.installStatus == InstallStatus.DOWNLOADING || info.installStatus == InstallStatus.PENDING) {
            activeFlowType = InAppUpdateFlowType.FLEXIBLE
            val bytesDownloaded = info.bytesDownloaded
            val totalBytes = info.totalBytesToDownload
            _uiState.value = InAppUpdateUiState.Downloading(
                bytesDownloaded = bytesDownloaded,
                totalBytesToDownload = totalBytes,
                progressPercent = InAppUpdatePolicy.computeProgressPercent(bytesDownloaded, totalBytes),
                availableVersionCode = availableVersionCode.takeIf { it > 0 }
            )
            return
        }

        if (info.installStatus == InstallStatus.INSTALLING) {
            _uiState.value = InAppUpdateUiState.Installing
            return
        }

        val availability = info.updateAvailability()
        val snapshot = UpdateAvailabilitySnapshot(
            updateAvailable = availability == UpdateAvailability.UPDATE_AVAILABLE,
            immediateInProgress = availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS,
            availableVersionCode = availableVersionCode,
            updatePriority = info.updatePriority,
            clientVersionStalenessDays = info.clientVersionStalenessDays,
            isImmediateAllowed = info.isImmediateUpdateAllowed,
            isFlexibleAllowed = info.isFlexibleUpdateAllowed
        )

        val decision = InAppUpdatePolicy.decide(
            snapshot = snapshot,
            nowMs = clockMs(),
            store = cooldownStore,
            respectCooldowns = respectCooldowns
        )

        Log.i(
            TAG,
            "stage=update_info pkg=${appContext.packageName} cur=${BuildConfig.VERSION_CODE} " +
                "avail=${snapshot.availableVersionCode} availability=$availability " +
                "priority=${snapshot.updatePriority} staleDays=${snapshot.clientVersionStalenessDays ?: "none"} " +
                "immAllowed=${snapshot.isImmediateAllowed} flexAllowed=${snapshot.isFlexibleAllowed} " +
                "decision=$decision"
        )

        when (decision) {
            UpdateDecision.RESUME_IMMEDIATE -> {
                startPlayUpdateFlow(activity, info, InAppUpdateFlowType.IMMEDIATE)
            }
            UpdateDecision.START_IMMEDIATE -> {
                startPlayUpdateFlow(activity, info, InAppUpdateFlowType.IMMEDIATE)
            }
            UpdateDecision.START_FLEXIBLE -> {
                startPlayUpdateFlow(activity, info, InAppUpdateFlowType.FLEXIBLE)
            }
            UpdateDecision.NONE -> {
                activeFlowType = null
                if (_uiState.value is InAppUpdateUiState.Checking) {
                    _uiState.value = if (snapshot.updateAvailable) {
                        InAppUpdateUiState.Idle
                    } else {
                        InAppUpdateUiState.UpToDate
                    }
                }
            }
        }
    }

    private fun startPlayUpdateFlow(
        activity: Activity,
        info: AppUpdateInfo,
        flowType: InAppUpdateFlowType
    ) {
        val launcher = updateLauncher
        if (launcher == null || activity.isFinishing || activity.isDestroyed) {
            Log.w(TAG, "stage=launch_skipped reason=launcher_unavailable flow=$flowType")
            return
        }
        if (activity is LifecycleOwner && !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            Log.w(TAG, "stage=launch_skipped reason=activity_not_started flow=$flowType")
            return
        }

        val nowElapsed = elapsedRealtimeMs()
        if (lastLaunchAttemptElapsedMs > 0L && (nowElapsed - lastLaunchAttemptElapsedMs) < LAUNCH_DEBOUNCE_MS) {
            Log.d(TAG, "stage=launch_debounced flow=$flowType")
            return
        }

        val playUpdateType = when (flowType) {
            InAppUpdateFlowType.IMMEDIATE -> AppUpdateType.IMMEDIATE
            InAppUpdateFlowType.FLEXIBLE -> AppUpdateType.FLEXIBLE
        }

        activeFlowType = flowType
        activeAvailableVersionCode = info.availableVersionCode().takeIf { it > 0 }
        lastLaunchAttemptElapsedMs = nowElapsed

        if (flowType == InAppUpdateFlowType.IMMEDIATE) {
            _uiState.value = InAppUpdateUiState.ImmediateUpdateInProgress(activeAvailableVersionCode)
        } else {
            registerListenerIfNeeded()
        }

        val started = runCatching {
            appUpdateManager.startUpdateFlowForResult(
                info,
                launcher,
                AppUpdateOptions.newBuilder(playUpdateType).build()
            )
        }.getOrElse { error ->
            lastLaunchAttemptElapsedMs = 0L
            activeFlowType = null
            Log.w(TAG, "stage=launch_exception flow=$flowType class=${error.javaClass.simpleName} msg=${error.message}")
            _uiState.value = InAppUpdateUiState.Failed(
                message = appContext.getString(R.string.in_app_update_failed),
                isUserCancelled = false
            )
            false
        }

        if (!started) {
            lastLaunchAttemptElapsedMs = 0L
            activeFlowType = null
            Log.w(TAG, "stage=launch_not_started flow=$flowType")
        } else {
            Log.i(TAG, "stage=launch_started flow=$flowType ver=${activeAvailableVersionCode ?: "unknown"}")
        }
    }

    private fun handleInstallState(state: InstallState) {
        val status = state.installStatus
        when (status) {
            InstallStatus.PENDING -> {
                activeFlowType = InAppUpdateFlowType.FLEXIBLE
                _uiState.value = InAppUpdateUiState.Downloading(
                    bytesDownloaded = 0L,
                    totalBytesToDownload = state.totalBytesToDownload,
                    progressPercent = 0,
                    availableVersionCode = activeAvailableVersionCode
                )
            }

            InstallStatus.DOWNLOADING -> {
                activeFlowType = InAppUpdateFlowType.FLEXIBLE
                val downloaded = state.bytesDownloaded
                val total = state.totalBytesToDownload
                _uiState.value = InAppUpdateUiState.Downloading(
                    bytesDownloaded = downloaded,
                    totalBytesToDownload = total,
                    progressPercent = InAppUpdatePolicy.computeProgressPercent(downloaded, total),
                    availableVersionCode = activeAvailableVersionCode
                )
            }

            InstallStatus.DOWNLOADED -> {
                Log.i(TAG, "stage=install_status status=DOWNLOADED ver=${activeAvailableVersionCode ?: "unknown"}")
                activeFlowType = InAppUpdateFlowType.FLEXIBLE
                _uiState.value = InAppUpdateUiState.Downloaded(
                    availableVersionCode = activeAvailableVersionCode
                )
            }

            InstallStatus.INSTALLING -> {
                Log.i(TAG, "stage=install_status status=INSTALLING")
                _uiState.value = InAppUpdateUiState.Installing
            }

            InstallStatus.INSTALLED -> {
                Log.i(TAG, "stage=install_status status=INSTALLED")
                activeFlowType = null
                _uiState.value = InAppUpdateUiState.UpToDate
                unregisterListenerIfNeeded()
            }

            InstallStatus.FAILED -> {
                val errorCode = state.installErrorCode()
                Log.w(TAG, "stage=install_status status=FAILED code=$errorCode")
                activeFlowType = null
                val message = appContext.getString(R.string.in_app_update_failed)
                _uiState.value = InAppUpdateUiState.Failed(message = message, isUserCancelled = false)
                _statusMessage.value = message
                unregisterListenerIfNeeded()
            }

            InstallStatus.CANCELED -> {
                Log.i(TAG, "stage=install_status status=CANCELED")
                activeFlowType = null
                val versionCode = activeAvailableVersionCode ?: SharedPreferencesInAppUpdateStore.NO_VERSION
                if (versionCode > 0) {
                    cooldownStore.lastDismissedFlexibleVersion = versionCode
                    cooldownStore.lastDismissedFlexibleAtMs = clockMs()
                }
                _uiState.value = InAppUpdateUiState.Failed(
                    message = "Update cancelled.",
                    isUserCancelled = true
                )
                unregisterListenerIfNeeded()
            }

            else -> Unit
        }
    }

    private fun handleCheckFailure(error: Throwable) {
        val errorCode = (error as? InstallException)?.errorCode
        Log.w(
            TAG,
            "stage=check_failed class=${error.javaClass.simpleName} " +
                "installErrorCode=${errorCode ?: "none"} msg=${error.message}"
        )
        if (_uiState.value !is InAppUpdateUiState.Downloaded &&
            _uiState.value !is InAppUpdateUiState.Downloading
        ) {
            _uiState.value = InAppUpdateUiState.Unavailable(
                reason = error.message?.takeIf { it.isNotBlank() } ?: "Google Play updates unavailable."
            )
        }
    }

    private fun handleCompleteUpdateFailure(error: Throwable, versionCode: Int?) {
        val errorCode = (error as? InstallException)?.errorCode
        Log.e(
            TAG,
            "stage=complete_update_failed class=${error.javaClass.simpleName} " +
                "installErrorCode=${errorCode ?: "none"} msg=${error.message}"
        )
        _uiState.value = InAppUpdateUiState.Downloaded(availableVersionCode = versionCode)
        _statusMessage.value = appContext.getString(R.string.in_app_update_install_failed)
    }

    private fun registerListenerIfNeeded() {
        if (listenerRegistered) return
        runCatching {
            appUpdateManager.registerListener(installStateListener)
            listenerRegistered = true
        }.onFailure { error ->
            Log.w(TAG, "stage=register_listener_failed class=${error.javaClass.simpleName}")
        }
    }

    private fun unregisterListenerIfNeeded() {
        if (!listenerRegistered) return
        runCatching {
            appUpdateManager.unregisterListener(installStateListener)
        }.onFailure { error ->
            Log.w(TAG, "stage=unregister_listener_failed class=${error.javaClass.simpleName}")
        }
        listenerRegistered = false
    }

    private fun isFlexibleDownloadActive(): Boolean =
        _uiState.value is InAppUpdateUiState.Downloading ||
            _uiState.value is InAppUpdateUiState.Downloaded ||
            _uiState.value is InAppUpdateUiState.Installing

    companion object {
        private const val TAG = "VeyraInAppUpdate"
        private const val PLAY_STORE_PACKAGE = "com.android.vending"
        private const val LAUNCH_DEBOUNCE_MS = 3_000L

        internal fun isPlayStoreAvailable(context: Context): Boolean {
            return runCatching {
                val pm = context.packageManager
                val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(
                        PLAY_STORE_PACKAGE,
                        android.content.pm.PackageManager.ApplicationInfoFlags.of(0L)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(PLAY_STORE_PACKAGE, 0)
                }
                appInfo.enabled
            }.getOrDefault(false)
        }
    }
}
