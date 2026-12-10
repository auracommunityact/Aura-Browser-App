package com.example.privatestorage

import android.provider.DocumentsContract

/**
 * Standard top-level folders inside `filesDir/VeyraPrivateStorage/`.
 * Permanently preserved across app restarts, updates, Ghost Mode exits, and Ghost Panic.
 */
enum class PrivateStorageFolder(
    val folderId: String,
    val directoryName: String,
    val displayTitle: String
) {
    SAVED_PAGES("folder_saved_pages", "SavedPages", "Saved Pages"),
    DOCUMENTS("folder_documents", "Documents", "Documents"),
    PHOTOS("folder_photos", "Photos", "Photos"),
    VIDEOS("folder_videos", "Videos", "Videos"),
    DOWNLOADS("folder_downloads", "Downloads", "Downloads"),
    BOOKMARKS("folder_bookmarks", "Bookmarks", "Bookmarks"),
    ARCHIVED_SESSIONS("folder_archived_sessions", "ArchivedSessions", "Archived Sessions");

    companion object {
        const val ROOT_DOCUMENT_ID = "veyra_private_root"
        const val ROOT_ID = "veyra_private_storage_root"

        fun fromFolderId(id: String): PrivateStorageFolder? = entries.firstOrNull { it.folderId == id }

        fun suggestForMimeType(mimeType: String): PrivateStorageFolder {
            val lower = mimeType.lowercase()
            return when {
                lower.startsWith("image/") -> PHOTOS
                lower.startsWith("video/") -> VIDEOS
                lower == "text/html" || lower == "application/xhtml+xml" -> SAVED_PAGES
                lower.startsWith("application/pdf") ||
                    lower.startsWith("text/") ||
                    lower.contains("document") ||
                    lower.contains("spreadsheet") ||
                    lower.contains("presentation") -> DOCUMENTS
                else -> DOWNLOADS
            }
        }
    }
}

enum class PrivateStorageSortOrder(val label: String) {
    DATE_DESC("Newest"),
    NAME_ASC("Name A-Z"),
    SIZE_DESC("Largest")
}

/**
 * Metadata record for a folder or AES-256-GCM encrypted document stored inside VEYRA PRIVATE STORAGE.
 * Stored inside the encrypted vault index (`.vault_index.vps1`) so filenames and metadata are
 * protected at rest.
 */
data class PrivateVaultNode(
    val documentId: String,
    val parentId: String,
    val displayName: String,
    val mimeType: String,
    val isDirectory: Boolean,
    val plaintextSizeBytes: Long,
    val encryptedSizeBytes: Long,
    val createdAt: Long,
    val lastModifiedAt: Long,
    val relativeBlobPath: String,
    val isSystemFolder: Boolean = false,
    val sourceOrigin: String = "",
    val sha256Hex: String = ""
) {
    val isRoot: Boolean
        get() = documentId == PrivateStorageFolder.ROOT_DOCUMENT_ID

    val isImage: Boolean
        get() = mimeType.startsWith("image/", ignoreCase = true)

    val isVideo: Boolean
        get() = mimeType.startsWith("video/", ignoreCase = true)

    val isTextOrHtml: Boolean
        get() = mimeType.startsWith("text/", ignoreCase = true) ||
            mimeType.equals("application/json", ignoreCase = true) ||
            mimeType.equals("application/xhtml+xml", ignoreCase = true)

    val documentMimeType: String
        get() = if (isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else mimeType
}

/**
 * Aggregated real storage metrics for VEYRA PRIVATE STORAGE.
 */
data class PrivateStorageUsageSummary(
    val totalUsedBytes: Long = 0L,
    val availableAppStorageBytes: Long = 0L,
    val totalFileCount: Int = 0,
    val totalFolderCount: Int = 0,
    val folderUsageBytes: Map<String, Long> = emptyMap(),
    val folderFileCounts: Map<String, Int> = emptyMap(),
    val keyProtectionLabel: String = "Android Keystore AES-256-GCM",
    val recoveryNotice: String = "Encrypted with a device-bound Android Keystore key. Files survive app updates, restarts, and Ghost Panic, but cannot be recovered after a factory reset, app-data wipe, or Keystore invalidation."
)
