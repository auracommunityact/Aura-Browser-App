package com.example.ai.download

import android.content.Context
import android.os.StatFs
import com.example.ai.runtime.GemmaRuntimeManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

data class PersistedAiDownloadState(
    val status: AiInstallStatus = AiInstallStatus.AI_NOT_INSTALLED,
    val verifiedAssets: Set<AiAssetId> = emptySet(),
    val installedModelSha256: String = "",
    val installedMmprojSha256: String = "",
    val installedAtMillis: Long = 0L,
    val etags: Map<AiAssetId, String> = emptyMap(),
    val lastModifieds: Map<AiAssetId, String> = emptyMap(),
    val errorMessage: String? = null
)

sealed interface StorageOrVerifyResult<out T> {
    data class Success<T>(val value: T) : StorageOrVerifyResult<T>
    data class Corrupted(val assetId: AiAssetId?, val message: String) : StorageOrVerifyResult<Nothing>
    data class Failed(val message: String) : StorageOrVerifyResult<Nothing>
}

/**
 * Manages app-private `filesDir/veyra_ai/` storage, peak disk space checks,
 * streaming SHA-256 verification, GGUF header checks, atomic split reconstruction,
 * and atomic state persistence without any external storage permissions.
 */
class AiModelStorageAndVerifier(
    private val context: Context,
    private val spec: AiModelReleaseManifestSpec = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC,
    private val availableBytesProvider: (File) -> Long = ::defaultAvailableBytes
) {

    fun rootDir(): File {
        val dir = File(context.filesDir, ROOT_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun stagingDir(): File {
        val dir = File(rootDir(), STAGING_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun mmprojDir(): File {
        val dir = File(rootDir(), MMPROJ_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun installedModelFile(): File = confineChild(rootDir(), spec.reconstructedModelFileName)

    fun installedMmprojFile(): File = confineChild(mmprojDir(), spec.assetFor(AiAssetId.MMPROJ).fileName)

    fun stagedAssetFile(id: AiAssetId): File {
        val assetSpec = spec.assetFor(id)
        val stagedName = when (id) {
            AiAssetId.MMPROJ -> "${assetSpec.fileName}.download"
            else -> assetSpec.fileName
        }
        return confineChild(stagingDir(), stagedName)
    }

    private fun assemblingModelFile(): File =
        confineChild(stagingDir(), "${spec.reconstructedModelFileName}.assembling")

    private fun stateFile(): File = confineChild(rootDir(), STATE_FILE_NAME)

    fun availableDeviceStorageBytes(): Long {
        val root = rootDir()
        return availableBytesProvider(root).coerceAtLeast(0L)
    }

    /**
     * Computes exact storage needed to finish downloading AND reconstructing into the target GGUF,
     * crediting bytes already safely present in `stagingDir()` or installed destination.
     */
    fun evaluateStorageBudget(): AiStorageSummary {
        val installedModel = installedModelFile()
        val installedMmproj = installedMmprojFile()
        val modelAlreadyComplete = installedModel.exists() &&
            installedModel.isFile &&
            installedModel.length() == spec.reconstructedModelSizeBytes

        var alreadyOnDisk = 0L
        var remainingDownload = 0L

        for (asset in spec.assets) {
            val onDiskForAsset = when {
                asset.id == AiAssetId.MMPROJ &&
                    installedMmproj.exists() &&
                    installedMmproj.length() == asset.expectedSizeBytes -> asset.expectedSizeBytes
                (asset.id == AiAssetId.PART_00 || asset.id == AiAssetId.PART_01) && modelAlreadyComplete ->
                    asset.expectedSizeBytes
                else -> {
                    val staged = stagedAssetFile(asset.id)
                    if (staged.exists() && staged.isFile) {
                        staged.length().coerceIn(0L, asset.expectedSizeBytes)
                    } else {
                        0L
                    }
                }
            }
            alreadyOnDisk += onDiskForAsset
            remainingDownload += (asset.expectedSizeBytes - onDiskForAsset).coerceAtLeast(0L)
        }

        // During split reconstruction, part-00 + part-01 exist alongside the target `.assembling` GGUF
        // until concatenation + SHA-256 verification succeed and split parts are deleted.
        val assemblingLen = assemblingModelFile().takeIf { it.exists() }?.length() ?: 0L
        val reconstructionNeeded = if (modelAlreadyComplete) {
            0L
        } else {
            (spec.reconstructedModelSizeBytes - assemblingLen).coerceAtLeast(0L)
        }

        val headroom = if (modelAlreadyComplete && remainingDownload == 0L) 0L else spec.safetyHeadroomBytes
        val peakRequired = remainingDownload + reconstructionNeeded + headroom
        val available = availableDeviceStorageBytes()

        return AiStorageSummary(
            totalDownloadBytes = spec.totalDownloadBytes,
            alreadyOnDiskBytes = alreadyOnDisk,
            remainingDownloadBytes = remainingDownload,
            reconstructionWorkspaceBytes = reconstructionNeeded,
            safetyHeadroomBytes = headroom,
            peakRequiredFreeBytes = peakRequired,
            availableDeviceBytes = available,
            hasSufficientStorage = available >= peakRequired
        )
    }

    internal fun loadPersistedState(): PersistedAiDownloadState {
        val file = stateFile()
        if (!file.exists() || !file.isFile) return PersistedAiDownloadState()
        return runCatching {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val statusName = json.optString("status", AiInstallStatus.AI_NOT_INSTALLED.name)
            val status = AiInstallStatus.entries.firstOrNull { it.name == statusName }
                ?: AiInstallStatus.AI_NOT_INSTALLED
            val verifiedSet = buildSet {
                val arr = json.optJSONArray("verifiedAssets")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        AiAssetId.entries.firstOrNull { it.name == arr.optString(i) }?.let { add(it) }
                    }
                }
            }
            val etagsObj = json.optJSONObject("etags")
            val etags = buildMap {
                etagsObj?.keys()?.forEach { k ->
                    AiAssetId.entries.firstOrNull { it.name == k }?.let { id ->
                        put(id, etagsObj.optString(k, ""))
                    }
                }
            }
            val lmObj = json.optJSONObject("lastModifieds")
            val lms = buildMap {
                lmObj?.keys()?.forEach { k ->
                    AiAssetId.entries.firstOrNull { it.name == k }?.let { id ->
                        put(id, lmObj.optString(k, ""))
                    }
                }
            }
            PersistedAiDownloadState(
                status = status,
                verifiedAssets = verifiedSet,
                installedModelSha256 = json.optString("installedModelSha256", ""),
                installedMmprojSha256 = json.optString("installedMmprojSha256", ""),
                installedAtMillis = json.optLong("installedAtMillis", 0L),
                etags = etags,
                lastModifieds = lms,
                errorMessage = json.optString("errorMessage", "").takeIf { it.isNotBlank() }
            )
        }.getOrElse { PersistedAiDownloadState() }
    }

    internal fun savePersistedState(state: PersistedAiDownloadState) {
        val root = rootDir()
        val json = JSONObject().apply {
            put("status", state.status.name)
            put("verifiedAssets", org.json.JSONArray(state.verifiedAssets.map { it.name }))
            put("installedModelSha256", state.installedModelSha256)
            put("installedMmprojSha256", state.installedMmprojSha256)
            put("installedAtMillis", state.installedAtMillis)
            put("etags", JSONObject().apply {
                state.etags.forEach { (k, v) -> put(k.name, v) }
            })
            put("lastModifieds", JSONObject().apply {
                state.lastModifieds.forEach { (k, v) -> put(k.name, v) }
            })
            if (!state.errorMessage.isNullOrBlank()) {
                put("errorMessage", state.errorMessage)
            }
        }
        val tmp = confineChild(root, "$STATE_FILE_NAME.tmp")
        val target = stateFile()
        runCatching {
            tmp.writeText(json.toString(), Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun cleanupAssemblingTemp() {
        runCatching {
            val assembling = assemblingModelFile()
            if (assembling.exists()) assembling.delete()
        }
    }

    fun deleteStagedTemporaryFiles() {
        runCatching {
            stagingDir().deleteRecursively()
        }
    }

    fun deleteAllAiFiles() {
        runCatching {
            rootDir().deleteRecursively()
        }
    }

    suspend fun verifyFileSha256Streaming(
        file: File,
        expectedSizeBytes: Long,
        expectedSha256: String,
        requireGgufMagic: Boolean,
        assetId: AiAssetId?,
        onBytesProcessed: suspend (processedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): StorageOrVerifyResult<String> {
        if (!file.exists() || !file.isFile || !file.canRead()) {
            return StorageOrVerifyResult.Corrupted(
                assetId = assetId,
                message = "File '${file.name}' is missing or unreadable during verification."
            )
        }
        val actualLength = file.length()
        if (actualLength != expectedSizeBytes) {
            return StorageOrVerifyResult.Corrupted(
                assetId = assetId,
                message = "File size mismatch for '${file.name}': expected $expectedSizeBytes bytes, found $actualLength bytes."
            )
        }

        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(STREAM_BUFFER_BYTES)
            var processed = 0L
            var checkedMagic = !requireGgufMagic

            FileInputStream(file).use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (!checkedMagic) {
                        if (read < 4 || !GemmaRuntimeManager.hasGgufMagic(buffer)) {
                            return StorageOrVerifyResult.Corrupted(
                                assetId = assetId,
                                message = "File '${file.name}' failed GGUF binary header verification."
                            )
                        }
                        checkedMagic = true
                    }
                    digest.update(buffer, 0, read)
                    processed += read
                    onBytesProcessed(processed, actualLength)
                }
            }

            val actualHash = digest.digest().toHexLower()
            if (!actualHash.equals(expectedSha256, ignoreCase = true)) {
                StorageOrVerifyResult.Corrupted(
                    assetId = assetId,
                    message = "SHA-256 mismatch for '${file.name}'. Expected ${expectedSha256.take(12)}…, got ${actualHash.take(12)}…."
                )
            } else {
                StorageOrVerifyResult.Success(actualHash)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            StorageOrVerifyResult.Failed("Verification I/O error for '${file.name}': ${e.message}")
        }
    }

    /**
     * Streams `part-00` then `part-01` sequentially into `gemma-4-E2B_q4_0-it.gguf.assembling`
     * with a 256 KB buffer (zero full-file RAM buffering), validates GGUF header + exact length +
     * full SHA-256 on the fly, and keeps the previous installed file untouched until verification passes.
     */
    suspend fun reconstructSplitModelStreaming(
        onProgressPercent: suspend (percent: Int, writtenBytes: Long, totalBytes: Long) -> Unit
    ): StorageOrVerifyResult<File> {
        val part00 = stagedAssetFile(AiAssetId.PART_00)
        val part01 = stagedAssetFile(AiAssetId.PART_01)
        val p00Spec = spec.assetFor(AiAssetId.PART_00)
        val p01Spec = spec.assetFor(AiAssetId.PART_01)

        if (!part00.exists() || part00.length() != p00Spec.expectedSizeBytes) {
            return StorageOrVerifyResult.Corrupted(
                AiAssetId.PART_00,
                "Cannot reconstruct model: '${part00.name}' is missing or incomplete."
            )
        }
        if (!part01.exists() || part01.length() != p01Spec.expectedSizeBytes) {
            return StorageOrVerifyResult.Corrupted(
                AiAssetId.PART_01,
                "Cannot reconstruct model: '${part01.name}' is missing or incomplete."
            )
        }

        val assembling = assemblingModelFile()
        runCatching { if (assembling.exists()) assembling.delete() }
        assembling.parentFile?.mkdirs()

        val expectedTotal = spec.reconstructedModelSizeBytes
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        val digest = MessageDigest.getInstance("SHA-256")
        var totalWritten = 0L
        var checkedGgufMagic = !spec.requireGgufMagic
        var lastReportedPct = -1

        try {
            FileOutputStream(assembling, false).use { out ->
                for (partFile in listOf(part00, part01)) {
                    FileInputStream(partFile).use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (!checkedGgufMagic) {
                                if (read < 4 || !GemmaRuntimeManager.hasGgufMagic(buffer)) {
                                    assembling.delete()
                                    return StorageOrVerifyResult.Corrupted(
                                        AiAssetId.PART_00,
                                        "Reconstructed file is missing a valid GGUF header."
                                    )
                                }
                                checkedGgufMagic = true
                            }
                            out.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            totalWritten += read

                            val pct = if (expectedTotal > 0L) {
                                ((totalWritten * 100L) / expectedTotal).toInt().coerceIn(0, 100)
                            } else 0
                            if (pct != lastReportedPct || totalWritten == expectedTotal) {
                                lastReportedPct = pct
                                onProgressPercent(pct, totalWritten, expectedTotal)
                            }
                        }
                    }
                }
                out.fd.sync()
            }
        } catch (e: CancellationException) {
            runCatching { assembling.delete() }
            throw e
        } catch (e: IOException) {
            runCatching { assembling.delete() }
            return StorageOrVerifyResult.Failed("Reconstruction I/O failure: ${e.message}")
        }

        if (totalWritten != expectedTotal) {
            runCatching { assembling.delete() }
            return StorageOrVerifyResult.Corrupted(
                null,
                "Reconstructed model size mismatch: expected $expectedTotal bytes, wrote $totalWritten bytes."
            )
        }

        val fullSha = digest.digest().toHexLower()
        if (!fullSha.equals(spec.reconstructedModelSha256, ignoreCase = true)) {
            runCatching { assembling.delete() }
            return StorageOrVerifyResult.Corrupted(
                null,
                "Reconstructed GGUF SHA-256 mismatch. Expected ${spec.reconstructedModelSha256.take(12)}…, got ${fullSha.take(12)}…."
            )
        }

        return StorageOrVerifyResult.Success(assembling)
    }

    /**
     * Atomically promotes verified `.assembling` GGUF and staged `mmproj` to their permanent
     * `filesDir/veyra_ai/` locations, then removes temporary split parts ONLY after promotion succeeds.
     */
    fun installVerifiedFilesAtomically(assemblingModelFile: File): StorageOrVerifyResult<Pair<File, File>> {
        val targetModel = installedModelFile()
        val stagedMmproj = stagedAssetFile(AiAssetId.MMPROJ)
        val targetMmproj = installedMmprojFile()

        if (!assemblingModelFile.exists() || assemblingModelFile.length() != spec.reconstructedModelSizeBytes) {
            return StorageOrVerifyResult.Failed("Verified model assembly file is missing before installation.")
        }
        val mmprojSpec = spec.assetFor(AiAssetId.MMPROJ)
        if (!stagedMmproj.exists() || stagedMmproj.length() != mmprojSpec.expectedSizeBytes) {
            return StorageOrVerifyResult.Failed("Verified vision projector file is missing before installation.")
        }

        return try {
            targetModel.parentFile?.mkdirs()
            targetMmproj.parentFile?.mkdirs()

            if (!moveAtomicallyOrCopy(assemblingModelFile, targetModel)) {
                return StorageOrVerifyResult.Failed("Could not place reconstructed GGUF into '${targetModel.absolutePath}'.")
            }
            if (!moveAtomicallyOrCopy(stagedMmproj, targetMmproj)) {
                return StorageOrVerifyResult.Failed("Could not place vision projector into '${targetMmproj.absolutePath}'.")
            }

            // Cleanup split chunks ONLY after verified final model + mmproj are both safely installed
            deleteStagedTemporaryFiles()
            StorageOrVerifyResult.Success(targetModel to targetMmproj)
        } catch (e: IOException) {
            StorageOrVerifyResult.Failed("Installation file promotion failed: ${e.message}")
        }
    }

    fun isInstalledReadyOnDisk(persisted: PersistedAiDownloadState): Boolean {
        val model = installedModelFile()
        val mmproj = installedMmprojFile()
        val mmprojSpec = spec.assetFor(AiAssetId.MMPROJ)
        if (!model.exists() || !model.isFile || model.length() != spec.reconstructedModelSizeBytes) return false
        if (!mmproj.exists() || !mmproj.isFile || mmproj.length() != mmprojSpec.expectedSizeBytes) return false
        if (!persisted.installedModelSha256.equals(spec.reconstructedModelSha256, ignoreCase = true)) return false
        if (!persisted.installedMmprojSha256.equals(mmprojSpec.expectedSha256, ignoreCase = true)) return false
        if (spec.requireGgufMagic) {
            if (!fileStartsWithGgufMagic(model) || !fileStartsWithGgufMagic(mmproj)) return false
        }
        return true
    }

    private fun fileStartsWithGgufMagic(file: File): Boolean {
        return runCatching {
            val head = ByteArray(4)
            FileInputStream(file).use { input ->
                val read = input.read(head)
                read == 4 && GemmaRuntimeManager.hasGgufMagic(head)
            }
        }.getOrDefault(false)
    }

    private fun moveAtomicallyOrCopy(src: File, dst: File): Boolean {
        if (dst.exists()) dst.delete()
        if (src.renameTo(dst)) return true
        // Cross-directory fallback within app-private storage using streaming copy + rename
        val tempSibling = File(dst.parentFile, "${dst.name}.installing")
        if (tempSibling.exists()) tempSibling.delete()
        FileInputStream(src).use { input ->
            FileOutputStream(tempSibling, false).use { output ->
                val buf = ByteArray(STREAM_BUFFER_BYTES)
                while (true) {
                    val r = input.read(buf)
                    if (r < 0) break
                    output.write(buf, 0, r)
                }
                output.fd.sync()
            }
        }
        if (dst.exists()) dst.delete()
        val moved = tempSibling.renameTo(dst)
        if (moved) {
            runCatching { src.delete() }
        } else {
            runCatching { tempSibling.delete() }
        }
        return moved
    }

    private fun confineChild(parent: File, childName: String): File {
        val safeName = GemmaRuntimeManager.validateExactFileName(childName)
            ?: throw SecurityException("Unsafe AI file path segment: $childName")
        val parentCanonical = parent.canonicalFile
        val childCanonical = File(parentCanonical, safeName).canonicalFile
        if (!childCanonical.path.startsWith(parentCanonical.path + File.separator)) {
            throw SecurityException("Path traversal blocked for $childName")
        }
        return childCanonical
    }

    companion object {
        const val ROOT_DIR_NAME = "veyra_ai"
        private const val STAGING_DIR_NAME = "staging"
        private const val MMPROJ_DIR_NAME = "mmproj"
        private const val STATE_FILE_NAME = "download_state.json"
        private const val STREAM_BUFFER_BYTES = 256 * 1024

        fun defaultAvailableBytes(dir: File): Long {
            val stat = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(0L)
            return if (stat > 0L) stat else dir.usableSpace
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
