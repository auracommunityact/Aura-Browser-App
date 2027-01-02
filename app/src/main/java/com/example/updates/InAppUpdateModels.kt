package com.example.updates

import android.content.Context
import android.content.SharedPreferences

enum class InAppUpdateMode {
    NONE,
    FLEXIBLE,
    IMMEDIATE
}

enum class InAppInstallStatus {
    UNKNOWN,
    PENDING,
    DOWNLOADING,
    DOWNLOADED,
    INSTALLING,
    INSTALLED,
    FAILED,
    CANCELED
}

/**
 * Pure Kotlin mirror of Play Core UpdateAvailability constants so selection
 * policy can be unit-tested on the JVM without flavor-scoped Play artifacts.
 */
object PlayUpdateAvailability {
    const val UNKNOWN = 0
    const val UPDATE_NOT_AVAILABLE = 1
    const val UPDATE_AVAILABLE = 2
    const val DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS = 3
}

/**
 * Snapshot of real metadata returned by Google Play's AppUpdateInfo.
 */
data class UpdateMetadataSnapshot(
    val updateAvailability: Int,
    val availableVersionCode: Int,
    val updatePriority: Int,
    val clientVersionStalenessDays: Int?,
    val isImmediateAllowed: Boolean,
    val isFlexibleAllowed: Boolean,
    val isDownloaded: Boolean
)

sealed interface InAppUpdateDecision {
    data object None : InAppUpdateDecision
    data class Start(val mode: InAppUpdateMode, val isResumeInProgress: Boolean = false) : InAppUpdateDecision
    data object PromptDownloadedReady : InAppUpdateDecision
}

data class InAppUpdateUiState(
    val isChecking: Boolean = false,
    val isFlowInFlight: Boolean = false,
    val activeMode: InAppUpdateMode = InAppUpdateMode.NONE,
    val installStatus: InAppInstallStatus = InAppInstallStatus.UNKNOWN,
    val availableVersionCode: Int? = null,
    val downloadProgressPercent: Int? = null,
    val bytesDownloaded: Long = 0L,
    val totalBytesToDownload: Long = 0L,
    val showReadyToInstallDialog: Boolean = false,
    val isDownloadedReadyToInstall: Boolean = false,
    val errorMessageRes: Int? = null,
    val transientErrorText: String? = null
) {
    val isDownloading: Boolean
        get() = installStatus == InAppInstallStatus.PENDING ||
            installStatus == InAppInstallStatus.DOWNLOADING

    val isInstalling: Boolean
        get() = installStatus == InAppInstallStatus.INSTALLING
}

/**
 * Pure deterministic selection policy reading Google Play's real update priority
 * and client staleness metadata. Never fabricates or hardcodes version checks.
 */
object InAppUpdatePolicy {
    const val CRITICAL_PRIORITY_THRESHOLD = 4
    const val STALE_MEDIUM_PRIORITY_THRESHOLD = 2
    const val STALE_DAYS_FOR_MEDIUM_PRIORITY = 30
    const val STALE_DAYS_CRITICAL = 90

    fun isCriticalUpdate(snapshot: UpdateMetadataSnapshot): Boolean {
        if (snapshot.updatePriority >= CRITICAL_PRIORITY_THRESHOLD) return true
        val staleness = snapshot.clientVersionStalenessDays ?: return false
        if (staleness >= STALE_DAYS_CRITICAL) return true
        return staleness >= STALE_DAYS_FOR_MEDIUM_PRIORITY &&
            snapshot.updatePriority >= STALE_MEDIUM_PRIORITY_THRESHOLD
    }

    fun selectDecision(
        snapshot: UpdateMetadataSnapshot,
        cooldownStore: InAppUpdateCooldownStore,
        nowMs: Long
    ): InAppUpdateDecision {
        if (snapshot.isDownloaded) {
            return if (cooldownStore.canShowReadyDialog(snapshot.availableVersionCode, nowMs)) {
                InAppUpdateDecision.PromptDownloadedReady
            } else {
                InAppUpdateDecision.None
            }
        }

        if (snapshot.updateAvailability == PlayUpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
            return if (snapshot.isImmediateAllowed) {
                InAppUpdateDecision.Start(
                    mode = InAppUpdateMode.IMMEDIATE,
                    isResumeInProgress = true
                )
            } else {
                InAppUpdateDecision.None
            }
        }

        if (snapshot.updateAvailability != PlayUpdateAvailability.UPDATE_AVAILABLE) {
            return InAppUpdateDecision.None
        }

        val critical = isCriticalUpdate(snapshot)
        if (critical && snapshot.isImmediateAllowed) {
            return if (cooldownStore.canLaunchImmediate(snapshot.availableVersionCode, nowMs)) {
                InAppUpdateDecision.Start(InAppUpdateMode.IMMEDIATE)
            } else {
                InAppUpdateDecision.None
            }
        }

        if (snapshot.isFlexibleAllowed) {
            return if (cooldownStore.canLaunchFlexible(snapshot.availableVersionCode, nowMs)) {
                InAppUpdateDecision.Start(InAppUpdateMode.FLEXIBLE)
            } else {
                InAppUpdateDecision.None
            }
        }

        if (snapshot.isImmediateAllowed) {
            return if (cooldownStore.canLaunchImmediate(snapshot.availableVersionCode, nowMs)) {
                InAppUpdateDecision.Start(InAppUpdateMode.IMMEDIATE)
            } else {
                InAppUpdateDecision.None
            }
        }

        return InAppUpdateDecision.None
    }

