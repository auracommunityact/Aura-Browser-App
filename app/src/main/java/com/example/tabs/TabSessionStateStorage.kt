package com.example.tabs

import android.content.Context
import android.util.Log
import java.io.File
import java.security.MessageDigest

/**
 * Private, non-backed-up atomic file storage for sanitized GeckoView `SessionState` JSON blobs.
 *
 * Keeping serialized session histories outside SQLite rows avoids Android's 1–2 MB
 * `CursorWindow` limit (`SQLiteBlobTooBigException`), keeps Room queries fast even with
 * 20+ open tabs, and guarantees atomic temp-file writes survive crashes and power loss.
 */
class TabSessionStateStorage(
    private val baseDir: File
) {
    constructor(context: Context) : this(
        File(context.applicationContext.noBackupFilesDir, STORAGE_DIR_NAME)
    )

    init {
        ensureDirectory()
    }

    /**
     * Atomically saves a sanitized `SessionState` JSON string for a normal (non-incognito) tab.
     * Returns the absolute file path on success, or `null` if rejected or write failed.
     */
    @Synchronized
    fun writeState(tabId: String, rawSessionStateJson: String?, isIncognito: Boolean): String? {
        if (isIncognito || tabId.isBlank()) return null
        val sanitized = TabSessionStateSanitizer.sanitizeSessionStateJson(rawSessionStateJson)
            ?: return null
        return try {
            ensureDirectory()
            val target = resolveStateFile(tabId)
            val temp = File(baseDir, "${target.name}.tmp")
            temp.outputStream().use { out ->
                out.write(sanitized.toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            if (target.exists() && !target.delete()) {
                Log.w(TAG, "Could not replace existing state file for tab")
            }
            if (!temp.renameTo(target)) {
                // Fallback copy if rename fails on unusual filesystems
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            target.absolutePath
        } catch (t: Throwable) {
            Log.w(TAG, "Failed persisting tab state file: ${t.javaClass.simpleName}")
            null
        }
    }

    /**
     * Reads and validates the persisted state JSON for a tab.
     * Automatically deletes corrupt or oversized state files so they are never retried.
     */
    @Synchronized
    fun readState(tabId: String, storedPath: String? = null): String? {
        if (tabId.isBlank()) return null
        return try {
            val file = resolveReadableFile(tabId, storedPath) ?: return null
            if (!file.exists() || !file.isFile) return null
            if (file.length() <= 0L || file.length() > TabSessionStateSanitizer.MAX_SESSION_STATE_BYTES) {
                runCatching { file.delete() }
                return null
            }
            val content = file.readText(Charsets.UTF_8)
            if (!TabSessionStateSanitizer.isValidRestorableStateJson(content)) {
                runCatching { file.delete() }
                return null
            }
            content
        } catch (t: Throwable) {
            Log.w(TAG, "Failed reading tab state file: ${t.javaClass.simpleName}")
            null
        }
    }

    /**
     * Deletes the persisted state file for a single closed tab.
     */
    @Synchronized
    fun deleteState(tabId: String) {
        if (tabId.isBlank()) return
        runCatching {
            val target = resolveStateFile(tabId)
            if (target.exists()) target.delete()
            val tmp = File(baseDir, "${target.name}.tmp")
            if (tmp.exists()) tmp.delete()
        }
    }

    /**
     * Returns the path for [tabId] if a non-empty valid file already exists on disk.
     */
    @Synchronized
    fun existingStatePath(tabId: String): String? {
        if (tabId.isBlank()) return null
        val target = resolveStateFile(tabId)
        return target.takeIf { it.exists() && it.isFile && it.length() in 2L..TabSessionStateSanitizer.MAX_SESSION_STATE_BYTES }
            ?.absolutePath
    }

    /**
     * Deletes any orphaned `.json` or `.tmp` files not belonging to [activeNormalTabIds].
     */
    @Synchronized
    fun retainOnly(activeNormalTabIds: Set<String>) {
        runCatching {
            if (!baseDir.exists()) return
            val keepFileNames = activeNormalTabIds
                .filter { it.isNotBlank() }
                .map { stateFileName(it) }
                .toSet()
            baseDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name !in keepFileNames) {
                    file.delete()
                }
            }
        }
    }

    /**
     * Clears all stored tab session state files (used during corruption recovery or explicit wipe).
     */
    @Synchronized
    fun clearAll() {
        runCatching {
            if (!baseDir.exists()) return
            baseDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    private fun ensureDirectory() {
        if (!baseDir.exists()) {
            baseDir.mkdirs()
        }
    }

    private fun resolveStateFile(tabId: String): File = File(baseDir, stateFileName(tabId))

    private fun resolveReadableFile(tabId: String, storedPath: String?): File? {
        val canonicalBase = runCatching { baseDir.canonicalPath }.getOrNull() ?: return null
        if (!storedPath.isNullOrBlank()) {
            val candidate = File(storedPath)
            val canonicalCandidate = runCatching { candidate.canonicalPath }.getOrNull()
            if (canonicalCandidate != null && canonicalCandidate.startsWith(canonicalBase + File.separator)) {
                return candidate
            }
        }
        return resolveStateFile(tabId)
    }

    private fun stateFileName(tabId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(tabId.toByteArray(Charsets.UTF_8))
        val hex = buildString(digest.size * 2) {
            digest.forEach { b ->
                val v = b.toInt() and 0xFF
                append(HEX_CHARS[v ushr 4])
                append(HEX_CHARS[v and 0x0F])
            }
        }
        return "tab_${hex.take(32)}.json"
    }

    companion object {
        private const val TAG = "TabSessionStateStorage"
        private const val STORAGE_DIR_NAME = "veyra_tab_states"
        private const val HEX_CHARS = "0123456789abcdef"
    }
}
