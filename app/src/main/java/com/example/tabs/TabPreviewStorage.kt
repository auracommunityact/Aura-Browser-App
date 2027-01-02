package com.example.tabs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.util.Log
import android.util.LruCache
import com.example.browser.WebAuthDetector
import java.io.File
import java.security.MessageDigest

/**
 * Privacy-first policy determining whether a browser tab is eligible for persistent
 * visual thumbnail capture.
 */
object TabPreviewPolicy {
    private val sensitivePathMarkers = listOf(
        "/password",
        "/reset-password",
        "/forgot-password",
        "/change-password",
        "/checkout",
        "/payment",
        "/pay/",
        "/billing",
        "/card",
        "/wallet",
        "/banking",
        "/netbanking",
        "/transfer",
        "/otp",
        "/2fa",
        "/verify"
    )

    /**
     * Returns true when capturing a persistent screenshot of this tab is permitted.
     * Refuses incognito/private tabs, blank home pages, error/SSL-error states,
     * `FLAG_SECURE` windows, and authentication/password/payment pages.
     */
    fun shouldCapturePreview(
        url: String,
        isIncognito: Boolean,
        isHomePage: Boolean,
        hasError: Boolean = false,
        hasPendingSslError: Boolean = false,
        isWindowFlagSecure: Boolean = false
    ): Boolean {
        if (isIncognito || isHomePage || hasError || hasPendingSslError || isWindowFlagSecure) {
            return false
        }
        val cleanUrl = TabSessionStateSanitizer.sanitizeNavigableUrl(url) ?: return false
        if (isSensitivePreviewUrl(cleanUrl)) {
            return false
        }
        return true
    }

    /**
     * Detects URLs that are likely to render password inputs, login forms, OTP codes,
     * payment details, or sensitive banking screens.
     */
    fun isSensitivePreviewUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return true
        if (WebAuthDetector.isLikelyAuthFlowUrl(rawUrl)) return true
        val path = runCatching { Uri.parse(rawUrl).path?.lowercase().orEmpty() }.getOrDefault("")
        return sensitivePathMarkers.any { path.contains(it) }
    }
}

/**
 * App-private, non-backed-up compressed thumbnail storage for normal browser tabs.
 *
 * - Stores thumbnails strictly separately from Room tab metadata (`noBackupFilesDir/veyra_tab_previews/`).
 * - Uses SHA-256 hashed filenames to prevent path traversal or URL leakage.
 * - Compresses screenshots as downscaled JPEG files (RGB_565 decode) for minimal disk and RAM footprint.
 * - Maintains a bounded in-memory [LruCache] for silky-smooth Tab Manager scrolling.
 * - Strictly refuses Incognito/private and sensitive pages.
 */
