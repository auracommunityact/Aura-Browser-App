package com.example.ai.runtime

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

data class ExtractedVideoFrame(
    val index: Int,
    val timestampMs: Long,
    val timestampLabel: String,
    val rgbPayload: RgbImagePayload
)

data class PendingVideoAttachment(
    val displayName: String,
    val durationMs: Long,
    val durationLabel: String,
    val localThumbnailPath: String,
    val width: Int,
    val height: Int,
    val frames: List<ExtractedVideoFrame>,
    val totalSizeBytes: Long
)

/**
 * Extracts bounded, evenly sampled video keyframes via [MediaMetadataRetriever] without loading
 * entire video files into memory. Supports MP4, MOV, and WebM via Android Photo Picker / SAF URIs.
 */
object VideoFrameExtractor {

    const val MAX_FRAME_COUNT = 4
    const val DEFAULT_FRAME_DIMENSION_PX = 560
    const val MAX_VIDEO_FILE_BYTES = 250L * 1024L * 1024L
    const val MAX_ANALYZED_DURATION_MS = 300_000L // 5 minutes sampled window cap
    private const val VIDEO_THUMB_DIR = "veyra_ai_images"
    private const val THUMBNAIL_JPEG_QUALITY = 84

    private val SUPPORTED_VIDEO_MIMES = setOf(
        "video/mp4",
        "video/quicktime",
        "video/webm",
        "video/x-m4v"
    )

