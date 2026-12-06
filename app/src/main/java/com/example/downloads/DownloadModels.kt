package com.example.downloads

import android.net.Uri
import android.webkit.MimeTypeMap
import com.example.database.DownloadEntity
import java.io.InputStream
import java.net.URLDecoder
import java.util.Locale

object DownloadStatus {
    const val QUEUED = "QUEUED"
    const val DOWNLOADING = "DOWNLOADING"
    const val PAUSED = "PAUSED"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"

    fun isActive(status: String): Boolean =
        status.equals(DOWNLOADING, ignoreCase = true) || status.equals("CONNECTING", ignoreCase = true)

    fun isQueued(status: String): Boolean =
        status.equals(QUEUED, ignoreCase = true) || status.equals("Pending", ignoreCase = true)

    fun isPaused(status: String): Boolean =
        status.equals(PAUSED, ignoreCase = true)

    fun isCompleted(status: String): Boolean =
        status.equals(COMPLETED, ignoreCase = true)

    fun isFailed(status: String): Boolean =
        status.equals(FAILED, ignoreCase = true)

    fun isCancelled(status: String): Boolean =
        status.equals(CANCELLED, ignoreCase = true)

    fun isInFlight(status: String): Boolean =
        isActive(status) || isQueued(status) || isPaused(status)

    fun displayLabel(status: String): String = when {
        isActive(status) -> "Downloading"
        isQueued(status) -> "Queued"
        isPaused(status) -> "Paused"
        isCompleted(status) -> "Completed"
        isFailed(status) -> "Failed"
        isCancelled(status) -> "Cancelled"
        else -> status.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
    }
}

enum class DownloadFileCategory(val label: String) {
    ALL("All"),
    APPS("Apps"),
    DOCUMENTS("Docs"),
    IMAGES("Images"),
    VIDEO("Video"),
    AUDIO("Audio"),
    ARCHIVES("Archives"),
    OTHER("Other");

    companion object {
        fun classify(fileName: String, mimeType: String): DownloadFileCategory {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            val mime = mimeType.lowercase(Locale.US)
            return when {
                ext in setOf("apk", "apks", "xapk", "aab") ||
                    mime == "application/vnd.android.package-archive" -> APPS
                ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "rtf", "epub", "odt", "md") ||
                    mime.startsWith("text/") ||
                    mime == "application/pdf" ||
                    mime.contains("document") ||
                    mime.contains("spreadsheet") ||
                    mime.contains("presentation") -> DOCUMENTS
                ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "svg", "heic", "avif", "ico") ||
                    mime.startsWith("image/") -> IMAGES
                ext in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ts") ||
                    mime.startsWith("video/") -> VIDEO
                ext in setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "wma") ||
                    mime.startsWith("audio/") -> AUDIO
                ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz") ||
                    mime in setOf(
                        "application/zip",
                        "application/x-zip-compressed",
                        "application/x-rar-compressed",
                        "application/x-7z-compressed",
                        "application/gzip",
                        "application/x-tar"
                    ) -> ARCHIVES
                else -> OTHER
            }
        }

        fun isInstallablePackage(fileName: String, mimeType: String): Boolean {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            val mime = mimeType.lowercase(Locale.US)
            return ext in setOf("apk", "apks", "xapk") ||
                mime == "application/vnd.android.package-archive"
        }
    }
}

enum class DownloadSortOption(val label: String) {
    DATE_NEWEST("Newest"),
    DATE_OLDEST("Oldest"),
    SIZE_LARGEST("Largest"),
    SIZE_SMALLEST("Smallest"),
    NAME_ASC("Name A–Z")
}

enum class DownloadSectionFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    QUEUED("Queued"),
    COMPLETED("Completed"),
    FAILED("Failed")
}

/**
 * Incoming download metadata captured from GeckoView [org.mozilla.geckoview.WebResponse]
 * or an explicit user-triggered download action.
 *
 * Security note: Transient auth headers (such as [cookies]) and [geckoBodyStream] are kept
 * strictly in memory for the current transfer and NEVER persisted to Room or written to logs.
 */
