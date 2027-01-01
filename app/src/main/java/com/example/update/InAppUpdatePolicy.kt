package com.example.update

import android.content.Context
import android.content.SharedPreferences

/**
 * Persistence contract for automatic update check and prompt-suppression cooldowns.
 */
interface InAppUpdateCooldownStore {
    var lastCheckAtMs: Long
    var lastDismissedFlexibleVersion: Int
    var lastDismissedFlexibleAtMs: Long
    var lastCancelledImmediateVersion: Int
    var lastCancelledImmediateAtMs: Long
}

/**
 * SharedPreferences-backed cooldown store so dismissed update prompts never spam users
 * across process restarts.
 */
class SharedPreferencesInAppUpdateStore(
    context: Context
) : InAppUpdateCooldownStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override var lastCheckAtMs: Long
        get() = prefs.getLong(KEY_LAST_CHECK_AT_MS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_CHECK_AT_MS, value).apply()
        }

    override var lastDismissedFlexibleVersion: Int
        get() = prefs.getInt(KEY_LAST_DISMISSED_FLEXIBLE_VERSION, NO_VERSION)
        set(value) {
            prefs.edit().putInt(KEY_LAST_DISMISSED_FLEXIBLE_VERSION, value).apply()
        }

    override var lastDismissedFlexibleAtMs: Long
        get() = prefs.getLong(KEY_LAST_DISMISSED_FLEXIBLE_AT_MS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_DISMISSED_FLEXIBLE_AT_MS, value).apply()
        }

    override var lastCancelledImmediateVersion: Int
        get() = prefs.getInt(KEY_LAST_CANCELLED_IMMEDIATE_VERSION, NO_VERSION)
        set(value) {
            prefs.edit().putInt(KEY_LAST_CANCELLED_IMMEDIATE_VERSION, value).apply()
        }

    override var lastCancelledImmediateAtMs: Long
        get() = prefs.getLong(KEY_LAST_CANCELLED_IMMEDIATE_AT_MS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_CANCELLED_IMMEDIATE_AT_MS, value).apply()
        }

    companion object {
        internal const val PREFS_NAME = "veyra_in_app_update_prefs"
        private const val KEY_LAST_CHECK_AT_MS = "last_check_at_ms"
        private const val KEY_LAST_DISMISSED_FLEXIBLE_VERSION = "last_dismissed_flexible_version"
        private const val KEY_LAST_DISMISSED_FLEXIBLE_AT_MS = "last_dismissed_flexible_at_ms"
        private const val KEY_LAST_CANCELLED_IMMEDIATE_VERSION = "last_cancelled_immediate_version"
        private const val KEY_LAST_CANCELLED_IMMEDIATE_AT_MS = "last_cancelled_immediate_at_ms"
        const val NO_VERSION = -1
    }
}

/**
 * Pure policy engine deciding whether to start a Flexible update, start an Immediate update,
 * resume an interrupted Immediate update, or stay quiet.
 *
 * Priority rules (Play Console priority range is 0..5):
 * - Critical updates (`priority >= 4`, OR `priority >= 3` and stale >= 14 days,
 *   OR stale >= 30 days) use IMMEDIATE when Play allows it.
 * - Normal updates use FLEXIBLE when Play allows it.
 * - Never assumes every update is critical: if a normal update only permits IMMEDIATE,
 *   automatic prompting returns [UpdateDecision.NONE].
 */
object InAppUpdatePolicy {

    const val IMMEDIATE_PRIORITY_THRESHOLD = 4
    const val MODERATE_PRIORITY_THRESHOLD = 3
    const val MODERATE_STALENESS_DAYS_THRESHOLD = 14
    const val SEVERE_STALENESS_DAYS_THRESHOLD = 30

    const val FOREGROUND_CHECK_COOLDOWN_MS = 30L * 60L * 1000L // 30 minutes
    const val FLEXIBLE_DISMISS_COOLDOWN_MS = 24L * 60L * 60L * 1000L // 24 hours
    const val IMMEDIATE_CANCEL_COOLDOWN_MS = 60L * 60L * 1000L // 1 hour

