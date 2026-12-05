package com.example.downloads

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import com.example.database.DownloadDao
import com.example.database.DownloadEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class AuraDownloadManager(
    private val context: Context,
    private val downloadDao: DownloadDao
) {
    private val systemDownloadManager: DownloadManager =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    val allDownloads: Flow<List<DownloadEntity>> = downloadDao.observeAll()

    suspend fun enqueueDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        isIncognito: Boolean = false
    ): Result<DownloadEntity> = withContext(Dispatchers.IO) {
        try {
            val uri = Uri.parse(url)
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") {
                return@withContext Result.failure(IllegalArgumentException("Unsupported download URL scheme."))
            }

            val guessedFileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                .ifBlank { "aura_download_${System.currentTimeMillis()}" }

            val request = DownloadManager.Request(uri).apply {
                setTitle(guessedFileName)
                setDescription("Downloading via Aura Browser")
                if (!mimeType.isNullOrBlank()) {
                    setMimeType(mimeType)
                }
                if (!isIncognito) {
                    val cookies = CookieManager.getInstance().getCookie(url)
                    if (!cookies.isNullOrBlank()) {
                        addRequestHeader("Cookie", cookies)
                    }
                }
                if (!userAgent.isNullOrBlank()) {
                    addRequestHeader("User-Agent", userAgent)
                }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, guessedFileName)
                } else {
                    setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, guessedFileName)
                }
            }

            val downloadId = systemDownloadManager.enqueue(request)
            val entity = DownloadEntity(
                systemDownloadId = downloadId,
                fileName = guessedFileName,
                url = url,
                mimeType = mimeType ?: "application/octet-stream",
                status = "DOWNLOADING",
                localPath = "${Environment.DIRECTORY_DOWNLOADS}/$guessedFileName"
            )
            downloadDao.insert(entity)
            Result.success(entity)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshDownloadStatuses(downloads: List<DownloadEntity>) = withContext(Dispatchers.IO) {
        downloads.forEach { item ->
            if (item.systemDownloadId > 0L) {
                try {
                    val query = DownloadManager.Query().setFilterById(item.systemDownloadId)
                    systemDownloadManager.query(query)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val statusCol = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                            val uriCol = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                            val status = when (if (statusCol >= 0) cursor.getInt(statusCol) else -1) {
                                DownloadManager.STATUS_SUCCESSFUL -> "COMPLETED"
                                DownloadManager.STATUS_FAILED -> "FAILED"
                                DownloadManager.STATUS_PAUSED -> "PAUSED"
                                DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING -> "DOWNLOADING"
                                else -> item.status
                            }
                            val localUri = if (uriCol >= 0) cursor.getString(uriCol).orEmpty() else item.localPath
                            if (status != item.status || (localUri.isNotBlank() && localUri != item.localPath)) {
                                downloadDao.updateStatus(
                                    item.systemDownloadId,
                                    status,
                                    localUri.ifBlank { item.localPath }
                                )
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Ignore transient query errors
                }
            }
        }
    }

    fun openSystemDownloads(): Boolean {
        return try {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deleteRecord(item: DownloadEntity) {
        if (item.systemDownloadId > 0L) {
            try {
                systemDownloadManager.remove(item.systemDownloadId)
            } catch (_: Exception) {
            }
        }
        downloadDao.deleteById(item.id)
    }

    suspend fun clearAllRecords() {
        downloadDao.clearAll()
    }
}
