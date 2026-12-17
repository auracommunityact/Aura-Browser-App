package com.example.ai.runtime

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Discovers, persists, stages, reconstructs, and SHA-256 validates Gemma 4 GGUF weights and
 * multimodal projectors using Android app storage and SharedPreferences — without hardcoded paths.
 */
class AIModelRepository(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher
) {
    private val appContext = context.applicationContext

    private val prefs by lazy {
        runCatching { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
    }

    data class StagedModelResult(
        val file: File,
        val sha256: String,
        val verificationNote: String
    )

    data class LocalValidationResult(
        val sha256: String = "",
        val verificationNote: String = "",
        val errorKind: ModelErrorKind? = null,
        val errorMessage: String? = null
    )

    sealed interface StagingOutcome {
        data class Success(val result: StagedModelResult) : StagingOutcome
        data class Failure(val kind: ModelErrorKind, val message: String) : StagingOutcome
        data object Cancelled : StagingOutcome
    }

    fun markInstalledModelAvailable(
        modelFile: File,
        mmprojFile: File?,
        verifiedSha256: String
    ): Boolean {
        if (!isCandidateGgufFile(modelFile)) return false
        runCatching {
            prefs?.edit()?.apply {
                putString(KEY_LAST_MODEL_PATH, modelFile.absolutePath)
                if (mmprojFile != null && mmprojFile.exists()) {
                    putString(KEY_LAST_MMPROJ_PATH, mmprojFile.absolutePath)
                } else {
                    remove(KEY_LAST_MMPROJ_PATH)
                }
                if (verifiedSha256.isNotBlank()) {
                    putString(KEY_LAST_MODEL_SHA256, verifiedSha256)
                }
                apply()
            }
        }
        return true
    }

    fun saveLastModelPath(filePath: String) {
        runCatching {
            prefs?.edit()?.putString(KEY_LAST_MODEL_PATH, filePath)?.apply()
        }
    }

    fun getDownloadCenterRootPath(): String = File(appContext.filesDir, AI_INSTALL_DIR_NAME).absolutePath

    fun clearDownloadCenterPrefs(installedRoot: String = getDownloadCenterRootPath()) {
        runCatching {
            val savedPath = prefs?.getString(KEY_LAST_MODEL_PATH, null).orEmpty()
            val savedMmproj = prefs?.getString(KEY_LAST_MMPROJ_PATH, null).orEmpty()
            prefs?.edit()?.apply {
                if (savedPath.startsWith(installedRoot)) {
                    remove(KEY_LAST_MODEL_PATH)
                    remove(KEY_LAST_MODEL_SHA256)
                }
                if (savedMmproj.startsWith(installedRoot)) {
                    remove(KEY_LAST_MMPROJ_PATH)
                }
                apply()
            }
        }
    }

    fun clearDiagnosticStorageAndPrefs() {
        File(appContext.filesDir, DIAGNOSTIC_DIR_NAME).deleteRecursively()
        runCatching { prefs?.edit()?.remove(KEY_LAST_MODEL_PATH)?.apply() }
    }

    fun isInsideDownloadCenterDir(file: File): Boolean {
        val aiRoot = runCatching { File(appContext.filesDir, AI_INSTALL_DIR_NAME).canonicalPath }
            .getOrNull() ?: return false
        val target = runCatching { file.canonicalPath }.getOrNull() ?: return false
        return target.startsWith(aiRoot + File.separator)
    }

    fun discoverSavedMmprojFile(): File? {
        val saved = prefs?.getString(KEY_LAST_MMPROJ_PATH, null)?.trim()
        if (!saved.isNullOrEmpty()) {
            val f = File(saved)
            if (f.exists() && f.isFile && f.canRead() && f.length() >= 1024L) return f
        }
        val mmproj = File(
            File(File(appContext.filesDir, AI_INSTALL_DIR_NAME), "mmproj"),
            VeyraModelReleaseManifest.MMPROJ_FILENAME
        )
        return mmproj.takeIf { it.exists() && it.isFile && it.canRead() && it.length() >= 1024L }
    }

    fun discoverSavedLocalModelFile(): File? {
        val savedPath = prefs?.getString(KEY_LAST_MODEL_PATH, null)?.trim()
        if (!savedPath.isNullOrEmpty()) {
            val savedFile = File(savedPath)
            if (isCandidateGgufFile(savedFile)) {
                return savedFile
            }
        }
        val aiDir = File(appContext.filesDir, AI_INSTALL_DIR_NAME)
        if (aiDir.exists() && aiDir.isDirectory) {
            val aiCandidates = aiDir.listFiles()?.filter { isCandidateGgufFile(it) }.orEmpty()
            val primary = aiCandidates.firstOrNull {
                it.name.equals(VeyraModelReleaseManifest.BASE_MODEL_FILENAME, ignoreCase = true)
            } ?: aiCandidates.maxByOrNull { it.lastModified() }
            if (primary != null) return primary
        }
        val diagDir = File(appContext.filesDir, DIAGNOSTIC_DIR_NAME)
        if (!diagDir.exists() || !diagDir.isDirectory) return null
        val candidates = diagDir.listFiles()?.filter { isCandidateGgufFile(it) }.orEmpty()
        return candidates.firstOrNull {
            it.name.equals(VeyraModelReleaseManifest.BASE_MODEL_FILENAME, ignoreCase = true)
        } ?: candidates.maxByOrNull { it.lastModified() }
    }

    fun isCandidateGgufFile(file: File): Boolean {
        val name = file.name.lowercase()
        return file.exists() &&
            file.isFile &&
            file.canRead() &&
            file.length() >= 1024L &&
            name.endsWith(".gguf") &&
            !name.contains("mmproj") &&
            !name.endsWith(".part") &&
            !name.endsWith(".assembling")
    }

    suspend fun validateLocalGgufFile(file: File): LocalValidationResult = withContext(ioDispatcher) {
        validateCompleteLocalGgufFile(file)
    }

    internal fun validateCompleteLocalGgufFile(file: File): LocalValidationResult {
        val exactName = validateExactFileName(file.name)
            ?: return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "Invalid filename '${file.name}'."
            )

        val splitMatch = SPLIT_PART_REGEX.matchEntire(exactName)
        if (splitMatch != null) {
            return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "'$exactName' is a raw byte-split chunk, not a complete GGUF model. Reconstruct '${splitMatch.groupValues[1]}.gguf' or select all split parts together."
            )
        }

        if (!exactName.lowercase().endsWith(".gguf")) {
            return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "Unsupported file '$exactName'. Select a complete .gguf model file or select all split .part-00 / .part-01 chunks together."
            )
        }

        if (exactName.equals(VeyraModelReleaseManifest.MMPROJ_FILENAME, ignoreCase = true) ||
            exactName.lowercase().contains("mmproj")
        ) {
            return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "'$exactName' is a vision projector (mmproj), not the Gemma 4 text LLM weights."
            )
        }

        if (file.length() < 1024L) {
            return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "'$exactName' is empty or truncated (${file.length()} bytes)."
            )
        }

        val header = ByteArray(4)
        val headerRead = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(-1)
        if (headerRead < 4 || !hasGgufMagic(header)) {
            return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "'$exactName' does not start with a valid GGUF header (found ${header.joinToString("") { "%02x".format(it) }})."
            )
        }

        val sha256 = runCatching { computeFileSha256(file) }.getOrElse {
            return LocalValidationResult(
                errorKind = ModelErrorKind.STAGING_FAILED,
                errorMessage = "Failed computing SHA-256 for '$exactName': ${it.message}"
            )
        }

        return verifySingleModelDigest(exactName, sha256)
    }

    suspend fun stageUrisToDiagnosticStorage(
        uris: List<Uri>,
        freeBytes: Long,
        onStagingProgress: (fileName: String, bytesCopied: Long, totalBytes: Long) -> Unit
    ): StagingOutcome = withContext(ioDispatcher) {
        if (uris.size == 1) {
            copySingleUriToDiagnosticStorage(uris.first(), freeBytes, onStagingProgress)
        } else {
            reconstructSplitPartsToDiagnosticStorage(uris, freeBytes, onStagingProgress)
        }
    }

    private suspend fun copySingleUriToDiagnosticStorage(
        uri: Uri,
        freeBytes: Long,
        onStagingProgress: (fileName: String, bytesCopied: Long, totalBytes: Long) -> Unit
    ): StagingOutcome {
        val resolver = appContext.contentResolver
        val (rawName, declaredSize) = resolveUriMetadata(uri)
        val exactName = validateExactFileName(rawName)
            ?: return StagingOutcome.Failure(
                ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                "Unsafe or invalid filename '$rawName'."
            )

        val splitMatch = SPLIT_PART_REGEX.matchEntire(exactName)
        if (splitMatch != null) {
            return StagingOutcome.Failure(
                ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                "'$exactName' is a raw byte-split chunk. Select ALL chunks (${splitMatch.groupValues[1]}.part-00 and .part-01) together, or select the already reconstructed .gguf file."
            )
        }

        if (!exactName.lowercase().endsWith(".gguf")) {
            return StagingOutcome.Failure(
                ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                "Unsupported file '$exactName'. Select a valid .gguf model file or select all split .part-00 / .part-01 chunks."
            )
        }

        if (exactName.equals(VeyraModelReleaseManifest.MMPROJ_FILENAME, ignoreCase = true) ||
            exactName.lowercase().contains("mmproj")
        ) {
            return StagingOutcome.Failure(
                ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                "'$exactName' is the vision projector (mmproj), not the Gemma 4 LLM weights."
            )
        }

        if (declaredSize > 0L && freeBytes > 0L && declaredSize + STORAGE_HEADROOM_BYTES > freeBytes) {
            return StagingOutcome.Failure(
                ModelErrorKind.STAGING_FAILED,
                "Insufficient app storage to stage $exactName (${DeviceCapabilityChecker.formatGiB(declaredSize)} needed, ${DeviceCapabilityChecker.formatGiB(freeBytes)} free)."
            )
        }

        val diagDir = File(appContext.filesDir, DIAGNOSTIC_DIR_NAME).apply { mkdirs() }
        diagDir.listFiles()?.forEach { old -> old.delete() }
        val tempFile = File(diagDir, "$exactName.part")
        val finalFile = File(diagDir, exactName)

        return try {
            onStagingProgress(exactName, 0L, declaredSize)

            val input = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Unable to open selected file stream.")

            val fullDigest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(4)
            var headerFilled = 0
            var copied = 0L
            var lastUiEmit = 0L

            input.use { src ->
                FileOutputStream(tempFile).use { dst ->
                    val buffer = ByteArray(DEFAULT_COPY_BUFFER_BYTES)
                    while (true) {
                        if (!currentCoroutineContext().isActive) {
                            throw CancellationException("File staging cancelled")
                        }
                        val read = src.read(buffer)
                        if (read < 0) break
                        if (headerFilled < 4) {
                            val toCopy = minOf(4 - headerFilled, read)
                            System.arraycopy(buffer, 0, header, headerFilled, toCopy)
                            headerFilled += toCopy
                        }
                        dst.write(buffer, 0, read)
                        fullDigest.update(buffer, 0, read)
                        copied += read
                        val now = System.currentTimeMillis()
                        if (now - lastUiEmit >= 120L) {
                            lastUiEmit = now
                            onStagingProgress(exactName, copied, declaredSize)
                        }
                    }
                    dst.fd.sync()
                }
            }

            if (tempFile.length() < 1024L || headerFilled < 4 || !hasGgufMagic(header)) {
                tempFile.delete()
                return StagingOutcome.Failure(
                    ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                    "Selected file '$exactName' is empty, truncated, or missing GGUF header magic."
                )
            }

            val sha256 = fullDigest.digest().toHexLower()
            val digestCheck = verifySingleModelDigest(exactName, sha256)
            if (digestCheck.errorKind != null) {
                tempFile.delete()
                return StagingOutcome.Failure(
                    digestCheck.errorKind,
                    digestCheck.errorMessage ?: "SHA-256 validation failed."
                )
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.delete()
                return StagingOutcome.Failure(
                    ModelErrorKind.STAGING_FAILED,
                    "Failed finalizing staged GGUF file."
                )
            }

            StagingOutcome.Success(
                StagedModelResult(finalFile, sha256, digestCheck.verificationNote)
            )
        } catch (_: CancellationException) {
            tempFile.delete()
            StagingOutcome.Cancelled
        } catch (t: Throwable) {
            tempFile.delete()
            finalFile.delete()
            StagingOutcome.Failure(
                ModelErrorKind.STAGING_FAILED,
                "Failed staging GGUF file: ${t.message ?: t.javaClass.simpleName}"
            )
        }
    }

    private suspend fun reconstructSplitPartsToDiagnosticStorage(
        uris: List<Uri>,
        freeBytes: Long,
        onStagingProgress: (fileName: String, bytesCopied: Long, totalBytes: Long) -> Unit
    ): StagingOutcome {
        val parts = mutableListOf<SplitPartEntry>()
        for (uri in uris) {
            val (rawName, size) = resolveUriMetadata(uri)
            val exactName = validateExactFileName(rawName)
            val match = exactName?.let { SPLIT_PART_REGEX.matchEntire(it) }
            if (exactName == null || match == null) {
                return StagingOutcome.Failure(
                    ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                    "Multi-file selection expects matching split chunks named '<model>.part-00', '<model>.part-01', ... (unexpected file: '$rawName')."
                )
            }
            val basePrefix = match.groupValues[1]
            val idx = match.groupValues[2].toIntOrNull() ?: -1
            if (idx < 0) {
                return StagingOutcome.Failure(
                    ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                    "Invalid split part index in '$exactName'."
                )
            }
            parts.add(SplitPartEntry(uri, exactName, size, basePrefix, idx))
        }

        val distinctPrefixes = parts.map { it.basePrefix }.distinct()
        if (distinctPrefixes.size != 1) {
            return StagingOutcome.Failure(
                ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                "Selected split parts belong to different models: ${distinctPrefixes.joinToString()}."
            )
        }

        val sortedParts = parts.sortedBy { it.partIndex }
        for (expectedIdx in sortedParts.indices) {
            if (sortedParts[expectedIdx].partIndex != expectedIdx) {
                return StagingOutcome.Failure(
                    ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                    "Missing or duplicate split part: expected index ${expectedIdx.toString().padStart(2, '0')}, found ${sortedParts.joinToString { p -> p.fileName }}."
                )
            }
        }

        val targetFileName = "${distinctPrefixes.first()}.gguf"
        val declaredTotal = if (sortedParts.all { it.declaredSize > 0L }) {
            sortedParts.sumOf { it.declaredSize }
        } else {
            -1L
        }

        if (declaredTotal > 0L && freeBytes > 0L && declaredTotal + STORAGE_HEADROOM_BYTES > freeBytes) {
            return StagingOutcome.Failure(
                ModelErrorKind.STAGING_FAILED,
                "Insufficient app storage to reconstruct $targetFileName (${DeviceCapabilityChecker.formatGiB(declaredTotal)} needed, ${DeviceCapabilityChecker.formatGiB(freeBytes)} free)."
            )
        }

        val diagDir = File(appContext.filesDir, DIAGNOSTIC_DIR_NAME).apply { mkdirs() }
        diagDir.listFiles()?.forEach { old -> old.delete() }
        val tempFile = File(diagDir, "$targetFileName.assembling")
        val finalFile = File(diagDir, targetFileName)

        return try {
            val overallDigest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(4)
            var headerFilled = 0
            var totalCopied = 0L
            var lastUiEmit = 0L

            FileOutputStream(tempFile).use { dst ->
                val buffer = ByteArray(DEFAULT_COPY_BUFFER_BYTES)
                for (part in sortedParts) {
                    val partDigest = MessageDigest.getInstance("SHA-256")
                    val input = appContext.contentResolver.openInputStream(part.uri)
                        ?: throw IllegalStateException("Unable to open stream for '${part.fileName}'.")

                    input.use { src ->
                        while (true) {
                            if (!currentCoroutineContext().isActive) {
                                throw CancellationException("Reconstruction cancelled")
                            }
                            val read = src.read(buffer)
                            if (read < 0) break
                            if (headerFilled < 4) {
                                val toCopy = minOf(4 - headerFilled, read)
                                System.arraycopy(buffer, 0, header, headerFilled, toCopy)
                                headerFilled += toCopy
                            }
                            dst.write(buffer, 0, read)
                            partDigest.update(buffer, 0, read)
                            overallDigest.update(buffer, 0, read)
                            totalCopied += read
                            val now = System.currentTimeMillis()
                            if (now - lastUiEmit >= 120L) {
                                lastUiEmit = now
                                onStagingProgress(
                                    "Reconstructing ${part.fileName} -> $targetFileName",
                                    totalCopied,
                                    declaredTotal
                                )
                            }
                        }
                    }

                    val actualPartSha = partDigest.digest().toHexLower()
                    val expectedPartSha = VeyraModelReleaseManifest.KNOWN_PART_SHA256[part.fileName]
                    if (expectedPartSha != null && !actualPartSha.equals(expectedPartSha, ignoreCase = true)) {
                        throw IllegalStateException(
                            "SHA-256 mismatch for '${part.fileName}'. Expected $expectedPartSha, got $actualPartSha."
                        )
                    }
                }
                dst.fd.sync()
            }

            if (headerFilled < 4 || !hasGgufMagic(header)) {
                tempFile.delete()
                return StagingOutcome.Failure(
                    ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                    "Reconstructed '$targetFileName' does not start with valid GGUF header magic."
                )
            }

            val finalSha = overallDigest.digest().toHexLower()
            val expectedFinalSha = VeyraModelReleaseManifest.KNOWN_FULL_MODEL_SHA256[targetFileName]
            if (expectedFinalSha != null && !finalSha.equals(expectedFinalSha, ignoreCase = true)) {
                tempFile.delete()
                return StagingOutcome.Failure(
                    ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                    "Reconstructed '$targetFileName' failed SHA-256 verification. Expected $expectedFinalSha, got $finalSha. Make sure all release parts (part-00 & part-01) were selected."
                )
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.delete()
                return StagingOutcome.Failure(
                    ModelErrorKind.STAGING_FAILED,
                    "Failed renaming reconstructed model to '$targetFileName'."
                )
            }

            val note = if (finalSha.equals(VeyraModelReleaseManifest.BASE_MODEL_SHA256, ignoreCase = true)) {
                "Reconstructed ${sortedParts.size} parts & SHA-256 verified ($finalSha)"
            } else {
                "Reconstructed ${sortedParts.size} parts • SHA-256: $finalSha"
            }
            StagingOutcome.Success(StagedModelResult(finalFile, finalSha, note))
        } catch (_: CancellationException) {
            tempFile.delete()
            StagingOutcome.Cancelled
        } catch (t: Throwable) {
            tempFile.delete()
            finalFile.delete()
            val kind = if (t.message?.contains("SHA-256 mismatch") == true) {
                ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL
            } else {
                ModelErrorKind.STAGING_FAILED
            }
            StagingOutcome.Failure(
                kind,
                t.message ?: "Failed reconstructing split model parts."
            )
        }
    }

    private fun verifySingleModelDigest(fileName: String, sha256: String): LocalValidationResult {
        if (sha256.equals(VeyraModelReleaseManifest.MMPROJ_SHA256, ignoreCase = true)) {
            return LocalValidationResult(
                sha256 = sha256,
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "File SHA-256 matches the vision projector (${VeyraModelReleaseManifest.MMPROJ_FILENAME}), not the Gemma 4 LLM weights."
            )
        }

        if (sha256.equals(VeyraModelReleaseManifest.PART_00_SHA256, ignoreCase = true)) {
            return LocalValidationResult(
                sha256 = sha256,
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "File SHA-256 matches incomplete chunk '${VeyraModelReleaseManifest.PART_00_FILENAME}'. Reconstruct with '${VeyraModelReleaseManifest.PART_01_FILENAME}' before loading."
            )
        }

        val expectedForExactName = VeyraModelReleaseManifest.KNOWN_FULL_MODEL_SHA256[fileName]
        if (expectedForExactName != null && !sha256.equals(expectedForExactName, ignoreCase = true)) {
            return LocalValidationResult(
                sha256 = sha256,
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "SHA-256 mismatch for '$fileName'. Expected $expectedForExactName, got $sha256. Re-verify or re-reconstruct the file."
            )
        }

        val note = if (sha256.equals(VeyraModelReleaseManifest.BASE_MODEL_SHA256, ignoreCase = true)) {
            "SHA-256 verified against VEYRA Gemma 4 E2B Q4_0 release ($sha256)"
        } else {
            "SHA-256 computed: $sha256 (custom local GGUF)"
        }
        return LocalValidationResult(sha256 = sha256, verificationNote = note)
    }

    private fun resolveUriMetadata(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "model.gguf"
        var size = -1L
        runCatching {
            appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        val queried = cursor.getString(nameIdx)
                        if (!queried.isNullOrBlank()) name = queried
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        return name to size
    }

    companion object {
        private const val PREFS_NAME = "veyra_local_ai_prefs"
        private const val KEY_LAST_MODEL_PATH = "last_verified_gguf_path"
        private const val KEY_LAST_MMPROJ_PATH = "last_verified_mmproj_path"
        private const val KEY_LAST_MODEL_SHA256 = "last_verified_gguf_sha256"
        const val DIAGNOSTIC_DIR_NAME = "veyra_ai_diag"
        const val AI_INSTALL_DIR_NAME = "veyra_ai"
        private const val DEFAULT_COPY_BUFFER_BYTES = 256 * 1024
        private const val STORAGE_HEADROOM_BYTES = 128L * 1024L * 1024L
        private val SPLIT_PART_REGEX = Regex("^(.+)\\.part-(\\d{2,})$", RegexOption.IGNORE_CASE)

        internal fun validateExactFileName(rawName: String): String? {
            val base = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
            if (base.isEmpty() || base == "." || base == ".." || base.contains("..")) return null
            if (base.any { it.code < 32 }) return null
            return base
        }

        internal fun hasGgufMagic(bytes: ByteArray): Boolean {
            return bytes.size >= 4 &&
                bytes[0] == 'G'.code.toByte() &&
                bytes[1] == 'G'.code.toByte() &&
                bytes[2] == 'U'.code.toByte() &&
                bytes[3] == 'F'.code.toByte()
        }

        internal fun computeFileSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(DEFAULT_COPY_BUFFER_BYTES)
            FileInputStream(file).use { src ->
                while (true) {
                    val read = src.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().toHexLower()
        }

        private fun ByteArray.toHexLower(): String {
            val hex = StringBuilder(size * 2)
            for (b in this) {
                hex.append("%02x".format(b.toInt() and 0xff))
            }
            return hex.toString()
        }
    }
}
