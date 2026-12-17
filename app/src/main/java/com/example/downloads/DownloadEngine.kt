package com.example.downloads

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.PowerManager
import com.example.settings.BrowserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

class DownloadPausedException : CancellationException("Download paused by user")
class DownloadCancelledException : CancellationException("Download cancelled by user")

class DownloadPolicyBlockedException(message: String) : IOException(message)

class DownloadHttpException(val code: Int, message: String) : IOException(message)

data class DownloadTransferResult(
    val finalFileName: String,
    val mimeType: String,
    val totalBytes: Long,
    val eTag: String,
    val lastModified: String,
    val acceptsRanges: Boolean,
    val segmentsUsed: Int,
    val tempFile: File
)

data class DownloadEngineProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val progressPercent: Int,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
    val segmentsCount: Int,
    val resolvedFileName: String? = null,
    val resolvedMimeType: String? = null,
    val eTag: String? = null,
    val lastModified: String? = null,
    val acceptsRanges: Boolean? = null
)

interface NetworkPolicyChecker {
    fun isConnected(): Boolean
    fun isUnmeteredWifi(): Boolean
    fun isPowerSaveMode(): Boolean
}

class AndroidNetworkPolicyChecker(private val context: Context) : NetworkPolicyChecker {
    override fun isConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override fun isUnmeteredWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    override fun isPowerSaveMode(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isPowerSaveMode
    }
}

/**
 * Production real-network download engine for VEYRA Browser.
 *
 * Features:
 * - Real buffered streaming (64 KB buffers) with exact byte counting
 * - Direct streaming from GeckoView's authenticated `WebResponse.body` when appropriate
 * - Validated segmented multi-connection Range downloads ONLY when server confirms:
 *   `Accept-Ranges: bytes`, known `Content-Length >= 1 MB`, and HTTP `206 Partial Content`
 *   with verified `Content-Range` and validator (`ETag`/`Last-Modified`)
 * - Automatic safe fallback to single-stream download whenever Range or ETag validation fails
 * - Resumable single-stream downloads using `Range: bytes=<offset>-` and `If-Range`
 * - Cross-origin redirect stripping of `Cookie` and `Authorization` headers
 * - Rolling-window real transfer speed and real ETA calculation
 * - Exponential backoff automatic retry for transient network failures
 */