data class IncomingDownloadRequest(
    val url: String,
    val suggestedFileName: String? = null,
    val contentDisposition: String = "",
    val mimeType: String = "",
    val contentLength: Long = -1L,
    val eTag: String = "",
    val lastModified: String = "",
    val acceptsRanges: Boolean = false,
    val statusCode: Int = 200,
    val userAgent: String = DEFAULT_USER_AGENT,
    val referer: String = "",
    val cookies: String = "",
    val isIncognito: Boolean = false,
    val customDestinationUri: String? = null,
    val geckoBodyStream: InputStream? = null
) {
    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Android; Mobile; rv:153.0) Gecko/153.0 Firefox/153.0"
    }
}

/**
 * Live in-memory progress snapshot emitted by [DownloadEngine] / [DownloadManagerRepository].
 * All values come strictly from real network byte reads — never simulated or fabricated.
 */
data class DownloadProgressSnapshot(
    val downloadId: Long,
    val status: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val progressPercent: Int,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
    val segmentsCount: Int = 1,
    val errorMessage: String = ""
) {
    val progressFraction: Float?
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
}

sealed interface PendingDownloadConfirmation {
    val request: IncomingDownloadRequest
    val resolvedFileName: String

    data class DuplicateWarning(
        override val request: IncomingDownloadRequest,
        override val resolvedFileName: String,
        val existingDownload: DownloadEntity
    ) : PendingDownloadConfirmation

    data class LargeFileWarning(
        override val request: IncomingDownloadRequest,
        override val resolvedFileName: String,
        val sizeBytes: Long,
        val thresholdMb: Int,
        val onMobileData: Boolean
    ) : PendingDownloadConfirmation

    data class AskWhereToSave(
        override val request: IncomingDownloadRequest,
        override val resolvedFileName: String,
        val mimeType: String
    ) : PendingDownloadConfirmation
}

object DownloadFormatter {
    private const val MAX_FILENAME_LENGTH = 128

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "Unknown size"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(etaSeconds: Long): String {
        if (etaSeconds <= 0L) return ""
        return when {
            etaSeconds < 60L -> "${etaSeconds}s left"
            etaSeconds < 3600L -> {
                val mins = etaSeconds / 60L
                val secs = etaSeconds % 60L
                if (secs > 0L) "${mins}m ${secs}s left" else "${mins}m left"
            }
            else -> {
                val hours = etaSeconds / 3600L
                val mins = (etaSeconds % 3600L) / 60L
                if (mins > 0L) "${hours}h ${mins}m left" else "${hours}h left"
            }
        }
    }

    fun formatSizeSummary(downloadedBytes: Long, totalBytes: Long, status: String): String {
        return when {
            DownloadStatus.isCompleted(status) && totalBytes > 0L -> formatBytes(totalBytes)
            DownloadStatus.isCompleted(status) && downloadedBytes > 0L -> formatBytes(downloadedBytes)
            totalBytes > 0L -> "${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}"
            downloadedBytes > 0L -> "${formatBytes(downloadedBytes)} / Unknown"
            else -> "Waiting for size…"
        }
    }

    /**
     * Parses filename from RFC 6266 / RFC 5987 `Content-Disposition` headers,
     * falling back to the URL path segment and MIME extension, and sanitizing
     * all path separators, traversal sequences, and control characters.
     */
    fun resolveSafeFileName(
        url: String,
        contentDisposition: String?,
        mimeType: String?,
        suggestedFileName: String? = null
    ): String {
        val fromSuggestion = suggestedFileName?.trim()?.takeIf { it.isNotEmpty() }
        val fromDisposition = parseContentDispositionFileName(contentDisposition)
        val fromUrl = extractFileNameFromUrl(url)

        val candidate = fromSuggestion ?: fromDisposition ?: fromUrl
            ?: "veyra_download_${System.currentTimeMillis()}"

        val sanitized = sanitizeFileName(candidate)
        return ensureExtension(sanitized, mimeType)
    }

    internal fun parseContentDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null

