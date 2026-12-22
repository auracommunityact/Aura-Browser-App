package com.example.premium

import android.content.Context

/**
 * Lightweight UID-bound cache of the last SERVER-VERIFIED entitlement snapshot.
 * Reuses the existing `veyra_premium_entitlement_cache` store.
 *
 * Security rules:
 * - Strictly a cache — live backend status is always the sole source of truth.
 * - Bound to a single Firebase UID; switching accounts or signing out clears cached state.
 * - Never persists an unverified ACTIVE entitlement or an ACTIVE entitlement without expiry.
 * - Automatically expires cached entitlements when [PremiumEntitlementSnapshot.currentPeriodEndEpochMs]
 *   has passed.
 */
class PremiumEntitlementStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadForUid(firebaseUid: String?, nowEpochMs: Long = System.currentTimeMillis()): PremiumEntitlementSnapshot {
        val uid = firebaseUid?.trim().orEmpty()
        if (uid.isEmpty()) return PremiumEntitlementSnapshot()

        val savedUid = prefs.getString(KEY_UID, null)
        if (savedUid != uid) return PremiumEntitlementSnapshot(firebaseUid = uid)

        val verified = prefs.getBoolean(KEY_VERIFIED, false)
        val statusName = prefs.getString(KEY_STATUS, SubscriptionEntitlementStatus.FREE.name)
        val status = runCatching { SubscriptionEntitlementStatus.valueOf(statusName ?: "") }
            .getOrDefault(SubscriptionEntitlementStatus.FREE)
        val plan = PremiumPlanType.fromRaw(prefs.getString(KEY_PLAN, null))
        val subscriptionId = prefs.getString(KEY_SUBSCRIPTION_ID, null)
            ?.takeIf { PremiumBillingConfig.isValidRazorpaySubscriptionId(it) }
        val paymentId = prefs.getString(KEY_LAST_PAYMENT_ID, null)
        val lastPaymentStatus = prefs.getString(KEY_LAST_PAYMENT_STATUS, null)
        val rawStatus = prefs.getString(KEY_RAW_STATUS, null)
        val activatedAt = prefs.getLong(KEY_ACTIVATED_AT_MS, -1L).takeIf { it > 0L }
        val nextBillingAt = prefs.getLong(KEY_NEXT_BILLING_AT_MS, -1L).takeIf { it > 0L }
        val periodEnd = prefs.getLong(KEY_PERIOD_END_MS, -1L).takeIf { it > 0L }
        val autoRenew = prefs.getBoolean(KEY_AUTO_RENEW, false)
        val cancelAtCycleEnd = prefs.getBoolean(KEY_CANCEL_AT_CYCLE_END, false)
        val cancellationStatus = prefs.getString(KEY_CANCELLATION_STATUS, "none") ?: "none"
        val cancelledAt = prefs.getLong(KEY_CANCELLED_AT_MS, -1L).takeIf { it > 0L }
        val syncedAt = prefs.getLong(KEY_LAST_SYNCED_MS, -1L).takeIf { it > 0L }

        return PremiumEntitlementSnapshot(
            firebaseUid = uid,
            status = status,
            activePlan = plan,
            razorpaySubscriptionId = subscriptionId,
            lastPaymentId = paymentId,
            lastPaymentStatus = lastPaymentStatus,
            razorpayStatusRaw = rawStatus,
            activatedAtEpochMs = activatedAt,
            nextBillingAtEpochMs = if (autoRenew && !cancelAtCycleEnd) nextBillingAt else null,
            currentPeriodEndEpochMs = periodEnd,
            autoRenewEnabled = autoRenew && !cancelAtCycleEnd,
            cancelAtCycleEnd = cancelAtCycleEnd,
            cancellationStatus = cancellationStatus,
            cancelledAtEpochMs = cancelledAt,
            verifiedByServer = verified,
            lastSyncedAtEpochMs = syncedAt
        ).normalizedForCurrentTime(nowEpochMs)
    }

    fun saveVerifiedSnapshot(snapshot: PremiumEntitlementSnapshot) {
        val uid = snapshot.firebaseUid?.trim().orEmpty()
        if (uid.isEmpty()) {
            clear()
            return
        }
        val safeSnapshot = if (
            snapshot.status == SubscriptionEntitlementStatus.ACTIVE &&
            (!snapshot.verifiedByServer || snapshot.currentPeriodEndEpochMs == null)
        ) {
            snapshot.copy(
                status = SubscriptionEntitlementStatus.PENDING_VERIFICATION,
                verifiedByServer = false,
                autoRenewEnabled = false
            )
        } else {
            snapshot.normalizedForCurrentTime()
        }

        prefs.edit()
            .putString(KEY_UID, uid)
            .putBoolean(KEY_VERIFIED, safeSnapshot.verifiedByServer)
            .putString(KEY_STATUS, safeSnapshot.status.name)
            .putString(KEY_PLAN, safeSnapshot.activePlan?.apiValue)
            .putString(KEY_SUBSCRIPTION_ID, safeSnapshot.razorpaySubscriptionId)
            .putString(KEY_LAST_PAYMENT_ID, safeSnapshot.lastPaymentId)
            .putString(KEY_LAST_PAYMENT_STATUS, safeSnapshot.lastPaymentStatus)
            .putString(KEY_RAW_STATUS, safeSnapshot.razorpayStatusRaw)
            .putLong(KEY_ACTIVATED_AT_MS, safeSnapshot.activatedAtEpochMs ?: -1L)
            .putLong(KEY_NEXT_BILLING_AT_MS, safeSnapshot.nextBillingAtEpochMs ?: -1L)
            .putLong(KEY_PERIOD_END_MS, safeSnapshot.currentPeriodEndEpochMs ?: -1L)
            .putBoolean(KEY_AUTO_RENEW, safeSnapshot.autoRenewEnabled)
            .putBoolean(KEY_CANCEL_AT_CYCLE_END, safeSnapshot.cancelAtCycleEnd)
            .putString(KEY_CANCELLATION_STATUS, safeSnapshot.cancellationStatus)
            .putLong(KEY_CANCELLED_AT_MS, safeSnapshot.cancelledAtEpochMs ?: -1L)
            .putLong(KEY_LAST_SYNCED_MS, safeSnapshot.lastSyncedAtEpochMs ?: System.currentTimeMillis())
            .apply()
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
        private const val KEY_LAST_PAYMENT_ID = "last_payment_id"
        private const val KEY_LAST_PAYMENT_STATUS = "last_payment_status"
        private const val KEY_SUBSCRIPTION_ID = "subscription_id"
        private const val KEY_RAW_STATUS = "raw_status"
        private const val KEY_ACTIVATED_AT_MS = "activated_at_ms"
        private const val KEY_NEXT_BILLING_AT_MS = "next_billing_at_ms"
        private const val KEY_PERIOD_END_MS = "period_end_ms"
        private const val KEY_AUTO_RENEW = "auto_renew"
        private const val KEY_CANCEL_AT_CYCLE_END = "cancel_at_cycle_end"
        private const val KEY_CANCELLATION_STATUS = "cancellation_status"
        private const val KEY_CANCELLED_AT_MS = "cancelled_at_ms"
        private const val KEY_LAST_SYNCED_MS = "last_synced_ms"
    }
}
