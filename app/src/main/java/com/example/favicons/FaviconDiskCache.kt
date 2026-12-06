package com.example.favicons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class CachedFaviconEntry(
    val domainKey: String,
    val localFileName: String?,
    val sourceUrl: String?,
    val source: FaviconSource,
    val updatedAt: Long,
    val isNegative: Boolean = false
)

/**
 * Local persistent disk cache for website favicons.
 *
 * - Stores validated PNG icon files keyed by `sha256(domainKey)` inside `filesDir/veyra_favicons`.
 * - Maintains an atomic JSON metadata index so shortcuts and recently visited sites render
 *   immediately on startup without redundant network requests.
 * - Supports negative caching with TTL for sites without favicons or transient network errors.
 */
class FaviconDiskCache(
    private val cacheDir: File
) {
    constructor(context: Context) : this(File(context.filesDir, "veyra_favicons"))

    private val lock = Any()
    private val indexFile: File get() = File(cacheDir, "favicon_index_v1.json")
    private val entries = LinkedHashMap<String, CachedFaviconEntry>()
    private var loaded = false

    fun loadAll(): Map<String, CachedFaviconEntry> = synchronized(lock) {
        ensureLoadedLocked()
        entries.toMap()
    }

    fun get(domainKey: String): CachedFaviconEntry? = synchronized(lock) {
        ensureLoadedLocked()
        val entry = entries[domainKey] ?: return null
        if (!entry.isNegative && entry.localFileName != null) {
            val file = File(cacheDir, entry.localFileName)
            if (!file.exists() || file.length() <= 0L) {
                entries.remove(domainKey)
                persistIndexLocked()
                return null
            }
        }
        entry
    }

    fun resolveFile(entry: CachedFaviconEntry): File? {
        val name = entry.localFileName ?: return null
        val file = File(cacheDir, name)
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    /**
     * Validates and decodes raw downloaded image bytes (PNG, JPEG, WebP, GIF, or ICO),
     * normalizes oversized icons to <= 128px, writes a local PNG file, and updates the index.
     */
    fun saveImageBytes(
        domainKey: String,
        bytes: ByteArray,
        sourceUrl: String,
        source: FaviconSource,
        now: Long = System.currentTimeMillis()
    ): CachedFaviconEntry? {
        val decoded = decodeValidFaviconBitmap(bytes) ?: return null
        val normalized = scaleDownIfNeeded(decoded, maxDimension = MAX_ICON_PX)
        if (normalized !== decoded) {
            decoded.recycle()
        }

        return synchronized(lock) {
            ensureLoadedLocked()
            if (!cacheDir.exists()) {
                cacheDir.mkdirs()
            }
            val fileName = "${FaviconDomainKey.sha256Hex(domainKey)}.png"
            val targetFile = File(cacheDir, fileName)
            val tempFile = File(cacheDir, "$fileName.tmp")
            val saved = runCatching {
                FileOutputStream(tempFile).use { out ->
                    normalized.compress(Bitmap.CompressFormat.PNG, 95, out)
                    out.flush()
                }
                if (targetFile.exists()) targetFile.delete()
                tempFile.renameTo(targetFile) || tempFile.copyTo(targetFile, overwrite = true).let {
                    tempFile.delete()
                    true
                }
            }.getOrDefault(false)
            normalized.recycle()

            if (!saved || !targetFile.exists() || targetFile.length() <= 0L) {
                tempFile.delete()
                return null
            }

            val entry = CachedFaviconEntry(
                domainKey = domainKey,
                localFileName = fileName,
                sourceUrl = sourceUrl,
                source = source,
                updatedAt = now,
                isNegative = false
            )
            entries[domainKey] = entry
            pruneIfOversizedLocked()
            persistIndexLocked()
            entry
        }
    }

    fun saveNegative(
        domainKey: String,
        now: Long = System.currentTimeMillis()
    ): CachedFaviconEntry = synchronized(lock) {
        ensureLoadedLocked()
        val existing = entries[domainKey]
        // Never overwrite an already-valid cached icon with a transient negative result
        if (existing != null && !existing.isNegative && resolveFile(existing) != null) {
            return existing
        }
        val entry = CachedFaviconEntry(
            domainKey = domainKey,
            localFileName = null,
            sourceUrl = null,
            source = FaviconSource.LOCAL_DISK_CACHE,
            updatedAt = now,
            isNegative = true
        )
        entries[domainKey] = entry
        persistIndexLocked()
        entry
    }

    fun clearAll() = synchronized(lock) {
        entries.clear()
        loaded = true
        if (cacheDir.exists()) {
            cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        if (!indexFile.exists()) return
        runCatching {
            val raw = indexFile.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val domain = obj.optString("domainKey").trim()
                if (domain.isBlank()) continue
                val fileName = obj.optString("localFileName").takeIf { it.isNotBlank() }
                val sourceUrl = obj.optString("sourceUrl").takeIf { it.isNotBlank() }
                val sourceName = obj.optString("source", FaviconSource.LOCAL_DISK_CACHE.name)
                val source = runCatching { FaviconSource.valueOf(sourceName) }
                    .getOrDefault(FaviconSource.LOCAL_DISK_CACHE)
                val updatedAt = obj.optLong("updatedAt", 0L)
                val isNegative = obj.optBoolean("isNegative", false)

                if (!isNegative && fileName != null) {
                    val file = File(cacheDir, fileName)
                    if (!file.exists() || file.length() <= 0L) continue
                }
                entries[domain] = CachedFaviconEntry(
                    domainKey = domain,
                    localFileName = fileName,
                    sourceUrl = sourceUrl,
                    source = source,
                    updatedAt = updatedAt,
                    isNegative = isNegative
                )
            }
        }
    }

    private fun persistIndexLocked() {
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }
        val arr = JSONArray()
        entries.values.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("domainKey", entry.domainKey)
                    put("localFileName", entry.localFileName.orEmpty())
                    put("sourceUrl", entry.sourceUrl.orEmpty())
                    put("source", entry.source.name)
                    put("updatedAt", entry.updatedAt)
                    put("isNegative", entry.isNegative)
                }
            )
        }
        runCatching {
            val tmp = File(cacheDir, "favicon_index_v1.json.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (indexFile.exists()) indexFile.delete()
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun pruneIfOversizedLocked() {
        if (entries.size <= MAX_CACHED_DOMAINS) return
        val oldestKeys = entries.values
            .sortedBy { it.updatedAt }
            .take(entries.size - MAX_CACHED_DOMAINS)
            .map { it.domainKey }
        oldestKeys.forEach { key ->
            val removed = entries.remove(key)
            removed?.localFileName?.let { File(cacheDir, it).delete() }
        }
    }

    companion object {
        private const val MAX_ICON_PX = 128
        private const val MIN_ICON_PX = 8
        private const val MAX_CACHED_DOMAINS = 240
        private val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        )

        /**
         * Decodes PNG/JPEG/WebP/GIF/ICO image bytes cleanly, rejecting HTML error pages
         * or tiny 1x1 tracking pixels. Also extracts PNG payloads embedded inside `.ico` files.
         */
        internal fun decodeValidFaviconBitmap(bytes: ByteArray): Bitmap? {
            if (bytes.size < 16 || bytes.size > 1_500_000) return null

            val direct = runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
            if (direct != null) {
                if (direct.width >= MIN_ICON_PX && direct.height >= MIN_ICON_PX) {
                    return direct
                }
                direct.recycle()
                return null
            }

            // Fallback for multi-frame .ico containers that embed a PNG image block
            val pngOffset = findSubArray(bytes, PNG_SIGNATURE)
            if (pngOffset > 0 && pngOffset < bytes.size - 16) {
                val embedded = runCatching {
                    BitmapFactory.decodeByteArray(bytes, pngOffset, bytes.size - pngOffset)
                }.getOrNull()
                if (embedded != null) {
                    if (embedded.width >= MIN_ICON_PX && embedded.height >= MIN_ICON_PX) {
                        return embedded
                    }
                    embedded.recycle()
                }
            }
            return null
        }

        private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= maxDimension && h <= maxDimension) return bitmap
            val scale = maxDimension.toFloat() / maxOf(w, h).toFloat()
            val targetW = (w * scale).toInt().coerceAtLeast(1)
            val targetH = (h * scale).toInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        }

        private fun findSubArray(haystack: ByteArray, needle: ByteArray): Int {
            outer@ for (i in 0..(haystack.size - needle.size)) {
                for (j in needle.indices) {
                    if (haystack[i + j] != needle[j]) continue@outer
                }
                return i
            }
            return -1
        }
    }
}
