package com.example.notifications

import android.content.Context
import android.content.SharedPreferences
import com.example.permissions.OriginNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight, privacy-safe metadata record for a per-origin notification subscription.
 *
 * Intentionally stores NO sensitive notification payloads, NO auth tokens, and NO Incognito data.
 * Used to track origins with active notification registrations so revocation immediately
 * unsubscribes and removes them.
 */
data class WebsiteNotificationSubscription(
    val origin: String,
    val scope: String = "foreground-session",
    val registeredAt: Long = System.currentTimeMillis(),
    val lastDeliveredAt: Long? = null
)

/**
 * Persistent per-origin registry of normal-mode website notification subscriptions.
 *
 * Guarantees:
 * - Keyed strictly by exact normalized origin (`scheme://hostname[:port]`).
 * - Never persists Incognito / private browsing records.
 * - Immediately removes entries when a site's notification permission is revoked or cleared.
 */
class WebsiteNotificationSubscriptionStore(
    context: Context? = null,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val prefs: SharedPreferences? = context?.applicationContext?.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val entries = ConcurrentHashMap<String, WebsiteNotificationSubscription>()
    private val _subscriptions = MutableStateFlow<List<WebsiteNotificationSubscription>>(emptyList())
    val subscriptions: StateFlow<List<WebsiteNotificationSubscription>> = _subscriptions.asStateFlow()

    init {
        loadFromPrefs()
    }

    fun registerOrTouch(
        rawOrigin: String?,
        scope: String = "foreground-session",
        isIncognito: Boolean = false
    ): Boolean {
        if (isIncognito) return false
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return false
        if (!OriginNormalizer.isSecureOrigin(origin)) return false

        val now = clock()
        val existing = entries[origin]
        entries[origin] = WebsiteNotificationSubscription(
            origin = origin,
            scope = scope,
            registeredAt = existing?.registeredAt ?: now,
            lastDeliveredAt = now
        )
        publishAndPersist()
        return true
    }

    fun getForOrigin(rawOrigin: String?): WebsiteNotificationSubscription? {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return null
        return entries[origin]
    }

    fun hasSubscription(rawOrigin: String?): Boolean {
        return getForOrigin(rawOrigin) != null
    }

    fun removeForOrigin(rawOrigin: String?): Boolean {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return false
        val removed = entries.remove(origin) != null
        if (removed) {
            publishAndPersist()
        }
        return removed
    }

    fun clearAll() {
        entries.clear()
        publishAndPersist()
    }

    private fun publishAndPersist() {
        val snapshot = entries.values.sortedByDescending { it.lastDeliveredAt ?: it.registeredAt }
        _subscriptions.value = snapshot
        val sp = prefs ?: return
        runCatching {
            val array = JSONArray()
            snapshot.forEach { sub ->
                array.put(
                    JSONObject().apply {
                        put("origin", sub.origin)
                        put("scope", sub.scope)
                        put("registeredAt", sub.registeredAt)
                        sub.lastDeliveredAt?.let { put("lastDeliveredAt", it) }
                    }
                )
            }
            sp.edit().putString(KEY_SUBSCRIPTIONS, array.toString()).apply()
        }
    }

    private fun loadFromPrefs() {
        val raw = prefs?.getString(KEY_SUBSCRIPTIONS, null).orEmpty()
        if (raw.isBlank()) return
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val normalized = OriginNormalizer.normalizeOrigin(obj.optString("origin")) ?: continue
                if (!OriginNormalizer.isSecureOrigin(normalized)) continue
                entries[normalized] = WebsiteNotificationSubscription(
                    origin = normalized,
                    scope = obj.optString("scope", "foreground-session"),
                    registeredAt = obj.optLong("registeredAt", clock()),
                    lastDeliveredAt = if (obj.has("lastDeliveredAt")) obj.optLong("lastDeliveredAt") else null
                )
            }
            _subscriptions.value = entries.values.sortedByDescending { it.lastDeliveredAt ?: it.registeredAt }
        }
    }

    companion object {
        private const val PREFS_NAME = "veyra_web_notif_subscriptions_v1"
        private const val KEY_SUBSCRIPTIONS = "subscriptions_json"
    }
}