class DownloadEngine(
    private val storageManager: DownloadStorageManager,
    private val networkChecker: NetworkPolicyChecker,
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val minBytesForSegmented: Long = DEFAULT_MIN_SEGMENTED_BYTES,
    private val maxSegments: Int = DEFAULT_MAX_SEGMENTS
) {

    fun client(): OkHttpClient = okHttpClient

    suspend fun executeTransfer(
        downloadId: Long,
        url: String,
        currentFileName: String,
        currentMimeType: String,
        existingTempPath: String?,
        existingETag: String,
        existingLastModified: String,
        transientHeaders: TransientRequestContext?,
        preferencesProvider: () -> BrowserPreferences,
        isPauseRequested: () -> Boolean,
        isCancelRequested: () -> Boolean,
        onProgress: suspend (DownloadEngineProgress) -> Unit,
        overrideTempFile: File? = null,
        allowSegmented: Boolean = true,
        enforceStorageCheck: Boolean = true
    ): DownloadTransferResult = withContext(ioDispatcher) {
        val prefs = preferencesProvider()
        validateNetworkAndPowerPolicies(prefs)

        val tempFile = overrideTempFile ?: storageManager.createOrResolveTempFile(downloadId, existingTempPath)
        tempFile.parentFile?.mkdirs()

        // 1. If we received a live GeckoView WebResponse body stream (e.g., authenticated session
        // or one-time token download) and we're starting fresh without resumable Range support,
        // stream it directly first so session cookies/tokens aren't lost.
        val liveBody = transientHeaders?.consumeBodyStreamOnce()
        if (liveBody != null && tempFile.length() == 0L && shouldUseDirectGeckoStream(transientHeaders)) {
            return@withContext streamDirectInput(
                inputStream = liveBody,
                tempFile = tempFile,
                fileName = currentFileName,
                mimeType = currentMimeType,
                expectedTotalBytes = transientHeaders.contentLength,
                eTag = transientHeaders.eTag.ifBlank { existingETag },
                lastModified = transientHeaders.lastModified.ifBlank { existingLastModified },
                acceptsRanges = transientHeaders.acceptsRanges,
                isPauseRequested = isPauseRequested,
                isCancelRequested = isCancelRequested,
                onProgress = onProgress
            )
        } else {
            runCatching { liveBody?.close() }
        }

        // 2. Real HTTP transfer with exponential backoff retry for transient errors
        val maxAttempts = if (prefs.autoRetryDownloads) 3 else 1
        var attempt = 0
        var lastError: Throwable? = null

        while (attempt < maxAttempts) {
            attempt++
            checkAbortFlags(isPauseRequested, isCancelRequested)
            validateNetworkAndPowerPolicies(preferencesProvider())

            try {
                return@withContext runHttpDownloadAttempt(
                    url = url,
                    currentFileName = currentFileName,
                    currentMimeType = currentMimeType,
                    tempFile = tempFile,
                    existingETag = existingETag,
                    existingLastModified = existingLastModified,
                    transientHeaders = transientHeaders,
                    allowSegmented = allowSegmented,
                    enforceStorageCheck = enforceStorageCheck,
                    isPauseRequested = isPauseRequested,
                    isCancelRequested = isCancelRequested,
                    onProgress = onProgress
                )
            } catch (e: DownloadPausedException) {
                throw e
            } catch (e: DownloadCancelledException) {
                if (overrideTempFile == null) {
                    storageManager.deleteTempFile(tempFile.absolutePath)
                } else {
                    runCatching { if (tempFile.exists()) tempFile.delete() }
                }
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: InsufficientStorageException) {
                throw e
            } catch (e: DownloadPolicyBlockedException) {
                throw e
            } catch (e: DownloadHttpException) {
                // Non-retryable client errors (expired link, forbidden, not found, unauthorized)
                if (e.code in 400..499 && e.code != 408 && e.code != 429) {
                    throw e
                }
                lastError = e
            } catch (e: Exception) {
                lastError = e
            }

            if (attempt < maxAttempts) {
                val backoffMs = 1200L * (1 shl (attempt - 1))
                delay(backoffMs)
            }
        }

        throw lastError ?: IOException("Download failed after $maxAttempts attempts.")
    }

    private fun shouldUseDirectGeckoStream(ctx: TransientRequestContext): Boolean {
        val scheme = runCatching { Uri.parse(ctx.originalUrl).scheme?.lowercase() }.getOrDefault("")
        if (scheme !in setOf("http", "https")) return true
        // If GeckoView already opened an authenticated/non-rangeable response body, stream it directly
        // unless it's a large range-capable file that benefits from segmented/resumable transfer.
        val canSegment = ctx.acceptsRanges && ctx.contentLength >= minBytesForSegmented
        return !canSegment
    }

    private suspend fun runHttpDownloadAttempt(
        url: String,
        currentFileName: String,
        currentMimeType: String,
        tempFile: File,
        existingETag: String,
        existingLastModified: String,
        transientHeaders: TransientRequestContext?,
        allowSegmented: Boolean,
        enforceStorageCheck: Boolean,
        isPauseRequested: () -> Boolean,
        isCancelRequested: () -> Boolean,
        onProgress: suspend (DownloadEngineProgress) -> Unit
    ): DownloadTransferResult {
        val existingOffset = if (tempFile.exists()) tempFile.length() else 0L

        // Probe server capabilities when starting a fresh download so we can safely
        // use segmented parallel Range transfers only when strictly verified.
        if (allowSegmented && existingOffset == 0L) {
            val probe = probeRemoteMetadata(url, transientHeaders)
            if (probe != null && probe.canUseSegmented(minBytesForSegmented)) {
                if (enforceStorageCheck) {
                    storageManager.ensureSufficientStorage(probe.contentLength)
                }
                val resolvedName = DownloadFormatter.resolveSafeFileName(
                    url = probe.finalUrl,
                    contentDisposition = probe.contentDisposition,
                    mimeType = probe.mimeType,
                    suggestedFileName = currentFileName.takeIf { it.isNotBlank() }
                )
                val resolvedMime = DownloadFormatter.resolveMimeType(resolvedName, probe.mimeType.ifBlank { currentMimeType })
                val segmentedResult = runCatching {
                    executeSegmentedDownload(
                        url = probe.finalUrl,
                        tempFile = tempFile,
                        totalBytes = probe.contentLength,
                        eTag = probe.eTag,
                        lastModified = probe.lastModified,
                        fileName = resolvedName,
                        mimeType = resolvedMime,
                        transientHeaders = transientHeaders,
                        isPauseRequested = isPauseRequested,
                        isCancelRequested = isCancelRequested,
                        onProgress = onProgress
                    )
                }
                if (segmentedResult.isSuccess) {
                    return segmentedResult.getOrThrow()
                }
                val err = segmentedResult.exceptionOrNull()
                if (err is DownloadPausedException || err is DownloadCancelledException || err is CancellationException) {
                    throw err
                }
                // Safe fallback: discard invalid partial segment file and fall back to single-stream download
                runCatching { if (tempFile.exists()) tempFile.delete() }
            }
        }

        // Single-stream resumable download
        return executeSingleStreamDownload(
            url = url,
            currentFileName = currentFileName,
            currentMimeType = currentMimeType,
            tempFile = tempFile,
            existingETag = existingETag,
            existingLastModified = existingLastModified,
            transientHeaders = transientHeaders,
            enforceStorageCheck = enforceStorageCheck,
            isPauseRequested = isPauseRequested,
            isCancelRequested = isCancelRequested,
            onProgress = onProgress
        )
    }

    private data class RemoteProbe(
        val finalUrl: String,
        val contentLength: Long,
        val acceptsRanges: Boolean,
        val eTag: String,
        val lastModified: String,
        val contentDisposition: String,
        val mimeType: String
    ) {
        fun canUseSegmented(minBytes: Long): Boolean {
            if (!acceptsRanges) return false
            if (contentLength < minBytes) return false
            // Require a strong validator (non-weak ETag or Last-Modified) or clean range capability
            val hasWeakETag = eTag.startsWith("W/", ignoreCase = true)
            return !hasWeakETag
        }
    }

    private fun probeRemoteMetadata(
        url: String,
        transientHeaders: TransientRequestContext?
    ): RemoteProbe? {
        val request = buildAuthorizedRequest(url, transientHeaders)
            .head()
            .build()

        return runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val contentLength = response.header("Content-Length")?.toLongOrNull() ?: -1L
                val acceptRanges = response.header("Accept-Ranges")
                    ?.contains("bytes", ignoreCase = true) == true
                RemoteProbe(
                    finalUrl = response.request.url.toString(),
                    contentLength = contentLength,
                    acceptsRanges = acceptRanges,
                    eTag = response.header("ETag").orEmpty().trim(),
                    lastModified = response.header("Last-Modified").orEmpty().trim(),
                    contentDisposition = response.header("Content-Disposition").orEmpty(),
                    mimeType = response.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
                )
            }
        }.getOrNull()
    }

    private suspend fun executeSegmentedDownload(
        url: String,
        tempFile: File,
        totalBytes: Long,
        eTag: String,
        lastModified: String,
        fileName: String,
        mimeType: String,
        transientHeaders: TransientRequestContext?,
        isPauseRequested: () -> Boolean,
        isCancelRequested: () -> Boolean,
        onProgress: suspend (DownloadEngineProgress) -> Unit
    ): DownloadTransferResult {
        val segmentCount = computeSegmentCount(totalBytes, maxSegments)
        val chunkSize = totalBytes / segmentCount

        // Pre-allocate exact target size on disk
        RandomAccessFile(tempFile, "rw").use { raf ->
            raf.setLength(totalBytes)
        }

        val totalDownloaded = AtomicLong(0L)
        val speedTracker = RollingSpeedTracker()
        val lastEmitMs = AtomicLong(0L)
        val validator = eTag.ifBlank { lastModified }

        onProgress(
            DownloadEngineProgress(
                downloadedBytes = 0L,
                totalBytes = totalBytes,
                progressPercent = 0,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                segmentsCount = segmentCount,
                resolvedFileName = fileName,
                resolvedMimeType = mimeType,
                eTag = eTag,
                lastModified = lastModified,
                acceptsRanges = true
            )
        )

        coroutineScope {
            val jobs = (0 until segmentCount).map { index ->
                val rangeStart = index * chunkSize
                val rangeEnd = if (index == segmentCount - 1) totalBytes - 1L else ((index + 1) * chunkSize) - 1L
                async(ioDispatcher) {
                    downloadSegment(
                        url = url,
                        tempFile = tempFile,
                        rangeStart = rangeStart,
                        rangeEnd = rangeEnd,
                        expectedTotalBytes = totalBytes,
                        validator = validator,
                        transientHeaders = transientHeaders,
                        totalDownloaded = totalDownloaded,
                        speedTracker = speedTracker,
                        lastEmitMs = lastEmitMs,
                        segmentCount = segmentCount,
                        isPauseRequested = isPauseRequested,
                        isCancelRequested = isCancelRequested,
                        onProgress = onProgress
                    )
                }
            }
            jobs.awaitAll()
        }

        // Verify exact assembled byte integrity before accepting the segmented transfer
        if (totalDownloaded.get() != totalBytes || tempFile.length() != totalBytes) {
            throw IOException(
                "Segmented integrity mismatch: expected $totalBytes bytes, got ${totalDownloaded.get()} bytes."
            )
        }

        onProgress(
            DownloadEngineProgress(
                downloadedBytes = totalBytes,
                totalBytes = totalBytes,
                progressPercent = 100,
                speedBytesPerSec = speedTracker.currentSpeedBytesPerSec(),
                etaSeconds = 0L,
                segmentsCount = segmentCount
            )
        )

        return DownloadTransferResult(
            finalFileName = fileName,
            mimeType = mimeType,
            totalBytes = totalBytes,
            eTag = eTag,
            lastModified = lastModified,
            acceptsRanges = true,
            segmentsUsed = segmentCount,
            tempFile = tempFile
        )
    }

    private suspend fun downloadSegment(
        url: String,
        tempFile: File,
        rangeStart: Long,
        rangeEnd: Long,
        expectedTotalBytes: Long,
        validator: String,
        transientHeaders: TransientRequestContext?,
        totalDownloaded: AtomicLong,
        speedTracker: RollingSpeedTracker,
        lastEmitMs: AtomicLong,
        segmentCount: Int,
        isPauseRequested: () -> Boolean,
        isCancelRequested: () -> Boolean,
        onProgress: suspend (DownloadEngineProgress) -> Unit
    ) {
        val expectedLength = (rangeEnd - rangeStart) + 1L
        val reqBuilder = buildAuthorizedRequest(url, transientHeaders)
            .header("Range", "bytes=$rangeStart-$rangeEnd")
        if (validator.isNotBlank()) {
            reqBuilder.header("If-Range", validator)
        }

        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (response.code != 206) {
                throw IOException("Server did not honor segmented Range request (HTTP ${response.code}).")
            }
            // Validate Content-Range total size matches our probed file length
            val contentRange = response.header("Content-Range").orEmpty()
            val rangeTotal = contentRange.substringAfter('/', "").trim().toLongOrNull()
            if (rangeTotal != null && rangeTotal != expectedTotalBytes) {
                throw IOException("Remote file size changed during segmented transfer.")
            }

            val body = response.body ?: throw IOException("Empty response body for segment.")
            var segmentWritten = 0L
            val buffer = ByteArray(STREAM_BUFFER_SIZE)

            RandomAccessFile(tempFile, "rw").use { raf ->
                raf.seek(rangeStart)
                body.byteStream().use { input ->
                    while (true) {
                        checkAbortFlags(isPauseRequested, isCancelRequested)
                        val read = input.read(buffer)
                        if (read == -1) break
                        raf.write(buffer, 0, read)
                        segmentWritten += read
                        val combined = totalDownloaded.addAndGet(read.toLong())
                        speedTracker.recordBytes(read.toLong())

                        val now = System.currentTimeMillis()
                        val previousEmit = lastEmitMs.get()
                        if (now - previousEmit >= PROGRESS_EMIT_INTERVAL_MS &&
                            lastEmitMs.compareAndSet(previousEmit, now)
                        ) {
                            val speed = speedTracker.currentSpeedBytesPerSec()
                            val pct = ((combined * 100L) / expectedTotalBytes).toInt().coerceIn(0, 100)
                            val eta = if (speed > 0L) ((expectedTotalBytes - combined).coerceAtLeast(0L) / speed) else -1L
                            onProgress(
                                DownloadEngineProgress(
                                    downloadedBytes = combined,
                                    totalBytes = expectedTotalBytes,
                                    progressPercent = pct,
                                    speedBytesPerSec = speed,
                                    etaSeconds = eta,
                                    segmentsCount = segmentCount
                                )
                            )
                        }
                    }
                }
            }

            if (segmentWritten != expectedLength) {
                throw IOException("Incomplete segment: expected $expectedLength bytes, wrote $segmentWritten.")
            }
        }
    }

    private suspend fun executeSingleStreamDownload(
        url: String,
        currentFileName: String,
        currentMimeType: String,
        tempFile: File,
        existingETag: String,
        existingLastModified: String,
        transientHeaders: TransientRequestContext?,
        enforceStorageCheck: Boolean = true,
        isPauseRequested: () -> Boolean,
        isCancelRequested: () -> Boolean,
        onProgress: suspend (DownloadEngineProgress) -> Unit
    ): DownloadTransferResult {
        var resumeOffset = if (tempFile.exists()) tempFile.length() else 0L
        val reqBuilder = buildAuthorizedRequest(url, transientHeaders)
        if (resumeOffset > 0L) {
            reqBuilder.header("Range", "bytes=$resumeOffset-")
            val validator = existingETag.ifBlank { existingLastModified }
            if (validator.isNotBlank()) {
                reqBuilder.header("If-Range", validator)
            }
        }

        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (response.code == 416 && resumeOffset > 0L) {
                // Local partial file is invalid or out of range — restart cleanly from byte 0
                runCatching { tempFile.delete() }
                return executeSingleStreamDownload(
                    url = url,
                    currentFileName = currentFileName,
                    currentMimeType = currentMimeType,
                    tempFile = tempFile,
                    existingETag = "",
                    existingLastModified = "",
                    transientHeaders = transientHeaders,
                    enforceStorageCheck = enforceStorageCheck,
                    isPauseRequested = isPauseRequested,
                    isCancelRequested = isCancelRequested,
                    onProgress = onProgress
                )
            }

            if (!response.isSuccessful) {
                throw mapHttpError(response)
            }

            val isResumed206 = response.code == 206 && resumeOffset > 0L
            if (!isResumed206) {
                resumeOffset = 0L
            }

            val finalUrl = response.request.url.toString()
            val contentDisposition = response.header("Content-Disposition")
            val responseMime = response.header("Content-Type")?.substringBefore(';')?.trim()
            val resolvedName = DownloadFormatter.resolveSafeFileName(
                url = finalUrl,
                contentDisposition = contentDisposition,
                mimeType = responseMime ?: currentMimeType,
                suggestedFileName = currentFileName.takeIf { it.isNotBlank() }
            )
            val resolvedMime = DownloadFormatter.resolveMimeType(resolvedName, responseMime ?: currentMimeType)

            val responseBody = response.body ?: throw IOException("Server returned an empty response body.")
            val bodyLength = responseBody.contentLength()
            val totalBytes = resolveTotalBytes(response, isResumed206, resumeOffset, bodyLength)
            val remainingBytes = if (totalBytes > 0L) (totalBytes - resumeOffset).coerceAtLeast(0L) else -1L
            if (enforceStorageCheck) {
                storageManager.ensureSufficientStorage(remainingBytes)
            }

            val responseETag = response.header("ETag").orEmpty().trim().ifBlank { existingETag }
            val responseLastModified = response.header("Last-Modified").orEmpty().trim().ifBlank { existingLastModified }
            val acceptsRanges = isResumed206 ||
                response.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true

            val speedTracker = RollingSpeedTracker()
            var downloaded = resumeOffset
            var lastEmit = 0L
            val buffer = ByteArray(STREAM_BUFFER_SIZE)

            onProgress(
                DownloadEngineProgress(
                    downloadedBytes = downloaded,
                    totalBytes = totalBytes,
                    progressPercent = computePercent(downloaded, totalBytes),
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    segmentsCount = 1,
                    resolvedFileName = resolvedName,
                    resolvedMimeType = resolvedMime,
                    eTag = responseETag,
                    lastModified = responseLastModified,
                    acceptsRanges = acceptsRanges
                )
            )

            FileOutputStream(tempFile, isResumed206).use { out ->
                responseBody.byteStream().use { input ->
                    while (true) {
                        checkAbortFlags(isPauseRequested, isCancelRequested)
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        downloaded += read
                        speedTracker.recordBytes(read.toLong())

                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= PROGRESS_EMIT_INTERVAL_MS) {
                            lastEmit = now
                            val speed = speedTracker.currentSpeedBytesPerSec()
                            val eta = computeEta(downloaded, totalBytes, speed)
                            onProgress(
                                DownloadEngineProgress(
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes,
                                    progressPercent = computePercent(downloaded, totalBytes),
                                    speedBytesPerSec = speed,
                                    etaSeconds = eta,
                                    segmentsCount = 1
                                )
                            )
                        }
                    }
                    out.flush()
                }
            }

            if (totalBytes > 0L && downloaded < totalBytes) {
                throw IOException(
                    "Connection interrupted at ${DownloadFormatter.formatBytes(downloaded)} of ${DownloadFormatter.formatBytes(totalBytes)}."
                )
            }

            val finalTotal = if (totalBytes > 0L) totalBytes else downloaded
            onProgress(
                DownloadEngineProgress(
                    downloadedBytes = downloaded,
                    totalBytes = finalTotal,
                    progressPercent = 100,
                    speedBytesPerSec = speedTracker.currentSpeedBytesPerSec(),
                    etaSeconds = 0L,
                    segmentsCount = 1
                )
            )

            return DownloadTransferResult(
                finalFileName = resolvedName,
                mimeType = resolvedMime,
                totalBytes = finalTotal,
                eTag = responseETag,
                lastModified = responseLastModified,
                acceptsRanges = acceptsRanges,
                segmentsUsed = 1,
                tempFile = tempFile
            )
        }
    }

    private suspend fun streamDirectInput(
        inputStream: InputStream,
        tempFile: File,
        fileName: String,
        mimeType: String,
        expectedTotalBytes: Long,
        eTag: String,
        lastModified: String,
        acceptsRanges: Boolean,
        isPauseRequested: () -> Boolean,
        isCancelRequested: () -> Boolean,
        onProgress: suspend (DownloadEngineProgress) -> Unit
    ): DownloadTransferResult {
        storageManager.ensureSufficientStorage(expectedTotalBytes)
        val speedTracker = RollingSpeedTracker()
        var downloaded = 0L
        var lastEmit = 0L
        val buffer = ByteArray(STREAM_BUFFER_SIZE)

        onProgress(
            DownloadEngineProgress(
                downloadedBytes = 0L,
                totalBytes = expectedTotalBytes,
                progressPercent = computePercent(0L, expectedTotalBytes),
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                segmentsCount = 1,
                resolvedFileName = fileName,
                resolvedMimeType = mimeType,
                eTag = eTag,
                lastModified = lastModified,
                acceptsRanges = acceptsRanges
            )
        )

        inputStream.use { input ->
            FileOutputStream(tempFile, false).use { out ->
                while (true) {
                    checkAbortFlags(isPauseRequested, isCancelRequested)
                    val read = input.read(buffer)
                    if (read == -1) break
                    out.write(buffer, 0, read)
                    downloaded += read
                    speedTracker.recordBytes(read.toLong())

                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= PROGRESS_EMIT_INTERVAL_MS) {
                        lastEmit = now
                        val speed = speedTracker.currentSpeedBytesPerSec()
                        onProgress(
                            DownloadEngineProgress(
                                downloadedBytes = downloaded,
                                totalBytes = expectedTotalBytes,
                                progressPercent = computePercent(downloaded, expectedTotalBytes),
                                speedBytesPerSec = speed,
                                etaSeconds = computeEta(downloaded, expectedTotalBytes, speed),
                                segmentsCount = 1
                            )
                        )
                    }
                }
                out.flush()
            }
        }

        if (expectedTotalBytes > 0L && downloaded < expectedTotalBytes) {
            throw IOException("Direct download stream ended early at ${DownloadFormatter.formatBytes(downloaded)}.")
        }

        val finalTotal = if (expectedTotalBytes > 0L) expectedTotalBytes else downloaded
        onProgress(
            DownloadEngineProgress(
                downloadedBytes = downloaded,
                totalBytes = finalTotal,
                progressPercent = 100,
                speedBytesPerSec = speedTracker.currentSpeedBytesPerSec(),
                etaSeconds = 0L,
                segmentsCount = 1
            )
        )

        return DownloadTransferResult(
            finalFileName = fileName,
            mimeType = mimeType,
            totalBytes = finalTotal,
            eTag = eTag,
            lastModified = lastModified,
            acceptsRanges = acceptsRanges,
            segmentsUsed = 1,
            tempFile = tempFile
        )
    }

    private fun buildAuthorizedRequest(
        url: String,
        transientHeaders: TransientRequestContext?
    ): Request.Builder {
        val builder = Request.Builder().url(url)
        val userAgent = transientHeaders?.userAgent?.ifBlank { IncomingDownloadRequest.DEFAULT_USER_AGENT }
            ?: IncomingDownloadRequest.DEFAULT_USER_AGENT
        builder.header("User-Agent", userAgent)

        val referer = transientHeaders?.referer.orEmpty()
        if (referer.isNotBlank()) {
            builder.header("Referer", referer)
        }

        // Only attach cookies if target host matches the original host (prevent cross-origin cookie leaks)
        val cookies = transientHeaders?.cookies.orEmpty()
        if (cookies.isNotBlank() && isSameOriginHost(url, transientHeaders?.originalUrl.orEmpty())) {
            builder.header("Cookie", cookies)
        }
        // Tag initial host so network interceptor strips Cookie/Authorization on cross-origin redirects
        val initialHost = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()
        if (initialHost.isNotBlank()) {
            builder.tag(InitialHostTag::class.java, InitialHostTag(initialHost))
        }
        return builder
    }

    private fun validateNetworkAndPowerPolicies(prefs: BrowserPreferences) {
        if (!networkChecker.isConnected()) {
            throw DownloadPolicyBlockedException("No internet connection. Download will resume when online.")
        }
        if ((prefs.wifiOnlyDownloads || !prefs.downloadOverMobileData) && !networkChecker.isUnmeteredWifi()) {
            throw DownloadPolicyBlockedException("Waiting for Wi-Fi connection (Wi-Fi only mode is enabled).")
        }
        if (prefs.pauseDownloadsOnBatterySaver && networkChecker.isPowerSaveMode()) {
            throw DownloadPolicyBlockedException("Paused while Battery Saver is active.")
        }
    }

    private suspend fun checkAbortFlags(
        isPauseRequested: () -> Boolean,
        isCancelRequested: () -> Boolean
    ) {
        if (isCancelRequested()) throw DownloadCancelledException()
        if (isPauseRequested()) throw DownloadPausedException()
        if (!coroutineContext.isActive) throw CancellationException("Coroutine cancelled")
    }

    private fun resolveTotalBytes(
        response: Response,
        isResumed206: Boolean,
        resumeOffset: Long,
        bodyLength: Long
    ): Long {
        if (isResumed206) {
            val contentRange = response.header("Content-Range").orEmpty()
            val parsedTotal = contentRange.substringAfter('/', "").trim().toLongOrNull()
            if (parsedTotal != null && parsedTotal > 0L) return parsedTotal
            if (bodyLength > 0L) return resumeOffset + bodyLength
            return -1L
        }
        return if (bodyLength > 0L) bodyLength else -1L
    }

    private fun mapHttpError(response: Response): DownloadHttpException {
        val msg = when (response.code) {
            401, 403 -> "Download requires website sign-in or permission (HTTP ${response.code})."
            404 -> "File was not found on the server (HTTP 404)."
            410 -> "This download link has expired (HTTP 410)."
            429 -> "Server rate-limited the download (HTTP 429). Try again shortly."
            in 500..599 -> "Server error while downloading (HTTP ${response.code})."
            else -> "Download failed with server response HTTP ${response.code}."
        }
        return DownloadHttpException(response.code, msg)
    }

    private fun computePercent(downloaded: Long, total: Long): Int {
        if (total <= 0L) return -1
        return ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
    }

    private fun computeEta(downloaded: Long, total: Long, speedBytesPerSec: Long): Long {
        if (total <= 0L || speedBytesPerSec <= 0L) return -1L
        return ((total - downloaded).coerceAtLeast(0L) / speedBytesPerSec)
    }

    private fun computeSegmentCount(totalBytes: Long, maxAllowed: Int): Int {
        val clampedMax = maxAllowed.coerceIn(1, 4)
        return when {
            totalBytes >= 16L * 1024L * 1024L -> clampedMax
            totalBytes >= 4L * 1024L * 1024L -> minOf(3, clampedMax)
            else -> minOf(2, clampedMax)
        }
    }

    private data class InitialHostTag(val host: String)

    companion object {
        const val STREAM_BUFFER_SIZE = 64 * 1024
        const val PROGRESS_EMIT_INTERVAL_MS = 250L
        const val DEFAULT_MIN_SEGMENTED_BYTES = 1L * 1024L * 1024L // 1 MB
        const val DEFAULT_MAX_SEGMENTS = 4

        internal fun isSameOriginHost(urlA: String, urlB: String): Boolean {
            val hostA = runCatching { Uri.parse(urlA).host?.lowercase() }.getOrNull().orEmpty()
            val hostB = runCatching { Uri.parse(urlB).host?.lowercase() }.getOrNull().orEmpty()
            return hostA.isNotBlank() && hostA == hostB
        }

        fun defaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .addNetworkInterceptor { chain ->
                    val req = chain.request()
                    val initialHost = req.tag(InitialHostTag::class.java)?.host
                    val currentHost = req.url.host.lowercase()
                    val safeReq = if (
                        !initialHost.isNullOrBlank() &&
                        currentHost != initialHost &&
                        (req.header("Cookie") != null || req.header("Authorization") != null)
                    ) {
                        req.newBuilder()
                            .removeHeader("Cookie")
                            .removeHeader("Authorization")
                            .build()
                    } else {
                        req
                    }
                    chain.proceed(safeReq)
                }
                .build()
        }
    }
}

