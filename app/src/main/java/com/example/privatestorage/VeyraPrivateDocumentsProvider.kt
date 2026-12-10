package com.example.privatestorage

import android.app.AuthenticationRequiredException
import android.app.PendingIntent
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Point
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.example.MainActivity
import com.example.R
import com.example.ghost.GhostDownloadVault
import com.example.ghost.VaultAuthGate
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Real Android Storage Access Framework [DocumentsProvider] integrating **VEYRA PRIVATE STORAGE**
 * directly into the native Android Files app (DocumentsUI) navigation sidebar.
 *
 * Security guarantees:
 * - Never exposes raw encrypted storage paths, encryption keys, or permanent plaintext files.
 * - Enforces [VaultAuthGate.isPrivateStorageUnlocked] before listing, searching, reading, creating,
 *   renaming, copying, moving, or deleting documents; throws [AuthenticationRequiredException] with
 *   a [PendingIntent] to VEYRA's Biometric/PIN unlock flow when locked.
 * - Uses [ParcelFileDescriptor.createReliablePipe] to stream on-the-fly AES-256-GCM decryption for
 *   authorized reads and on-the-fly AES-256-GCM encryption for authorized writes.
 */
class VeyraPrivateDocumentsProvider : DocumentsProvider() {

    private val ioExecutor = Executors.newCachedThreadPool()
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun repository(): PrivateStorageRepository {
        val ctx = context ?: throw IllegalStateException("DocumentsProvider context unavailable.")
        return PrivateStorageRepository.getInstance(ctx)
    }

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        com.example.ghost.VeyraSecurityAuthManager.syncColdStartAuthGate(ctx)
        // Sweep any orphaned temporary SAF write staging files from previous interrupted sessions
        runCatching {
            File(ctx.cacheDir, SAF_WRITE_TMP_DIR).listFiles()?.forEach { file ->
                GhostDownloadVault.secureDeleteFile(file)
            }
        }
        return true
    }

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val cols = projection ?: DEFAULT_ROOT_PROJECTION
        val cursor = MatrixCursor(cols)
        val ctx = context ?: return cursor
        val usage = repository().usageSummary.value
        val isUnlocked = VaultAuthGate.isPrivateStorageUnlocked()

        val row = cursor.newRow()
        row.add(Root.COLUMN_ROOT_ID, PrivateStorageFolder.ROOT_ID)
        row.add(Root.COLUMN_DOCUMENT_ID, PrivateStorageFolder.ROOT_DOCUMENT_ID)
        row.add(Root.COLUMN_TITLE, ctx.getString(R.string.private_storage_title))
        row.add(
            Root.COLUMN_SUMMARY,
            if (isUnlocked) {
                "${usage.totalFileCount} encrypted files"
            } else {
                "Locked • Unlock in VEYRA"
            }
        )
        row.add(
            Root.COLUMN_FLAGS,
            Root.FLAG_LOCAL_ONLY or
                Root.FLAG_SUPPORTS_CREATE or
                Root.FLAG_SUPPORTS_SEARCH
        )
        row.add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
        row.add(Root.COLUMN_AVAILABLE_BYTES, usage.availableAppStorageBytes)
        row.add(Root.COLUMN_MIME_TYPES, "*/*")
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        if (documentId != PrivateStorageFolder.ROOT_DOCUMENT_ID) {
            requireVaultUnlocked()
        }
        val cols = projection ?: DEFAULT_DOCUMENT_PROJECTION
        val cursor = MatrixCursor(cols)
        val node = repository().getNode(documentId)
            ?: throw FileNotFoundException("VEYRA Private Storage document not found: $documentId")
        includeNode(cursor, node)
        return cursor
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        requireVaultUnlocked()
        val cols = projection ?: DEFAULT_DOCUMENT_PROJECTION
        val cursor = MatrixCursor(cols)
        val children = repository().listChildren(parentDocumentId)
        children.forEach { node -> includeNode(cursor, node) }
        return cursor
    }

    override fun querySearchDocuments(
        rootId: String,
        query: String,
        projection: Array<out String>?
    ): Cursor {
        requireVaultUnlocked()
        val cols = projection ?: DEFAULT_DOCUMENT_PROJECTION
        val cursor = MatrixCursor(cols)
        val matches = repository().searchNodes(query)
        matches.forEach { node -> includeNode(cursor, node) }
        return cursor
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        requireVaultUnlocked()
        val repo = repository()
        val node = repo.getNode(documentId)
            ?: throw FileNotFoundException("VEYRA Private Storage document not found: $documentId")
        if (node.isDirectory) {
            throw FileNotFoundException("Cannot open directory as file stream: $documentId")
        }

        val isWriteMode = mode.contains('w', ignoreCase = true)
        return if (isWriteMode) {
            openEncryptedWritePipe(repo, documentId)
        } else {
            openDecryptedReadPipe(repo, documentId)
        }
    }

    override fun openDocumentThumbnail(
        documentId: String,
        sizeHint: Point?,
        signal: CancellationSignal?
    ): AssetFileDescriptor {
        requireVaultUnlocked()
        val repo = repository()
        val node = repo.getNode(documentId)
            ?: throw FileNotFoundException("Document not found for thumbnail: $documentId")
        if (!node.isImage) {
            throw FileNotFoundException("Thumbnail unavailable for non-image MIME: ${node.mimeType}")
        }
        val plaintext = repo.decryptDocumentBytesSync(documentId).getOrElse {
            throw FileNotFoundException("Unable to decrypt image for thumbnail.")
        }
        val targetW = (sizeHint?.x ?: 256).coerceIn(64, 512)
        val targetH = (sizeHint?.y ?: 256).coerceIn(64, 512)
        val thumbBytes = try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(plaintext, 0, plaintext.size, opts)
            var sample = 1
            while (opts.outWidth / sample > targetW * 2 && opts.outHeight / sample > targetH * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = BitmapFactory.decodeByteArray(plaintext, 0, plaintext.size, decodeOpts)
                ?: throw FileNotFoundException("Failed decoding image thumbnail.")
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            bitmap.recycle()
            baos.toByteArray()
        } finally {
            plaintext.fill(0)
        }

        val pipe = ParcelFileDescriptor.createReliablePipe()
        val readEnd = pipe[0]
        val writeEnd = pipe[1]
        ioExecutor.execute {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                    out.write(thumbBytes)
                    out.flush()
                }
            } catch (e: IOException) {
                runCatching { writeEnd.closeWithError(e.message ?: "Thumbnail stream error") }
            }
        }
        return AssetFileDescriptor(readEnd, 0L, thumbBytes.size.toLong())
    }

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String
    ): String {
        requireVaultUnlocked()
        val created = repository()
            .createEmptyDocumentSync(parentDocumentId, displayName, mimeType)
            .getOrElse { throw FileNotFoundException(it.message ?: "Failed creating document") }
        notifyRootsAndChildrenChanged(parentDocumentId)
        return created.documentId
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        requireVaultUnlocked()
        val existing = repository().getNode(documentId)
            ?: throw FileNotFoundException("Document not found: $documentId")
        val renamed = repository()
            .renameNodeSync(documentId, displayName)
            .getOrElse { throw FileNotFoundException(it.message ?: "Rename failed") }
        notifyRootsAndChildrenChanged(existing.parentId)
        return renamed.documentId
    }

    override fun deleteDocument(documentId: String) {
        requireVaultUnlocked()
        val existing = repository().getNode(documentId)
            ?: throw FileNotFoundException("Document not found: $documentId")
        repository().deleteNodeSync(documentId).getOrElse {
            throw FileNotFoundException(it.message ?: "Delete failed")
        }
        notifyRootsAndChildrenChanged(existing.parentId)
    }

    override fun removeDocument(documentId: String, parentDocumentId: String) {
        deleteDocument(documentId)
    }

    override fun copyDocument(sourceDocumentId: String, targetParentDocumentId: String): String {
        requireVaultUnlocked()
        val copied = repository()
            .copyNodeSync(sourceDocumentId, targetParentDocumentId)
            .getOrElse { throw FileNotFoundException(it.message ?: "Copy failed") }
        notifyRootsAndChildrenChanged(targetParentDocumentId)
        return copied.documentId
    }

    override fun moveDocument(
        sourceDocumentId: String,
        sourceParentDocumentId: String,
        targetParentDocumentId: String
    ): String {
        requireVaultUnlocked()
        val moved = repository()
            .moveNodeSync(sourceDocumentId, targetParentDocumentId)
            .getOrElse { throw FileNotFoundException(it.message ?: "Move failed") }
        notifyRootsAndChildrenChanged(sourceParentDocumentId)
        notifyRootsAndChildrenChanged(targetParentDocumentId)
        return moved.documentId
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        requireVaultUnlocked()
        val ancestors = repository().getAncestors(documentId)
        return ancestors.any { it.documentId == parentDocumentId }
    }

    private fun openDecryptedReadPipe(
        repo: PrivateStorageRepository,
        documentId: String
    ): ParcelFileDescriptor {
        val decrypted = repo.decryptDocumentBytesSync(documentId).getOrElse {
            throw FileNotFoundException("Unable to decrypt document: ${it.message}")
        }
        val pipe = ParcelFileDescriptor.createReliablePipe()
        val readEnd = pipe[0]
        val writeEnd = pipe[1]
        if (decrypted.size <= 48 * 1024) {
            // Fits comfortably within the kernel 64KB pipe buffer; write immediately so readers never race
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                    out.write(decrypted)
                    out.flush()
                }
            } catch (e: IOException) {
                runCatching { writeEnd.closeWithError(e.message ?: "Decrypt pipe failed") }
                throw FileNotFoundException("Decrypt pipe error: ${e.message}")
            } finally {
                decrypted.fill(0)
            }
        } else {
            ioExecutor.execute {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                        out.write(decrypted)
                        out.flush()
                    }
                } catch (e: IOException) {
                    runCatching { writeEnd.closeWithError(e.message ?: "Decrypt pipe failed") }
                } finally {
                    decrypted.fill(0)
                }
            }
        }
        return readEnd
    }

    private fun openEncryptedWritePipe(
        repo: PrivateStorageRepository,
        documentId: String
    ): ParcelFileDescriptor {
        val parentId = repo.getNode(documentId)?.parentId
        val pipe = ParcelFileDescriptor.createReliablePipe()
        val readEnd = pipe[0]
        val writeEnd = pipe[1]
        ioExecutor.execute {
            try {
                val bytes = ParcelFileDescriptor.AutoCloseInputStream(readEnd).use { input ->
                    GhostDownloadVault.readStreamBytesCapped(input, maxBytes = MAX_SAF_WRITE_BYTES)
                }
                try {
                    repo.overwriteDocumentBytesSync(documentId, bytes).getOrThrow()
                } finally {
                    bytes.fill(0)
                }
                if (!parentId.isNullOrBlank()) {
                    mainHandler.post { notifyRootsAndChildrenChanged(parentId) }
                }
            } catch (e: Throwable) {
                runCatching { readEnd.closeWithError(e.message ?: "Encrypted write stream failed") }
            }
        }
        return writeEnd
    }

    private fun requireVaultUnlocked() {
        if (VaultAuthGate.isPrivateStorageUnlocked()) return
        val ctx = context ?: throw SecurityException("VEYRA Private Storage is locked.")
        val unlockIntent = Intent(ctx, MainActivity::class.java).apply {
            action = ACTION_UNLOCK_PRIVATE_STORAGE
            putExtra(EXTRA_UNLOCK_PRIVATE_STORAGE, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            ctx,
            REQUEST_CODE_UNLOCK,
            unlockIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        throw AuthenticationRequiredException(
            SecurityException("Authenticate in VEYRA to unlock Private Storage."),
            pendingIntent
        )
    }

    private fun includeNode(cursor: MatrixCursor, node: PrivateVaultNode) {
        var flags = 0
        if (node.isDirectory) {
            flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        } else {
            flags = flags or Document.FLAG_SUPPORTS_WRITE
            if (node.isImage) {
                flags = flags or Document.FLAG_SUPPORTS_THUMBNAIL
            }
        }
        if (!node.isRoot && !node.isSystemFolder) {
            flags = flags or
                Document.FLAG_SUPPORTS_DELETE or
                Document.FLAG_SUPPORTS_RENAME or
                Document.FLAG_SUPPORTS_COPY or
                Document.FLAG_SUPPORTS_MOVE
        }

        val row = cursor.newRow()
        row.add(Document.COLUMN_DOCUMENT_ID, node.documentId)
        row.add(Document.COLUMN_DISPLAY_NAME, node.displayName)
        row.add(Document.COLUMN_MIME_TYPE, node.documentMimeType)
        row.add(Document.COLUMN_SIZE, if (node.isDirectory) null else node.plaintextSizeBytes)
        row.add(Document.COLUMN_LAST_MODIFIED, node.lastModifiedAt)
        row.add(Document.COLUMN_FLAGS, flags)
        row.add(Document.COLUMN_ICON, R.mipmap.ic_launcher)
    }

    private fun notifyRootsAndChildrenChanged(parentDocumentId: String) {
        val ctx = context ?: return
        val authority = authorityFor(ctx.packageName)
        val rootsUri = DocumentsContract.buildRootsUri(authority)
        val childrenUri = DocumentsContract.buildChildDocumentsUri(authority, parentDocumentId)
        ctx.contentResolver.notifyChange(rootsUri, null)
        ctx.contentResolver.notifyChange(childrenUri, null)
    }

    companion object {
        const val ACTION_UNLOCK_PRIVATE_STORAGE = "com.veyra.aurastudio.ACTION_UNLOCK_PRIVATE_STORAGE"
        const val EXTRA_UNLOCK_PRIVATE_STORAGE = "extra_unlock_private_storage"
        private const val REQUEST_CODE_UNLOCK = 9401
        private const val SAF_WRITE_TMP_DIR = "veyra_private_saf_tmp"
        private const val MAX_SAF_WRITE_BYTES = 64 * 1024 * 1024

        fun authorityFor(packageName: String): String = "$packageName.private.documents"

        fun buildRootTreeUri(packageName: String): Uri {
            return DocumentsContract.buildRootsUri(authorityFor(packageName))
        }

        fun notifyRootsChanged(context: android.content.Context) {
            runCatching {
                val rootsUri = DocumentsContract.buildRootsUri(authorityFor(context.packageName))
                context.contentResolver.notifyChange(rootsUri, null)
            }
        }

        private val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_AVAILABLE_BYTES,
            Root.COLUMN_MIME_TYPES
        )

        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
            Document.COLUMN_ICON
        )
    }
}
