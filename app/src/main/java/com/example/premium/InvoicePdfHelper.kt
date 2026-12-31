package com.example.premium

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/**
 * Saves downloaded invoice/receipt PDF bytes securely with zero broad storage permissions:
 * - Writes a copy to Downloads via MediaStore on Android 10+ (API 29+) when possible.
 * - Also stages a FileProvider-backed temp file in `cacheDir/veyra_downloads_tmp/`
 *   so the user can immediately view or share the PDF with `FLAG_GRANT_READ_URI_PERMISSION`.
 */
object InvoicePdfHelper {

    fun saveAndOpenPdf(
        context: Context,
        bytes: ByteArray,
        rawFileName: String
    ): Result<String> = runCatching {
        val safeName = rawFileName
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .let { if (it.endsWith(".pdf", ignoreCase = true)) it else "$it.pdf" }

        // 1. Save user-visible copy into Downloads via scoped MediaStore (API 29+, zero permission)
        var savedLocationLabel = "cache"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOWNLOADS}/VEYRA/Invoices"
                    )
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    savedLocationLabel = "Downloads/VEYRA/Invoices/$safeName"
                }
            }
        }

        // 2. Stage FileProvider copy in configured cache path for immediate viewing/sharing
        val cacheFolder = File(context.cacheDir, "veyra_downloads_tmp").apply { mkdirs() }
        val stagedFile = File(cacheFolder, safeName)
        stagedFile.writeBytes(bytes)

        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            stagedFile
        )

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(viewIntent)
        } catch (_: ActivityNotFoundException) {
            val shareIntent = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Open or save $safeName"
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(shareIntent)
        }

        if (savedLocationLabel != "cache") {
            "Saved to $savedLocationLabel"
        } else {
            "Opened $safeName"
        }
    }
}
