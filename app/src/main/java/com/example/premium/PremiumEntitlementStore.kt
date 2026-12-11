package com.example.premium

import android.content.Context

/**
 * Lightweight UID-bound cache of the last SERVER-VERIFIED entitlement snapshot.
 *
 * Security rules:
 * - Only persists snapshots where [PremiumEntitlementSnapshot.verifiedByServer] is true (or explicit
 *   expired/cancelled/halted server states).
 * - Always bound to a specific Firebase UID; switching accounts or signing out clears cached state.
 * - Never treated as authoritative over live backend responses; refreshed on sign-in and manual check.
 */
class PremiumEntitlementStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadForUid(firebaseUid: String?): PremiumEntitlementSnapshot {
        val uid = firebaseUid?.trim().orEmpty()
        if (uid.isEmpty()) return PremiumEntitlementSnapshot()

        val savedUid = prefs.getString(KEY_UID, null)
        if (savedUid != uid) return PremiumEntitlementSnapshot(firebaseUid = uid)

        val verified = prefs.getBoolean(KEY_VERIFIED, false)
        val statusName = prefs.getString(KEY_STATUS, SubscriptionEntitlementStatus.FREE.name)
        val status = runCatching { SubscriptionEntitlementStatus.valueOf(statusName ?: "") }
            .getOrDefault(SubscriptionEntitlementStatus.FREE)
        val plan = PremiumPlanType.fromRaw(prefs.getString(KEY_PLAN, null))
        val subId = prefs.getString(KEY_SUBSCRIPTION_ID, null)
        val rawStatus = prefs.getString(KEY_RAW_STATUS, null)
        val periodEnd = prefs.getLong(KEY_PERIOD_END_MS, -1L).takeIf { it > 0L }
        val hasAutoRenew = prefs.contains(KEY_AUTO_RENEW)
        val autoRenew = if (hasAutoRenew) prefs.getBoolean(KEY_AUTO_RENEW, false) else null
        val syncedAt = prefs.getLong(KEY_LAST_SYNCED_MS, -1L).takeIf { it > 0L }

        return PremiumEntitlementSnapshot(
            firebaseUid = uid,
            status = status,
            activePlan = plan,
            subscriptionId = subId,
            razorpayStatusRaw = rawStatus,
            currentPeriodEndEpochMs = periodEnd,
            autoRenewEnabled = autoRenew,
            verifiedByServer = verified,
            lastSyncedAtEpochMs = syncedAt
        ).normalizedForCurrentTime()
    }

    fun saveVerifiedSnapshot(snapshot: PremiumEntitlementSnapshot) {
        val uid = snapshot.firebaseUid?.trim().orEmpty()
        if (uid.isEmpty()) {
            clear()
            return
        }
        // Defense in depth: never persist an unverified ACTIVE entitlement
        val safeSnapshot = if (snapshot.status == SubscriptionEntitlementStatus.ACTIVE && !snapshot.verifiedByServer) {
            snapshot.copy(status = SubscriptionEntitlementStatus.PENDING_VERIFICATION)
        } else {
            snapshot
        }
        val editor = prefs.edit()
            .putString(KEY_UID, uid)
            .putBoolean(KEY_VERIFIED, safeSnapshot.verifiedByServer)
            .putString(KEY_STATUS, safeSnapshot.status.name)
            .putString(KEY_PLAN, safeSnapshot.activePlan?.apiValue)
            .putString(KEY_SUBSCRIPTION_ID, safeSnapshot.subscriptionId)
            .putString(KEY_RAW_STATUS, safeSnapshot.razorpayStatusRaw)
            .putLong(KEY_PERIOD_END_MS, safeSnapshot.currentPeriodEndEpochMs ?: -1L)
            .putLong(KEY_LAST_SYNCED_MS, safeSnapshot.lastSyncedAtEpochMs ?: System.currentTimeMillis())

        if (safeSnapshot.autoRenewEnabled != null) {
            editor.putBoolean(KEY_AUTO_RENEW, safeSnapshot.autoRenewEnabled)
        } else {
            editor.remove(KEY_AUTO_RENEW)
        }
        editor.apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "veyra_premium_entitlement_cache"
        private const val KEY_UID = "uid"
        private const val KEY_VERIFIED = "verified_by_server"
        private const val KEY_STATUS = "status"
        private const val KEY_PLAN = "plan"
        private const val KEY_SUBSCRIPTION_ID = "subscription_id"
        private const val KEY_RAW_STATUS = "raw_status"
        private const val KEY_PERIOD_END_MS = "period_end_ms"
        private const val KEY_AUTO_RENEW = "auto_renew"
        private const val KEY_LAST_SYNCED_MS = "last_synced_ms"
    }
}
