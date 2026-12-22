package com.example.auth

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Persists user-picked profile avatars securely inside app-private internal storage
 * (`filesDir/profile_avatars/`) scoped per authenticated UID.
 *
 * Uses internal files rather than cacheDir so browser "Clear Cache" never deletes the
 * user's chosen avatar. Because Firebase Storage is not provisioned in this build, local
 * avatars stay strictly on-device while remote provider photo URLs continue loading
 * directly via Coil.
 */
object ProfileAvatarStorage {
    private const val PREFS_NAME = "veyra_profile_local_avatars"
    private const val DIR_NAME = "profile_avatars"
    private const val MAX_DIMENSION_PX = 512
    private const val MAX_INPUT_BYTES = 12L * 1024L * 1024L

    private fun safeKey(uid: String): String =
        uid.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(80).ifBlank { "default" }

    fun getLocalAvatarUri(context: Context, uid: String?): String? {
        if (uid.isNullOrBlank()) return null
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val path = prefs.getString(safeKey(uid), null)?.takeIf { it.isNotBlank() } ?: return null
        val file = File(path)
        return if (file.exists() && file.length() > 0L) Uri.fromFile(file).toString() else null
    }

    fun resolveEffectiveAvatarUri(context: Context, user: AuthUserProfile?): String? {
        if (user == null) return null
        return getLocalAvatarUri(context, user.uid) ?: user.photoUrl?.takeIf { it.isNotBlank() }
    }

    suspend fun saveAvatarFromPickerUri(
        context: Context,
        uid: String,
        sourceUri: Uri
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
            val key = safeKey(uid)

            // Guard against oversized files before decoding.
            val declaredSize = resolver.openAssetFileDescriptor(sourceUri, "r")?.use { it.length } ?: -1L
            if (declaredSize > MAX_INPUT_BYTES) {
                throw IllegalArgumentException("Selected image is too large. Choose an image under 12 MB.")
            }

            // First pass bounds decode to keep memory footprint low.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            } ?: throw IllegalStateException("Unable to read selected image.")

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalArgumentException("Selected file is not a valid image.")
            }

            var sampleSize = 1
            while ((bounds.outWidth / sampleSize) > MAX_DIMENSION_PX * 2 ||
                (bounds.outHeight / sampleSize) > MAX_DIMENSION_PX * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: throw IllegalStateException("Unable to decode selected image.")

            val targetBitmap = scaleDownIfNeeded(decoded, MAX_DIMENSION_PX)
            val tempFile = File(dir, "${key}_avatar.tmp")
            val finalFile = File(dir, "${key}_avatar_${System.currentTimeMillis()}.jpg")

            FileOutputStream(tempFile).use { out ->
                val ok = targetBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                out.flush()
                if (!ok) {
                    throw IllegalStateException("Failed to save profile photo.")
                }
            }
            if (targetBitmap !== decoded) {
                decoded.recycle()
            }
            targetBitmap.recycle()

            if (!tempFile.exists() || tempFile.length() == 0L) {
                throw IllegalStateException("Profile photo file could not be verified.")
            }
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            // Clean up older avatar file for this account only after the new file is safely stored.
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val previousPath = prefs.getString(key, null)
            if (!previousPath.isNullOrBlank() && previousPath != finalFile.absolutePath) {
                runCatching { File(previousPath).delete() }
            }
            prefs.edit().putString(key, finalFile.absolutePath).apply()

            Uri.fromFile(finalFile).toString()
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / largest.toFloat()
        val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }
}