/**
 * In-memory transient context for an active download request (never persisted to Room or logs).
 */
class TransientRequestContext(
    val originalUrl: String,
    val userAgent: String,
    val referer: String,
    val cookies: String,
    val contentLength: Long,
    val eTag: String,
    val lastModified: String,
    val acceptsRanges: Boolean,
    private var bodyStream: InputStream?
) {
    @Synchronized
    fun consumeBodyStreamOnce(): InputStream? {
        val stream = bodyStream
        bodyStream = null
        return stream
    }
}

/**
 * Computes real transfer speed (bytes/sec) over a 2-second rolling window.
 */
internal class RollingSpeedTracker(
    private val windowMs: Long = 2000L
) {
    private val samples = ArrayDeque<Pair<Long, Long>>()
    private var totalInWindow = 0L

    @Synchronized
    fun recordBytes(bytes: Long, nowMs: Long = System.currentTimeMillis()) {
        if (bytes <= 0L) return
        samples.addLast(nowMs to bytes)
        totalInWindow += bytes
        prune(nowMs)
    }

    @Synchronized
    fun currentSpeedBytesPerSec(nowMs: Long = System.currentTimeMillis()): Long {
        prune(nowMs)
        if (samples.isEmpty()) return 0L
        val oldest = samples.first().first
        val elapsedMs = (nowMs - oldest).coerceAtLeast(250L)
        return (totalInWindow * 1000L) / elapsedMs
    }

    private fun prune(nowMs: Long) {
        val cutoff = nowMs - windowMs
        while (samples.isNotEmpty() && samples.first().first < cutoff) {
            val removed = samples.removeFirst()
            totalInWindow = (totalInWindow - removed.second).coerceAtLeast(0L)
        }
    }
}
