package com.example.updates

import android.app.Activity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import kotlinx.coroutines.flow.StateFlow

/**
 * Flavor-independent contract for official Google Play In-App Updates.
 * - playAds flavor uses com.google.android.play:app-update-ktx
 * - amazon flavor provides a clean no-op implementation
 */
interface InAppUpdateController {
    val uiState: StateFlow<InAppUpdateUiState>

    fun bindActivityResultLauncher(launcher: ActivityResultLauncher<IntentSenderRequest>)

    fun checkForUpdate(activity: Activity, isResume: Boolean)

    fun onActivityResult(resultCode: Int)

    fun confirmCompleteFlexibleUpdate()

    fun dismissReadyDialogForLater()

    fun clearTransientMessage()

    fun onDestroy()
}
