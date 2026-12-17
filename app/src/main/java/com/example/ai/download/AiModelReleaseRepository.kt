package com.example.ai.download

import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class ResolvedReleaseAsset(
    val spec: AiReleaseAssetSpec,
    val downloadUrl: String,
    val remoteSizeBytes: Long
)

data class ResolvedReleaseManifest(
    val tagName: String,
    val assetsById: Map<AiAssetId, ResolvedReleaseAsset>,
    val usedFallbackUrls: Boolean,
    val resolutionNote: String
)

/**
 * Fetches GitHub release metadata dynamically from:
 * `https://api.github.com/repos/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/tags/veyra-ai-gemma4-e2b-v1`
 *
 * Strictly validates tag name, exact asset filenames, byte sizes, and HTTPS GitHub URLs.
 * Ignores source archives or unknown assets. Falls back strictly to the verified explicit
 * release asset URLs only when the GitHub metadata API is unreachable or rate-limited.
 */
class AiModelReleaseRepository(
    private val okHttpClient: OkHttpClient,
    private val spec: AiModelReleaseManifestSpec = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    suspend fun resolveRelease(): Result<ResolvedReleaseManifest> = withContext(ioDispatcher) {
        val request = Request.Builder()
            .url(spec.releaseApiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        val responseResult = runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                response.code to bodyStr
            }
        }

        if (responseResult.isFailure) {
            return@withContext Result.success(
                fallbackManifest("GitHub API unreachable; using verified release asset URLs.")
            )
        }

        val (httpCode, bodyStr) = responseResult.getOrThrow()

        // Network/API rate-limiting or transient server error falls back to explicit release asset URLs.
        if (httpCode != 200) {
            return@withContext if (httpCode == 403 || httpCode == 429 || httpCode >= 500 || httpCode == 408) {
                Result.success(
                    fallbackManifest("GitHub API returned HTTP $httpCode; using verified release asset URLs.")
                )
            } else {
                Result.failure(
                    IllegalStateException("Release metadata check failed with HTTP $httpCode.")
                )
            }
        }

        // Metadata endpoint returned 200 OK: validate tag and every required asset strictly.
        validateMetadataJson(bodyStr)
    }

    internal fun validateMetadataJson(rawJson: String): Result<ResolvedReleaseManifest> {
        val root = runCatching { JSONObject(rawJson) }.getOrElse {
            return Result.failure(IllegalStateException("Invalid release metadata JSON received."))
        }

        val tagName = root.optString("tag_name", "").trim()
        if (tagName != spec.releaseTag) {
            return Result.failure(
                IllegalStateException(
                    "Release tag mismatch: expected '${spec.releaseTag}', found '${tagName.ifBlank { "empty" }}'."
                )
            )
        }

        val assetsArray = root.optJSONArray("assets")
            ?: return Result.failure(IllegalStateException("Release metadata did not list any assets."))

        val resolved = LinkedHashMap<AiAssetId, ResolvedReleaseAsset>()
        val expectedByName = spec.assets.associateBy { it.fileName }

        for (i in 0 until assetsArray.length()) {
            val obj = assetsArray.optJSONObject(i) ?: continue
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) continue

            // Ignore GitHub source tar/zip archives or unrelated auxiliary checksum text files
            if (isIgnoredArchiveOrSidecar(name)) continue

            val expectedSpec = expectedByName[name] ?: continue
            val size = obj.optLong("size", -1L)
            if (size <= 0L || size != expectedSpec.expectedSizeBytes) {
                return Result.failure(
                    IllegalStateException(
                        "Release asset size mismatch for '$name': expected ${expectedSpec.expectedSizeBytes} bytes, found $size."
                    )
                )
            }

            val downloadUrl = obj.optString("browser_download_url", "").trim()
            if (!isAllowedAssetUrl(downloadUrl)) {
                return Result.failure(
                    IllegalStateException("Untrusted asset download URL for '$name'.")
                )
            }

            resolved[expectedSpec.id] = ResolvedReleaseAsset(
                spec = expectedSpec,
                downloadUrl = downloadUrl,
                remoteSizeBytes = size
            )
        }

        val missing = spec.assets.filter { it.id !in resolved }
        if (missing.isNotEmpty()) {
            return Result.failure(
                IllegalStateException(
                    "Release '$tagName' is missing required AI asset(s): ${missing.joinToString { it.fileName }}."
                )
            )
        }

        return Result.success(
            ResolvedReleaseManifest(
                tagName = tagName,
                assetsById = resolved,
                usedFallbackUrls = false,
                resolutionNote = "Verified release metadata for $tagName"
            )
        )
    }

    private fun fallbackManifest(note: String): ResolvedReleaseManifest {
        val map = spec.assets.associate { asset ->
            asset.id to ResolvedReleaseAsset(
                spec = asset,
                downloadUrl = asset.fallbackUrl,
                remoteSizeBytes = asset.expectedSizeBytes
            )
        }
        return ResolvedReleaseManifest(
            tagName = spec.releaseTag,
            assetsById = map,
            usedFallbackUrls = true,
            resolutionNote = note
        )
    }

    private fun isIgnoredArchiveOrSidecar(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".zip") ||
            lower.endsWith(".tar.gz") ||
            lower.endsWith(".tgz") ||
            lower.endsWith(".sha256") ||
            lower.endsWith(".sha256sum") ||
            lower.endsWith(".txt") ||
            lower.endsWith(".md")
    }

    internal fun isAllowedAssetUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase().orEmpty()
        val host = parsed.host?.lowercase().orEmpty()

        if (spec.allowLoopbackHttp && scheme == "http" && (host == "127.0.0.1" || host == "localhost")) {
            return true
        }
        if (scheme != "https") return false
        return host == "github.com" ||
            host.endsWith(".github.com") ||
            host == "githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    companion object {
        private const val USER_AGENT = "VEYRA-Browser-Android/1.0"
    }
}
