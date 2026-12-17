package com.example.downloads

import android.content.Context
import com.example.database.AuraDatabase
import com.example.database.DownloadDao
import com.example.database.DownloadEntity
import com.example.settings.BrowserPreferences
import com.example.settings.BrowserPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class DownloadServiceSummary(
    val activeCount: Int = 0,
    val queuedCount: Int = 0,
    val primaryFileName: String? = null,
    val primaryPercent: Int = -1
)

/**
 * Central process-wide coordinator for VEYRA Browser's Advanced Download Manager.
 *
 * Manages:
 * - Room persistence (`downloads` table)
 * - Priority queue & configurable concurrency (`maxSimultaneousDownloads`, 1..5)
 * - Real-time progress `StateFlow` without polling fakes
 * - Pause, Resume, Cancel, Retry, Delete, Clear Completed, Duplicate Detection
 * - Foreground service lifecycle ([VeyraDownloadService]) for background execution
 * - Startup interrupted-download recovery across process restarts
 */
class DownloadManagerRepository internal constructor(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val storageManager: DownloadStorageManager,
    private val engine: DownloadEngine,
    private val notificationManager: DownloadNotificationManager,
    private val preferencesProvider: () -> BrowserPreferences,
    private val enableForegroundService: Boolean = true,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val scheduleMutex = Mutex()
    private val queueSequence = AtomicLong(System.currentTimeMillis())

    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val pauseFlags = ConcurrentHashMap<Long, AtomicBoolean>()
    private val cancelFlags = ConcurrentHashMap<Long, AtomicBoolean>()
    private val transientContexts = ConcurrentHashMap<Long, TransientRequestContext>()
    private val customDestinations = ConcurrentHashMap<Long, String>()

    private val _liveProgress = MutableStateFlow<Map<Long, DownloadProgressSnapshot>>(emptyMap())
    val liveProgress: StateFlow<Map<Long, DownloadProgressSnapshot>> = _liveProgress.asStateFlow()

    private val _serviceSummary = MutableStateFlow(DownloadServiceSummary())
    val serviceSummary: StateFlow<DownloadServiceSummary> = _serviceSummary.asStateFlow()

    fun observeDownloads(): Flow<List<DownloadEntity>> = downloadDao.observeAll()

    suspend fun getDownloadById(id: Long): DownloadEntity? = downloadDao.getById(id)

    suspend fun findRecentDuplicate(url: String): DownloadEntity? {
        return downloadDao.findRecentDuplicateByUrl(url)
    }

    /**
     * Reconciles any downloads that were left in `Downloading` state if the OS killed
     * the process or the device rebooted:
     * - If a partial staging file exists on disk, marks the item `Paused` with its exact byte offset so it can resume cleanly.
     * - If no partial file exists, marks `Paused` at 0 bytes so the user can resume/retry without losing history.
     */
    suspend fun recoverInterruptedDownloads() {
        val inFlight = downloadDao.getInFlightDownloads()
        for (item in inFlight) {
            if (activeJobs.containsKey(item.id)) continue
            if (DownloadStatus.isActive(item.status)) {
                val partFile = item.tempFilePath.takeIf { it.isNotBlank() }?.let { File(it) }
                val actualBytes = if (partFile != null && partFile.exists()) partFile.length() else 0L
                val pct = if (item.totalBytes > 0L) {
                    ((actualBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
                } else {
                    -1
                }
                downloadDao.updateProgress(
                    id = item.id,
                    status = DownloadStatus.PAUSED,
                    downloadedBytes = actualBytes,
                    totalBytes = item.totalBytes,
                    progressPercent = pct,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    acceptsRanges = item.acceptsRanges,
                    segmentsCount = 1,
                    eTag = item.eTag,
                    lastModified = item.lastModified,
                    tempFilePath = item.tempFilePath,
                    errorMessage = item.errorMessage
                )
            }
        }
        refreshServiceSummary()
        scheduleNextDownloads()
    }

    suspend fun enqueueDownload(request: IncomingDownloadRequest): Result<DownloadEntity> {
        return runCatching {
            val resolvedFileName = DownloadFormatter.resolveSafeFileName(
                url = request.url,
                contentDisposition = request.contentDisposition,
                mimeType = request.mimeType,
                suggestedFileName = request.suggestedFileName
            )
            val resolvedMime = DownloadFormatter.resolveMimeType(resolvedFileName, request.mimeType)
            val now = System.currentTimeMillis()
            val queueOrder = queueSequence.incrementAndGet()

            val entity = DownloadEntity(
                systemDownloadId = 0L,
                fileName = resolvedFileName,
                url = request.url,
                mimeType = resolvedMime,
                status = DownloadStatus.QUEUED,
                localPath = "",
                createdAt = now,
                totalBytes = request.contentLength,
                downloadedBytes = 0L,
                progressPercent = if (request.contentLength > 0L) 0 else -1,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                destinationUri = "",
                tempFilePath = "",
                eTag = request.eTag,
                lastModified = request.lastModified,
                acceptsRanges = request.acceptsRanges,
                segmentsCount = 1,
                completedAt = null,
                errorMessage = null,
                sourceHost = DownloadFormatter.extractHost(request.url),
                isIncognito = request.isIncognito,
                queueOrder = (queueSequence.incrementAndGet() and 0x7FFFFFFFL).toInt(),
                retryCount = 0
            )

            val insertedId = downloadDao.insert(entity)
            val tempFile = storageManager.createOrResolveTempFile(insertedId, null)
            downloadDao.updateMetadata(
                id = insertedId,
                fileName = resolvedFileName,
                mimeType = resolvedMime,
                totalBytes = request.contentLength,
                destinationUri = request.customDestinationUri.orEmpty(),
                tempFilePath = tempFile.absolutePath
            )

            val persisted = entity.copy(id = insertedId, tempFilePath = tempFile.absolutePath)

            // Keep sensitive transient headers/body stream strictly in memory
            transientContexts[insertedId] = TransientRequestContext(
                originalUrl = request.url,
                userAgent = request.userAgent,
                referer = request.referer,
                cookies = request.cookies,
                contentLength = request.contentLength,
                eTag = request.eTag,
                lastModified = request.lastModified,
                acceptsRanges = request.acceptsRanges,
                bodyStream = request.geckoBodyStream
            )
            if (!request.customDestinationUri.isNullOrBlank()) {
                customDestinations[insertedId] = request.customDestinationUri
            }

            _liveProgress.update { map ->
                map + (
                    insertedId to DownloadProgressSnapshot(
                        downloadId = insertedId,
                        status = DownloadStatus.QUEUED,
                        downloadedBytes = 0L,
                        totalBytes = request.contentLength,
                        progressPercent = if (request.contentLength > 0L) 0 else -1,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L
                    )
                )
            }

            scheduleNextDownloads()
            persisted
        }
    }

    suspend fun pauseDownload(downloadId: Long) {
        pauseFlags.computeIfAbsent(downloadId) { AtomicBoolean(false) }.set(true)
        activeJobs[downloadId]?.cancel()
        val existing = downloadDao.getById(downloadId) ?: return
        if (DownloadStatus.isActive(existing.status) || DownloadStatus.isQueued(existing.status)) {
            downloadDao.updateState(downloadId, DownloadStatus.PAUSED, "")
            val snap = DownloadProgressSnapshot(
                downloadId = downloadId,
                status = DownloadStatus.PAUSED,
                downloadedBytes = existing.downloadedBytes,
                totalBytes = existing.totalBytes,
                progressPercent = existing.progressPercent,
                speedBytesPerSec = 0L,
                etaSeconds = -1L
            )
            _liveProgress.update { it + (downloadId to snap) }
            notificationManager.showActiveProgress(
                item = existing.copy(status = DownloadStatus.PAUSED),
                snapshot = snap,
                notificationsEnabled = preferencesProvider().downloadNotificationsEnabled
            )
        }
        refreshServiceSummary()
        scheduleNextDownloads()
    }

    suspend fun resumeDownload(downloadId: Long) {
        val existing = downloadDao.getById(downloadId) ?: return
        if (!DownloadStatus.isPaused(existing.status) && !DownloadStatus.isFailed(existing.status)) return
        pauseFlags.remove(downloadId)
        cancelFlags.remove(downloadId)
        downloadDao.updateState(downloadId, DownloadStatus.QUEUED, "")
        _liveProgress.update { map ->
            map + (
                downloadId to DownloadProgressSnapshot(
                    downloadId = downloadId,
                    status = DownloadStatus.QUEUED,
                    downloadedBytes = existing.downloadedBytes,
                    totalBytes = existing.totalBytes,
                    progressPercent = existing.progressPercent,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L
                )
            )
        }
        scheduleNextDownloads()
    }

    suspend fun retryDownload(downloadId: Long) {
        val existing = downloadDao.getById(downloadId) ?: return
        pauseFlags.remove(downloadId)
        cancelFlags.remove(downloadId)
        // If previous temp file is missing or download was cancelled/corrupt, start clean
        val tempFile = existing.tempFilePath.takeIf { it.isNotBlank() }?.let { File(it) }
        val keepPartial = tempFile != null && tempFile.exists() && tempFile.length() > 0L &&
            !DownloadStatus.isCancelled(existing.status)
        if (!keepPartial) {
            storageManager.deleteTempFile(existing.tempFilePath)
            downloadDao.updateProgress(
                id = downloadId,
                status = DownloadStatus.QUEUED,
                downloadedBytes = 0L,
                totalBytes = existing.totalBytes,
                progressPercent = if (existing.totalBytes > 0L) 0 else -1,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                acceptsRanges = existing.acceptsRanges,
                segmentsCount = 1,
                eTag = existing.eTag,
                lastModified = existing.lastModified,
                tempFilePath = existing.tempFilePath,
                errorMessage = null
            )
        }
        downloadDao.updateState(downloadId, DownloadStatus.QUEUED, "")
        scheduleNextDownloads()
    }

    suspend fun cancelDownload(downloadId: Long) {
        cancelFlags.computeIfAbsent(downloadId) { AtomicBoolean(false) }.set(true)
        activeJobs[downloadId]?.cancel()
        val existing = downloadDao.getById(downloadId)
        if (existing != null) {
            storageManager.deleteTempFile(existing.tempFilePath)
            downloadDao.updateState(downloadId, DownloadStatus.CANCELLED, "Cancelled by user")
        }
        transientContexts.remove(downloadId)
        customDestinations.remove(downloadId)
        _liveProgress.update { it - downloadId }
        notificationManager.cancelNotification(downloadId)
        refreshServiceSummary()
        scheduleNextDownloads()
    }

    suspend fun deleteDownload(item: DownloadEntity, deleteFileFromStorage: Boolean = true) {
        if (DownloadStatus.isActive(item.status) || DownloadStatus.isQueued(item.status)) {
            cancelFlags.computeIfAbsent(item.id) { AtomicBoolean(false) }.set(true)
            activeJobs[item.id]?.cancel()
        }
        if (deleteFileFromStorage) {
            storageManager.deleteStoredFile(item)
        } else {
            storageManager.deleteTempFile(item.tempFilePath)
        }
        transientContexts.remove(item.id)
        customDestinations.remove(item.id)
        _liveProgress.update { it - item.id }
        notificationManager.cancelNotification(item.id)
        downloadDao.deleteById(item.id)
        refreshServiceSummary()
        scheduleNextDownloads()
    }

    suspend fun clearCompleted() {
        val all = downloadDao.getAllSnapshot()
        all.filter { DownloadStatus.isCompleted(it.status) }.forEach { item ->
            notificationManager.cancelNotification(item.id)
            _liveProgress.update { it - item.id }
        }
        downloadDao.clearCompleted()
    }

    suspend fun clearAll() {
        val all = downloadDao.getAllSnapshot()
        all.forEach { item ->
            if (DownloadStatus.isActive(item.status) || DownloadStatus.isQueued(item.status)) {
                cancelFlags.computeIfAbsent(item.id) { AtomicBoolean(false) }.set(true)
                activeJobs[item.id]?.cancel()
            }
            storageManager.deleteTempFile(item.tempFilePath)
            notificationManager.cancelNotification(item.id)
        }
        transientContexts.clear()
        customDestinations.clear()
        _liveProgress.value = emptyMap()
        downloadDao.clearAll()
        refreshServiceSummary()
    }

    fun openDownloadedFile(item: DownloadEntity): Boolean = storageManager.openDownloadedFile(item)

    fun shareDownloadedFile(item: DownloadEntity): Boolean = storageManager.shareDownloadedFile(item)

    fun verifyFileExists(item: DownloadEntity): Boolean = storageManager.verifyFileExists(item)

    fun scheduleNextDownloads() {
        scope.launch {
            scheduleMutex.withLock {
                val maxConcurrent = preferencesProvider().maxSimultaneousDownloads.coerceIn(1, 5)
                val inFlight = downloadDao.getInFlightDownloads()
                val queued = inFlight.filter { DownloadStatus.isQueued(it.status) }

                var runningCount = activeJobs.count { it.value.isActive }
                if (queued.isNotEmpty() && runningCount < maxConcurrent && enableForegroundService) {
                    VeyraDownloadService.ensureRunning(context)
                }

                for (item in queued) {
                    if (runningCount >= maxConcurrent) break
                    if (activeJobs[item.id]?.isActive == true) continue
                    startDownloadJob(item)
                    runningCount++
                }
            }
            refreshServiceSummary()
        }
    }

    private fun startDownloadJob(item: DownloadEntity) {
        val pauseFlag = AtomicBoolean(false)
        val cancelFlag = AtomicBoolean(false)
        pauseFlags[item.id] = pauseFlag
        cancelFlags[item.id] = cancelFlag

        val job = scope.launch {
            try {
                downloadDao.updateState(item.id, DownloadStatus.DOWNLOADING, "")
                val prefs = preferencesProvider()
                val initialSnap = DownloadProgressSnapshot(
                    downloadId = item.id,
                    status = DownloadStatus.DOWNLOADING,
                    downloadedBytes = item.downloadedBytes,
                    totalBytes = item.totalBytes,
                    progressPercent = item.progressPercent,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    segmentsCount = item.segmentsCount
                )
                _liveProgress.update { it + (item.id to initialSnap) }
                notificationManager.showActiveProgress(item, initialSnap, prefs.downloadNotificationsEnabled)
                refreshServiceSummary()

                var latestFileName = item.fileName
                var latestMimeType = item.mimeType
                var latestETag = item.eTag
                var latestLastModified = item.lastModified
                var latestAcceptsRanges = item.acceptsRanges
                val latestTempPath = item.tempFilePath.ifBlank {
                    storageManager.createOrResolveTempFile(item.id, null).absolutePath
                }

                val result = engine.executeTransfer(
                    downloadId = item.id,
                    url = item.url,
                    currentFileName = item.fileName,
                    currentMimeType = item.mimeType,
                    existingTempPath = latestTempPath,
                    existingETag = item.eTag,
                    existingLastModified = item.lastModified,
                    transientHeaders = transientContexts[item.id],
                    preferencesProvider = preferencesProvider,
                    isPauseRequested = { pauseFlag.get() },
                    isCancelRequested = { cancelFlag.get() },
                    onProgress = { progress ->
                        val resolvedName = progress.resolvedFileName ?: latestFileName
                        val resolvedMime = progress.resolvedMimeType ?: latestMimeType
                        val nextETag = progress.eTag ?: latestETag
                        val nextLastModified = progress.lastModified ?: latestLastModified
                        val nextAcceptsRanges = progress.acceptsRanges ?: latestAcceptsRanges
                        if (resolvedName != latestFileName || resolvedMime != latestMimeType) {
                            latestFileName = resolvedName
                            latestMimeType = resolvedMime
                            downloadDao.updateMetadata(
                                id = item.id,
                                fileName = resolvedName,
                                mimeType = resolvedMime,
                                totalBytes = progress.totalBytes,
                                destinationUri = item.destinationUri,
                                tempFilePath = latestTempPath
                            )
                        }
                        latestETag = nextETag
                        latestLastModified = nextLastModified
                        latestAcceptsRanges = nextAcceptsRanges

                        downloadDao.updateProgress(
                            id = item.id,
                            status = DownloadStatus.DOWNLOADING,
                            downloadedBytes = progress.downloadedBytes,
                            totalBytes = progress.totalBytes,
                            progressPercent = progress.progressPercent,
                            speedBytesPerSec = progress.speedBytesPerSec,
                            etaSeconds = progress.etaSeconds,
                            acceptsRanges = latestAcceptsRanges,
                            segmentsCount = progress.segmentsCount,
                            eTag = latestETag,
                            lastModified = latestLastModified,
                            tempFilePath = latestTempPath,
                            errorMessage = null
                        )

                        val snap = DownloadProgressSnapshot(
                            downloadId = item.id,
                            status = DownloadStatus.DOWNLOADING,
                            downloadedBytes = progress.downloadedBytes,
                            totalBytes = progress.totalBytes,
                            progressPercent = progress.progressPercent,
                            speedBytesPerSec = progress.speedBytesPerSec,
                            etaSeconds = progress.etaSeconds,
                            segmentsCount = progress.segmentsCount
                        )
                        _liveProgress.update { it + (item.id to snap) }
                        notificationManager.showActiveProgress(
                            item = item.copy(fileName = latestFileName, mimeType = latestMimeType),
                            snapshot = snap,
                            notificationsEnabled = preferencesProvider().downloadNotificationsEnabled
                        )
                        refreshServiceSummary()
                    }
                )

                // Publish staged file to final scoped storage destination
                val currentPrefs = preferencesProvider()
                val customDocUri = customDestinations.remove(item.id)
                val customTreeUri = if (customDocUri == null && currentPrefs.defaultDownloadLocation == "custom") {
                    currentPrefs.customDownloadTreeUri.takeIf { it.isNotBlank() }
                } else {
                    null
                }
                val preferAppPrivate = currentPrefs.defaultDownloadLocation == "app_private"

                val published = storageManager.publishCompletedFile(
                    tempFile = result.tempFile,
                    desiredFileName = result.finalFileName,
                    mimeType = result.mimeType,
                    customDocumentUri = customDocUri,
                    customTreeUri = customTreeUri,
                    preferAppPrivateFolder = preferAppPrivate
                )

                val completedAt = System.currentTimeMillis()
                downloadDao.markCompleted(
                    id = item.id,
                    fileName = published.finalFileName,
                    mimeType = result.mimeType,
                    finalBytes = published.fileSizeBytes,
                    destinationUri = published.destinationUri,
                    localPath = published.displayPath,
                    completedAt = completedAt
                )

                val completedEntity = item.copy(
                    fileName = published.finalFileName,
                    mimeType = result.mimeType,
                    status = DownloadStatus.COMPLETED,
                    localPath = published.displayPath,
                    destinationUri = published.destinationUri,
                    totalBytes = published.fileSizeBytes,
                    downloadedBytes = published.fileSizeBytes,
                    progressPercent = 100,
                    completedAt = completedAt
                )
                transientContexts.remove(item.id)
                _liveProgress.update { it - item.id }
                notificationManager.showCompleted(
                    item = completedEntity,
                    completionNotificationsEnabled = preferencesProvider().downloadCompletionNotificationsEnabled
                )
            } catch (_: DownloadPausedException) {
                val current = downloadDao.getById(item.id)
                val currentBytes = current?.downloadedBytes ?: item.downloadedBytes
                downloadDao.updateState(item.id, DownloadStatus.PAUSED, "")
                val snap = DownloadProgressSnapshot(
                    downloadId = item.id,
                    status = DownloadStatus.PAUSED,
                    downloadedBytes = currentBytes,
                    totalBytes = current?.totalBytes ?: item.totalBytes,
                    progressPercent = current?.progressPercent ?: item.progressPercent,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L
                )
                _liveProgress.update { it + (item.id to snap) }
                if (current != null) {
                    notificationManager.showActiveProgress(
                        item = current.copy(status = DownloadStatus.PAUSED),
                        snapshot = snap,
                        notificationsEnabled = preferencesProvider().downloadNotificationsEnabled
                    )
                }
            } catch (_: DownloadCancelledException) {
                storageManager.deleteTempFile(item.tempFilePath)
                downloadDao.updateState(item.id, DownloadStatus.CANCELLED, "Cancelled by user")
                transientContexts.remove(item.id)
                customDestinations.remove(item.id)
                _liveProgress.update { it - item.id }
                notificationManager.cancelNotification(item.id)
            } catch (_: CancellationException) {
                if (cancelFlag.get()) {
                    storageManager.deleteTempFile(item.tempFilePath)
                    downloadDao.updateState(item.id, DownloadStatus.CANCELLED, "Cancelled by user")
                    _liveProgress.update { it - item.id }
                    notificationManager.cancelNotification(item.id)
                } else if (pauseFlag.get()) {
                    downloadDao.updateState(item.id, DownloadStatus.PAUSED, "")
                }
            } catch (e: DownloadPolicyBlockedException) {
                val reason = e.message.orEmpty().ifBlank { "Paused due to network or battery policy." }
                downloadDao.updateState(item.id, DownloadStatus.PAUSED, reason)
                val current = downloadDao.getById(item.id)
                if (current != null) {
                    val snap = DownloadProgressSnapshot(
                        downloadId = item.id,
                        status = DownloadStatus.PAUSED,
                        downloadedBytes = current.downloadedBytes,
                        totalBytes = current.totalBytes,
                        progressPercent = current.progressPercent,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        errorMessage = reason
                    )
                    _liveProgress.update { it + (item.id to snap) }
                }
            } catch (e: Throwable) {
                val reason = e.message?.take(220).orEmpty().ifBlank { "Unexpected download error." }
                downloadDao.updateState(item.id, DownloadStatus.FAILED, reason)
                _liveProgress.update { it - item.id }
                val latest = downloadDao.getById(item.id) ?: item
                notificationManager.showFailed(
                    item = latest,
                    reason = reason,
                    completionNotificationsEnabled = preferencesProvider().downloadCompletionNotificationsEnabled
                )
            } finally {
                activeJobs.remove(item.id)
                pauseFlags.remove(item.id)
                cancelFlags.remove(item.id)
                refreshServiceSummary()
                scheduleNextDownloads()
            }
        }
        activeJobs[item.id] = job
    }

    private suspend fun refreshServiceSummary() {
        val inFlight = downloadDao.getInFlightDownloads()
        val active = inFlight.filter { DownloadStatus.isActive(it.status) }
        val queued = inFlight.filter { DownloadStatus.isQueued(it.status) }
        val primary = active.firstOrNull()
        val livePrimary = primary?.let { _liveProgress.value[it.id] }
        _serviceSummary.value = DownloadServiceSummary(
            activeCount = active.size,
            queuedCount = queued.size,
            primaryFileName = primary?.fileName,
            primaryPercent = livePrimary?.progressPercent ?: primary?.progressPercent ?: -1
        )
    }

    internal fun engineForSubsystems(): DownloadEngine = engine

    companion object {
        @Volatile
        private var instance: DownloadManagerRepository? = null

        @Volatile
        private var latestPrefs: BrowserPreferences = BrowserPreferences()

        fun updateCachedPreferences(prefs: BrowserPreferences) {
            latestPrefs = prefs
        }

        fun cachedPreferences(): BrowserPreferences = latestPrefs

        fun getInstance(context: Context): DownloadManagerRepository {
            return instance ?: synchronized(this) {
                instance ?: run {
                    val appContext = context.applicationContext
                    val db = AuraDatabase.getInstance(appContext)
                    val prefsRepo = BrowserPreferencesRepository(appContext)
                    // Keep latest preferences mirrored for background service/receiver actions
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        prefsRepo.preferencesFlow.collect { latestPrefs = it }
                    }
                    val storage = DownloadStorageManager(appContext)
                    val engine = DownloadEngine(
                        storageManager = storage,
                        networkChecker = AndroidNetworkPolicyChecker(appContext)
                    )
                    val notifications = DownloadNotificationManager(appContext)
                    DownloadManagerRepository(
                        context = appContext,
                        downloadDao = db.downloadDao(),
                        storageManager = storage,
                        engine = engine,
                        notificationManager = notifications,
                        preferencesProvider = { latestPrefs }
                    ).also { instance = it }
                }
            }
        }
    }
}
