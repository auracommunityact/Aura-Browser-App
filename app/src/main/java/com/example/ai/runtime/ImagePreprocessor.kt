package com.example.ai.runtime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class PendingImageAttachment(
    val displayName: String,
    val localPreviewPath: String,
    val width: Int,
    val height: Int,
    val rgbPayload: RgbImagePayload,
    val mimeType: String = "image/jpeg"
)

data class ImageBatchPreprocessResult(
    val attachments: List<PendingImageAttachment>,
    val failures: List<String>
)

/**
 * Safely stages content:// URIs in a single ContentResolver pass into app cache,
 * validates JPEG/PNG/WEBP headers, EXIF-normalizes, downscales, saves a private preview thumbnail,
 * and packs tight RGB_888 bytes for Gemma 4 mtmd vision inference off the main thread.
 */
object ImagePreprocessor {

    const val DEFAULT_MAX_DIMENSION_PX = 784
    const val MIN_DIMENSION_PX = 16
    const val MAX_MULTI_IMAGE_COUNT = 4
    private const val MAX_STAGED_IMAGE_BYTES = 40L * 1024L * 1024L
    private const val IMAGE_DIR_NAME = "veyra_ai_images"
    internal const val MEDIA_CACHE_DIR_NAME = "veyra_ai_media_cache"
    private const val PREVIEW_JPEG_QUALITY = 88
    private const val CACHE_MAX_AGE_MS = 2L * 60L * 60L * 1000L

    private val SUPPORTED_IMAGE_MIME_TYPES = setOf(
        "image/jpeg",
        "image/jpg",
        "image/pjpeg",
        "image/png",
        "image/webp"
    )

    private val SUPPORTED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    enum class DetectedImageFormat(val canonicalMime: String) {
        JPEG("image/jpeg"),
        PNG("image/png"),
        WEBP("image/webp")
    }

