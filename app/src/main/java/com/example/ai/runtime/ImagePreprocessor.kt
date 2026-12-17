package com.example.ai.runtime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class PendingImageAttachment(
    val displayName: String,
    val localPreviewPath: String,
    val width: Int,
    val height: Int,
    val rgbPayload: RgbImagePayload
)

/**
 * Safely decodes, EXIF-normalizes, downscales, persists a private local preview thumbnail,
 * and packs tight RGB_888 bytes for Gemma 4 mtmd vision inference off the main thread.
 */
object ImagePreprocessor {

    const val DEFAULT_MAX_DIMENSION_PX = 784
    const val MIN_DIMENSION_PX = 16
    private const val IMAGE_DIR_NAME = "veyra_ai_images"
    private const val PREVIEW_JPEG_QUALITY = 88

    fun preprocessUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX
    ): Result<PendingImageAttachment> = runCatching {
        val resolver = context.contentResolver
        val displayName = resolveDisplayName(context, uri)

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: throw IllegalStateException("Unable to open selected image.")

        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) {
            throw IllegalArgumentException("Selected file is not a valid readable image.")
        }

        val sampleSize = computeInSampleSize(rawW, rawH, maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IllegalStateException("Failed decoding image pixels.")

        val exifOrientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        processBitmap(
            context = context,
            decoded = decoded,
            exifOrientation = exifOrientation,
            displayName = displayName,
            maxDimensionPx = maxDimensionPx
        )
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
    }

    internal fun processBitmap(
        context: Context,
        decoded: Bitmap,
        exifOrientation: Int,
        displayName: String,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX
    ): PendingImageAttachment {
        var oriented: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            oriented = applyExifOrientation(decoded, exifOrientation)
            scaled = scaleToMaxDimension(oriented, maxDimensionPx)
            val payload = bitmapToRgbPayload(scaled)

            val imageDir = File(context.filesDir, IMAGE_DIR_NAME).apply { mkdirs() }
            val previewFile = File(imageDir, "img_${UUID.randomUUID()}.jpg")
            FileOutputStream(previewFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, PREVIEW_JPEG_QUALITY, out)
            }

            return PendingImageAttachment(
                displayName = displayName,
                localPreviewPath = previewFile.absolutePath,
                width = payload.width,
                height = payload.height,
                rgbPayload = payload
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

    private fun scaleToMaxDimension(src: Bitmap, maxDimensionPx: Int): Bitmap {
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

    private fun resolveDisplayName(context: Context, uri: Uri): String {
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
            ?: "Photo.jpg"
    }
}
