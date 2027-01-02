package com.example.updates

import android.app.Activity
import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * No-op In-App Update controller for the Amazon Appstore flavor so Amazon
 * builds remain strictly free of Google Play Core dependencies.
 */
private class NoOpInAppUpdateController : InAppUpdateController {
    private val _uiState = MutableStateFlow(InAppUpdateUiState())
    override val uiState: StateFlow<InAppUpdateUiState> = _uiState.asStateFlow()

    override fun bindActivityResultLauncher(launcher: ActivityResultLauncher<IntentSenderRequest>) = Unit
    override fun checkForUpdate(activity: Activity, isResume: Boolean) = Unit
    override fun onActivityResult(resultCode: Int) = Unit
    override fun confirmCompleteFlexibleUpdate() = Unit
    override fun dismissReadyDialogForLater() = Unit
    override fun clearTransientMessage() = Unit
    override fun onDestroy() = Unit
}

object InAppUpdateControllerFactory {
    fun create(context: Context): InAppUpdateController = NoOpInAppUpdateController()
}