        // RFC 5987: filename*=UTF-8''encoded%20name.pdf
        val extRegex = Regex("""filename\*\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)
        extRegex.find(header)?.groupValues?.getOrNull(1)?.trim()?.let { raw ->
            val unquoted = raw.trim('"', '\'', ' ')
            val parts = unquoted.split("''", limit = 2)
            val encoded = if (parts.size == 2) parts[1] else unquoted
            val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
            if (!decoded.isNullOrBlank()) return decoded
        }

        // Standard: filename="report.pdf" or filename=report.pdf
        val stdRegex = Regex("""filename\s*=\s*(?:"([^"]+)"|'([^']+)'|([^;\s]+))""", RegexOption.IGNORE_CASE)
        stdRegex.find(header)?.let { match ->
            val value = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }
            if (!value.isNullOrBlank()) {
                return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
            }
        }
        return null
    }

    private fun extractFileNameFromUrl(url: String): String? {
        val cleanUrl = url.substringBefore('#').substringBefore('?')
        val lastSegment = runCatching {
            val uri = Uri.parse(cleanUrl)
            uri.lastPathSegment
        }.getOrNull() ?: cleanUrl.substringAfterLast('/', "")

        val decoded = runCatching { URLDecoder.decode(lastSegment, "UTF-8") }.getOrDefault(lastSegment)
        return decoded.trim().takeIf { it.isNotBlank() && it != "/" }
    }

    /**
     * Strips directory traversal segments, path separators, NUL/control characters,
     * and filesystem-unsafe symbols so the resulting filename is strictly a single
     * safe leaf file name.
     */
    fun sanitizeFileName(raw: String): String {
        val leaf = raw
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("\u0000", "")
            .filter { ch -> ch >= ' ' && ch != '\u007F' }
            .replace(Regex("""[<>:"/|?*]"""), "_")
            .replace(Regex("""\.\.+"""), ".")
            .trim()
            .trimStart('.')
            .trimEnd('.', ' ')

        val bounded = if (leaf.length > MAX_FILENAME_LENGTH) {
            val dotIdx = leaf.lastIndexOf('.')
            if (dotIdx in 1 until leaf.length - 1) {
                val ext = leaf.substring(dotIdx).take(16)
                val base = leaf.substring(0, (MAX_FILENAME_LENGTH - ext.length).coerceAtLeast(1))
                base + ext
            } else {
                leaf.take(MAX_FILENAME_LENGTH)
            }
        } else {
            leaf
        }

        return bounded.ifBlank { "veyra_file_${System.currentTimeMillis()}" }
    }

    private fun ensureExtension(fileName: String, mimeType: String?): String {
        val hasExtension = fileName.contains('.') &&
            fileName.substringAfterLast('.', "").length in 1..10
        if (hasExtension) return fileName

        val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        if (cleanMime.isBlank() || cleanMime == "application/octet-stream") return fileName

        val mappedExt = when (cleanMime) {
            "application/vnd.android.package-archive" -> "apk"
            "application/pdf" -> "pdf"
            "application/zip", "application/x-zip-compressed" -> "zip"
            "audio/mpeg" -> "mp3"
            "video/mp4" -> "mp4"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> runCatching { MimeTypeMap.getSingleton().getExtensionFromMimeType(cleanMime) }.getOrNull()
        }
        return if (!mappedExt.isNullOrBlank()) "$fileName.$mappedExt" else fileName
    }

    fun resolveCollisionName(desiredName: String, exists: (String) -> Boolean): String {
        val clean = sanitizeFileName(desiredName)
        if (!exists(clean)) return clean
        val dotIndex = clean.lastIndexOf('.')
        val base = if (dotIndex > 0) clean.substring(0, dotIndex) else clean
        val ext = if (dotIndex > 0) clean.substring(dotIndex) else ""
        for (counter in 1..999) {
            val candidate = "$base ($counter)$ext"
            if (!exists(candidate)) return candidate
        }
        return "${base}_${System.currentTimeMillis()}$ext"
    }

    fun extractHost(url: String): String {
        return runCatching { Uri.parse(url).host.orEmpty() }
            .getOrDefault("")
            .removePrefix("www.")
    }

    fun resolveMimeType(fileName: String, providedMime: String?): String {
        val cleanProvided = providedMime?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        if (cleanProvided.isNotBlank() && cleanProvided != "application/octet-stream") {
            return cleanProvided
        }
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "apk" -> "application/vnd.android.package-archive"
            "apks", "xapk", "zip" -> "application/zip"
            "pdf" -> "application/pdf"
            "mp4" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "txt" -> "text/plain"
            else -> runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: cleanProvided.ifBlank { "application/octet-stream" }
        }
    }
}
