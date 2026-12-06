package com.example.downloads

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.database.DownloadEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.Locale
import java.util.zip.ZipInputStream

enum class AndroidPackageFormat(val label: String) {
    APK("APK"),
    APKS("APKS (Split Bundle)"),
    XAPK("XAPK (Split Bundle)")
}

data class ApkInspectionResult(
    val download: DownloadEntity,
    val format: AndroidPackageFormat,
    val appLabel: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val fileSizeBytes: Long,
    val splitApkCount: Int,
    val sourceHost: String,
    val canRequestPackageInstalls: Boolean
)

/**
 * Official Android package inspector & installer for VEYRA Browser.
 *
 * Security & Compliance:
 * - Verifies file existence, ZIP/APK magic bytes (`PK\x03\x04`), and safe ZIP entry names
 *   (rejecting zip-slip `../` or absolute paths in `.apks`/`.xapk` archives).
 * - Extracts real metadata via Android [PackageManager.getPackageArchiveInfo].
 * - Checks `PackageManager.canRequestPackageInstalls()` on Android 8+ and directs user to
 *   official `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` when needed.
 * - Uses official Android [PackageInstaller.Session] which always invokes the OS-owned
 *   confirmation UI (`STATUS_PENDING_USER_ACTION`) — NEVER silently installs or runs raw binaries.
 */
object VeyraApkInstaller {

    private const val MAX_SPLIT_ENTRIES = 64
    private const val MAX_UNCOMPRESSED_BUNDLE_BYTES = 2L * 1024L * 1024L * 1024L // 2 GB cap

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildManageUnknownSourcesIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun inspectPackage(
        context: Context,
        download: DownloadEntity
    ): Result<ApkInspectionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val storage = DownloadStorageManager(context)
            val uri = storage.resolveReadableUri(download)
                ?: throw IOException("Downloaded package file could not be found on device.")

            val ext = download.fileName.substringAfterLast('.', "").lowercase(Locale.US)
            val format = when (ext) {
                "apks" -> AndroidPackageFormat.APKS
                "xapk" -> AndroidPackageFormat.XAPK
                else -> AndroidPackageFormat.APK
            }

