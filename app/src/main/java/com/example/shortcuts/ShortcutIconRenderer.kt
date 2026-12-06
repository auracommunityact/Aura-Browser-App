package com.example.shortcuts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.drawable.IconCompat
import java.io.File
import kotlin.math.abs

/**
 * Renders crisp, launcher-safe Android Adaptive Icons (`108dp` canvas with `66dp` safe zone)
 * for Home Screen shortcuts and installed PWAs so website logos are never harshly clipped
 * by circular, squircle, or rounded-square Android launcher masks.
 */
object ShortcutIconRenderer {

    private const val ADAPTIVE_CANVAS_PX = 192
    private const val SAFE_ICON_FRACTION = 0.56f

    /**
     * Decodes a locally cached favicon file safely into an ARGB [Bitmap] without crashing on
     * corrupt or oversized binaries.
     */
    fun decodeLocalIconFile(filePath: String?): Bitmap? {
        if (filePath.isNullOrBlank()) return null
        val file = File(filePath)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        return decodeBitmapBytes(runCatching { file.readBytes() }.getOrNull())
    }

    fun decodeBitmapBytes(bytes: ByteArray?): Bitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 512 || bounds.outHeight / sampleSize > 512) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        }.getOrNull()
    }

    /**
     * Builds an Android [IconCompat] suitable for `ShortcutInfoCompat.Builder.setIcon(...)`.
     * Uses the real website/PWA bitmap inside an adaptive safe-zone canvas when available,
     * falling back to a clean branded monogram tile when a website provides no icon.
     */
    fun buildAdaptiveShortcutIcon(
        context: Context,
        sourceBitmap: Bitmap?,
        label: String,
        accentColor: Int? = null
    ): IconCompat {
        val adaptiveBitmap = if (sourceBitmap != null && !sourceBitmap.isRecycled) {
            renderBitmapIntoAdaptiveCanvas(sourceBitmap, accentColor)
        } else {
            renderFallbackMonogramBitmap(label, accentColor)
        }
        return IconCompat.createWithAdaptiveBitmap(adaptiveBitmap)
    }

    internal fun renderBitmapIntoAdaptiveCanvas(
        source: Bitmap,
        backgroundColor: Int? = null
    ): Bitmap {
        val output = Bitmap.createBitmap(
            ADAPTIVE_CANVAS_PX,
            ADAPTIVE_CANVAS_PX,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(output)
        val bg = backgroundColor ?: Color.parseColor("#FFFFFF")
        canvas.drawColor(bg)

        val targetSize = (ADAPTIVE_CANVAS_PX * SAFE_ICON_FRACTION).toInt()
        val aspect = source.width.toFloat() / source.height.coerceAtLeast(1).toFloat()
        val drawWidth: Float
        val drawHeight: Float
        if (aspect >= 1f) {
            drawWidth = targetSize.toFloat()
            drawHeight = (targetSize / aspect).coerceAtLeast(1f)
        } else {
            drawHeight = targetSize.toFloat()
            drawWidth = (targetSize * aspect).coerceAtLeast(1f)
        }

        val left = (ADAPTIVE_CANVAS_PX - drawWidth) / 2f
        val top = (ADAPTIVE_CANVAS_PX - drawHeight) / 2f
        val destRect = RectF(left, top, left + drawWidth, top + drawHeight)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, null, destRect, paint)
        return output
    }

    internal fun renderFallbackMonogramBitmap(
        label: String,
        backgroundColor: Int? = null
    ): Bitmap {
        val output = Bitmap.createBitmap(
            ADAPTIVE_CANVAS_PX,
            ADAPTIVE_CANVAS_PX,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(output)
        val palette = intArrayOf(
            Color.parseColor("#0A2238"),
            Color.parseColor("#0D3B66"),
            Color.parseColor("#114B5F"),
            Color.parseColor("#1B3B6F"),
            Color.parseColor("#071522")
        )
        val bg = backgroundColor ?: palette[abs(label.hashCode()) % palette.size]
        canvas.drawColor(bg)

        val initial = label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "W"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EAFBFF")
            textSize = ADAPTIVE_CANVAS_PX * 0.36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val textBounds = Rect()
        textPaint.getTextBounds(initial, 0, initial.length, textBounds)
        val centerX = ADAPTIVE_CANVAS_PX / 2f
        val centerY = ADAPTIVE_CANVAS_PX / 2f - textBounds.exactCenterY()
        canvas.drawText(initial, centerX, centerY, textPaint)
        return output
    }
}