class TabPreviewStorage(
    private val baseDir: File,
    maxMemoryCacheBytes: Int = DEFAULT_MEMORY_CACHE_BYTES
) {
    constructor(context: Context) : this(
        baseDir = File(context.applicationContext.noBackupFilesDir, PREVIEW_DIR_NAME),
        maxMemoryCacheBytes = computeRecommendedCacheBytes()
    )

    private val memoryCache = object : LruCache<String, Bitmap>(maxMemoryCacheBytes.coerceAtLeast(MIN_CACHE_BYTES)) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.allocationByteCount.coerceAtLeast(1)
        }
    }

    init {
        ensureDirectory()
    }

    /**
     * Fast O(1) lookup for an already-decoded thumbnail in memory.
     */
    fun getCachedPreview(tabId: String): Bitmap? {
        if (tabId.isBlank()) return null
        val cached = memoryCache.get(tabId)
        if (cached != null && !cached.isRecycled) {
            return cached
        }
        if (cached != null) {
            memoryCache.remove(tabId)
        }
        return null
    }

    /**
     * Compresses and atomically writes a thumbnail for a normal (non-incognito) tab.
     * Rejects blank/uniform frames so a mid-navigation flash never replaces a valid preview.
     *
     * Returns the saved [File] on success, or `null` if rejected or write failed.
     */
    @Synchronized
    fun savePreview(
        tabId: String,
        source: Bitmap,
        isIncognito: Boolean,
        isSensitive: Boolean = false
    ): File? {
        if (isIncognito || isSensitive || tabId.isBlank() || source.isRecycled) {
            return null
        }
        if (source.width < MIN_SOURCE_DIMENSION_PX || source.height < MIN_SOURCE_DIMENSION_PX) {
            return null
        }
        val scaled = scaleForThumbnail(source) ?: return null
        return try {
            if (!isMeaningfulPreview(scaled)) {
                return null
            }
            ensureDirectory()
            val target = resolvePreviewFile(tabId)
            val temp = File(baseDir, "${target.name}.tmp")
            temp.outputStream().use { out ->
                val ok = scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                if (!ok) {
                    runCatching { temp.delete() }
                    return null
                }
                out.flush()
                runCatching { out.fd.sync() }
            }
            if (temp.length() !in MIN_VALID_FILE_BYTES..MAX_PREVIEW_FILE_BYTES) {
                runCatching { temp.delete() }
                return null
            }
            if (target.exists() && !target.delete()) {
                Log.w(TAG, "Could not replace existing tab preview file")
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            memoryCache.put(tabId, scaled)
            target
        } catch (t: Throwable) {
            Log.w(TAG, "Failed saving tab preview: ${t.javaClass.simpleName}")
            null
        }
    }

    /**
     * Loads a tab thumbnail from memory cache or decodes the compressed file from disk.
     * Automatically deletes corrupt/truncated preview files and returns `null`.
     */
    @Synchronized
    fun loadPreview(tabId: String): Bitmap? {
        if (tabId.isBlank()) return null
        getCachedPreview(tabId)?.let { return it }

        val file = resolvePreviewFile(tabId)
        if (!file.exists() || !file.isFile) return null
        val len = file.length()
        if (len !in MIN_VALID_FILE_BYTES..MAX_PREVIEW_FILE_BYTES) {
            runCatching { file.delete() }
            return null
        }
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
            if (decoded == null || decoded.width <= 0 || decoded.height <= 0) {
                runCatching { file.delete() }
                null
            } else {
                memoryCache.put(tabId, decoded)
                decoded
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Corrupt tab preview removed: ${t.javaClass.simpleName}")
            runCatching { file.delete() }
            null
        }
    }

    /**
     * Checks whether a valid non-empty preview file exists for [tabId].
     */
    @Synchronized
    fun hasPreview(tabId: String): Boolean {
        if (tabId.isBlank()) return false
        if (getCachedPreview(tabId) != null) return true
        val file = resolvePreviewFile(tabId)
        return file.exists() && file.isFile && file.length() in MIN_VALID_FILE_BYTES..MAX_PREVIEW_FILE_BYTES
    }

    /**
     * Returns the last-modified timestamp of the saved preview file, or `0L` if absent.
     */
    @Synchronized
    fun getPreviewTimestamp(tabId: String): Long {
        if (tabId.isBlank()) return 0L
        val file = resolvePreviewFile(tabId)
        return if (file.exists() && file.isFile && file.length() in MIN_VALID_FILE_BYTES..MAX_PREVIEW_FILE_BYTES) {
            file.lastModified()
        } else {
            0L
        }
    }

    /**
     * Permanently deletes the preview from both memory cache and disk for a closed/reset tab.
     */
    @Synchronized
    fun deletePreview(tabId: String) {
        if (tabId.isBlank()) return
        memoryCache.remove(tabId)
        runCatching {
            val target = resolvePreviewFile(tabId)
            if (target.exists()) target.delete()
            val tmp = File(baseDir, "${target.name}.tmp")
            if (tmp.exists()) tmp.delete()
        }
    }

    /**
     * Removes any orphaned preview files or cache entries not belonging to [activeNormalTabIds].
     */
    @Synchronized
    fun retainOnly(activeNormalTabIds: Set<String>) {
        val validIds = activeNormalTabIds.filter { it.isNotBlank() }.toSet()
        memoryCache.snapshot().keys.forEach { key ->
            if (key !in validIds) {
                memoryCache.remove(key)
            }
        }
        runCatching {
            if (!baseDir.exists()) return
            val keepFileNames = validIds.map { previewFileName(it) }.toSet()
            baseDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name !in keepFileNames) {
                    file.delete()
                }
            }
        }
    }

    /**
     * Clears all stored thumbnails from memory and disk.
     */
    @Synchronized
    fun clearAll() {
        memoryCache.evictAll()
        runCatching {
            if (!baseDir.exists()) return
            baseDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    /**
     * Trims the in-memory thumbnail cache under OS memory pressure while keeping
     * all compressed disk previews intact for instant reload when opening Tab Manager.
     */
    fun trimMemory(isCritical: Boolean) {
        if (isCritical) {
            memoryCache.evictAll()
        } else {
            memoryCache.trimToSize(memoryCache.maxSize() / 2)
        }
    }

    /**
     * Samples pixels on a lightweight grid to reject blank single-color flash frames
     * (all white, all black, or transparent) while accepting real rendered webpages.
     */
    internal fun isMeaningfulPreview(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false
        val stepX = (w / 10).coerceAtLeast(1)
        val stepY = (h / 12).coerceAtLeast(1)
        val firstPixel = bitmap.getPixel(0, 0)
        var nonTransparentCount = 0
        var variedPixelCount = 0
        var totalSamples = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = bitmap.getPixel(x, y)
                totalSamples++
                if (Color.alpha(p) > 20) {
                    nonTransparentCount++
                }
                if (colorDistance(p, firstPixel) > 12) {
                    variedPixelCount++
                }
                x += stepX
            }
            y += stepY
        }
        return nonTransparentCount > totalSamples / 3 && variedPixelCount >= 2
    }

    private fun colorDistance(c1: Int, c2: Int): Int {
        return kotlin.math.abs(Color.red(c1) - Color.red(c2)) +
            kotlin.math.abs(Color.green(c1) - Color.green(c2)) +
            kotlin.math.abs(Color.blue(c1) - Color.blue(c2))
    }

    private fun scaleForThumbnail(source: Bitmap): Bitmap? {
        return try {
            val srcW = source.width
            val srcH = source.height
            val scaleW = MAX_THUMBNAIL_WIDTH_PX.toFloat() / srcW.toFloat()
            val scaleH = MAX_THUMBNAIL_HEIGHT_PX.toFloat() / srcH.toFloat()
            val scale = minOf(1f, scaleW, scaleH)
            val dstW = (srcW * scale).toInt().coerceAtLeast(1)
            val dstH = (srcH * scale).toInt().coerceAtLeast(1)

            // Flatten onto white RGB_565 bitmap to halve RAM footprint and avoid transparent black JPEG artifacts
            val flattened = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.RGB_565)
            val canvas = Canvas(flattened)
            canvas.drawColor(Color.WHITE)
            val scaled = if (dstW != srcW || dstH != srcH) {
                Bitmap.createScaledBitmap(source, dstW, dstH, true)
            } else {
                source
            }
            canvas.drawBitmap(scaled, 0f, 0f, null)
            if (scaled !== source && scaled !== flattened) {
                scaled.recycle()
            }
            flattened
        } catch (_: OutOfMemoryError) {
            memoryCache.evictAll()
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun ensureDirectory() {
        if (!baseDir.exists()) {
            baseDir.mkdirs()
        }
    }

    private fun resolvePreviewFile(tabId: String): File = File(baseDir, previewFileName(tabId))

    private fun previewFileName(tabId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(tabId.toByteArray(Charsets.UTF_8))
        val hex = buildString(digest.size * 2) {
            digest.forEach { b ->
                val v = b.toInt() and 0xFF
                append(HEX_CHARS[v ushr 4])
                append(HEX_CHARS[v and 0x0F])
            }
        }
        return "preview_${hex.take(32)}.jpg"
    }

    companion object {
        private const val TAG = "TabPreviewStorage"
        private const val PREVIEW_DIR_NAME = "veyra_tab_previews"
        private const val HEX_CHARS = "0123456789abcdef"

        const val MAX_THUMBNAIL_WIDTH_PX = 480
        const val MAX_THUMBNAIL_HEIGHT_PX = 720
        private const val MIN_SOURCE_DIMENSION_PX = 16
        private const val JPEG_QUALITY = 76
        private const val MIN_VALID_FILE_BYTES = 16L
        private const val MAX_PREVIEW_FILE_BYTES = 512L * 1024L

        private const val MIN_CACHE_BYTES = 512 * 1024
        private const val DEFAULT_MEMORY_CACHE_BYTES = 4 * 1024 * 1024
        private const val MAX_MEMORY_CACHE_BYTES = 6 * 1024 * 1024

        private fun computeRecommendedCacheBytes(): Int {
            val maxHeap = Runtime.getRuntime().maxMemory().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            return (maxHeap / 12).coerceIn(MIN_CACHE_BYTES, MAX_MEMORY_CACHE_BYTES)
        }
    }
}
