package com.example.downloads

import android.content.Context
import com.example.database.DownloadDao
import com.example.database.DownloadEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class DownloadLiveMetrics(
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val status: String = DownloadStatus.DOWNLOADING,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L
) {
    val progressFraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null

    fun formattedSize(): String =
        DownloadFormatter.formatSizeSummary(downloadedBytes, totalBytes, status)

    companion object {
        fun formatBytes(bytes: Long): String = DownloadFormatter.formatBytes(bytes)
    }
}

/**
 * Facade delegating to [DownloadManagerRepository] so existing ViewModel/UI call sites
 * interact seamlessly with VEYRA's real-network Advanced Download Manager.
 */
class AuraDownloadManager(
    context: Context,
    @Suppress("UNUSED_PARAMETER") downloadDao: DownloadDao
) {
    private val repository = DownloadManagerRepository.getInstance(context.applicationContext)

    val liveProgress: StateFlow<Map<Long, DownloadProgressSnapshot>> = repository.liveProgress

    fun observeDownloads(): Flow<List<DownloadEntity>> = repository.observeDownloads()

    suspend fun recoverInterruptedDownloads() = repository.recoverInterruptedDownloads()

    suspend fun findRecentDuplicate(url: String): DownloadEntity? = repository.findRecentDuplicate(url)

    suspend fun getDownloadById(id: Long): DownloadEntity? = repository.getDownloadById(id)

    suspend fun enqueueDownload(request: IncomingDownloadRequest): Result<DownloadEntity> =
        repository.enqueueDownload(request)

    suspend fun enqueueDownload(
        url: String,
        userAgent: String,
        contentDisposition: String?,
        mimeType: String?,
        isIncognito: Boolean
    ): Result<String> {
        return repository.enqueueDownload(
            IncomingDownloadRequest(
                url = url,
                contentDisposition = contentDisposition.orEmpty(),
                mimeType = mimeType.orEmpty(),
                userAgent = userAgent.ifBlank { IncomingDownloadRequest.DEFAULT_USER_AGENT },
                isIncognito = isIncognito
            )
        ).map { it.fileName }
    }

    suspend fun pauseDownload(downloadId: Long) = repository.pauseDownload(downloadId)

    suspend fun resumeDownload(downloadId: Long) = repository.resumeDownload(downloadId)

    suspend fun retryDownload(downloadId: Long) = repository.retryDownload(downloadId)

    suspend fun cancelDownload(item: DownloadEntity) = repository.cancelDownload(item.id)

    suspend fun deleteDownload(item: DownloadEntity, deleteFileFromStorage: Boolean = true) =
        repository.deleteDownload(item, deleteFileFromStorage)

    suspend fun clearCompleted() = repository.clearCompleted()

    suspend fun clearAll() = repository.clearAll()

    fun openDownloadedFile(item: DownloadEntity): Boolean = repository.openDownloadedFile(item)

    fun shareDownloadedFile(item: DownloadEntity): Boolean = repository.shareDownloadedFile(item)

    fun verifyFileExists(item: DownloadEntity): Boolean = repository.verifyFileExists(item)
}