    fun shouldRunAutomaticCheck(
        isColdLaunch: Boolean,
        hasPendingOrActiveUpdate: Boolean,
        lastCheckAtMs: Long,
        nowMs: Long
    ): Boolean {
        if (isColdLaunch || hasPendingOrActiveUpdate) return true
        if (lastCheckAtMs <= 0L || nowMs < lastCheckAtMs) return true
        return (nowMs - lastCheckAtMs) >= FOREGROUND_CHECK_COOLDOWN_MS
    }

    fun isCriticalUpdate(snapshot: UpdateAvailabilitySnapshot): Boolean {
        val stalenessDays = snapshot.clientVersionStalenessDays ?: 0
        return snapshot.updatePriority >= IMMEDIATE_PRIORITY_THRESHOLD ||
            (snapshot.updatePriority >= MODERATE_PRIORITY_THRESHOLD &&
                stalenessDays >= MODERATE_STALENESS_DAYS_THRESHOLD) ||
            stalenessDays >= SEVERE_STALENESS_DAYS_THRESHOLD
    }

    fun decide(
        snapshot: UpdateAvailabilitySnapshot,
        nowMs: Long,
        store: InAppUpdateCooldownStore,
        respectCooldowns: Boolean = true
    ): UpdateDecision {
        // Always resume an interrupted immediate update when returning to the foreground.
        if (snapshot.immediateInProgress && snapshot.isImmediateAllowed) {
            return UpdateDecision.RESUME_IMMEDIATE
        }
        if (!snapshot.updateAvailable) {
            return UpdateDecision.NONE
        }

        val critical = isCriticalUpdate(snapshot)
        if (critical && snapshot.isImmediateAllowed) {
            val inCooldown = respectCooldowns && isWithinCooldown(
                versionCode = snapshot.availableVersionCode,
                recordedVersion = store.lastCancelledImmediateVersion,
                recordedAtMs = store.lastCancelledImmediateAtMs,
                cooldownMs = IMMEDIATE_CANCEL_COOLDOWN_MS,
                nowMs = nowMs
            )
            return if (inCooldown) UpdateDecision.NONE else UpdateDecision.START_IMMEDIATE
        }

        if (snapshot.isFlexibleAllowed) {
            val inCooldown = respectCooldowns && isWithinCooldown(
                versionCode = snapshot.availableVersionCode,
                recordedVersion = store.lastDismissedFlexibleVersion,
                recordedAtMs = store.lastDismissedFlexibleAtMs,
                cooldownMs = FLEXIBLE_DISMISS_COOLDOWN_MS,
                nowMs = nowMs
            )
            return if (inCooldown) UpdateDecision.NONE else UpdateDecision.START_FLEXIBLE
        }

        // Never force an immediate update for a normal-priority release.
        return UpdateDecision.NONE
    }

    fun shouldShowDownloadedDialog(
        availableVersionCode: Int?,
        nowMs: Long,
        store: InAppUpdateCooldownStore
    ): Boolean {
        if (availableVersionCode == null || availableVersionCode <= 0) return true
        return !isWithinCooldown(
            versionCode = availableVersionCode,
            recordedVersion = store.lastDismissedFlexibleVersion,
            recordedAtMs = store.lastDismissedFlexibleAtMs,
            cooldownMs = FLEXIBLE_DISMISS_COOLDOWN_MS,
            nowMs = nowMs
        )
    }

    fun computeProgressPercent(bytesDownloaded: Long, totalBytesToDownload: Long): Int? {
        if (totalBytesToDownload <= 0L) return null
        if (bytesDownloaded <= 0L) return 0
        val raw = ((bytesDownloaded * 100L) / totalBytesToDownload).toInt()
        return raw.coerceIn(0, 100)
    }

    private fun isWithinCooldown(
        versionCode: Int,
        recordedVersion: Int,
        recordedAtMs: Long,
        cooldownMs: Long,
        nowMs: Long
    ): Boolean {
        if (versionCode <= 0 || recordedVersion != versionCode) return false
        if (recordedAtMs <= 0L || nowMs < recordedAtMs) return false
        return (nowMs - recordedAtMs) < cooldownMs
    }
}
