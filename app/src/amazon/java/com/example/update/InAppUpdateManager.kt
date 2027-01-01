package com.example.update

import android.app.Activity
import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * No-op In-App Updates implementation for Amazon Appstore build variants.
 * Contains zero Google Play Core SDK imports or network calls.
 */
@Suppress("UNUSED_PARAMETER")
class InAppUpdateManager(context: Context) {

    private val _uiState = MutableStateFlow<InAppUpdateUiState>(InAppUpdateUiState.Idle)
    val uiState: StateFlow<InAppUpdateUiState> = _uiState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun attachLauncher(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        // Google Play In-App Updates are disabled in Amazon Appstore builds.
    }

    fun detachLauncher(
        launcher: ActivityResultLauncher<IntentSenderRequest>?,
        unregisterListener: Boolean
    ) {
        // No-op.
    }

    fun checkForUpdates(
        activity: Activity,
        isColdLaunch: Boolean,
        isUserInitiated: Boolean = false
    ) {
        // No-op.
    }

    fun onUpdateFlowResult(resultCode: Int) {
        // No-op.
    }

    fun completeUpdate() {
        // No-op.
    }

    fun dismissReadyDialog() {
        _uiState.value = InAppUpdateUiState.Idle
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }
}