            // Copy to a confined temporary inspection file so PackageManager can inspect content:// URIs safely
            val inspectDir = File(context.cacheDir, "veyra_apk_inspect").apply { mkdirs() }
            val tempInspectFile = File(inspectDir, "inspect_${download.id}_${System.currentTimeMillis()}.tmp")
            try {
                copyUriToFile(context, uri, tempInspectFile)
                val sizeBytes = tempInspectFile.length()
                if (sizeBytes < 64L || !hasZipMagicHeader(tempInspectFile)) {
                    throw IOException("File is not a valid Android package archive (corrupt or unsupported format).")
                }

                when (format) {
                    AndroidPackageFormat.APK -> {
                        validateApkZipEntries(tempInspectFile)
                        val info = readArchiveMetadata(context, tempInspectFile)
                        ApkInspectionResult(
                            download = download,
                            format = format,
                            appLabel = info.appLabel.ifBlank { download.fileName.substringBeforeLast('.') },
                            packageName = info.packageName.ifBlank { "Unknown package" },
                            versionName = info.versionName.ifBlank { "Unknown" },
                            versionCode = info.versionCode,
                            fileSizeBytes = sizeBytes,
                            splitApkCount = 1,
                            sourceHost = download.sourceHost.ifBlank { DownloadFormatter.extractHost(download.url) },
                            canRequestPackageInstalls = canRequestPackageInstalls(context)
                        )
                    }

                    AndroidPackageFormat.APKS, AndroidPackageFormat.XAPK -> {
                        val bundleInfo = inspectSplitBundle(context, tempInspectFile, inspectDir)
                        ApkInspectionResult(
                            download = download,
                            format = format,
                            appLabel = bundleInfo.appLabel.ifBlank { download.fileName.substringBeforeLast('.') },
                            packageName = bundleInfo.packageName.ifBlank { "Split package bundle" },
                            versionName = bundleInfo.versionName.ifBlank { "Unknown" },
                            versionCode = bundleInfo.versionCode,
                            fileSizeBytes = sizeBytes,
                            splitApkCount = bundleInfo.splitCount,
                            sourceHost = download.sourceHost.ifBlank { DownloadFormatter.extractHost(download.url) },
                            canRequestPackageInstalls = canRequestPackageInstalls(context)
                        )
                    }
                }
            } finally {
                runCatching { tempInspectFile.delete() }
            }
        }
    }

    /**
     * Stages the validated APK (or split APKs inside `.apks`/`.xapk`) into an official
     * Android [PackageInstaller.Session] and commits it for OS user confirmation.
     */
    suspend fun launchOfficialInstall(
        context: Context,
        inspection: ApkInspectionResult
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!canRequestPackageInstalls(context)) {
                throw SecurityException("Allow VEYRA Browser to install apps in Android Settings first.")
            }

            val storage = DownloadStorageManager(context)
            val uri = storage.resolveReadableUri(inspection.download)
                ?: throw IOException("Downloaded package file no longer exists.")

            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                if (inspection.packageName.isNotBlank() && inspection.packageName != "Unknown package") {
                    setAppPackageName(inspection.packageName)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                }
            }

            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            try {
                when (inspection.format) {
                    AndroidPackageFormat.APK -> {
                        val input = context.contentResolver.openInputStream(uri)
                            ?: throw IOException("Unable to read downloaded APK.")
                        input.use { stream ->
                            session.openWrite("base.apk", 0L, inspection.fileSizeBytes).use { out ->
                                stream.copyTo(out, bufferSize = 64 * 1024)
                                session.fsync(out)
                            }
                        }
                    }

                    AndroidPackageFormat.APKS, AndroidPackageFormat.XAPK -> {
                        streamSplitArchiveIntoSession(context, uri, session)
                    }
                }

                val callbackIntent = Intent(context, ApkInstallResultReceiver::class.java).apply {
                    action = ApkInstallResultReceiver.ACTION_INSTALL_COMMIT
                    putExtra(ApkInstallResultReceiver.EXTRA_FILE_NAME, inspection.download.fileName)
                    putExtra(ApkInstallResultReceiver.EXTRA_EXPECTED_PACKAGE, inspection.packageName)
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    flags
                )
                session.commit(pendingIntent.intentSender)
            } catch (e: Exception) {
                runCatching { session.abandon() }
                throw e
            } finally {
                runCatching { session.close() }
            }
        }
    }

    private fun streamSplitArchiveIntoSession(
        context: Context,
        bundleUri: Uri,
        session: PackageInstaller.Session
    ) {
        val input = context.contentResolver.openInputStream(bundleUri)
            ?: throw IOException("Unable to open split package archive.")
        var splitIndex = 0
        var totalExtractedBytes = 0L
        val buffer = ByteArray(64 * 1024)

        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val entryName = entry.name
                validateSafeZipEntryName(entryName)
                if (!entry.isDirectory && entryName.lowercase(Locale.US).endsWith(".apk")) {
                    splitIndex++
                    if (splitIndex > MAX_SPLIT_ENTRIES) {
                        throw SecurityException("Split package exceeds safe split entry limit.")
                    }
                    val safeSplitName = "split_${splitIndex}_${DownloadFormatter.sanitizeFileName(entryName)}"
                    session.openWrite(safeSplitName, 0L, -1L).use { out ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read == -1) break
                            totalExtractedBytes += read
                            if (totalExtractedBytes > MAX_UNCOMPRESSED_BUNDLE_BYTES) {
                                throw SecurityException("Split package uncompressed size exceeds safety limit.")
                            }
                            out.write(buffer, 0, read)
                        }
                        session.fsync(out)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (splitIndex == 0) {
            throw IOException("Bundle does not contain any valid .apk files to install.")
        }
    }

    private data class ArchiveMetadata(
        val appLabel: String,
        val packageName: String,
        val versionName: String,
        val versionCode: Long,
        val splitCount: Int = 1
    )

    private fun inspectSplitBundle(
        context: Context,
        bundleFile: File,
        inspectDir: File
    ): ArchiveMetadata {
        var splitCount = 0
        var primaryApkFile: File? = null
        var totalBytes = 0L
        val buffer = ByteArray(32 * 1024)

        try {
            ZipInputStream(FileInputStream(bundleFile)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    validateSafeZipEntryName(name)
                    if (!entry.isDirectory && name.lowercase(Locale.US).endsWith(".apk")) {
                        splitCount++
                        if (splitCount > MAX_SPLIT_ENTRIES) {
                            throw SecurityException("Split archive contains too many APK entries.")
                        }
                        val lower = name.lowercase(Locale.US)
                        val isLikelyBase = primaryApkFile == null ||
                            lower.endsWith("base.apk") ||
                            lower.endsWith("base-master.apk")
                        if (isLikelyBase) {
                            primaryApkFile?.delete()
                            val extracted = File(inspectDir, "base_preview_${System.currentTimeMillis()}.apk")
                            extracted.outputStream().use { out ->
                                while (true) {
                                    val read = zis.read(buffer)
                                    if (read == -1) break
                                    totalBytes += read
                                    if (totalBytes > MAX_UNCOMPRESSED_BUNDLE_BYTES) {
                                        throw SecurityException("Split archive exceeds safe extraction size.")
                                    }
                                    out.write(buffer, 0, read)
                                }
                            }
                            primaryApkFile = extracted
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (splitCount == 0) {
                throw IOException("No installable .apk entries were found inside this bundle.")
            }

            val meta = primaryApkFile?.let { readArchiveMetadata(context, it) }
                ?: ArchiveMetadata("", "", "", 0L, splitCount)
            return meta.copy(splitCount = splitCount)
        } finally {
            runCatching { primaryApkFile?.delete() }
        }
    }

    private fun readArchiveMetadata(context: Context, apkFile: File): ArchiveMetadata {
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
        } ?: return ArchiveMetadata("", "", "", 0L)

        val appInfo = pkgInfo.applicationInfo
        val label = if (appInfo != null) {
            appInfo.sourceDir = apkFile.absolutePath
            appInfo.publicSourceDir = apkFile.absolutePath
            runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault("")
        } else {
            ""
        }
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        return ArchiveMetadata(
            appLabel = label,
            packageName = pkgInfo.packageName.orEmpty(),
            versionName = pkgInfo.versionName.orEmpty(),
            versionCode = versionCode
        )
    }

    internal fun hasZipMagicHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        val header = ByteArray(4)
        FileInputStream(file).use { input ->
            if (input.read(header) < 4) return false
        }
        return header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }

    internal fun validateSafeZipEntryName(entryName: String) {
        if (entryName.isBlank()) throw SecurityException("Invalid empty archive entry.")
        if (entryName.startsWith("/") || entryName.startsWith("\\")) {
            throw SecurityException("Blocked unsafe archive entry with absolute path.")
        }
        val normalized = entryName.replace('\\', '/')
        if (normalized.split('/').any { it == ".." }) {
            throw SecurityException("Blocked unsafe archive entry containing path traversal.")
        }
    }

    private fun validateApkZipEntries(apkFile: File) {
        var hasManifest = false
        ZipInputStream(FileInputStream(apkFile)).use { zis ->
            var entry = zis.nextEntry
            var count = 0
            while (entry != null) {
                validateSafeZipEntryName(entry.name)
                if (entry.name == "AndroidManifest.xml") {
                    hasManifest = true
                }
                count++
                if (count > 20_000) break
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        if (!hasManifest) {
            throw IOException("Archive is missing AndroidManifest.xml and cannot be installed as an APK.")
        }
    }

    private fun copyUriToFile(context: Context, uri: Uri, destination: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to read package file from storage.")
        input.use { stream ->
            destination.outputStream().use { out ->
                stream.copyTo(out, bufferSize = 64 * 1024)
                out.flush()
            }
        }
    }
}
