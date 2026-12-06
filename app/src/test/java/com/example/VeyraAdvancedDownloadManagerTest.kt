package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AuraDatabase
import com.example.database.DownloadEntity
import com.example.downloads.AndroidPackageFormat
import com.example.downloads.ApkInstallEvent
import com.example.downloads.ApkInstallResultReceiver
import com.example.downloads.DownloadEngine
import com.example.downloads.DownloadFileCategory
import com.example.downloads.DownloadFormatter
import com.example.downloads.DownloadHttpException
import com.example.downloads.DownloadManagerRepository
import com.example.downloads.DownloadNotificationManager
import com.example.downloads.DownloadPausedException
import com.example.downloads.DownloadPolicyBlockedException
import com.example.downloads.DownloadStatus
import com.example.downloads.DownloadStorageManager
import com.example.downloads.IncomingDownloadRequest
import com.example.downloads.NetworkPolicyChecker
import com.example.downloads.TransientRequestContext
import com.example.downloads.VeyraApkInstaller
import com.example.settings.BrowserPreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraAdvancedDownloadManagerTest {

    private lateinit var context: Context
    private lateinit var database: AuraDatabase
    private lateinit var storageManager: DownloadStorageManager
    private lateinit var testServer: LocalHttpDownloadServer

    private class FakeNetworkChecker(
        var connected: Boolean = true,
        var wifi: Boolean = true,
        var powerSave: Boolean = false
    ) : NetworkPolicyChecker {
        override fun isConnected(): Boolean = connected
        override fun isUnmeteredWifi(): Boolean = wifi
        override fun isPowerSaveMode(): Boolean = powerSave
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AuraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storageManager = DownloadStorageManager(context)
        testServer = LocalHttpDownloadServer()
        testServer.start()
    }

    @After
    fun tearDown() {
        testServer.stop()
        database.close()
        storageManager.tempStagingDirectory().deleteRecursively()
    }

    @Test
    fun filenameSanitization_blocksTraversalAndParsesContentDisposition() {
        val traversed = DownloadFormatter.sanitizeFileName("../../evil\\..\\payload\u0000.apk")
        assertFalse(traversed.contains(".."))
        assertFalse(traversed.contains("/"))
        assertFalse(traversed.contains("\\"))
        assertEquals("payload.apk", traversed)

        val rfc5987 = DownloadFormatter.resolveSafeFileName(
            url = "https://cdn.example.com/dl?id=42",
            contentDisposition = "attachment; filename*=UTF-8''Quarterly%20Report%202026.pdf",
            mimeType = "application/pdf"
        )
        assertEquals("Quarterly Report 2026.pdf", rfc5987)

        val rfc6266 = DownloadFormatter.resolveSafeFileName(
            url = "https://cdn.example.com/get",
            contentDisposition = "attachment; filename=\"../release-v2.apk\"",
            mimeType = "application/vnd.android.package-archive"
        )
        assertEquals("release-v2.apk", rfc6266)

        val existing = setOf("notes.pdf", "notes (1).pdf")
        assertEquals("notes (2).pdf", DownloadFormatter.resolveCollisionName("notes.pdf") { it in existing })
    }

    @Test
    fun fileCategoryClassification_coversAllCommonAndPackageTypes() {
        assertEquals(DownloadFileCategory.APPS, DownloadFileCategory.classify("app.apk", "application/vnd.android.package-archive"))
        assertEquals(DownloadFileCategory.APPS, DownloadFileCategory.classify("bundle.apks", "application/zip"))
        assertEquals(DownloadFileCategory.APPS, DownloadFileCategory.classify("game.xapk", "application/octet-stream"))
        assertTrue(DownloadFileCategory.isInstallablePackage("bundle.apks", "application/zip"))
        assertEquals(DownloadFileCategory.DOCUMENTS, DownloadFileCategory.classify("guide.pdf", "application/pdf"))
        assertEquals(DownloadFileCategory.VIDEO, DownloadFileCategory.classify("clip.mp4", "video/mp4"))
        assertEquals(DownloadFileCategory.AUDIO, DownloadFileCategory.classify("track.mp3", "audio/mpeg"))
        assertEquals(DownloadFileCategory.IMAGES, DownloadFileCategory.classify("photo.png", "image/png"))
        assertEquals(DownloadFileCategory.IMAGES, DownloadFileCategory.classify("avatar.jpg", "image/jpeg"))
        assertEquals(DownloadFileCategory.ARCHIVES, DownloadFileCategory.classify("backup.zip", "application/zip"))
        assertFalse(DownloadFileCategory.isInstallablePackage("backup.zip", "application/zip"))
    }

    @Test
    fun realDownloadEngine_downloadsMultipleFileTypesWithExactByteIntegrity() : Unit = runBlocking {
        val engine = DownloadEngine(
            storageManager = storageManager,
            networkChecker = FakeNetworkChecker(),
            minBytesForSegmented = 512L * 1024L
        )

        val cases = listOf(
            Triple("/files/app.apk", "application/vnd.android.package-archive", deterministicPayload(24_576, 1)),
            Triple("/files/archive.zip", "application/zip", deterministicPayload(18_432, 2)),
            Triple("/files/doc.pdf", "application/pdf", deterministicPayload(14_336, 3)),
            Triple("/files/video.mp4", "video/mp4", deterministicPayload(32_768, 4)),
            Triple("/files/audio.mp3", "audio/mpeg", deterministicPayload(12_288, 5)),
            Triple("/files/img.png", "image/png", deterministicPayload(8_192, 6)),
            Triple("/files/photo.jpg", "image/jpeg", deterministicPayload(10_240, 7))
        )

        cases.forEachIndexed { idx, (path, mime, payload) ->
            testServer.registerFile(path, payload, mime, acceptRanges = true, eTag = "\"etag-$idx\"")
            val result = engine.executeTransfer(
                downloadId = 100L + idx,
                url = testServer.url(path),
                currentFileName = path.substringAfterLast('/'),
                currentMimeType = mime,
                existingTempPath = null,
                existingETag = "",
                existingLastModified = "",
                transientHeaders = null,
                preferencesProvider = { BrowserPreferences() },
                isPauseRequested = { false },
                isCancelRequested = { false },
                onProgress = {}
            )
            assertEquals(payload.size.toLong(), result.totalBytes)
            assertArrayEquals(sha256(payload), sha256(result.tempFile.readBytes()))
            result.tempFile.delete()
        }
    }

    @Test
    fun realDownloadEngine_usesValidatedSegmentedRangeDownloadAndMatchesByteForByte() : Unit = runBlocking {
        val payload = deterministicPayload(256 * 1024, 99) // 256 KB
        testServer.registerFile(
            path = "/segmented/large.bin",
            data = payload,
            mimeType = "application/octet-stream",
            acceptRanges = true,
            eTag = "\"strong-etag-256k\""
        )

        val engine = DownloadEngine(
            storageManager = storageManager,
            networkChecker = FakeNetworkChecker(),
            minBytesForSegmented = 64L * 1024L,
            maxSegments = 4
        )

        val result = engine.executeTransfer(
            downloadId = 200L,
            url = testServer.url("/segmented/large.bin"),
            currentFileName = "large.bin",
            currentMimeType = "application/octet-stream",
            existingTempPath = null,
            existingETag = "",
            existingLastModified = "",
            transientHeaders = null,
            preferencesProvider = { BrowserPreferences() },
            isPauseRequested = { false },
            isCancelRequested = { false },
            onProgress = {}
        )

        assertTrue("Expected multi-segment transfer", result.segmentsUsed >= 2)
        assertTrue(result.acceptsRanges)
        assertEquals(payload.size.toLong(), result.totalBytes)
        assertArrayEquals(sha256(payload), sha256(result.tempFile.readBytes()))
        result.tempFile.delete()
    }

    @Test
    fun realDownloadEngine_fallsBackSafelyWhenServerRejectsRangeRequests() : Unit = runBlocking {
        val payload = deterministicPayload(128 * 1024, 42)
        testServer.registerFile(
            path = "/fallback/no-range.zip",
            data = payload,
            mimeType = "application/zip",
            acceptRanges = false,
            eTag = ""
        )

        val engine = DownloadEngine(
            storageManager = storageManager,
            networkChecker = FakeNetworkChecker(),
            minBytesForSegmented = 32L * 1024L,
            maxSegments = 4
        )

        val result = engine.executeTransfer(
            downloadId = 201L,
            url = testServer.url("/fallback/no-range.zip"),
            currentFileName = "no-range.zip",
            currentMimeType = "application/zip",
            existingTempPath = null,
            existingETag = "",
            existingLastModified = "",
            transientHeaders = null,
            preferencesProvider = { BrowserPreferences() },
            isPauseRequested = { false },
            isCancelRequested = { false },
            onProgress = {}
        )

        assertEquals(1, result.segmentsUsed)
        assertArrayEquals(sha256(payload), sha256(result.tempFile.readBytes()))
        result.tempFile.delete()
    }

    @Test
    fun realDownloadEngine_handlesUnknownContentLengthGracefully() : Unit = runBlocking {
        val payload = deterministicPayload(48 * 1024, 15)
        testServer.registerFile(
            path = "/stream/unknown.pdf",
            data = payload,
            mimeType = "application/pdf",
            acceptRanges = false,
            omitContentLength = true
        )

        val engine = DownloadEngine(
            storageManager = storageManager,
            networkChecker = FakeNetworkChecker()
        )
        val sawUnknownTotal = AtomicBoolean(false)

        val result = engine.executeTransfer(
            downloadId = 202L,
            url = testServer.url("/stream/unknown.pdf"),
            currentFileName = "unknown.pdf",
            currentMimeType = "application/pdf",
            existingTempPath = null,
            existingETag = "",
            existingLastModified = "",
            transientHeaders = null,
            preferencesProvider = { BrowserPreferences() },
            isPauseRequested = { false },
            isCancelRequested = { false },
            onProgress = { progress ->
                if (progress.totalBytes < 0L) sawUnknownTotal.set(true)
            }
        )

        assertTrue("Expected unknown Content-Length progress state during transfer", sawUnknownTotal.get())
        assertEquals(payload.size.toLong(), result.totalBytes)
        assertArrayEquals(sha256(payload), sha256(result.tempFile.readBytes()))
        result.tempFile.delete()
    }

    @Test
    fun realDownloadEngine_pausesAndResumesFromExactByteOffsetWithRangeHeader() : Unit = runBlocking {
        val payload = deterministicPayload(192 * 1024, 77)
        testServer.registerFile(
            path = "/resumable/movie.mp4",
            data = payload,
            mimeType = "video/mp4",
            acceptRanges = true,
            eTag = "\"resume-etag-1\"",
            throttleChunkDelayMs = 35L
        )

        val engine = DownloadEngine(
            storageManager = storageManager,
            networkChecker = FakeNetworkChecker(),
            minBytesForSegmented = 5L * 1024L * 1024L // Keep single stream so pause/resume Range is exercised cleanly
        )

        val pauseFlag = AtomicBoolean(false)
        val partFile = storageManager.createOrResolveTempFile(203L, null)

        var paused = false
        try {
            engine.executeTransfer(
                downloadId = 203L,
                url = testServer.url("/resumable/movie.mp4"),
                currentFileName = "movie.mp4",
                currentMimeType = "video/mp4",
                existingTempPath = partFile.absolutePath,
                existingETag = "",
                existingLastModified = "",
                transientHeaders = null,
                preferencesProvider = { BrowserPreferences() },
                isPauseRequested = { pauseFlag.get() },
                isCancelRequested = { false },
                onProgress = { progress ->
                    if (progress.downloadedBytes >= 32 * 1024) {
                        pauseFlag.set(true)
                    }
                }
            )
        } catch (_: DownloadPausedException) {
            paused = true
        }

        assertTrue("Expected pause exception", paused)
        val bytesAfterPause = partFile.length()
        assertTrue("Partial file should retain downloaded bytes", bytesAfterPause in 1 until payload.size)

        // Resume from exact partial offset
        val resumedResult = engine.executeTransfer(
            downloadId = 203L,
            url = testServer.url("/resumable/movie.mp4"),
            currentFileName = "movie.mp4",
            currentMimeType = "video/mp4",
            existingTempPath = partFile.absolutePath,
            existingETag = "\"resume-etag-1\"",
            existingLastModified = "",
            transientHeaders = null,
            preferencesProvider = { BrowserPreferences() },
            isPauseRequested = { false },
            isCancelRequested = { false },
            onProgress = {}
        )

        assertTrue(
            "Expected HTTP Range header starting at $bytesAfterPause",
            testServer.recordedRangeHeaders.any { it.startsWith("bytes=$bytesAfterPause-") }
        )
        assertArrayEquals(sha256(payload), sha256(resumedResult.tempFile.readBytes()))
        resumedResult.tempFile.delete()
    }

    @Test
    fun realDownloadEngine_handlesExpiredLinksAndNetworkPolicies() : Unit = runBlocking {
        testServer.registerError("/expired/token.zip", 410, "Gone")
        val netChecker = FakeNetworkChecker(connected = true, wifi = true)
        val engine = DownloadEngine(storageManager, netChecker)

        var httpCode = -1
        try {
            engine.executeTransfer(
                downloadId = 204L,
                url = testServer.url("/expired/token.zip"),
                currentFileName = "token.zip",
                currentMimeType = "application/zip",
                existingTempPath = null,
                existingETag = "",
                existingLastModified = "",
                transientHeaders = null,
                preferencesProvider = { BrowserPreferences() },
                isPauseRequested = { false },
                isCancelRequested = { false },
                onProgress = {}
            )
        } catch (e: DownloadHttpException) {
            httpCode = e.code
        }
        assertEquals(410, httpCode)

        // Verify Wi-Fi-only policy blocks cellular transfers
        netChecker.wifi = false
        var blockedByWifi = false
        try {
            engine.executeTransfer(
                downloadId = 205L,
                url = testServer.url("/expired/token.zip"),
                currentFileName = "token.zip",
                currentMimeType = "application/zip",
                existingTempPath = null,
                existingETag = "",
                existingLastModified = "",
                transientHeaders = null,
                preferencesProvider = { BrowserPreferences(wifiOnlyDownloads = true) },
                isPauseRequested = { false },
                isCancelRequested = { false },
                onProgress = {}
            )
        } catch (_: DownloadPolicyBlockedException) {
            blockedByWifi = true
        }
        assertTrue(blockedByWifi)
    }

    @Test
    fun realDownloadEngine_streamsDirectGeckoWebResponseBody() : Unit = runBlocking {
        val payload = deterministicPayload(40_960, 123)
        val engine = DownloadEngine(storageManager, FakeNetworkChecker())
        val ctx = TransientRequestContext(
            originalUrl = "https://auth.example.com/private/invoice.pdf",
            userAgent = IncomingDownloadRequest.DEFAULT_USER_AGENT,
            referer = "https://auth.example.com/billing",
            cookies = "session=secret_not_persisted",
            contentLength = payload.size.toLong(),
            eTag = "",
            lastModified = "",
            acceptsRanges = false,
            bodyStream = ByteArrayInputStream(payload)
        )

        val result = engine.executeTransfer(
            downloadId = 206L,
            url = "https://auth.example.com/private/invoice.pdf",
            currentFileName = "invoice.pdf",
            currentMimeType = "application/pdf",
            existingTempPath = null,
            existingETag = "",
            existingLastModified = "",
            transientHeaders = ctx,
            preferencesProvider = { BrowserPreferences() },
            isPauseRequested = { false },
            isCancelRequested = { false },
            onProgress = {}
        )

        assertEquals(payload.size.toLong(), result.totalBytes)
        assertArrayEquals(sha256(payload), sha256(result.tempFile.readBytes()))
        result.tempFile.delete()
    }

    @Test
    fun repository_enforcesConcurrencyQueueDuplicateDetectionAndRecovery() : Unit = runBlocking {
        val payload = deterministicPayload(24 * 1024, 55)
        testServer.registerFile("/repo/file1.pdf", payload, "application/pdf", throttleChunkDelayMs = 4L)
        testServer.registerFile("/repo/file2.pdf", payload, "application/pdf", throttleChunkDelayMs = 4L)

        val engine = DownloadEngine(storageManager, FakeNetworkChecker())
        val repo = DownloadManagerRepository(
            context = context,
            downloadDao = database.downloadDao(),
            storageManager = storageManager,
            engine = engine,
            notificationManager = DownloadNotificationManager(context),
            preferencesProvider = {
                BrowserPreferences(
                    defaultDownloadLocation = "app_private",
                    maxSimultaneousDownloads = 1,
                    downloadNotificationsEnabled = false,
                    downloadCompletionNotificationsEnabled = false
                )
            },
            enableForegroundService = false
        )

        val first = repo.enqueueDownload(IncomingDownloadRequest(url = testServer.url("/repo/file1.pdf"))).getOrThrow()
        val second = repo.enqueueDownload(IncomingDownloadRequest(url = testServer.url("/repo/file2.pdf"))).getOrThrow()

        // Wait until both finish cleanly through the queue
        withTimeout(10_000L) {
            while (true) {
                val e1 = repo.getDownloadById(first.id)
                val e2 = repo.getDownloadById(second.id)
                if (e1 != null && e2 != null &&
                    DownloadStatus.isCompleted(e1.status) &&
                    DownloadStatus.isCompleted(e2.status)
                ) {
                    break
                }
                delay(50L)
            }
        }

        val completed1 = repo.getDownloadById(first.id)!!
        assertEquals(DownloadStatus.COMPLETED, completed1.status)
        assertEquals(payload.size.toLong(), completed1.totalBytes)
        assertTrue(repo.verifyFileExists(completed1))

        // Duplicate detection finds completed URL
        val dup = repo.findRecentDuplicate(testServer.url("/repo/file1.pdf"))
        assertNotNull(dup)
        assertEquals(first.id, dup!!.id)

        // Simulate interrupted download left in Downloading state on startup
        val interruptedPart = storageManager.createOrResolveTempFile(999L, null).apply {
            writeBytes(ByteArray(4096) { 1 })
        }
        val interruptedId = database.downloadDao().insert(
            DownloadEntity(
                fileName = "interrupted.zip",
                url = "https://example.com/interrupted.zip",
                mimeType = "application/zip",
                status = DownloadStatus.DOWNLOADING,
                totalBytes = 16384L,
                downloadedBytes = 1024L,
                tempFilePath = interruptedPart.absolutePath
            )
        )
        repo.recoverInterruptedDownloads()
        val recovered = database.downloadDao().getById(interruptedId)!!
        assertEquals(DownloadStatus.PAUSED, recovered.status)
        assertEquals(4096L, recovered.downloadedBytes)
        assertEquals(25, recovered.progressPercent)

        // Cleanup stored files
        repo.deleteDownload(completed1, deleteFileFromStorage = true)
        assertFalse(repo.verifyFileExists(completed1))
    }

    @Test
    fun apkInstaller_validatesApkAndSplitBundlesAndRejectsZipSlipAndCorruptFiles() : Unit = runBlocking {
        val dir = File(context.cacheDir, "apk_tests").apply { mkdirs() }

        // 1. Corrupt non-ZIP file should fail inspection
        val corruptFile = File(dir, "broken.apk").apply { writeText("NOT_AN_APK_HEADER") }
        val corruptEntity = DownloadEntity(
            id = 1L,
            fileName = "broken.apk",
            url = "https://example.com/broken.apk",
            mimeType = "application/vnd.android.package-archive",
            status = DownloadStatus.COMPLETED,
            localPath = corruptFile.absolutePath,
            destinationUri = Uri.fromFile(corruptFile).toString()
        )
        assertTrue(VeyraApkInstaller.inspectPackage(context, corruptEntity).isFailure)

        // 2. Malicious .apks archive containing zip-slip entry must be rejected
        val zipSlipFile = File(dir, "malicious.apks")
        ZipOutputStream(zipSlipFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("../escape.apk"))
            zos.write(ByteArray(128))
            zos.closeEntry()
        }
        val zipSlipEntity = corruptEntity.copy(
            id = 2L,
            fileName = "malicious.apks",
            localPath = zipSlipFile.absolutePath,
            destinationUri = Uri.fromFile(zipSlipFile).toString()
        )
        val zipSlipResult = VeyraApkInstaller.inspectPackage(context, zipSlipEntity)
        assertTrue("Zip-slip archive must be rejected", zipSlipResult.isFailure)

        // 3. Valid structural .apk containing AndroidManifest.xml passes inspection
        val validApk = File(dir, "sample.apk")
        ZipOutputStream(validApk.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write(ByteArray(128) { 0x03 })
            zos.closeEntry()
        }
        val validApkEntity = corruptEntity.copy(
            id = 3L,
            fileName = "sample.apk",
            localPath = validApk.absolutePath,
            destinationUri = Uri.fromFile(validApk).toString(),
            sourceHost = "releases.example.com"
        )
        val apkInspection = VeyraApkInstaller.inspectPackage(context, validApkEntity).getOrThrow()
        assertEquals(AndroidPackageFormat.APK, apkInspection.format)
        assertEquals(1, apkInspection.splitApkCount)
        assertEquals("releases.example.com", apkInspection.sourceHost)

        // 4. Valid .xapk split bundle with 2 split APKs passes inspection and counts splits
        val validXapk = File(dir, "suite.xapk")
        ZipOutputStream(validXapk.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("base.apk"))
            zos.write(validApk.readBytes())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("config.arm64_v8a.apk"))
            zos.write(validApk.readBytes())
            zos.closeEntry()
        }
        val xapkEntity = corruptEntity.copy(
            id = 4L,
            fileName = "suite.xapk",
            localPath = validXapk.absolutePath,
            destinationUri = Uri.fromFile(validXapk).toString()
        )
        val xapkInspection = VeyraApkInstaller.inspectPackage(context, xapkEntity).getOrThrow()
        assertEquals(AndroidPackageFormat.XAPK, xapkInspection.format)
        assertEquals(2, xapkInspection.splitApkCount)

        dir.deleteRecursively()
    }

    @Test
    fun apkInstallResultReceiver_mapsSuccessCancelledAndFailureStatuses() : Unit = runBlocking {
        val receiver = ApkInstallResultReceiver()
        val received = CopyOnWriteArrayList<ApkInstallEvent>()
        val collectJob = launch {
            ApkInstallResultReceiver.events.collect { received.add(it) }
        }
        delay(30L)

        receiver.onReceive(
            context,
            Intent(ApkInstallResultReceiver.ACTION_INSTALL_COMMIT).apply {
                putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)
                putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, "com.example.demo")
                putExtra(ApkInstallResultReceiver.EXTRA_FILE_NAME, "demo.apk")
            }
        )
        receiver.onReceive(
            context,
            Intent(ApkInstallResultReceiver.ACTION_INSTALL_COMMIT).apply {
                putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_ABORTED)
                putExtra(ApkInstallResultReceiver.EXTRA_FILE_NAME, "demo.apk")
            }
        )
        receiver.onReceive(
            context,
            Intent(ApkInstallResultReceiver.ACTION_INSTALL_COMMIT).apply {
                putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_CONFLICT)
                putExtra(ApkInstallResultReceiver.EXTRA_FILE_NAME, "demo.apk")
            }
        )

        withTimeout(2000L) {
            while (received.size < 3) delay(20L)
        }
        collectJob.cancel()

        assertTrue(received[0] is ApkInstallEvent.Success)
        assertTrue(received[1] is ApkInstallEvent.Cancelled)
        assertTrue(received[2] is ApkInstallEvent.Failed)
        assertTrue((received[2] as ApkInstallEvent.Failed).reason.contains("conflicts", ignoreCase = true))
    }

    private fun deterministicPayload(size: Int, seed: Int): ByteArray {
        return ByteArray(size) { i -> ((i * 31 + seed * 17) and 0xFF).toByte() }
    }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    /**
     * Lightweight real HTTP/1.1 test server over loopback ServerSocket supporting
     * HEAD, GET, Range/206, ETag/If-Range, unknown Content-Length streaming, and HTTP errors.
     */
    private class LocalHttpDownloadServer {
        data class Entry(
            val data: ByteArray,
            val mimeType: String,
            val acceptRanges: Boolean,
            val eTag: String,
            val omitContentLength: Boolean,
            val throttleChunkDelayMs: Long,
            val errorCode: Int? = null,
            val errorReason: String = ""
        )

        private val entries = HashMap<String, Entry>()
        private val running = AtomicBoolean(false)
        private val executor = Executors.newCachedThreadPool()
        private lateinit var serverSocket: ServerSocket
        val recordedRangeHeaders = CopyOnWriteArrayList<String>()
        val requestCount = AtomicInteger(0)

        fun registerFile(
            path: String,
            data: ByteArray,
            mimeType: String,
            acceptRanges: Boolean = true,
            eTag: String = "",
            omitContentLength: Boolean = false,
            throttleChunkDelayMs: Long = 0L
        ) {
            entries[path] = Entry(data, mimeType, acceptRanges, eTag, omitContentLength, throttleChunkDelayMs)
        }

        fun registerError(path: String, code: Int, reason: String) {
            entries[path] = Entry(ByteArray(0), "text/plain", false, "", false, 0L, code, reason)
        }

        fun start() {
            serverSocket = ServerSocket(0)
            running.set(true)
            executor.submit {
                while (running.get()) {
                    val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                    executor.submit { handleClient(client) }
                }
            }
        }

        fun stop() {
            running.set(false)
            runCatching { serverSocket.close() }
            executor.shutdownNow()
        }

        fun url(path: String): String = "http://127.0.0.1:${serverSocket.localPort}$path"

        private fun handleClient(socket: Socket) {
            socket.use { s ->
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1].substringBefore('?')

                val headers = HashMap<String, String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        headers[line.substring(0, colon).trim().lowercase()] =
                            line.substring(colon + 1).trim()
                    }
                }
                requestCount.incrementAndGet()
                val out = s.getOutputStream()
                val entry = entries[path]
                if (entry == null) {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }
                if (entry.errorCode != null) {
                    out.write("HTTP/1.1 ${entry.errorCode} ${entry.errorReason}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }

                val rangeHeader = headers["range"]
                if (!rangeHeader.isNullOrBlank()) {
                    recordedRangeHeaders.add(rangeHeader)
                }

                val ifRange = headers["if-range"]
                val validatorMatches = ifRange.isNullOrBlank() || entry.eTag.isBlank() || ifRange == entry.eTag
                val totalLen = entry.data.size

                if (entry.acceptRanges && !rangeHeader.isNullOrBlank() && validatorMatches && rangeHeader.startsWith("bytes=")) {
                    val spec = rangeHeader.removePrefix("bytes=").split("-")
                    val start = spec.getOrNull(0)?.toIntOrNull() ?: 0
                    val end = spec.getOrNull(1)?.takeIf { it.isNotBlank() }?.toIntOrNull() ?: (totalLen - 1)
                    if (start >= totalLen || start > end) {
                        out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        out.flush()
                        return
                    }
                    val clampedEnd = end.coerceAtMost(totalLen - 1)
                    val sliceLen = (clampedEnd - start) + 1
                    val respHeaders = buildString {
                        append("HTTP/1.1 206 Partial Content\r\n")
                        append("Content-Type: ${entry.mimeType}\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        if (entry.eTag.isNotBlank()) append("ETag: ${entry.eTag}\r\n")
                        append("Content-Range: bytes $start-$clampedEnd/$totalLen\r\n")
                        append("Content-Length: $sliceLen\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(respHeaders.toByteArray())
                    if (method != "HEAD") {
                        writePayload(out, entry.data, start, sliceLen, entry.throttleChunkDelayMs)
                    }
                    out.flush()
                    return
                }

                val respHeaders = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: ${entry.mimeType}\r\n")
                    if (entry.acceptRanges) append("Accept-Ranges: bytes\r\n")
                    if (entry.eTag.isNotBlank()) append("ETag: ${entry.eTag}\r\n")
                    if (!entry.omitContentLength) append("Content-Length: $totalLen\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(respHeaders.toByteArray())
                if (method != "HEAD") {
                    writePayload(out, entry.data, 0, totalLen, entry.throttleChunkDelayMs)
                }
                out.flush()
            }
        }

        private fun writePayload(
            out: java.io.OutputStream,
            data: ByteArray,
            offset: Int,
            length: Int,
            delayMs: Long
        ) {
            if (delayMs <= 0L) {
                out.write(data, offset, length)
                return
            }
            var pos = offset
            val end = offset + length
            val step = 16 * 1024
            while (pos < end) {
                val count = minOf(step, end - pos)
                out.write(data, pos, count)
                out.flush()
                pos += count
                Thread.sleep(delayMs)
            }
        }
    }
}