    private val SUPPORTED_VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "webm")

    interface FrameRetrieverAdapter {
        fun setDataSource(context: Context, uri: Uri): Boolean
        fun setDataSource(file: File): Boolean
        fun hasVideoTrack(): Boolean
        fun extractDurationMs(): Long
        fun extractMimeType(): String?
        fun frameAtTimeUs(timeUs: Long): Bitmap?
        fun release()
    }

    private class AndroidMediaMetadataRetrieverAdapter : FrameRetrieverAdapter {
        private val retriever = MediaMetadataRetriever()

        override fun setDataSource(context: Context, uri: Uri): Boolean {
            return runCatching {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                if (pfd != null) {
                    pfd.use {
                        retriever.setDataSource(it.fileDescriptor)
                    }
                    true
                } else {
                    retriever.setDataSource(context, uri)
                    true
                }
            }.getOrDefault(false)
        }

        override fun setDataSource(file: File): Boolean {
            return runCatching {
                retriever.setDataSource(file.absolutePath)
                true
            }.getOrDefault(false)
        }

        override fun hasVideoTrack(): Boolean {
            val hasVideo = runCatching {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            }.getOrNull()
            return hasVideo == null || hasVideo.equals("yes", ignoreCase = true)
        }

        override fun extractDurationMs(): Long {
            return runCatching {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            }.getOrDefault(0L)
        }

        override fun extractMimeType(): String? {
            return runCatching {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)?.lowercase(Locale.US)
            }.getOrNull()
        }

        override fun frameAtTimeUs(timeUs: Long): Bitmap? {
            return runCatching {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
            }.getOrNull()
        }

        override fun release() {
            runCatching { retriever.release() }
        }
    }

    @Volatile
    internal var retrieverFactoryOverride: (() -> FrameRetrieverAdapter)? = null

    fun extractVideoFrames(
        context: Context,
        uri: Uri,
        maxFrames: Int = MAX_FRAME_COUNT,
        maxDimensionPx: Int = DEFAULT_FRAME_DIMENSION_PX,
        onProgress: (step: Int, totalSteps: Int, detail: String) -> Unit = { _, _, _ -> },
        retrieverFactory: () -> FrameRetrieverAdapter = retrieverFactoryOverride ?: { AndroidMediaMetadataRetrieverAdapter() }
    ): Result<PendingVideoAttachment> = runCatching {
        ImagePreprocessor.cleanupStaleCacheFiles(context)
        val displayName = ImagePreprocessor.resolveDisplayName(context, uri, fallback = "Video.mp4")
        val declaredMime = runCatching {
            context.contentResolver.getType(uri)?.lowercase(Locale.US)
        }.getOrNull()
        val declaredSize = queryDeclaredSize(context, uri)
        if (declaredSize > MAX_VIDEO_FILE_BYTES) {
            throw IllegalArgumentException("Video \"$displayName\" exceeds the 250 MB on-device processing limit.")
        }

        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
        if (declaredMime != null && declaredMime.startsWith("image/")) {
            throw IllegalArgumentException("\"$displayName\" is an image. Select Attach Photos instead.")
        }
        if (declaredMime != null &&
            !declaredMime.startsWith("video/") &&
            declaredMime != "application/octet-stream" &&
            ext !in SUPPORTED_VIDEO_EXTENSIONS
        ) {
            throw IllegalArgumentException(
                "Unsupported video format ($declaredMime). Supported formats: MP4, MOV, WebM."
            )
        }
        if (declaredMime == null && ext.isNotEmpty() && ext !in SUPPORTED_VIDEO_EXTENSIONS) {
            throw IllegalArgumentException(
                "Unsupported file \"$displayName\". Select an MP4, MOV, or WebM video."
            )
        }

        val retriever = retrieverFactory()
        var stagedTempFile: File? = null
        try {
            onProgress(0, maxFrames.coerceAtLeast(1), "Inspecting video metadata…")
            var sourceReady = retriever.setDataSource(context, uri)
            if (!sourceReady) {
                stagedTempFile = ImagePreprocessor.stageUriToTempFile(
                    context = context,
                    uri = uri,
                    prefix = "vid",
                    maxBytes = MAX_VIDEO_FILE_BYTES,
                    mimeHint = declaredMime ?: "video/*"
                )
                sourceReady = retriever.setDataSource(stagedTempFile)
            }
            if (!sourceReady) {
                throw IllegalArgumentException("Unable to open video \"$displayName\". It may be inaccessible or corrupted.")
            }

            if (!retriever.hasVideoTrack()) {
                throw IllegalArgumentException("Selected file \"$displayName\" does not contain a valid video track.")
            }

            val detectedMime = retriever.extractMimeType()
            if (detectedMime != null &&
                detectedMime !in SUPPORTED_VIDEO_MIMES &&
                !detectedMime.startsWith("video/")
            ) {
                throw IllegalArgumentException("Unsupported video codec ($detectedMime). Supported containers: MP4, MOV, WebM.")
            }

            val durationMs = retriever.extractDurationMs()
            if (durationMs <= 0L) {
                throw IllegalArgumentException("Selected video \"$displayName\" has no playable duration or is corrupted.")
            }

            val timestamps = computeSampleTimestampsMs(
                durationMs = durationMs,
                maxFrames = maxFrames.coerceIn(1, 6)
            )
            val extractedFrames = mutableListOf<ExtractedVideoFrame>()
            var previewPath: String? = null
            var previewWidth = 0
            var previewHeight = 0

            timestamps.forEachIndexed { idx, tsMs ->
                val tsLabel = formatTimestamp(tsMs)
                onProgress(idx + 1, timestamps.size, "Extracting frame ${idx + 1}/${timestamps.size} ($tsLabel)…")
                val rawBmp = retriever.frameAtTimeUs(tsMs * 1_000L)
                if (rawBmp != null) {
                    var scaled: Bitmap? = null
                    try {
                        scaled = ImagePreprocessor.scaleToMaxDimension(rawBmp, maxDimensionPx)
                        val payload = ImagePreprocessor.bitmapToRgbPayload(scaled)
                        if (previewPath == null) {
                            val dir = File(context.filesDir, VIDEO_THUMB_DIR).apply { mkdirs() }
                            val thumbFile = File(dir, "vid_thumb_${UUID.randomUUID()}.jpg")
                            FileOutputStream(thumbFile).use { out ->
                                scaled.compress(Bitmap.CompressFormat.JPEG, THUMBNAIL_JPEG_QUALITY, out)
                            }
                            previewPath = thumbFile.absolutePath
                            previewWidth = payload.width
                            previewHeight = payload.height
                        }
                        extractedFrames.add(
                            ExtractedVideoFrame(
                                index = extractedFrames.size,
                                timestampMs = tsMs,
                                timestampLabel = tsLabel,
                                rgbPayload = payload
                            )
                        )
                    } finally {
                        if (scaled != null && scaled !== rawBmp) {
                            scaled.recycle()
                        }
                        rawBmp.recycle()
                    }
                }
            }

            if (extractedFrames.isEmpty() || previewPath == null) {
                throw IllegalArgumentException(
                    "Could not decode frames from \"$displayName\". Ensure it is a non-corrupt MP4, MOV, or WebM video."
                )
            }

            PendingVideoAttachment(
                displayName = displayName,
                durationMs = durationMs,
                durationLabel = formatTimestamp(durationMs),
                localThumbnailPath = previewPath,
                width = previewWidth,
                height = previewHeight,
                frames = extractedFrames,
                totalSizeBytes = declaredSize.takeIf { it > 0L } ?: stagedTempFile?.length() ?: 0L
            )
        } finally {
            retriever.release()
            stagedTempFile?.let { runCatching { it.delete() } }
        }
    }

    internal fun computeSampleTimestampsMs(durationMs: Long, maxFrames: Int = MAX_FRAME_COUNT): List<Long> {
        if (durationMs <= 0L) return emptyList()
        val boundedDuration = durationMs.coerceAtMost(MAX_ANALYZED_DURATION_MS)
        val count = when {
            boundedDuration < 2_000L -> 1
            boundedDuration < 6_000L -> minOf(2, maxFrames)
            boundedDuration < 15_000L -> minOf(3, maxFrames)
            else -> maxFrames
        }.coerceAtLeast(1)

        if (count == 1) {
            return listOf((boundedDuration * 0.2f).toLong().coerceAtLeast(0L))
        }

        val start = (boundedDuration * 0.08).toLong().coerceAtLeast(0L)
        val end = (boundedDuration * 0.90).toLong().coerceAtLeast(start + 1L)
        val step = (end - start).toDouble() / (count - 1).toDouble()
        return (0 until count).map { i ->
            (start + (i * step)).toLong().coerceIn(0L, boundedDuration - 1L)
        }.distinct()
    }

    internal fun formatTimestamp(ms: Long): String {
        val totalSeconds = (ms / 1_000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    private fun queryDeclaredSize(context: Context, uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !c.isNull(idx)) return@runCatching c.getLong(idx)
                }
            }
            0L
        }.getOrDefault(0L)
    }
}