    fun preprocessUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX
    ): Result<PendingImageAttachment> = runCatching {
        cleanupStaleCacheFiles(context)
        val displayName = resolveDisplayName(context, uri, fallback = "Photo.jpg")
        val declaredMime = runCatching { context.contentResolver.getType(uri)?.lowercase(Locale.US) }.getOrNull()

        val tempFile = stageUriToTempFile(
            context = context,
            uri = uri,
            prefix = "img",
            maxBytes = MAX_STAGED_IMAGE_BYTES,
            mimeHint = declaredMime ?: "image/*"
        )

        try {
            val header = ByteArray(16)
            val headerRead = FileInputStream(tempFile).use { it.read(header) }
            if (headerRead < 8) {
                throw IllegalArgumentException("Selected image file is empty or incomplete.")
            }

            val detectedFormat = detectImageFormat(header)
            if (detectedFormat == null) {
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                val looksAllowedByMeta = (declaredMime != null && declaredMime in SUPPORTED_IMAGE_MIME_TYPES) ||
                    ext in SUPPORTED_IMAGE_EXTENSIONS
                if (!looksAllowedByMeta) {
                    throw IllegalArgumentException(
                        "Unsupported image format for \"$displayName\". Supported formats: JPEG, PNG, WEBP."
                    )
                }
            }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, boundsOpts)
            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight

            val exifOrientation = runCatching {
                ExifInterface(tempFile.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val decoded: Bitmap = if (rawW > 0 && rawH > 0) {
                val sampleSize = computeInSampleSize(rawW, rawH, maxDimensionPx)
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeFile(tempFile.absolutePath, decodeOpts)
                    ?: decodeWithImageDecoderFallback(tempFile, maxDimensionPx)
                    ?: throw IllegalArgumentException("Corrupted or unreadable image: \"$displayName\".")
            } else {
                decodeWithImageDecoderFallback(tempFile, maxDimensionPx)
                    ?: throw IllegalArgumentException("Selected file \"$displayName\" is not a valid readable JPEG, PNG, or WEBP image.")
            }

            processBitmap(
                context = context,
                decoded = decoded,
                exifOrientation = exifOrientation,
                displayName = displayName,
                maxDimensionPx = maxDimensionPx,
                mimeType = detectedFormat?.canonicalMime ?: declaredMime ?: "image/jpeg"
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    fun preprocessMultipleUris(
        context: Context,
        uris: List<Uri>,
        maxImages: Int = MAX_MULTI_IMAGE_COUNT,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX,
        onProgress: (completed: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> }
    ): Result<ImageBatchPreprocessResult> = runCatching {
        val bounded = uris.distinct().take(maxImages.coerceAtLeast(1))
        require(bounded.isNotEmpty()) { "No images were selected." }

        val attachments = mutableListOf<PendingImageAttachment>()
        val failures = mutableListOf<String>()

        bounded.forEachIndexed { index, uri ->
            val label = resolveDisplayName(context, uri, fallback = "Photo ${index + 1}.jpg")
            onProgress(index, bounded.size, label)
            val single = preprocessUri(context, uri, maxDimensionPx)
            single.onSuccess { attachments.add(it) }
                .onFailure { err ->
                    failures.add("$label: ${err.message ?: "Unable to decode image"}")
                }
        }

        if (attachments.isEmpty()) {
            throw IllegalStateException(
                failures.firstOrNull() ?: "Unable to process any of the selected images."
            )
        }

        onProgress(bounded.size, bounded.size, attachments.last().displayName)
        ImageBatchPreprocessResult(attachments = attachments, failures = failures)
    }

    /**
     * Stages a [Uri] into a private seekable cache file in ONE ContentResolver access pass.
     * Tries openInputStream, openTypedAssetFileDescriptor, and openFileDescriptor in order so
     * Android Photo Picker and third-party DocumentProviders never fail on repeated stream opens.
     */
    internal fun stageUriToTempFile(
        context: Context,
        uri: Uri,
        prefix: String,
        maxBytes: Long,
        mimeHint: String = "*/*"
    ): File {
        val cacheDir = File(context.cacheDir, MEDIA_CACHE_DIR_NAME).apply { mkdirs() }
        val tempFile = File(cacheDir, "${prefix}_${UUID.randomUUID()}.tmp")

        var succeeded = false
        try {
            val stream = openSinglePassInputStream(context, uri, mimeHint)
                ?: throw IllegalStateException("Cannot access selected file from system picker. Grant access or retry selecting the file.")

            stream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var totalCopied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        totalCopied += read
                        if (totalCopied > maxBytes) {
                            val limitMb = (maxBytes / (1024L * 1024L)).coerceAtLeast(1L)
                            throw IllegalArgumentException("Selected file exceeds the ${limitMb} MB on-device processing limit.")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }

            if (!tempFile.exists() || tempFile.length() == 0L) {
                throw IllegalArgumentException("Selected file is empty (0 bytes).")
            }
            succeeded = true
            return tempFile
        } finally {
            if (!succeeded) {
                runCatching { tempFile.delete() }
            }
        }
    }

    internal fun openSinglePassInputStream(
        context: Context,
        uri: Uri,
        mimeHint: String = "*/*"
    ): InputStream? {
        val resolver = context.contentResolver

        val directStream = runCatching { resolver.openInputStream(uri) }.getOrNull()
        if (directStream != null) return directStream

        val typedAfd = runCatching { resolver.openTypedAssetFileDescriptor(uri, mimeHint, null) }.getOrNull()
        if (typedAfd != null) {
            val afdStream = runCatching { typedAfd.createInputStream() }.getOrNull()
            if (afdStream != null) return afdStream
            runCatching { typedAfd.close() }
        }

        val pfd = runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null) {
            return ParcelFileDescriptor.AutoCloseInputStream(pfd)
        }

        if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
            val rawFile = File(uri.path!!)
            if (rawFile.isFile && rawFile.canRead()) {
                return FileInputStream(rawFile)
            }
        }
        return null
    }

    internal fun detectImageFormat(header: ByteArray): DetectedImageFormat? {
        if (header.size >= 3 &&
            header[0] == 0xFF.toByte() &&
            header[1] == 0xD8.toByte() &&
            header[2] == 0xFF.toByte()
        ) {
            return DetectedImageFormat.JPEG
        }
        if (header.size >= 8 &&
            header[0] == 0x89.toByte() &&
            header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() &&
            header[3] == 0x47.toByte() &&
            header[4] == 0x0D.toByte() &&
            header[5] == 0x0A.toByte() &&
            header[6] == 0x1A.toByte() &&
            header[7] == 0x0A.toByte()
        ) {
            return DetectedImageFormat.PNG
        }
        if (header.size >= 12 &&
            header[0] == 'R'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() &&
            header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() &&
            header[11] == 'P'.code.toByte()
        ) {
            return DetectedImageFormat.WEBP
        }
        return null
    }

    private fun decodeWithImageDecoderFallback(file: File, maxDimensionPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width.coerceAtLeast(1)
                val h = info.size.height.coerceAtLeast(1)
                val largest = max(w, h)
                if (largest > maxDimensionPx) {
                    val scale = maxDimensionPx.toFloat() / largest.toFloat()
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(MIN_DIMENSION_PX),
                        (h * scale).roundToInt().coerceAtLeast(MIN_DIMENSION_PX)
                    )
                }
            }
        }.getOrNull()
    }

    fun loadRgbPayloadFromLocalPath(
        localPath: String,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX
    ): Result<RgbImagePayload> = runCatching {
        val file = File(localPath)
        require(file.exists() && file.isFile && file.canRead()) {
            "Attached image file is no longer available on device."
        }
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) {
            throw IllegalArgumentException("Stored image preview cannot be decoded.")
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(rawW, rawH, maxDimensionPx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            ?: throw IllegalStateException("Unable to decode stored image.")
        var scaled: Bitmap? = null
        try {
            scaled = scaleToMaxDimension(decoded, maxDimensionPx)
            bitmapToRgbPayload(scaled)
        } finally {
            if (scaled != null && scaled !== decoded) {
                scaled.recycle()
            }
            decoded.recycle()
        }
    }

    fun clearSavedImages(context: Context) {
        runCatching {
            File(context.filesDir, IMAGE_DIR_NAME).deleteRecursively()
        }
        runCatching {
            File(context.cacheDir, MEDIA_CACHE_DIR_NAME).deleteRecursively()
        }
    }

    internal fun cleanupStaleCacheFiles(context: Context, nowMs: Long = System.currentTimeMillis()) {
        runCatching {
            val dir = File(context.cacheDir, MEDIA_CACHE_DIR_NAME)
            if (!dir.isDirectory) return
            dir.listFiles()?.forEach { child ->
                if (nowMs - child.lastModified() > CACHE_MAX_AGE_MS) {
                    child.delete()
                }
            }
        }
    }

    internal fun processBitmap(
        context: Context,
        decoded: Bitmap,
        exifOrientation: Int,
        displayName: String,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX,
        mimeType: String = "image/jpeg"
    ): PendingImageAttachment {
        var oriented: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            val softwareBmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                decoded.config == Bitmap.Config.HARDWARE
            ) {
                decoded.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                decoded
            }
            oriented = applyExifOrientation(softwareBmp, exifOrientation)
            scaled = scaleToMaxDimension(oriented, maxDimensionPx)
            val payload = bitmapToRgbPayload(scaled)

            val imageDir = File(context.filesDir, IMAGE_DIR_NAME).apply { mkdirs() }
            val previewFile = File(imageDir, "img_${UUID.randomUUID()}.jpg")
            FileOutputStream(previewFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, PREVIEW_JPEG_QUALITY, out)
            }

            if (softwareBmp !== decoded && softwareBmp !== oriented && softwareBmp !== scaled) {
                softwareBmp.recycle()
            }

            return PendingImageAttachment(
                displayName = displayName,
                localPreviewPath = previewFile.absolutePath,
                width = payload.width,
                height = payload.height,
                rgbPayload = payload,
                mimeType = mimeType
            )
        } finally {
            if (scaled != null && scaled !== oriented && scaled !== decoded) {
                scaled.recycle()
            }
            if (oriented != null && oriented !== decoded) {
                oriented.recycle()
            }
            decoded.recycle()
        }
    }

    internal fun bitmapToRgbPayload(bitmap: Bitmap): RgbImagePayload {
        val w = bitmap.width
        val h = bitmap.height
        val totalPixels = w * h
        val argb = IntArray(totalPixels)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        val rgb = ByteArray(totalPixels * 3)
        var outIdx = 0
        for (i in 0 until totalPixels) {
            val px = argb[i]
            rgb[outIdx++] = ((px ushr 16) and 0xFF).toByte()
            rgb[outIdx++] = ((px ushr 8) and 0xFF).toByte()
            rgb[outIdx++] = (px and 0xFF).toByte()
        }
        return RgbImagePayload(rgbBytes = rgb, width = w, height = h)
    }

    internal fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val largest = max(width, height)
        if (largest > maxDim) {
            var half = largest / 2
            while (half / inSampleSize >= maxDim) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    internal fun scaleToMaxDimension(src: Bitmap, maxDimensionPx: Int): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val largest = max(w, h)
        if (largest <= maxDimensionPx && w >= MIN_DIMENSION_PX && h >= MIN_DIMENSION_PX) {
            return src
        }
        val scale = if (largest > maxDimensionPx) {
            maxDimensionPx.toFloat() / largest.toFloat()
        } else {
            max(MIN_DIMENSION_PX.toFloat() / w.toFloat(), MIN_DIMENSION_PX.toFloat() / h.toFloat())
        }
        val targetW = (w * scale).roundToInt().coerceIn(MIN_DIMENSION_PX, maxDimensionPx)
        val targetH = (h * scale).roundToInt().coerceIn(MIN_DIMENSION_PX, maxDimensionPx)
        return Bitmap.createScaledBitmap(src, targetW, targetH, true)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    internal fun resolveDisplayName(context: Context, uri: Uri, fallback: String = "Photo.jpg"): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)?.trim()
                        if (!name.isNullOrEmpty()) return name.take(64)
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.take(64)
            ?: fallback
    }
}
