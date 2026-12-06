package com.example.downloads

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.database.DownloadEntity
import java.io.File
import java.io.FileInputStream
import java.io.IOException

class InsufficientStorageException(
    val requiredBytes: Long,
    val availableBytes: Long
) : IOException(
    "Insufficient storage space. Need ${DownloadFormatter.formatBytes(requiredBytes)}, " +
        "but only ${DownloadFormatter.formatBytes(availableBytes)} available."
)

data class PublishedDownloadFile(
    val finalFileName: String,
    val destinationUri: String,
    val displayPath: String,
    val fileSizeBytes: Long
)

/**
 * Handles scoped-storage downloads without broad storage permissions:
 * - Staging partial files inside app-private cache directory with canonical path confinement
 * - Publishing completed files to:
 *   1. User-chosen SAF document / tree URI (when configured via "Ask where to save" or custom folder)
 *   2. [MediaStore.Downloads] (`Downloads/VEYRA`) with `IS_PENDING` on Android 10+ (API 29+)
 *   3. App-scoped `getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)/VEYRA` + [FileProvider] on API 24-28
 */
class DownloadStorageManager(private val context: Context) {

    private val fileProviderAuthority: String
        get() = "${context.packageName}.fileprovider"

    fun tempStagingDirectory(): File {
        val dir = File(context.cacheDir, "veyra_downloads_tmp")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun createOrResolveTempFile(downloadId: Long, existingTempPath: String?): File {
        val stagingDir = tempStagingDirectory()
        val stagingCanonical = stagingDir.canonicalFile
        if (!existingTempPath.isNullOrBlank()) {
            val candidate = File(existingTempPath).canonicalFile
            if (candidate.path.startsWith(stagingCanonical.path + File.separator)) {
                return candidate
            }
        }
        return File(stagingCanonical, "dl_${downloadId}.part")
    }

    fun deleteTempFile(tempPath: String?) {
        if (tempPath.isNullOrBlank()) return
        runCatching {
            val stagingCanonical = tempStagingDirectory().canonicalFile
            val candidate = File(tempPath).canonicalFile
            if (candidate.path.startsWith(stagingCanonical.path + File.separator) && candidate.exists()) {
                candidate.delete()
            }
        }
    }

    fun availableStagingBytes(): Long {
        val dir = tempStagingDirectory()
        val statBytes = runCatching {
            StatFs(dir.absolutePath).availableBytes
        }.getOrDefault(0L)
        return if (statBytes > 0L) statBytes else dir.usableSpace
    }

    fun ensureSufficientStorage(expectedBytes: Long) {
        val safetyBuffer = 8L * 1024L * 1024L // Keep at least 8 MB headroom
        val needed = if (expectedBytes > 0L) expectedBytes + safetyBuffer else safetyBuffer
        val available = availableStagingBytes()
        if (available < needed) {
            throw InsufficientStorageException(requiredBytes = needed, availableBytes = available)
        }
    }

    /**
     * Publishes a completed staged temp file into the final scoped-storage destination
     * and removes the staged temp file once copied safely.
     */
    fun publishCompletedFile(
        tempFile: File,
        desiredFileName: String,
        mimeType: String,
        customDocumentUri: String? = null,
        customTreeUri: String? = null,
        preferAppPrivateFolder: Boolean = false
    ): PublishedDownloadFile {
        if (!tempFile.exists() || !tempFile.isFile) {
            throw IOException("Completed download staging file is missing.")
        }
        val safeName = DownloadFormatter.sanitizeFileName(desiredFileName)
        val resolvedMime = DownloadFormatter.resolveMimeType(safeName, mimeType)
        val finalSize = tempFile.length()

        val published = when {
            !customDocumentUri.isNullOrBlank() ->
                writeToSafDocument(tempFile, Uri.parse(customDocumentUri), safeName, finalSize)

            !customTreeUri.isNullOrBlank() ->
                writeToSafTree(tempFile, Uri.parse(customTreeUri), safeName, resolvedMime, finalSize)

            !preferAppPrivateFolder && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                writeToMediaStoreDownloads(tempFile, safeName, resolvedMime, finalSize)

            else ->
                writeToAppScopedDownloads(tempFile, safeName, finalSize)
        }

        // Remove staged temp copy once safely written
        runCatching { if (tempFile.exists()) tempFile.delete() }
        return published
    }

    private fun writeToSafDocument(
        source: File,
        targetUri: Uri,
        fileName: String,
        fileSize: Long
    ): PublishedDownloadFile {
        val output = context.contentResolver.openOutputStream(targetUri, "wt")
            ?: throw IOException("Could not open selected destination file.")
        output.use { out ->
            FileInputStream(source).use { input ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
            out.flush()
        }
        return PublishedDownloadFile(
            finalFileName = fileName,
            destinationUri = targetUri.toString(),
            displayPath = targetUri.lastPathSegment ?: "Custom folder/$fileName",
            fileSizeBytes = fileSize
        )
    }

    private fun writeToSafTree(
        source: File,
        treeUri: Uri,
        desiredName: String,
        mimeType: String,
        fileSize: Long
    ): PublishedDownloadFile {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val createdUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            mimeType,
            desiredName
        ) ?: throw IOException("Could not create file in custom download folder.")

        return writeToSafDocument(source, createdUri, desiredName, fileSize)
    }

    private fun writeToMediaStoreDownloads(
        source: File,
        desiredName: String,
        mimeType: String,
        fileSize: Long
    ): PublishedDownloadFile {
        val resolver = context.contentResolver
        val relativeDir = "${Environment.DIRECTORY_DOWNLOADS}/VEYRA"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, desiredName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, relativeDir)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return writeToAppScopedDownloads(source, desiredName, fileSize)

        try {
            val out = resolver.openOutputStream(itemUri, "w")
                ?: throw IOException("Unable to open MediaStore download stream.")
            out.use { output ->
                FileInputStream(source).use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
                output.flush()
            }

            val finalizeValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(itemUri, finalizeValues, null, null)

            val actualName = queryDisplayName(itemUri) ?: desiredName
            return PublishedDownloadFile(
                finalFileName = actualName,
                destinationUri = itemUri.toString(),
                displayPath = "$relativeDir/$actualName",
                fileSizeBytes = fileSize
            )
        } catch (e: Exception) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw e
        }
    }

    private fun writeToAppScopedDownloads(
        source: File,
        desiredName: String,
        fileSize: Long
    ): PublishedDownloadFile {
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val veyraDir = File(baseDir, "VEYRA").apply { if (!exists()) mkdirs() }
        val canonicalDir = veyraDir.canonicalFile

        val uniqueName = DownloadFormatter.resolveCollisionName(desiredName) { candidate ->
            File(canonicalDir, candidate).exists()
        }
        val targetFile = File(canonicalDir, uniqueName).canonicalFile
        if (!targetFile.path.startsWith(canonicalDir.path + File.separator)) {
            throw SecurityException("Blocked unsafe download path outside VEYRA downloads directory.")
        }

        FileInputStream(source).use { input ->
            targetFile.outputStream().use { out ->
                input.copyTo(out, bufferSize = 64 * 1024)
                out.flush()
            }
        }

        val contentUri = runCatching {
            FileProvider.getUriForFile(context, fileProviderAuthority, targetFile).toString()
        }.getOrElse { Uri.fromFile(targetFile).toString() }

        return PublishedDownloadFile(
            finalFileName = uniqueName,
            destinationUri = contentUri,
            displayPath = targetFile.absolutePath,
            fileSizeBytes = fileSize
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    fun resolveReadableUri(item: DownloadEntity): Uri? {
        val uriText = item.destinationUri.ifBlank { item.localPath }
        if (uriText.isBlank()) return null

        val parsed = runCatching { Uri.parse(uriText) }.getOrNull() ?: return null
        if (parsed.scheme == "content") return parsed

        val file = if (parsed.scheme == "file") {
            File(parsed.path.orEmpty())
        } else {
            File(uriText)
        }
        if (!file.exists()) return null
        return runCatching {
            FileProvider.getUriForFile(context, fileProviderAuthority, file)
        }.getOrElse { Uri.fromFile(file) }
    }

    fun verifyFileExists(item: DownloadEntity): Boolean {
        val uriText = item.destinationUri.ifBlank { item.localPath }
        if (uriText.isBlank()) return false
        val parsed = runCatching { Uri.parse(uriText) }.getOrNull() ?: return false
        return if (parsed.scheme == "content") {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { true } ?: false
            }.getOrDefault(false)
        } else {
            val file = if (parsed.scheme == "file") File(parsed.path.orEmpty()) else File(uriText)
            file.exists() && file.isFile
        }
    }

    fun deleteStoredFile(item: DownloadEntity): Boolean {
        deleteTempFile(item.tempFilePath)
        val uriText = item.destinationUri.ifBlank { item.localPath }
        if (uriText.isBlank()) return true

        val parsed = runCatching { Uri.parse(uriText) }.getOrNull() ?: return false
        return if (parsed.scheme == "content") {
            runCatching {
                if (DocumentsContract.isDocumentUri(context, parsed)) {
                    DocumentsContract.deleteDocument(context.contentResolver, parsed)
                } else {
                    context.contentResolver.delete(parsed, null, null) > 0
                }
            }.getOrDefault(false)
        } else {
            val file = if (parsed.scheme == "file") File(parsed.path.orEmpty()) else File(uriText)
            runCatching { !file.exists() || file.delete() }.getOrDefault(false)
        }
    }

    fun openDownloadedFile(item: DownloadEntity): Boolean {
        val uri = resolveReadableUri(item) ?: return false
        val mime = DownloadFormatter.resolveMimeType(item.fileName, item.mimeType)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(
                Intent.createChooser(intent, "Open ${item.fileName}")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
    }

    fun shareDownloadedFile(item: DownloadEntity): Boolean {
        val uri = resolveReadableUri(item) ?: return false
        val mime = DownloadFormatter.resolveMimeType(item.fileName, item.mimeType)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, item.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(
                Intent.createChooser(intent, "Share ${item.fileName}")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
    }
}
