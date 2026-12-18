package com.example.ai.browsing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class GitHubReleaseTarget(
    val owner: String,
    val repo: String,
    val kind: Kind,
    val tag: String? = null,
    val originalUrl: String
) {
    enum class Kind {
        TAG,
        LATEST,
        LIST
    }
}

data class GitHubReleaseAsset(
    val name: String,
    val sizeBytes: Long,
    val contentType: String,
    val downloadUrl: String,
    val downloadCount: Long
)

data class GitHubReleaseDetails(
    val owner: String,
    val repo: String,
    val tagName: String,
    val releaseName: String,
    val body: String,
    val publishedAt: String,
    val htmlUrl: String,
    val isPrerelease: Boolean,
    val isDraft: Boolean,
    val uploadedAssets: List<GitHubReleaseAsset>,
    val zipballUrl: String?,
    val tarballUrl: String?
)

sealed interface GitHubReleaseFetchOutcome {
    data class Success(
        val releases: List<GitHubReleaseDetails>,
        val apiUrl: String,
        val formattedSummary: String,
        val citation: WebSourceCitation
    ) : GitHubReleaseFetchOutcome

    data class Failure(
        val reason: String,
        val httpCode: Int? = null
    ) : GitHubReleaseFetchOutcome
}

/**
 * Detects GitHub Release URLs and queries the public GitHub Releases REST API via SafeHttpClient
 * to extract exact release metadata, release notes, uploaded assets, and generated source archives.
 */
