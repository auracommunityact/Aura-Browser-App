package com.example.downloads

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import com.example.database.DownloadDao
import com.example.database.DownloadEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class DownloadLiveMetrics(
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val status: String = "Downloading"
) {
    val progressFraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null

    fun formattedSize(): String {
        return when {
            totalBytes > 0L && status.equals("Completed", ignoreCase = true) -> formatBytes(totalBytes)
            totalBytes > 0L -> "${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}"
            downloadedBytes > 0L -> formatBytes(downloadedBytes)
            else -> "Size unavailable"
        }
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
            val gb = mb / 1024.0
            return String.format(Locale.US, "%.2f GB", gb)
        }
    }
}

class AuraDownloadManager(
    private val context: Context,
    private val downloadDao: DownloadDao
) {
    private val _liveMetrics = MutableStateFlow<Map<Long, DownloadLiveMetrics>>(emptyMap())
    val liveMetrics: StateFlow<Map<Long, DownloadLiveMetrics>> = _liveMetrics.asStateFlow()

    fun observeDownloads(): Flow<List<DownloadEntity>> = downloadDao.observeAll()

    suspend fun enqueueDownload(
        url: String,
        userAgent: String,
        contentDisposition: String?,
        mimeType: String?,
        isIncognito: Boolean
    ): Result<String> {
        return runCatching {
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                .ifBlank { "veyra_download_${System.currentTimeMillis()}" }
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName)
                setDescription("Downloading with VEYRA Browser")
                if (!mimeType.isNullOrBlank()) {
                    setMimeType(mimeType)
                }
                if (userAgent.isNotBlank()) {
                    addRequestHeader("User-Agent", userAgent)
                }
                if (!isIncognito) {
                    val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                    if (!cookies.isNullOrBlank()) {
                        addRequestHeader("Cookie", cookies)
                    }
                }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }

            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = manager.enqueue(request)

            if (!isIncognito) {
                downloadDao.insert(
                    DownloadEntity(
                        systemDownloadId = downloadId,
                        fileName = fileName,
                        url = url,
                        mimeType = mimeType ?: "application/octet-stream",
                        status = "Downloading",
                        localPath = "",
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
            fileName
        }
    }

    suspend fun refreshStatuses(items: List<DownloadEntity>) {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val updatedMetrics = mutableMapOf<Long, DownloadLiveMetrics>()

        items.forEach { item ->
            if (item.systemDownloadId <= 0L) return@forEach
            val query = DownloadManager.Query().setFilterById(item.systemDownloadId)
            runCatching {
                manager.query(query)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                        val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                        val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                        val soFarIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)

                        val statusCode = if (statusIdx >= 0) cursor.getInt(statusIdx) else -1
                        val localUri = if (uriIdx >= 0) cursor.getString(uriIdx).orEmpty() else ""
                        val totalBytes = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
                        val downloadedBytes = if (soFarIdx >= 0) cursor.getLong(soFarIdx) else 0L

                        val statusLabel = when (statusCode) {
                            DownloadManager.STATUS_SUCCESSFUL -> "Completed"
                            DownloadManager.STATUS_FAILED -> "Failed"
                            DownloadManager.STATUS_PAUSED -> "Paused"
                            DownloadManager.STATUS_PENDING -> "Pending"
                            else -> "Downloading"
                        }
                        updatedMetrics[item.systemDownloadId] = DownloadLiveMetrics(
                            downloadedBytes = downloadedBytes,
                            totalBytes = totalBytes,
                            status = statusLabel
                        )
                        if (statusLabel != item.status || (localUri.isNotBlank() && localUri != item.localPath)) {
                            downloadDao.updateStatus(item.systemDownloadId, statusLabel, localUri)
                        }
                    }
                }
            }
        }
        _liveMetrics.value = updatedMetrics
    }

    suspend fun cancelDownload(item: DownloadEntity) {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        if (item.systemDownloadId > 0L) {
            runCatching { manager.remove(item.systemDownloadId) }
            downloadDao.updateStatus(item.systemDownloadId, "Cancelled", "")
        } else {
            downloadDao.deleteById(item.id)
        }
    }

    fun openDownloadedFile(item: DownloadEntity): Boolean {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri = runCatching {
            if (item.systemDownloadId > 0L) {
                manager.getUriForDownloadedFile(item.systemDownloadId)
            } else {
                null
            }
        }.getOrNull() ?: return false

        val resolvedMime = runCatching {
            manager.getMimeTypeForDownloadedFile(item.systemDownloadId)
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: item.mimeType.ifBlank { "*/*" }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolvedMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "Open ${item.fileName}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun shareDownloadedFile(item: DownloadEntity): Boolean {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri = runCatching {
            if (item.systemDownloadId > 0L) {
                manager.getUriForDownloadedFile(item.systemDownloadId)
            } else {
                null
            }
        }.getOrNull() ?: return false

        val resolvedMime = runCatching {
            manager.getMimeTypeForDownloadedFile(item.systemDownloadId)
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: item.mimeType.ifBlank { "*/*" }

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = resolvedMime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, item.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "Share ${item.fileName}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    suspend fun deleteDownload(item: DownloadEntity) {
        if (item.systemDownloadId > 0L && (item.status == "Downloading" || item.status == "Pending")) {
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            runCatching { manager.remove(item.systemDownloadId) }
        }
        downloadDao.deleteById(item.id)
    }

    suspend fun clearAll() {
        downloadDao.clearAll()
    }
}