    fun calculateProgressPercent(bytesDownloaded: Long, totalBytesToDownload: Long): Int? {
        if (totalBytesToDownload <= 0L) return null
        val clamped = bytesDownloaded.coerceIn(0L, totalBytesToDownload)
        return ((clamped * 100L) / totalBytesToDownload).toInt().coerceIn(0, 100)
    }
}

interface UpdatePreferenceBacking {
    fun getLong(key: String, defaultValue: Long): Long
    fun putLong(key: String, value: Long)
    fun getInt(key: String, defaultValue: Int): Int
    fun putInt(key: String, value: Int)
    fun remove(key: String)
}

class SharedPreferencesUpdateBacking(
    private val prefs: SharedPreferences
) : UpdatePreferenceBacking {
    override fun getLong(key: String, defaultValue: Long): Long =
        prefs.getLong(key, defaultValue)

    override fun putLong(key: String, value: Long) {
        prefs.edit().putLong(key, value).apply()
    }

    override fun getInt(key: String, defaultValue: Int): Int =
        prefs.getInt(key, defaultValue)

    override fun putInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}

/**
 * Lightweight local suppression store so users are never nagged by Play update
 * prompts on every launch or rapid app resume, while persisting across restarts.
 */
class InAppUpdateCooldownStore(
    private val backing: UpdatePreferenceBacking
) {
    fun shouldCheckNow(isResume: Boolean, nowMs: Long, hasPendingOrDownloadedState: Boolean): Boolean {
        if (hasPendingOrDownloadedState) return true
        if (!isResume) {
            val lastCheck = backing.getLong(KEY_LAST_CHECK_MS, 0L)
            return lastCheck <= 0L || (nowMs - lastCheck) >= COLD_LAUNCH_MIN_INTERVAL_MS
        }
        val lastCheck = backing.getLong(KEY_LAST_CHECK_MS, 0L)
        return lastCheck <= 0L || (nowMs - lastCheck) >= RESUME_CHECK_INTERVAL_MS
    }

    fun recordCheckAttempt(nowMs: Long) {
        backing.putLong(KEY_LAST_CHECK_MS, nowMs)
    }

    fun canLaunchFlexible(versionCode: Int, nowMs: Long): Boolean {
        val dismissedVersion = backing.getInt(KEY_DISMISSED_FLEXIBLE_VERSION, NO_VERSION)
        val dismissedAt = backing.getLong(KEY_DISMISSED_FLEXIBLE_AT_MS, 0L)
        if (dismissedVersion != versionCode || dismissedAt <= 0L) return true
        return (nowMs - dismissedAt) >= FLEXIBLE_COOLDOWN_MS
    }

    fun recordFlexibleDismissedOrCanceled(versionCode: Int, nowMs: Long) {
        if (versionCode <= 0) return
        backing.putInt(KEY_DISMISSED_FLEXIBLE_VERSION, versionCode)
        backing.putLong(KEY_DISMISSED_FLEXIBLE_AT_MS, nowMs)
    }

    fun canLaunchImmediate(versionCode: Int, nowMs: Long): Boolean {
        val canceledVersion = backing.getInt(KEY_CANCELED_IMMEDIATE_VERSION, NO_VERSION)
        val canceledAt = backing.getLong(KEY_CANCELED_IMMEDIATE_AT_MS, 0L)
        if (canceledVersion != versionCode || canceledAt <= 0L) return true
        return (nowMs - canceledAt) >= IMMEDIATE_CANCEL_COOLDOWN_MS
    }

    fun recordImmediateCanceled(versionCode: Int, nowMs: Long) {
        if (versionCode <= 0) return
        backing.putInt(KEY_CANCELED_IMMEDIATE_VERSION, versionCode)
        backing.putLong(KEY_CANCELED_IMMEDIATE_AT_MS, nowMs)
    }

    fun canShowReadyDialog(versionCode: Int, nowMs: Long): Boolean {
        val dismissedVersion = backing.getInt(KEY_DISMISSED_READY_VERSION, NO_VERSION)
        val dismissedAt = backing.getLong(KEY_DISMISSED_READY_AT_MS, 0L)
        if (dismissedVersion != versionCode || dismissedAt <= 0L) return true
        return (nowMs - dismissedAt) >= READY_DIALOG_COOLDOWN_MS
    }

    fun recordReadyDialogLater(versionCode: Int, nowMs: Long) {
        if (versionCode <= 0) return
        backing.putInt(KEY_DISMISSED_READY_VERSION, versionCode)
        backing.putLong(KEY_DISMISSED_READY_AT_MS, nowMs)
    }

    fun recordUpdateInstalled() {
        backing.remove(KEY_DISMISSED_FLEXIBLE_VERSION)
        backing.remove(KEY_DISMISSED_FLEXIBLE_AT_MS)
        backing.remove(KEY_DISMISSED_READY_VERSION)
        backing.remove(KEY_DISMISSED_READY_AT_MS)
        backing.remove(KEY_CANCELED_IMMEDIATE_VERSION)
        backing.remove(KEY_CANCELED_IMMEDIATE_AT_MS)
    }

    companion object {
        private const val PREFS_NAME = "veyra_in_app_update_prefs"
        private const val NO_VERSION = -1

        private const val KEY_LAST_CHECK_MS = "last_check_ms"
        private const val KEY_DISMISSED_FLEXIBLE_VERSION = "dismissed_flexible_version"
        private const val KEY_DISMISSED_FLEXIBLE_AT_MS = "dismissed_flexible_at_ms"
        private const val KEY_DISMISSED_READY_VERSION = "dismissed_ready_version"
        private const val KEY_DISMISSED_READY_AT_MS = "dismissed_ready_at_ms"
        private const val KEY_CANCELED_IMMEDIATE_VERSION = "canceled_immediate_version"
        private const val KEY_CANCELED_IMMEDIATE_AT_MS = "canceled_immediate_at_ms"

        const val COLD_LAUNCH_MIN_INTERVAL_MS = 60_000L // 1 min guard against rapid recreation
        const val RESUME_CHECK_INTERVAL_MS = 15L * 60_000L // 15 min
        const val FLEXIBLE_COOLDOWN_MS = 24L * 60L * 60_000L // 24 hours
        const val READY_DIALOG_COOLDOWN_MS = 12L * 60L * 60_000L // 12 hours
        const val IMMEDIATE_CANCEL_COOLDOWN_MS = 60L * 60_000L // 1 hour

        fun create(context: Context): InAppUpdateCooldownStore {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return InAppUpdateCooldownStore(SharedPreferencesUpdateBacking(prefs))
        }
    }
}

