package com.example.updates

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.IntentSender
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.example.R
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallState
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.ActivityResult
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference

/**
 * Production Google Play In-App Updates controller backed by the official
 * com.google.android.play:app-update-ktx library.
 *
 * Uses only Google Play's official UI — never downloads APKs or redirects
 * to external sites/stores.
 */
class PlayInAppUpdateController(
    context: Context,
    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(context.applicationContext),
    private val cooldownStore: InAppUpdateCooldownStore = InAppUpdateCooldownStore.create(context.applicationContext),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) : InAppUpdateController {

    private val _uiState = MutableStateFlow(InAppUpdateUiState())
    override val uiState: StateFlow<InAppUpdateUiState> = _uiState.asStateFlow()

    private var launcherRef: WeakReference<ActivityResultLauncher<IntentSenderRequest>>? = null
    private var isListenerRegistered = false
    private var isDestroyed = false
    private var lastAttemptedMode: InAppUpdateMode = InAppUpdateMode.NONE
    private var lastAttemptedVersionCode: Int = -1

    private val installStateListener = InstallStateUpdatedListener { state: InstallState ->
        handleInstallState(state)
    }

    init {
        registerListenerIfNeeded()
    }

    override fun bindActivityResultLauncher(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        launcherRef = WeakReference(launcher)
    }

    override fun checkForUpdate(activity: Activity, isResume: Boolean) {
        if (isDestroyed || activity.isFinishing || activity.isDestroyed) return

        val current = _uiState.value
        if (current.isChecking || current.isFlowInFlight) return

        val now = clockMs()
        val hasPendingOrDownloaded = current.isDownloadedReadyToInstall ||
            current.isDownloading ||
            current.isInstalling ||
            current.activeMode == InAppUpdateMode.IMMEDIATE

        if (!cooldownStore.shouldCheckNow(
                isResume = isResume,
                nowMs = now,
                hasPendingOrDownloadedState = hasPendingOrDownloaded
            )
        ) {
            return
        }

        registerListenerIfNeeded()
        _uiState.update { it.copy(isChecking = true) }

        try {
            appUpdateManager.appUpdateInfo
                .addOnSuccessListener(activity) { appUpdateInfo ->
                    if (isDestroyed || activity.isFinishing || activity.isDestroyed) return@addOnSuccessListener
                    cooldownStore.recordCheckAttempt(clockMs())
                    handleAppUpdateInfo(activity, appUpdateInfo)
                }
                .addOnFailureListener(activity) { error ->
                    if (isDestroyed) return@addOnFailureListener
                    cooldownStore.recordCheckAttempt(clockMs())
                    // Fail silently on unavailable Play Store, sideloaded builds, or offline state.
                    Log.d(TAG, "Play In-App Update check unavailable: ${error.javaClass.simpleName}")
                    _uiState.update { it.copy(isChecking = false) }
                }
        } catch (t: Exception) {
            Log.d(TAG, "Play In-App Update check threw: ${t.javaClass.simpleName}")
            _uiState.update { it.copy(isChecking = false) }
        }
    }

    private fun handleAppUpdateInfo(activity: Activity, info: AppUpdateInfo) {
        val snapshot = info.toSnapshot()
        val now = clockMs()
        val decision = InAppUpdatePolicy.selectDecision(
            snapshot = snapshot,
            cooldownStore = cooldownStore,
            nowMs = now
        )

        if (snapshot.isDownloaded) {
            _uiState.update { current ->
                InAppUpdateStateReducer.onDownloaded(
                    current = current.copy(availableVersionCode = snapshot.availableVersionCode),
                    showDialog = decision is InAppUpdateDecision.PromptDownloadedReady
                )
            }
            return
        }

        when (decision) {
            is InAppUpdateDecision.PromptDownloadedReady -> {
                _uiState.update { current ->
                    InAppUpdateStateReducer.onDownloaded(
                        current = current.copy(availableVersionCode = snapshot.availableVersionCode),
                        showDialog = true
                    )
                }
            }

            is InAppUpdateDecision.Start -> {
                val playType = when (decision.mode) {
                    InAppUpdateMode.IMMEDIATE -> AppUpdateType.IMMEDIATE
                    InAppUpdateMode.FLEXIBLE -> AppUpdateType.FLEXIBLE
                    InAppUpdateMode.NONE -> return
                }
                launchOfficialUpdateFlow(
                    activity = activity,
                    info = info,
                    mode = decision.mode,
                    playUpdateType = playType,
                    availableVersionCode = snapshot.availableVersionCode,
                    isResumeInProgress = decision.isResumeInProgress
                )
            }

            InAppUpdateDecision.None -> {
                _uiState.update { current ->
                    current.copy(
                        isChecking = false,
                        availableVersionCode = snapshot.availableVersionCode.takeIf { it > 0 }
                    )
                }
            }
        }
    }

    private fun launchOfficialUpdateFlow(
        activity: Activity,
        info: AppUpdateInfo,
        mode: InAppUpdateMode,
        playUpdateType: Int,
        availableVersionCode: Int,
        isResumeInProgress: Boolean
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            _uiState.update { it.copy(isChecking = false) }
            return
        }

        val launcher = launcherRef?.get()
        if (launcher == null) {
            _uiState.update { it.copy(isChecking = false) }
            return
        }

        lastAttemptedMode = mode
        lastAttemptedVersionCode = availableVersionCode

        _uiState.update { current ->
            current.copy(
                isChecking = false,
                isFlowInFlight = true,
                activeMode = mode,
                availableVersionCode = availableVersionCode,
                errorMessageRes = null,
                transientErrorText = null
            )
        }

        try {
            val options = AppUpdateOptions.newBuilder(playUpdateType).build()
            val started = appUpdateManager.startUpdateFlowForResult(info, launcher, options)
            if (!started) {
                Log.d(TAG, "Play In-App Update flow could not be started (mode=$mode, resume=$isResumeInProgress)")
                _uiState.update { current ->
                    current.copy(isFlowInFlight = false, activeMode = InAppUpdateMode.NONE)
                }
            }
        } catch (e: IntentSender.SendIntentException) {
            Log.w(TAG, "SendIntentException launching Play update flow", e)
            _uiState.update { InAppUpdateStateReducer.onFailed(it, errorMessageRes = null) }
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Play Store activity not found for update flow", e)
            _uiState.update { InAppUpdateStateReducer.onFailed(it, errorMessageRes = null) }
        } catch (t: Exception) {
            Log.w(TAG, "Unexpected failure launching Play update flow: ${t.javaClass.simpleName}")
            _uiState.update { InAppUpdateStateReducer.onFailed(it, errorMessageRes = null) }
        }
    }

    override fun onActivityResult(resultCode: Int) {
        if (isDestroyed) return

        when (resultCode) {
            Activity.RESULT_OK -> {
                _uiState.update { current ->
                    current.copy(
                        isFlowInFlight = false,
                        errorMessageRes = null,
                        transientErrorText = null
                    )
                }
            }

            Activity.RESULT_CANCELED -> {
                val now = clockMs()
                when (lastAttemptedMode) {
                    InAppUpdateMode.FLEXIBLE -> {
                        cooldownStore.recordFlexibleDismissedOrCanceled(lastAttemptedVersionCode, now)
                    }
                    InAppUpdateMode.IMMEDIATE -> {
                        cooldownStore.recordImmediateCanceled(lastAttemptedVersionCode, now)
                    }
                    InAppUpdateMode.NONE -> Unit
                }
                _uiState.update { InAppUpdateStateReducer.onCanceled(it) }
            }

            ActivityResult.RESULT_IN_APP_UPDATE_FAILED -> {
                _uiState.update {
                    InAppUpdateStateReducer.onFailed(
                        current = it,
                        errorMessageRes = R.string.in_app_update_failed
                    )
                }
            }

            else -> {
                _uiState.update { it.copy(isFlowInFlight = false) }
            }
        }
    }

    private fun handleInstallState(state: InstallState) {
        if (isDestroyed) return

        when (state.installStatus()) {
            InstallStatus.PENDING -> {
                _uiState.update { current ->
                    current.copy(
                        activeMode = if (current.activeMode == InAppUpdateMode.NONE) {
                            InAppUpdateMode.FLEXIBLE
                        } else {
                            current.activeMode
                        },
                        installStatus = InAppInstallStatus.PENDING,
                        errorMessageRes = null,
                        transientErrorText = null
                    )
                }
            }

            InstallStatus.DOWNLOADING -> {
                _uiState.update { current ->
                    InAppUpdateStateReducer.onDownloadProgress(
                        current = current,
                        bytesDownloaded = state.bytesDownloaded(),
                        totalBytesToDownload = state.totalBytesToDownload()
                    )
                }
            }

            InstallStatus.DOWNLOADED -> {
                val versionCode = _uiState.value.availableVersionCode ?: lastAttemptedVersionCode
                val shouldShow = cooldownStore.canShowReadyDialog(versionCode, clockMs())
                _uiState.update { current ->
                    InAppUpdateStateReducer.onDownloaded(
                        current = current,
                        showDialog = shouldShow
                    )
                }
            }

            InstallStatus.INSTALLING -> {
                _uiState.update { InAppUpdateStateReducer.onInstalling(it) }
            }

            InstallStatus.INSTALLED -> {
                cooldownStore.recordUpdateInstalled()
                _uiState.update { InAppUpdateStateReducer.onInstalled() }
            }

            InstallStatus.FAILED -> {
                _uiState.update {
                    InAppUpdateStateReducer.onFailed(
                        current = it,
                        errorMessageRes = R.string.in_app_update_install_failed
                    )
                }
            }

            InstallStatus.CANCELED -> {
                val versionCode = _uiState.value.availableVersionCode ?: lastAttemptedVersionCode
                cooldownStore.recordFlexibleDismissedOrCanceled(versionCode, clockMs())
                _uiState.update { InAppUpdateStateReducer.onCanceled(it) }
            }

            else -> Unit
        }
    }

    override fun confirmCompleteFlexibleUpdate() {
        if (isDestroyed) return
        _uiState.update { InAppUpdateStateReducer.onInstalling(it) }
        try {
            appUpdateManager.completeUpdate()
                .addOnFailureListener { error ->
                    if (isDestroyed) return@addOnFailureListener
                    Log.w(TAG, "completeUpdate() failed: ${error.javaClass.simpleName}")
                    _uiState.update { current ->
                        current.copy(
                            installStatus = InAppInstallStatus.DOWNLOADED,
                            isDownloadedReadyToInstall = true,
                            showReadyToInstallDialog = false,
                            errorMessageRes = R.string.in_app_update_install_failed
                        )
                    }
                }
        } catch (t: Exception) {
            Log.w(TAG, "completeUpdate() threw: ${t.javaClass.simpleName}")
            _uiState.update { current ->
                current.copy(
                    installStatus = InAppInstallStatus.DOWNLOADED,
                    isDownloadedReadyToInstall = true,
                    showReadyToInstallDialog = false,
                    errorMessageRes = R.string.in_app_update_install_failed
                )
            }
        }
    }

    override fun dismissReadyDialogForLater() {
        val versionCode = _uiState.value.availableVersionCode ?: lastAttemptedVersionCode
        cooldownStore.recordReadyDialogLater(versionCode, clockMs())
        _uiState.update { InAppUpdateStateReducer.onLaterDismissed(it) }
    }

    override fun clearTransientMessage() {
        _uiState.update { it.copy(errorMessageRes = null, transientErrorText = null) }
    }

    override fun onDestroy() {
        isDestroyed = true
        unregisterListenerIfNeeded()
        launcherRef?.clear()
        launcherRef = null
    }

    private fun registerListenerIfNeeded() {
        if (isListenerRegistered) return
        try {
            appUpdateManager.registerListener(installStateListener)
            isListenerRegistered = true
        } catch (t: Exception) {
            Log.d(TAG, "Failed to register install state listener: ${t.javaClass.simpleName}")
        }
    }

    private fun unregisterListenerIfNeeded() {
        if (!isListenerRegistered) return
        try {
            appUpdateManager.unregisterListener(installStateListener)
        } catch (t: Exception) {
            Log.d(TAG, "Failed to unregister install state listener: ${t.javaClass.simpleName}")
        } finally {
            isListenerRegistered = false
        }
    }

    private fun AppUpdateInfo.toSnapshot(): UpdateMetadataSnapshot {
        val availability = when (updateAvailability()) {
            UpdateAvailability.UPDATE_AVAILABLE -> PlayUpdateAvailability.UPDATE_AVAILABLE
            UpdateAvailability.UPDATE_NOT_AVAILABLE -> PlayUpdateAvailability.UPDATE_NOT_AVAILABLE
            UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ->
                PlayUpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
            else -> PlayUpdateAvailability.UNKNOWN
        }
        return UpdateMetadataSnapshot(
            updateAvailability = availability,
            availableVersionCode = availableVersionCode(),
            updatePriority = updatePriority(),
            clientVersionStalenessDays = clientVersionStalenessDays(),
            isImmediateAllowed = isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
            isFlexibleAllowed = isUpdateTypeAllowed(AppUpdateType.FLEXIBLE),
            isDownloaded = installStatus() == InstallStatus.DOWNLOADED
        )
    }

    companion object {
        private const val TAG = "PlayInAppUpdate"
    }
}
