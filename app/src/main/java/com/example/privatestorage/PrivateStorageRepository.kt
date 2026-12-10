package com.example.privatestorage

import android.content.Context
import android.os.StatFs
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import com.example.ghost.GhostDownloadEntry
import com.example.ghost.GhostDownloadVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID

/**
 * Independent permanent encrypted storage repository for VEYRA PRIVATE STORAGE.
 *
 * Architecture guarantees:
 * - Root lives strictly at `filesDir/VeyraPrivateStorage/` (never in cacheDir, never in Ghost temp dir).
 * - Completely separate from normal browser cookies/history/downloads and from temporary Ghost sessions.
 * - All file contents AND the vault metadata index (`.vault_index.vps1`) are encrypted at rest with
 *   AES-256-GCM via Android Keystore ([PrivateStorageCryptoEngine]).
 * - All writes stage atomically (`.tmp` -> decrypt/SHA-256 verify -> rename) and orphan `.tmp` files
 *   from interrupted operations are swept safely on startup.
 * - Never deleted by Ghost Mode exit, session expiration, or Ghost Panic.
 */
class PrivateStorageRepository(
    context: Context,
    private val crypto: PrivateStorageCryptoEngine = PrivateStorageCryptoEngine(),
    private val rootDirOverride: File? = null
) {
    private val appContext = context.applicationContext
    private val lock = Any()

    private val _nodes = MutableStateFlow<Map<String, PrivateVaultNode>>(emptyMap())
    val nodes: StateFlow<Map<String, PrivateVaultNode>> = _nodes.asStateFlow()

    private val _usageSummary = MutableStateFlow(PrivateStorageUsageSummary(keyProtectionLabel = crypto.protectionLabel))
    val usageSummary: StateFlow<PrivateStorageUsageSummary> = _usageSummary.asStateFlow()

    init {
        synchronized(lock) {
            ensureStorageStructureAndHydrateLocked()
        }
    }

    fun getRootDir(): File {
        val dir = rootDirOverride ?: File(appContext.filesDir, ROOT_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun getIndexFile(): File = File(getRootDir(), INDEX_FILE_NAME)

    fun refreshFromDisk() {
        synchronized(lock) {
            ensureStorageStructureAndHydrateLocked()
        }
    }

    fun getNode(documentId: String): PrivateVaultNode? = _nodes.value[documentId]

    fun listChildren(
        parentId: String,
        sortOrder: PrivateStorageSortOrder = PrivateStorageSortOrder.DATE_DESC
    ): List<PrivateVaultNode> {
        val children = _nodes.value.values.filter { it.parentId == parentId && !it.isRoot }
        return sortNodes(children, sortOrder)
    }

    fun searchNodes(query: String, sortOrder: PrivateStorageSortOrder = PrivateStorageSortOrder.DATE_DESC): List<PrivateVaultNode> {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return emptyList()
        val matches = _nodes.value.values.filter { node ->
            !node.isRoot && (
                node.displayName.lowercase(Locale.US).contains(q) ||
                    node.mimeType.lowercase(Locale.US).contains(q) ||
                    node.sourceOrigin.lowercase(Locale.US).contains(q)
                )
        }
        return sortNodes(matches, sortOrder)
    }

    fun getAncestors(documentId: String): List<PrivateVaultNode> {
        val chain = ArrayList<PrivateVaultNode>()
        var current = _nodes.value[documentId]
        val visited = HashSet<String>()
        while (current != null && visited.add(current.documentId)) {
            chain.add(current)
            if (current.isRoot) break
            current = _nodes.value[current.parentId]
        }
        return chain.reversed()
    }

    fun createFolderSync(parentId: String, rawName: String): Result<PrivateVaultNode> = synchronized(lock) {
        runCatching {
            val parent = _nodes.value[parentId]
            require(parent != null && parent.isDirectory) { "Target parent folder does not exist." }
            val safeName = ensureUniqueDisplayNameLocked(parentId, sanitizeName(rawName, fallback = "New Folder"))
            val now = System.currentTimeMillis()
            val folderId = "dir_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val relDir = if (parent.relativeBlobPath.isBlank()) {
                safeName
            } else {
                "${parent.relativeBlobPath}/$folderId"
            }
            val dirFile = resolveConfinedFile(relDir)
            dirFile.mkdirs()

            val node = PrivateVaultNode(
                documentId = folderId,
                parentId = parentId,
                displayName = safeName,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                isDirectory = true,
                plaintextSizeBytes = 0L,
                encryptedSizeBytes = 0L,
                createdAt = now,
                lastModifiedAt = now,
                relativeBlobPath = relDir,
                isSystemFolder = false
            )
            val updated = LinkedHashMap(_nodes.value)
            updated[folderId] = node
            commitIndexLocked(updated)
            node
        }
    }

    suspend fun createFolder(parentId: String, rawName: String): Result<PrivateVaultNode> =
        withContext(Dispatchers.IO) { createFolderSync(parentId, rawName) }

    fun createEmptyDocumentSync(
        parentId: String,
        rawDisplayName: String,
        rawMimeType: String
    ): Result<PrivateVaultNode> = synchronized(lock) {
        if (rawMimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
            return@synchronized createFolderSync(parentId, rawDisplayName)
        }
        importBytesSync(
            parentId = parentId,
            rawDisplayName = rawDisplayName,
            rawMimeType = rawMimeType,
            plaintext = ByteArray(0),
            sourceOrigin = "Created in VEYRA Private Storage"
        )
    }

    fun importBytesSync(
        parentId: String,
        rawDisplayName: String,
        rawMimeType: String,
        plaintext: ByteArray,
        sourceOrigin: String = ""
    ): Result<PrivateVaultNode> = synchronized(lock) {
        runCatching {
            val effectiveParent = _nodes.value[parentId]?.takeIf { it.isDirectory }
                ?: _nodes.value[PrivateStorageFolder.suggestForMimeType(rawMimeType).folderId]
                ?: error("Private storage target folder unavailable.")

            val sanitized = sanitizeName(rawDisplayName, fallback = "private_file_${System.currentTimeMillis()}")
            val uniqueName = ensureUniqueDisplayNameLocked(effectiveParent.documentId, sanitized)
            val resolvedMime = resolveMimeType(uniqueName, rawMimeType)
            val docId = "doc_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val relBlob = if (effectiveParent.relativeBlobPath.isBlank()) {
                "$docId.vps1"
            } else {
                "${effectiveParent.relativeBlobPath}/$docId.vps1"
            }
            val targetFile = resolveConfinedFile(relBlob)
            val (encryptedSize, sha256) = crypto.encryptAndVerifyToFile(
                plaintext = plaintext,
                targetFile = targetFile,
                associatedContext = docId
            )

            val now = System.currentTimeMillis()
            val node = PrivateVaultNode(
                documentId = docId,
                parentId = effectiveParent.documentId,
                displayName = uniqueName,
                mimeType = resolvedMime,
                isDirectory = false,
                plaintextSizeBytes = plaintext.size.toLong(),
                encryptedSizeBytes = encryptedSize,
                createdAt = now,
                lastModifiedAt = now,
                relativeBlobPath = relBlob,
                isSystemFolder = false,
                sourceOrigin = sourceOrigin,
                sha256Hex = sha256
            )
            val updated = LinkedHashMap(_nodes.value)
            updated[docId] = node
            commitIndexLocked(updated)
            node
        }
    }

    suspend fun importStream(
        parentId: String,
        displayName: String,
        mimeType: String,
        inputStream: InputStream,
        sourceOrigin: String = ""
    ): Result<PrivateVaultNode> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = readStreamSafely(inputStream)
            try {
                importBytesSync(parentId, displayName, mimeType, bytes, sourceOrigin).getOrThrow()
            } finally {
                bytes.fill(0)
            }
        }
    }

    /**
     * Overwrites an existing encrypted document (used by SAF DocumentsProvider write streams).
     * Verifies encryption integrity before committing.
     */
    fun overwriteDocumentBytesSync(documentId: String, newPlaintext: ByteArray): Result<PrivateVaultNode> =
        synchronized(lock) {
            runCatching {
                val existing = _nodes.value[documentId]
                require(existing != null && !existing.isDirectory) { "Document not found." }
                val targetFile = resolveConfinedFile(existing.relativeBlobPath)
                val (encryptedSize, sha256) = crypto.encryptAndVerifyToFile(
                    plaintext = newPlaintext,
                    targetFile = targetFile,
                    associatedContext = documentId
                )
                val updatedNode = existing.copy(
                    plaintextSizeBytes = newPlaintext.size.toLong(),
                    encryptedSizeBytes = encryptedSize,
                    lastModifiedAt = System.currentTimeMillis(),
                    sha256Hex = sha256
                )
                val updatedMap = LinkedHashMap(_nodes.value)
                updatedMap[documentId] = updatedNode
                commitIndexLocked(updatedMap)
                updatedNode
            }
        }

    fun decryptDocumentBytesSync(documentId: String): Result<ByteArray> = synchronized(lock) {
        runCatching {
            val node = _nodes.value[documentId]
            require(node != null && !node.isDirectory) { "Document not found." }
            val file = resolveConfinedFile(node.relativeBlobPath)
            val decrypted = crypto.decryptFile(file, associatedContext = documentId)
            if (node.sha256Hex.isNotBlank()) {
                val actualSha = PrivateStorageCryptoEngine.sha256Hex(decrypted)
                require(actualSha == node.sha256Hex) { "Encrypted file integrity mismatch." }
            }
            decrypted
        }
    }

    suspend fun decryptDocumentBytes(documentId: String): Result<ByteArray> =
        withContext(Dispatchers.IO) { decryptDocumentBytesSync(documentId) }

    suspend fun exportToStream(documentId: String, outputStream: OutputStream): Result<Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                val plaintext = decryptDocumentBytesSync(documentId).getOrThrow()
                try {
                    outputStream.write(plaintext)
                    outputStream.flush()
                    plaintext.size.toLong()
                } finally {
                    plaintext.fill(0)
                }
            }
        }

    fun renameNodeSync(documentId: String, rawNewName: String): Result<PrivateVaultNode> = synchronized(lock) {
        runCatching {
            val existing = _nodes.value[documentId]
            require(existing != null && !existing.isRoot && !existing.isSystemFolder) {
                "System folders cannot be renamed."
            }
            val safeName = ensureUniqueDisplayNameLocked(
                parentId = existing.parentId,
                candidate = sanitizeName(rawNewName, fallback = existing.displayName),
                excludeDocumentId = documentId
            )
            val updatedMime = if (existing.isDirectory) {
                existing.mimeType
            } else {
                resolveMimeType(safeName, existing.mimeType)
            }
            val updatedNode = existing.copy(
                displayName = safeName,
                mimeType = updatedMime,
                lastModifiedAt = System.currentTimeMillis()
            )
            val updatedMap = LinkedHashMap(_nodes.value)
            updatedMap[documentId] = updatedNode
            commitIndexLocked(updatedMap)
            updatedNode
        }
    }

    suspend fun renameNode(documentId: String, newName: String): Result<PrivateVaultNode> =
        withContext(Dispatchers.IO) { renameNodeSync(documentId, newName) }

    fun deleteNodeSync(documentId: String): Result<Unit> = synchronized(lock) {
        runCatching {
            val target = _nodes.value[documentId]
            require(target != null && !target.isRoot && !target.isSystemFolder) {
                "System folders cannot be deleted."
            }
            val toDeleteIds = collectSubtreeIdsLocked(documentId)
            val updatedMap = LinkedHashMap(_nodes.value)
            for (id in toDeleteIds) {
                val node = updatedMap.remove(id) ?: continue
                if (!node.isDirectory && node.relativeBlobPath.isNotBlank()) {
                    val file = runCatching { resolveConfinedFile(node.relativeBlobPath) }.getOrNull()
                    if (file != null) GhostDownloadVault.secureDeleteFile(file)
                }
            }
            if (target.isDirectory && target.relativeBlobPath.isNotBlank()) {
                val dir = runCatching { resolveConfinedFile(target.relativeBlobPath) }.getOrNull()
                dir?.deleteRecursively()
            }
            commitIndexLocked(updatedMap)
        }
    }

    suspend fun deleteNode(documentId: String): Result<Unit> =
        withContext(Dispatchers.IO) { deleteNodeSync(documentId) }

    fun copyNodeSync(sourceDocumentId: String, targetParentId: String): Result<PrivateVaultNode> = synchronized(lock) {
        runCatching {
            val source = _nodes.value[sourceDocumentId]
            require(source != null && !source.isRoot) { "Source item not found." }
            val targetParent = _nodes.value[targetParentId]
            require(targetParent != null && targetParent.isDirectory) { "Target folder not found." }
            if (source.isDirectory) {
                val createdDir = createFolderSync(targetParentId, source.displayName).getOrThrow()
                val children = _nodes.value.values.filter { it.parentId == sourceDocumentId }
                children.forEach { child ->
                    copyNodeSync(child.documentId, createdDir.documentId).getOrThrow()
                }
                createdDir
            } else {
                val plaintext = decryptDocumentBytesSync(sourceDocumentId).getOrThrow()
                try {
                    importBytesSync(
                        parentId = targetParentId,
                        rawDisplayName = source.displayName,
                        rawMimeType = source.mimeType,
                        plaintext = plaintext,
                        sourceOrigin = source.sourceOrigin
                    ).getOrThrow()
                } finally {
                    plaintext.fill(0)
                }
            }
        }
    }

    fun moveNodeSync(sourceDocumentId: String, targetParentId: String): Result<PrivateVaultNode> = synchronized(lock) {
        runCatching {
            val source = _nodes.value[sourceDocumentId]
            require(source != null && !source.isRoot && !source.isSystemFolder) {
                "System folders cannot be moved."
            }
            val targetParent = _nodes.value[targetParentId]
            require(targetParent != null && targetParent.isDirectory) { "Target folder not found." }
            if (source.isDirectory) {
                val subtree = collectSubtreeIdsLocked(sourceDocumentId)
                require(targetParentId !in subtree) { "Cannot move a folder into itself." }
            }
            val uniqueName = ensureUniqueDisplayNameLocked(
                parentId = targetParentId,
                candidate = source.displayName,
                excludeDocumentId = sourceDocumentId
            )
            val updatedNode = source.copy(
                parentId = targetParentId,
                displayName = uniqueName,
                lastModifiedAt = System.currentTimeMillis()
            )
            val updatedMap = LinkedHashMap(_nodes.value)
            updatedMap[sourceDocumentId] = updatedNode
            commitIndexLocked(updatedMap)
            updatedNode
        }
    }

    suspend fun copyNode(sourceDocumentId: String, targetParentId: String): Result<PrivateVaultNode> =
        withContext(Dispatchers.IO) { copyNodeSync(sourceDocumentId, targetParentId) }

    suspend fun moveNode(sourceDocumentId: String, targetParentId: String): Result<PrivateVaultNode> =
        withContext(Dispatchers.IO) { moveNodeSync(sourceDocumentId, targetParentId) }

    /**
     * Permanently saves an encrypted HTML webpage snapshot from Ghost Mode (or Standard Mode)
     * into `VeyraPrivateStorage/SavedPages/`.
     */
    suspend fun saveWebPageSnapshot(
        title: String,
        url: String,
        htmlContent: String
    ): Result<PrivateVaultNode> = withContext(Dispatchers.IO) {
        val safeTitle = sanitizeName(title.ifBlank { "Saved Webpage" }, fallback = "Saved_Webpage")
        val fileName = if (safeTitle.endsWith(".html", ignoreCase = true)) safeTitle else "$safeTitle.html"
        val documentHtml = if (htmlContent.isNotBlank()) {
            htmlContent
        } else {
            """
            <!DOCTYPE html>
            <html lang="en"><head><meta charset="utf-8"><title>${escapeHtml(title)}</title></head>
            <body style="font-family:sans-serif;background:#080912;color:#E8ECFF;padding:24px;">
            <h2>${escapeHtml(title.ifBlank { url })}</h2>
            <p>Saved permanently in VEYRA Private Storage.</p>
            <p>Source URL: <a style="color:#38BDF8;" href="${escapeHtml(url)}">${escapeHtml(url)}</a></p>
            </body></html>
            """.trimIndent()
        }
        val bytes = documentHtml.toByteArray(Charsets.UTF_8)
        try {
            importBytesSync(
                parentId = PrivateStorageFolder.SAVED_PAGES.folderId,
                rawDisplayName = fileName,
                rawMimeType = "text/html",
                plaintext = bytes,
                sourceOrigin = url
            )
        } finally {
            bytes.fill(0)
        }
    }

    /**
     * Permanently saves a private encrypted bookmark inside `VeyraPrivateStorage/Bookmarks/`.
     * Completely isolated from normal browser Room bookmarks.
     */
    suspend fun savePrivateBookmark(
        title: String,
        url: String,
        note: String = ""
    ): Result<PrivateVaultNode> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("title", title.ifBlank { url })
            put("url", url)
            put("note", note)
            put("savedAt", System.currentTimeMillis())
        }.toString(2)
        val safeTitle = sanitizeName(title.ifBlank { "Bookmark" }, fallback = "Bookmark")
        val fileName = "$safeTitle.veyra-bookmark.json"
        val bytes = payload.toByteArray(Charsets.UTF_8)
        try {
            importBytesSync(
                parentId = PrivateStorageFolder.BOOKMARKS.folderId,
                rawDisplayName = fileName,
                rawMimeType = "application/json",
                plaintext = bytes,
                sourceOrigin = url
            )
        } finally {
            bytes.fill(0)
        }
    }

    /**
     * CRITICAL STORAGE RULE #5:
     * Promotes a temporary Ghost Download into permanent `VeyraPrivateStorage/`.
     * Decrypts the temporary download, encrypts + verifies it (GCM + SHA-256) inside permanent
     * storage FIRST, and ONLY deletes the temporary original after permanent verification succeeds!
     */
    suspend fun promoteGhostDownloadToPermanent(
        ghostVault: GhostDownloadVault,
        entry: GhostDownloadEntry,
        targetFolderId: String = PrivateStorageFolder.suggestForMimeType(entry.mimeType).folderId,
        deleteTemporaryAfterVerifiedSave: Boolean = true
    ): Result<PrivateVaultNode> = withContext(Dispatchers.IO) {
        runCatching {
            val plaintext = ghostVault.decryptBytes(entry).getOrThrow()
            val savedNode = try {
                importBytesSync(
                    parentId = targetFolderId,
                    rawDisplayName = entry.fileName,
                    rawMimeType = entry.mimeType,
                    plaintext = plaintext,
                    sourceOrigin = entry.sourceHost
                ).getOrThrow()
            } finally {
                plaintext.fill(0)
            }

            // Double-check permanent encrypted blob can be decrypted cleanly before removing temporary original
            val verifiedBytes = decryptDocumentBytesSync(savedNode.documentId).getOrThrow()
            verifiedBytes.fill(0)

            if (deleteTemporaryAfterVerifiedSave) {
                ghostVault.deleteEntry(entry.id)
            }
            savedNode
        }
    }

    private fun ensureStorageStructureAndHydrateLocked() {
        val rootDir = getRootDir()
        sweepOrphanTempFilesLocked(rootDir)

        val now = System.currentTimeMillis()
        val loadedNodes = loadEncryptedIndexLocked() ?: LinkedHashMap()

        // Ensure root node and all 7 permanent top-level directories always exist
        if (!loadedNodes.containsKey(PrivateStorageFolder.ROOT_DOCUMENT_ID)) {
            loadedNodes[PrivateStorageFolder.ROOT_DOCUMENT_ID] = PrivateVaultNode(
                documentId = PrivateStorageFolder.ROOT_DOCUMENT_ID,
                parentId = "",
                displayName = "VEYRA Private Storage",
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                isDirectory = true,
                plaintextSizeBytes = 0L,
                encryptedSizeBytes = 0L,
                createdAt = now,
                lastModifiedAt = now,
                relativeBlobPath = "",
                isSystemFolder = true
            )
        }

        for (folder in PrivateStorageFolder.entries) {
            val folderDir = File(rootDir, folder.directoryName)
            if (!folderDir.exists()) folderDir.mkdirs()
            if (!loadedNodes.containsKey(folder.folderId)) {
                loadedNodes[folder.folderId] = PrivateVaultNode(
                    documentId = folder.folderId,
                    parentId = PrivateStorageFolder.ROOT_DOCUMENT_ID,
                    displayName = folder.displayTitle,
                    mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                    isDirectory = true,
                    plaintextSizeBytes = 0L,
                    encryptedSizeBytes = 0L,
                    createdAt = now,
                    lastModifiedAt = now,
                    relativeBlobPath = folder.directoryName,
                    isSystemFolder = true
                )
            }
        }

        // Prune dangling file entries whose backing encrypted blob is missing (safe corruption recovery)
        val validMap = LinkedHashMap<String, PrivateVaultNode>()
        for ((id, node) in loadedNodes) {
            if (node.isDirectory || node.isRoot) {
                validMap[id] = node
            } else {
                val blob = runCatching { resolveConfinedFile(node.relativeBlobPath) }.getOrNull()
                if (blob != null && blob.exists() && blob.isFile) {
                    validMap[id] = node
                }
            }
        }

        commitIndexLocked(validMap)
    }

    private fun loadEncryptedIndexLocked(): LinkedHashMap<String, PrivateVaultNode>? {
        val indexFile = getIndexFile()
        if (!indexFile.exists() || indexFile.length() == 0L) return null
        return runCatching {
            val plaintext = crypto.decryptFile(indexFile, associatedContext = INDEX_AAD_CONTEXT)
            try {
                val rootJson = JSONObject(String(plaintext, Charsets.UTF_8))
                val arr = rootJson.optJSONArray("nodes") ?: JSONArray()
                val map = LinkedHashMap<String, PrivateVaultNode>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("documentId").takeIf { it.isNotBlank() } ?: continue
                    map[id] = PrivateVaultNode(
                        documentId = id,
                        parentId = obj.optString("parentId"),
                        displayName = obj.optString("displayName"),
                        mimeType = obj.optString("mimeType"),
                        isDirectory = obj.optBoolean("isDirectory", false),
                        plaintextSizeBytes = obj.optLong("plaintextSizeBytes", 0L),
                        encryptedSizeBytes = obj.optLong("encryptedSizeBytes", 0L),
                        createdAt = obj.optLong("createdAt", 0L),
                        lastModifiedAt = obj.optLong("lastModifiedAt", 0L),
                        relativeBlobPath = obj.optString("relativeBlobPath"),
                        isSystemFolder = obj.optBoolean("isSystemFolder", false),
                        sourceOrigin = obj.optString("sourceOrigin"),
                        sha256Hex = obj.optString("sha256Hex")
                    )
                }
                map
            } finally {
                plaintext.fill(0)
            }
        }.getOrNull()
    }

    private fun commitIndexLocked(map: Map<String, PrivateVaultNode>) {
        val arr = JSONArray()
        map.values.forEach { node ->
            arr.put(
                JSONObject().apply {
                    put("documentId", node.documentId)
                    put("parentId", node.parentId)
                    put("displayName", node.displayName)
                    put("mimeType", node.mimeType)
                    put("isDirectory", node.isDirectory)
                    put("plaintextSizeBytes", node.plaintextSizeBytes)
                    put("encryptedSizeBytes", node.encryptedSizeBytes)
                    put("createdAt", node.createdAt)
                    put("lastModifiedAt", node.lastModifiedAt)
                    put("relativeBlobPath", node.relativeBlobPath)
                    put("isSystemFolder", node.isSystemFolder)
                    put("sourceOrigin", node.sourceOrigin)
                    put("sha256Hex", node.sha256Hex)
                }
            )
        }
        val payload = JSONObject().apply {
            put("version", 1)
            put("updatedAt", System.currentTimeMillis())
            put("nodes", arr)
        }.toString().toByteArray(Charsets.UTF_8)
        try {
            crypto.encryptAndVerifyToFile(
                plaintext = payload,
                targetFile = getIndexFile(),
                associatedContext = INDEX_AAD_CONTEXT
            )
        } finally {
            payload.fill(0)
        }
        _nodes.value = map.toMap()
        _usageSummary.value = computeUsageSummaryLocked(map)
        VeyraPrivateDocumentsProvider.notifyRootsChanged(appContext)
    }

    private fun computeUsageSummaryLocked(map: Map<String, PrivateVaultNode>): PrivateStorageUsageSummary {
        var totalUsed = 0L
        var totalFiles = 0
        var totalFolders = 0
        val folderBytes = LinkedHashMap<String, Long>()
        val folderCounts = LinkedHashMap<String, Int>()
        PrivateStorageFolder.entries.forEach { f ->
            folderBytes[f.folderId] = 0L
            folderCounts[f.folderId] = 0
        }

        for (node in map.values) {
            if (node.isRoot) continue
            if (node.isDirectory) {
                totalFolders++
            } else {
                totalFiles++
                totalUsed += node.encryptedSizeBytes.coerceAtLeast(node.plaintextSizeBytes)
                val topFolderId = resolveTopLevelFolderId(node.documentId, map)
                if (topFolderId != null) {
                    folderBytes[topFolderId] = (folderBytes[topFolderId] ?: 0L) +
                        node.encryptedSizeBytes.coerceAtLeast(node.plaintextSizeBytes)
                    folderCounts[topFolderId] = (folderCounts[topFolderId] ?: 0) + 1
                }
            }
        }

        val availableBytes = runCatching {
            StatFs(getRootDir().absolutePath).availableBytes
        }.getOrDefault(0L)

        return PrivateStorageUsageSummary(
            totalUsedBytes = totalUsed,
            availableAppStorageBytes = availableBytes,
            totalFileCount = totalFiles,
            totalFolderCount = totalFolders,
            folderUsageBytes = folderBytes,
            folderFileCounts = folderCounts,
            keyProtectionLabel = crypto.protectionLabel
        )
    }

    private fun resolveTopLevelFolderId(documentId: String, map: Map<String, PrivateVaultNode>): String? {
        var curr = map[documentId]
        val visited = HashSet<String>()
        while (curr != null && visited.add(curr.documentId)) {
            if (PrivateStorageFolder.fromFolderId(curr.documentId) != null) {
                return curr.documentId
            }
            if (curr.isRoot) return null
            curr = map[curr.parentId]
        }
        return null
    }

    private fun collectSubtreeIdsLocked(rootId: String): List<String> {
        val result = ArrayList<String>()
        val queue = ArrayDeque<String>()
        queue.add(rootId)
        val map = _nodes.value
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            result.add(current)
            map.values.filter { it.parentId == current }.forEach { child ->
                queue.add(child.documentId)
            }
        }
        return result
    }

    private fun ensureUniqueDisplayNameLocked(
        parentId: String,
        candidate: String,
        excludeDocumentId: String? = null
    ): String {
        val existingNames = _nodes.value.values
            .filter { it.parentId == parentId && it.documentId != excludeDocumentId }
            .map { it.displayName.lowercase(Locale.US) }
            .toHashSet()
        if (candidate.lowercase(Locale.US) !in existingNames) return candidate

        val dot = candidate.lastIndexOf('.')
        val base = if (dot > 0) candidate.substring(0, dot) else candidate
        val ext = if (dot > 0) candidate.substring(dot) else ""
        var counter = 2
        while (true) {
            val next = "$base ($counter)$ext"
            if (next.lowercase(Locale.US) !in existingNames) return next
            counter++
        }
    }

    private fun resolveConfinedFile(relativePath: String): File {
        val rootCanonical = getRootDir().canonicalPath
        val resolved = File(getRootDir(), relativePath).canonicalFile
        require(
            resolved.path == rootCanonical ||
                resolved.path.startsWith(rootCanonical + File.separator)
        ) { "Blocked path traversal outside VEYRA Private Storage." }
        return resolved
    }

    private fun sweepOrphanTempFilesLocked(rootDir: File) {
        runCatching {
            rootDir.walkBottomUp().forEach { file ->
                if (file.isFile && file.name.endsWith(".tmp")) {
                    file.delete()
                }
            }
        }
    }

    private fun sortNodes(list: List<PrivateVaultNode>, order: PrivateStorageSortOrder): List<PrivateVaultNode> {
        return when (order) {
            PrivateStorageSortOrder.NAME_ASC -> list.sortedWith(
                compareByDescending<PrivateVaultNode> { it.isDirectory }
                    .thenBy { it.displayName.lowercase(Locale.US) }
            )
            PrivateStorageSortOrder.DATE_DESC -> list.sortedWith(
                compareByDescending<PrivateVaultNode> { it.isDirectory }
                    .thenByDescending { it.lastModifiedAt }
            )
            PrivateStorageSortOrder.SIZE_DESC -> list.sortedWith(
                compareByDescending<PrivateVaultNode> { it.isDirectory }
                    .thenByDescending { it.plaintextSizeBytes }
            )
        }
    }

    private fun sanitizeName(raw: String, fallback: String): String {
        val cleaned = raw.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .replace("..", "_")
            .trim()
        return cleaned.ifBlank { fallback }.take(120)
    }

    private fun resolveMimeType(fileName: String, hinted: String): String {
        val cleanHint = hinted.substringBefore(';').trim()
        if (cleanHint.isNotBlank() && cleanHint != "*/*" && cleanHint != "application/octet-stream") {
            return cleanHint
        }
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isNotBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
            when (ext) {
                "html", "htm" -> return "text/html"
                "json" -> return "application/json"
                "txt", "md", "log" -> return "text/plain"
                "pdf" -> return "application/pdf"
                "jpg", "jpeg" -> return "image/jpeg"
                "png" -> return "image/png"
                "webp" -> return "image/webp"
                "mp4" -> return "video/mp4"
            }
        }
        return "application/octet-stream"
    }

    private fun readStreamSafely(stream: InputStream, maxBytes: Int = MAX_SINGLE_FILE_BYTES): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        stream.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                require(total <= maxBytes) { "File exceeds maximum single-file encrypted vault size (64 MB)." }
                out.write(buf, 0, read)
            }
        }
        return out.toByteArray()
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    companion object {
        const val ROOT_DIR_NAME = "VeyraPrivateStorage"
        private const val INDEX_FILE_NAME = ".vault_index.vps1"
        private const val INDEX_AAD_CONTEXT = "vault-metadata-index"
        private const val MAX_SINGLE_FILE_BYTES = 64 * 1024 * 1024

        @Volatile
        private var instance: PrivateStorageRepository? = null

        fun getInstance(context: Context): PrivateStorageRepository {
            return instance ?: synchronized(this) {
                instance ?: PrivateStorageRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