/**
 * Pure Kotlin state reducer shared by PlayInAppUpdateController and unit tests.
 */
object InAppUpdateStateReducer {
    fun onDownloadProgress(
        current: InAppUpdateUiState,
        bytesDownloaded: Long,
        totalBytesToDownload: Long
    ): InAppUpdateUiState {
        return current.copy(
            isChecking = false,
            activeMode = if (current.activeMode == InAppUpdateMode.NONE) {
                InAppUpdateMode.FLEXIBLE
            } else {
                current.activeMode
            },
            installStatus = InAppInstallStatus.DOWNLOADING,
            bytesDownloaded = bytesDownloaded,
            totalBytesToDownload = totalBytesToDownload,
            downloadProgressPercent = InAppUpdatePolicy.calculateProgressPercent(
                bytesDownloaded = bytesDownloaded,
                totalBytesToDownload = totalBytesToDownload
            ),
            errorMessageRes = null,
            transientErrorText = null
        )
    }

    fun onDownloaded(
        current: InAppUpdateUiState,
        showDialog: Boolean
    ): InAppUpdateUiState {
        return current.copy(
            isChecking = false,
            isFlowInFlight = false,
            activeMode = InAppUpdateMode.FLEXIBLE,
            installStatus = InAppInstallStatus.DOWNLOADED,
            downloadProgressPercent = 100,
            isDownloadedReadyToInstall = true,
            showReadyToInstallDialog = showDialog,
            errorMessageRes = null,
            transientErrorText = null
        )
    }

    fun onLaterDismissed(current: InAppUpdateUiState): InAppUpdateUiState {
        return current.copy(
            showReadyToInstallDialog = false
        )
    }

    fun onInstalling(current: InAppUpdateUiState): InAppUpdateUiState {
        return current.copy(
            showReadyToInstallDialog = false,
            installStatus = InAppInstallStatus.INSTALLING,
            errorMessageRes = null,
            transientErrorText = null
        )
    }

    fun onInstalled(): InAppUpdateUiState {
        return InAppUpdateUiState(
            installStatus = InAppInstallStatus.INSTALLED
        )
    }

    fun onCanceled(current: InAppUpdateUiState): InAppUpdateUiState {
        return current.copy(
            isChecking = false,
            isFlowInFlight = false,
            installStatus = InAppInstallStatus.CANCELED,
            downloadProgressPercent = null,
            bytesDownloaded = 0L,
            totalBytesToDownload = 0L
        )
    }

    fun onFailed(current: InAppUpdateUiState, errorMessageRes: Int?): InAppUpdateUiState {
        return current.copy(
            isChecking = false,
            isFlowInFlight = false,
            installStatus = InAppInstallStatus.FAILED,
            downloadProgressPercent = if (current.isDownloadedReadyToInstall) 100 else null,
            errorMessageRes = errorMessageRes
        )
    }
}