class GitHubReleaseClient(
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient(),
    private val apiBaseUrl: String = DEFAULT_GITHUB_API_BASE,
    private val allowLocalhostForTesting: Boolean = false
) {

    suspend fun fetchReleaseForUrl(url: String): GitHubReleaseFetchOutcome? = withContext(Dispatchers.IO) {
        val target = parseReleaseUrl(url) ?: return@withContext null
        val endpoint = buildApiEndpoint(target)

        if (!UrlSecurityValidator.isSafeUrl(endpoint, allowLocalhostForTesting)) {
            return@withContext GitHubReleaseFetchOutcome.Failure("Blocked unsafe GitHub API URL: $endpoint")
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "VEYRA-Browser-Android/1.0")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val code = response.code
                if (!response.isSuccessful) {
                    val reason = when (code) {
                        404 -> "GitHub release not found (HTTP 404)"
                        403, 429 -> "GitHub API rate limit or access restriction (HTTP $code)"
                        else -> "GitHub API returned HTTP $code"
                    }
                    return@use GitHubReleaseFetchOutcome.Failure(reason = reason, httpCode = code)
                }

                val body = response.body ?: return@use GitHubReleaseFetchOutcome.Failure("Empty GitHub API response")
                val rawBytes = body.source().use { source ->
                    source.request(SafeHttpClient.MAX_RESPONSE_BYTES)
                    val buffered = source.buffer
                    val readLen = minOf(buffered.size, SafeHttpClient.MAX_RESPONSE_BYTES)
                    buffered.readByteArray(readLen)
                }
                val jsonText = rawBytes.toString(Charsets.UTF_8).trim()
                if (jsonText.isBlank()) {
                    return@use GitHubReleaseFetchOutcome.Failure("Empty JSON body from GitHub API")
                }

                val releases = when {
                    jsonText.startsWith("[") -> parseReleaseArray(JSONArray(jsonText), target)
                    jsonText.startsWith("{") -> listOfNotNull(parseSingleRelease(JSONObject(jsonText), target))
                    else -> emptyList()
                }
                if (releases.isEmpty()) {
                    return@use GitHubReleaseFetchOutcome.Failure("No release entries found in GitHub API response")
                }

                val primary = releases.first()
                val summary = formatReleasesForPrompt(releases)
                val citation = WebSourceCitation(
                    id = "S1",
                    title = "${target.owner}/${target.repo} • ${primary.releaseName.ifBlank { primary.tagName }}",
                    url = primary.htmlUrl.ifBlank { target.originalUrl },
                    domain = "github.com",
                    snippet = summary,
                    publisherName = "GitHub",
                    description = primary.body
                        .lineSequence()
                        .map { it.trim() }
                        .firstOrNull { it.isNotBlank() }
                        ?.take(160)
                        ?: "${primary.uploadedAssets.size} release asset(s) • ${primary.tagName}"
                )
                GitHubReleaseFetchOutcome.Success(
                    releases = releases,
                    apiUrl = endpoint,
                    formattedSummary = summary,
                    citation = citation
                )
            }
        }.getOrElse { err ->
            GitHubReleaseFetchOutcome.Failure(
                reason = "Network error fetching GitHub release: ${err.message ?: err.javaClass.simpleName}"
            )
        }
    }

    internal fun buildApiEndpoint(target: GitHubReleaseTarget): String {
        val base = apiBaseUrl.trimEnd('/')
        return when (target.kind) {
            GitHubReleaseTarget.Kind.TAG ->
                "$base/repos/${target.owner}/${target.repo}/releases/tags/${target.tag}"
            GitHubReleaseTarget.Kind.LATEST ->
                "$base/repos/${target.owner}/${target.repo}/releases/latest"
            GitHubReleaseTarget.Kind.LIST ->
                "$base/repos/${target.owner}/${target.repo}/releases?per_page=3"
        }
    }

    private fun parseReleaseArray(arr: JSONArray, target: GitHubReleaseTarget): List<GitHubReleaseDetails> {
        val out = mutableListOf<GitHubReleaseDetails>()
        for (i in 0 until minOf(arr.length(), 3)) {
            val obj = arr.optJSONObject(i) ?: continue
            parseSingleRelease(obj, target)?.let { out.add(it) }
        }
        return out
    }

    private fun parseSingleRelease(obj: JSONObject, target: GitHubReleaseTarget): GitHubReleaseDetails? {
        val tagName = obj.optString("tag_name").trim()
        val releaseName = obj.optString("name").trim().ifBlank { tagName }
        if (tagName.isBlank() && releaseName.isBlank()) return null

        val assetsArr = obj.optJSONArray("assets") ?: JSONArray()
        val assets = mutableListOf<GitHubReleaseAsset>()
        for (i in 0 until assetsArr.length()) {
            val a = assetsArr.optJSONObject(i) ?: continue
            val assetName = a.optString("name").trim()
            val downloadUrl = a.optString("browser_download_url").trim()
            if (assetName.isNotBlank()) {
                assets.add(
                    GitHubReleaseAsset(
                        name = assetName,
                        sizeBytes = a.optLong("size", 0L),
                        contentType = a.optString("content_type").trim().ifBlank { "application/octet-stream" },
                        downloadUrl = downloadUrl,
                        downloadCount = a.optLong("download_count", 0L)
                    )
                )
            }
        }

        return GitHubReleaseDetails(
            owner = target.owner,
            repo = target.repo,
            tagName = tagName,
            releaseName = releaseName,
            body = obj.optString("body").trim(),
            publishedAt = obj.optString("published_at").trim(),
            htmlUrl = obj.optString("html_url").trim().ifBlank { target.originalUrl },
            isPrerelease = obj.optBoolean("prerelease", false),
            isDraft = obj.optBoolean("draft", false),
            uploadedAssets = assets,
            zipballUrl = obj.optString("zipball_url").trim().takeIf { it.isNotBlank() },
            tarballUrl = obj.optString("tarball_url").trim().takeIf { it.isNotBlank() }
        )
    }

    companion object {
        const val DEFAULT_GITHUB_API_BASE = "https://api.github.com"

        private val TAG_RELEASE_RE = Regex(
            "^https?://(?:www\\.)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/releases/tag/([^/?#]+)",
            RegexOption.IGNORE_CASE
        )
        private val LATEST_RELEASE_RE = Regex(
            "^https?://(?:www\\.)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/releases/latest/?(?:[?#].*)?$",
            RegexOption.IGNORE_CASE
        )
        private val LIST_RELEASE_RE = Regex(
            "^https?://(?:www\\.)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/releases/?(?:[?#].*)?$",
            RegexOption.IGNORE_CASE
        )

        fun parseReleaseUrl(url: String): GitHubReleaseTarget? {
            val clean = url.trim()
            TAG_RELEASE_RE.find(clean)?.let { m ->
                return GitHubReleaseTarget(
                    owner = m.groupValues[1],
                    repo = m.groupValues[2],
                    kind = GitHubReleaseTarget.Kind.TAG,
                    tag = m.groupValues[3],
                    originalUrl = clean
                )
            }
            LATEST_RELEASE_RE.find(clean)?.let { m ->
                return GitHubReleaseTarget(
                    owner = m.groupValues[1],
                    repo = m.groupValues[2],
                    kind = GitHubReleaseTarget.Kind.LATEST,
                    originalUrl = clean
                )
            }
            LIST_RELEASE_RE.find(clean)?.let { m ->
                return GitHubReleaseTarget(
                    owner = m.groupValues[1],
                    repo = m.groupValues[2],
                    kind = GitHubReleaseTarget.Kind.LIST,
                    originalUrl = clean
                )
            }
            return null
        }

        fun formatReleasesForPrompt(releases: List<GitHubReleaseDetails>): String {
            val sb = StringBuilder()
            releases.forEachIndexed { idx, rel ->
                if (idx > 0) sb.append("\n---\n")
                sb.append("Repository: ${rel.owner}/${rel.repo}\n")
                sb.append("Release Title: ${rel.releaseName}\n")
                sb.append("Tag: ${rel.tagName}\n")
                if (rel.publishedAt.isNotBlank()) {
                    sb.append("Published At: ${rel.publishedAt}\n")
                }
                sb.append("Release URL: ${rel.htmlUrl}\n")
                if (rel.isPrerelease) sb.append("Pre-release: true\n")

                sb.append("Uploaded Release Assets (${rel.uploadedAssets.size}):\n")
                if (rel.uploadedAssets.isEmpty()) {
                    sb.append("- None (no uploaded binary assets in this release)\n")
                } else {
                    rel.uploadedAssets.forEach { asset ->
                        sb.append(
                            "- ${asset.name} | size=${formatByteSize(asset.sizeBytes)} (${asset.sizeBytes} bytes) | type=${asset.contentType} | url=${asset.downloadUrl}\n"
                        )
                    }
                }

                if (!rel.zipballUrl.isNullOrBlank() || !rel.tarballUrl.isNullOrBlank()) {
                    sb.append("Auto-Generated Source Archives (NOT uploaded assets):\n")
                    if (!rel.zipballUrl.isNullOrBlank()) {
                        sb.append("- Source code (zip): ${rel.zipballUrl}\n")
                    }
                    if (!rel.tarballUrl.isNullOrBlank()) {
                        sb.append("- Source code (tar.gz): ${rel.tarballUrl}\n")
                    }
                }

                if (rel.body.isNotBlank()) {
                    sb.append("Release Notes:\n")
                    sb.append(rel.body.take(1200))
                    if (rel.body.length > 1200) sb.append("…")
                    sb.append('\n')
                }
            }
            return sb.toString().trim()
        }

        fun formatByteSize(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kib = 1024.0
            val mib = kib * 1024.0
            val gib = mib * 1024.0
            return when {
                bytes >= gib -> String.format(Locale.US, "%.2f GB", bytes / gib)
                bytes >= mib -> String.format(Locale.US, "%.2f MB", bytes / mib)
                bytes >= kib -> String.format(Locale.US, "%.1f KB", bytes / kib)
                else -> "$bytes B"
            }
        }
    }
}
