package com.example.update

/**
 * Store-agnostic flow mode selected for an available update.
 */
enum class InAppUpdateFlowType {
    FLEXIBLE,
    IMMEDIATE
}

/**
 * High-level decision produced by [InAppUpdatePolicy] from a Google Play update check.
 */
enum class UpdateDecision {
    NONE,
    START_FLEXIBLE,
    START_IMMEDIATE,
    RESUME_IMMEDIATE
}

/**
 * Immutable snapshot of update metadata read from Google Play `AppUpdateInfo`.
 */
data class UpdateAvailabilitySnapshot(
    val updateAvailable: Boolean,
    val immediateInProgress: Boolean,
    val availableVersionCode: Int,
    val updatePriority: Int,
    val clientVersionStalenessDays: Int?,
    val isImmediateAllowed: Boolean,
    val isFlexibleAllowed: Boolean
)

/**
 * Observable UI state exposed by [InAppUpdateManager] to Compose screens.
 */
sealed interface InAppUpdateUiState {
    data object Idle : InAppUpdateUiState
    data object Checking : InAppUpdateUiState
    data object UpToDate : InAppUpdateUiState

    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytesToDownload: Long,
        val progressPercent: Int?,
        val availableVersionCode: Int?
    ) : InAppUpdateUiState

    data class Downloaded(
        val availableVersionCode: Int?
    ) : InAppUpdateUiState

    data object Installing : InAppUpdateUiState

    data class ImmediateUpdateInProgress(
        val availableVersionCode: Int?
    ) : InAppUpdateUiState

    data class Unavailable(
        val reason: String
    ) : InAppUpdateUiState

    data class Failed(
        val message: String,
        val isUserCancelled: Boolean = false
    ) : InAppUpdateUiState
}
