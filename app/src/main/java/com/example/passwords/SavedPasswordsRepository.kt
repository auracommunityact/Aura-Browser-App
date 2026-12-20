package com.example.passwords

import android.content.Context
import com.example.privatestorage.PrivateStorageCryptoEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Hardware-backed encrypted local vault for saved website passwords.
 *
 * Security invariants:
 * - Encrypted at rest via [PrivateStorageCryptoEngine] (Android Keystore AES-256-GCM + AAD).
 * - Stored in `filesDir/veyra_passwords_vault/passwords.enc`, completely isolated from
 *   temporary Ghost Mode storage so Ghost Panic never erases saved passwords.
 * - Never writes plaintext credentials to disk, Room, DataStore, or logs.
 * - Exposes [entryCount] separately from [entries] so Settings can display a count badge
 *   without revealing domains, usernames, or passwords while locked.
 */
class SavedPasswordsRepository(
    context: Context,
    private val crypto: PrivateStorageCryptoEngine = PrivateStorageCryptoEngine()
) {
    private val vaultDir = File(context.applicationContext.filesDir, VAULT_DIR_NAME)
    private val vaultFile = File(vaultDir, VAULT_FILE_NAME)
    private val countPrefs = context.applicationContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _entries = MutableStateFlow<List<SavedPasswordEntry>>(emptyList())
    val entries: StateFlow<List<SavedPasswordEntry>> = _entries.asStateFlow()

    private val _entryCount = MutableStateFlow(countPrefs.getInt(KEY_COUNT, 0))
    val entryCount: StateFlow<Int> = _entryCount.asStateFlow()

    private var loadedFromDisk = false

    /**
     * Decrypts and loads saved credentials into memory ONLY when called after authentication.
     */
    fun loadUnlockedEntries(): Result<List<SavedPasswordEntry>> = synchronized(lock) {
        runCatching {
            if (!vaultFile.exists()) {
                _entries.value = emptyList()
                updateCount(0)
                loadedFromDisk = true
                return@runCatching emptyList()
            }
            val plaintextBytes = crypto.decryptFile(vaultFile, AAD_CONTEXT)
            try {
                val parsed = decodeEntries(String(plaintextBytes, Charsets.UTF_8))
                val sorted = parsed.sortedByDescending { it.updatedAt }
                _entries.value = sorted
                updateCount(sorted.size)
                loadedFromDisk = true
                sorted
            } finally {
                plaintextBytes.fill(0)
            }
        }
    }

    /**
     * Clears decrypted password records from in-memory StateFlow immediately when locking.
     */
    fun clearInMemoryCache() = synchronized(lock) {
        _entries.value = emptyList()
        loadedFromDisk = false
    }

    fun addOrUpdate(entry: SavedPasswordEntry): Result<SavedPasswordEntry> = synchronized(lock) {
        runCatching {
            if (!loadedFromDisk && vaultFile.exists()) {
                loadUnlockedEntries().getOrThrow()
            }
            val cleanTitle = entry.siteTitle.trim().ifBlank { SavedPasswordEntry.normalizeHost(entry.siteUrl) }
            val cleanUrl = entry.siteUrl.trim()
            val cleanUser = entry.username.trim()
            require(cleanTitle.isNotBlank() || cleanUrl.isNotBlank()) {
                "Enter a website name or URL."
            }
            require(cleanUser.isNotBlank()) { "Enter a username or email." }
            require(entry.password.isNotEmpty()) { "Enter a password." }

            val now = System.currentTimeMillis()
            val existingIdx = _entries.value.indexOfFirst { it.id == entry.id }
            val normalized = entry.copy(
                siteTitle = cleanTitle,
                siteUrl = cleanUrl,
                username = cleanUser,
                notes = entry.notes.trim(),
                createdAt = if (existingIdx >= 0) _entries.value[existingIdx].createdAt else entry.createdAt,
                updatedAt = now
            )
            val updatedList = _entries.value.toMutableList().apply {
                if (existingIdx >= 0) {
                    set(existingIdx, normalized)
                } else {
                    add(0, normalized)
                }
            }.sortedByDescending { it.updatedAt }

            persistEncrypted(updatedList)
            _entries.value = updatedList
            updateCount(updatedList.size)
            loadedFromDisk = true
            normalized
        }
    }

    fun delete(entryId: String): Result<Unit> = synchronized(lock) {
        runCatching {
            if (!loadedFromDisk && vaultFile.exists()) {
                loadUnlockedEntries().getOrThrow()
            }
            val updatedList = _entries.value.filterNot { it.id == entryId }
            persistEncrypted(updatedList)
            _entries.value = updatedList
            updateCount(updatedList.size)
            loadedFromDisk = true
        }
    }

    fun filter(query: String, source: List<SavedPasswordEntry> = _entries.value): List<SavedPasswordEntry> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return source
        return source.filter { entry ->
            entry.siteTitle.lowercase().contains(needle) ||
                entry.siteUrl.lowercase().contains(needle) ||
                entry.displayHost.lowercase().contains(needle) ||
                entry.username.lowercase().contains(needle)
        }
    }

    private fun persistEncrypted(entries: List<SavedPasswordEntry>) {
        vaultDir.mkdirs()
        val payloadBytes = encodeEntries(entries).toByteArray(Charsets.UTF_8)
        try {
            crypto.encryptAndVerifyToFile(
                plaintext = payloadBytes,
                targetFile = vaultFile,
                associatedContext = AAD_CONTEXT
            )
        } finally {
            payloadBytes.fill(0)
        }
    }

    private fun updateCount(count: Int) {
        _entryCount.value = count
        countPrefs.edit().putInt(KEY_COUNT, count).apply()
    }

    private fun encodeEntries(entries: List<SavedPasswordEntry>): String {
        val arr = JSONArray()
        entries.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("siteTitle", entry.siteTitle)
                    put("siteUrl", entry.siteUrl)
                    put("username", entry.username)
                    put("password", entry.password)
                    put("notes", entry.notes)
                    put("createdAt", entry.createdAt)
                    put("updatedAt", entry.updatedAt)
                }
            )
        }
        return JSONObject().apply {
            put("version", 1)
            put("entries", arr)
        }.toString()
    }

    private fun decodeEntries(jsonText: String): List<SavedPasswordEntry> {
        val root = JSONObject(jsonText)
        val arr = root.optJSONArray("entries") ?: return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    SavedPasswordEntry(
                        id = obj.optString("id"),
                        siteTitle = obj.optString("siteTitle"),
                        siteUrl = obj.optString("siteUrl"),
                        username = obj.optString("username"),
                        password = obj.optString("password"),
                        notes = obj.optString("notes"),
                        createdAt = obj.optLong("createdAt"),
                        updatedAt = obj.optLong("updatedAt")
                    )
                )
            }
        }
    }

    companion object {
        const val VAULT_DIR_NAME = "veyra_passwords_vault"
        const val VAULT_FILE_NAME = "passwords.enc"
        private const val META_PREFS_NAME = "veyra_passwords_meta"
        private const val KEY_COUNT = "saved_count"
        private const val AAD_CONTEXT = "saved-passwords-vault:v1"

        @Volatile
        private var INSTANCE: SavedPasswordsRepository? = null

        fun getInstance(context: Context): SavedPasswordsRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SavedPasswordsRepository(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }
    }
}
