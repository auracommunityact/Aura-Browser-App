package com.example.auth

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Non-secret device-level account display metadata for the multi-account switcher.
 *
 * Security design:
 * - Stores ONLY public display metadata (uid, displayName, email, photoUrl, provider, verified flag).
 * - Never stores passwords, OAuth tokens, Firebase ID tokens, refresh tokens, or API secrets.
 * - Switching accounts always re-authenticates via Firebase/Google Sign-In before calling backends.
 * - Removing an account clears only this local metadata entry and never deletes server accounts.
 */
data class SavedDeviceAccount(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String?,
    val providerName: String,
    val isEmailVerified: Boolean,
    val lastUsedAtMillis: Long
)

class DeviceAccountRegistry(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAccounts(): List<SavedDeviceAccount> {
        val raw = prefs.getString(KEY_ACCOUNTS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val uid = obj.optString("uid").trim()
                    if (uid.isBlank()) continue
                    add(
                        SavedDeviceAccount(
                            uid = uid,
                            displayName = obj.optString("displayName").ifBlank { "VEYRA User" },
                            email = obj.optString("email"),
                            photoUrl = obj.optString("photoUrl").takeIf { it.isNotBlank() && it.startsWith("https://") },
                            providerName = obj.optString("providerName").ifBlank { AuthProviderType.GOOGLE.name },
                            isEmailVerified = obj.optBoolean("isEmailVerified", false),
                            lastUsedAtMillis = obj.optLong("lastUsedAtMillis", 0L)
                        )
                    )
                }
            }.sortedByDescending { it.lastUsedAtMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordAuthenticatedAccount(user: AuthUserProfile): List<SavedDeviceAccount> {
        val safePhotoUrl = user.photoUrl?.takeIf { it.startsWith("https://") }
        val updatedEntry = SavedDeviceAccount(
            uid = user.uid,
            displayName = user.displayName.ifBlank { user.email.substringBefore("@").ifBlank { "VEYRA User" } },
            email = user.email,
            photoUrl = safePhotoUrl,
            providerName = user.provider.name,
            isEmailVerified = user.isEmailVerified,
            lastUsedAtMillis = System.currentTimeMillis()
        )
        val merged = (listOf(updatedEntry) + loadAccounts().filterNot { it.uid == user.uid })
            .take(MAX_SAVED_ACCOUNTS)
        saveAccounts(merged)
        return merged
    }

    fun removeAccountFromDevice(uid: String): List<SavedDeviceAccount> {
        val remaining = loadAccounts().filterNot { it.uid == uid }
        saveAccounts(remaining)
        return remaining
    }

    private fun saveAccounts(accounts: List<SavedDeviceAccount>) {
        val array = JSONArray()
        accounts.forEach { acc ->
            array.put(
                JSONObject().apply {
                    put("uid", acc.uid)
                    put("displayName", acc.displayName)
                    put("email", acc.email)
                    put("photoUrl", acc.photoUrl.orEmpty())
                    put("providerName", acc.providerName)
                    put("isEmailVerified", acc.isEmailVerified)
                    put("lastUsedAtMillis", acc.lastUsedAtMillis)
                }
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "veyra_device_accounts_metadata"
        private const val KEY_ACCOUNTS = "accounts_json"
        private const val MAX_SAVED_ACCOUNTS = 8
    }
}
