package com.example.ai.orchestrator

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.ai.assistant.AiActivityState
import com.example.ai.browsing.DuckDuckGoSearchProvider
import com.example.ai.browsing.GitHubReleaseClient
import com.example.ai.browsing.GitHubReleaseFetchOutcome
import com.example.ai.browsing.SafeHttpClient
import com.example.ai.browsing.SearchProvider
import com.example.ai.browsing.SourceManager
import com.example.ai.browsing.UrlExtractor
import com.example.ai.browsing.WebReadOutcome
import com.example.ai.browsing.WebReader
import com.example.ai.browsing.WebSourceCitation
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.ReasoningResponseFilter
import com.example.ai.runtime.RgbImagePayload
import java.net.URI

class AiOrchestrator(
    private val context: Context,
    private val runtimeManager: GemmaRuntimeManager,
    private val searchProvider: SearchProvider = DuckDuckGoSearchProvider(),
    private val webReader: WebReader = WebReader(),
    private val gitHubReleaseClient: GitHubReleaseClient = GitHubReleaseClient(SafeHttpClient.buildClient()),
    private val allowLocalhostForTesting: Boolean = false,
    private val isOnlineProvider: () -> Boolean = { checkConnectivity(context) }
) {

    suspend fun executeOrchestratedQuery(
        userPrompt: String,
        enableWebSearch: Boolean,
        systemPrompt: String,
        maxTokens: Int,
        temperature: Float,
        imagePayload: RgbImagePayload?,
        onActivityStateChanged: (AiActivityState, String?) -> Unit,
        onStreamingText: (String, Int) -> Unit
    ): OrchestratedResult {
        val rawCitations = mutableListOf<WebSourceCitation>()
        val statusNotices = mutableListOf<String>()
        var toolCallsUsed = 0

        val extractedUrls = UrlExtractor.extractUrls(userPrompt, allowLocalhostForTesting)
        val hasDirectUrls = extractedUrls.safeUrls.isNotEmpty() || extractedUrls.blockedUrls.isNotEmpty()
        val needsSearch = !hasDirectUrls && QueryIntentClassifier.shouldSearch(userPrompt, enableWebSearch)
        val isOnline = runCatching { isOnlineProvider() }.getOrDefault(false)

        if (extractedUrls.blockedUrls.isNotEmpty()) {
            statusNotices.add(
                "Blocked unsafe or local-network URL(s): ${extractedUrls.blockedUrls.joinToString(", ")}"
            )
        }

        // Priority 1: Direct URL extraction & fetching (GitHub Releases API + WebReader)
        if (extractedUrls.safeUrls.isNotEmpty()) {
            if (!isOnline) {
                statusNotices.add(
                    "OFFLINE: Live URL retrieval failed for ${extractedUrls.safeUrls.joinToString()} because the device is offline."
                )
            } else {
                for (url in extractedUrls.safeUrls.take(MAX_DIRECT_URLS)) {
                    if (toolCallsUsed >= MAX_TOOL_CALLS) break
                    val isGitHubRelease = GitHubReleaseClient.parseReleaseUrl(url) != null
                    if (isGitHubRelease) {
                        onActivityStateChanged(
                            AiActivityState.READING_PAGE,
                            "Fetching GitHub release info…"
                        )
                        toolCallsUsed++
                        when (val ghOutcome = gitHubReleaseClient.fetchReleaseForUrl(url)) {
                            is GitHubReleaseFetchOutcome.Success -> {
                                rawCitations.add(ghOutcome.citation)
                            }
                            is GitHubReleaseFetchOutcome.Failure -> {
                                // Honest fallback to HTML page extraction if API failed
                                val fallbackHtml = if (toolCallsUsed < MAX_TOOL_CALLS) {
                                    toolCallsUsed++
                                    webReader.readWebpageDetailed(url, allowLocalhostForTesting)
                                } else {
                                    null
                                }
                                if (fallbackHtml is WebReadOutcome.Success) {
                                    rawCitations.add(snapshotToCitation(fallbackHtml.snapshot))
                                    statusNotices.add("GitHub API note: ${ghOutcome.reason}; fell back to webpage HTML.")
                                } else {
                                    val fallbackErr = (fallbackHtml as? WebReadOutcome.Error)?.reason
                                    val combinedErr = listOfNotNull(ghOutcome.reason, fallbackErr).joinToString(" | ")
                                    statusNotices.add("Failed fetching GitHub Release $url: $combinedErr")
                                }
                            }
                            null -> Unit
                        }
                    } else {
                        val host = extractHost(url).ifBlank { "webpage" }
                        onActivityStateChanged(
                            AiActivityState.READING_PAGE,
                            "Reading $host…"
                        )
                        toolCallsUsed++
                        when (val readOutcome = webReader.readWebpageDetailed(url, allowLocalhostForTesting)) {
                            is WebReadOutcome.Success -> {
                                rawCitations.add(snapshotToCitation(readOutcome.snapshot))
                            }
                            is WebReadOutcome.Error -> {
                                statusNotices.add("Failed fetching $url: ${readOutcome.reason}")
                            }
                        }
                    }
                }
            }
        }

        // Priority 2: Intent-based or toggle-enabled Live Web Search + Top Result Reading
        if (needsSearch) {
            if (!isOnline) {
                statusNotices.add(
                    "OFFLINE: Live web search could not run because the device has no active internet connection."
                )
            } else if (toolCallsUsed < MAX_TOOL_CALLS) {
                onActivityStateChanged(
                    AiActivityState.SEARCHING,
                    "Searching live web…"
                )
                toolCallsUsed++
                val searchResults = runCatching { searchProvider.search(userPrompt, maxResults = 5) }
                    .getOrDefault(emptyList())

                if (searchResults.isNotEmpty()) {
                    // Read top search hit with WebReader if tool budget allows so Gemma gets richer page text + favicons
                    val topUrl = searchResults.first().url
                    if (toolCallsUsed < MAX_TOOL_CALLS) {
                        val topHost = extractHost(topUrl).ifBlank { "top result" }
                        onActivityStateChanged(
                            AiActivityState.READING_PAGE,
                            "Reading $topHost…"
                        )
                        toolCallsUsed++
                        val topOutcome = webReader.readWebpageDetailed(topUrl, allowLocalhostForTesting)
                        if (topOutcome is WebReadOutcome.Success) {
                            rawCitations.add(snapshotToCitation(topOutcome.snapshot))
                        }
                    }
                    searchResults.forEach { res ->
                        rawCitations.add(
                            WebSourceCitation(
                                id = "",
                                title = res.title,
                                url = res.url,
                                domain = res.sourceDomain,
                                snippet = res.snippet
                            )
                        )
                    }
                } else {
                    statusNotices.add(
                        "SEARCH_EMPTY: Live web search returned no matching results for this query."
                    )
                }
            }
        }

        val citations = SourceManager.deduplicateCitations(rawCitations)
        val groundedUserPrompt = buildGroundedUserPrompt(
            userPrompt = userPrompt,
            citations = citations,
            statusNotices = statusNotices,
            browsingAttempted = hasDirectUrls || needsSearch
        )

        onActivityStateChanged(AiActivityState.GENERATING, "Generating response via Gemma 4…")

        val generationResult = runtimeManager.runAssistantGeneration(
            userPrompt = groundedUserPrompt,
            systemPrompt = systemPrompt,
            maxTokens = maxTokens,
            temperature = temperature,
            imagePayload = imagePayload,
            onStreamingText = onStreamingText
        )

        val sanitizedFinal = ReasoningResponseFilter.sanitizeFinalText(generationResult.outputText)
        return OrchestratedResult(
            generationResult = generationResult.copy(outputText = sanitizedFinal),
            citations = citations,
            effectivePromptSentToModel = groundedUserPrompt
        )
    }

    private fun snapshotToCitation(snapshot: com.example.ai.browsing.WebPageSnapshot): WebSourceCitation {
        val faviconSection = if (snapshot.faviconUrls.isNotEmpty()) {
            "\nFavicon / Icon URLs:\n" + snapshot.faviconUrls.joinToString("\n") { "- $it" }
        } else {
            ""
        }
        val richSnippet = buildString {
            append(snapshot.textContent.take(2_100))
            if (faviconSection.isNotEmpty()) {
                append(faviconSection)
            }
        }.trim()

        return WebSourceCitation(
            id = "",
            title = snapshot.title.ifBlank { snapshot.siteName },
            url = snapshot.url,
            domain = snapshot.siteName.ifBlank { extractHost(snapshot.url) },
            snippet = richSnippet
        )
    }

    private fun buildGroundedUserPrompt(
        userPrompt: String,
        citations: List<WebSourceCitation>,
        statusNotices: List<String>,
        browsingAttempted: Boolean
    ): String {
        if (citations.isEmpty() && statusNotices.isEmpty()) {
            return userPrompt
        }

        val sb = StringBuilder()
        sb.append(userPrompt.trim())

        if (citations.isNotEmpty()) {
            val sourcesBlock = SourceManager.formatCitationsForPrompt(citations)
            sb.append(sourcesBlock.take(MAX_TOTAL_SOURCES_CHARS))
            sb.append(
                "\n\nGrounding instructions: Answer the user's question directly using ONLY the retrieved sources above. " +
                    "Cite sources inline like [S1]. Distinguish uploaded release assets from auto-generated source archives (zip/tar.gz). " +
                    "Never invent filenames, file sizes, or URLs that are not listed above. Output only the final user-facing answer."
            )
        } else if (browsingAttempted && statusNotices.isNotEmpty()) {
            sb.append("\n\n=== BROWSING STATUS ===\n")
            statusNotices.forEach { sb.append("- ").append(it).append('\n') }
            sb.append("=== END BROWSING STATUS ===\n")
            sb.append(
                "Explain the retrieval failure or offline status honestly to the user based strictly on the status above. " +
                    "Do not pretend retrieval succeeded and do not fabricate page content or release assets."
            )
        } else if (statusNotices.isNotEmpty()) {
            sb.append("\n\n=== SECURITY / BROWSING NOTICE ===\n")
            statusNotices.forEach { sb.append("- ").append(it).append('\n') }
            sb.append("=== END NOTICE ===")
        }

        return sb.toString().take(MAX_PROMPT_CHARS)
    }

    private fun extractHost(url: String): String {
        return runCatching { URI(url.trim()).host?.removePrefix("www.").orEmpty() }.getOrDefault("")
    }

    companion object {
        const val MAX_TOOL_CALLS = 3
        private const val MAX_DIRECT_URLS = 2
        private const val MAX_TOTAL_SOURCES_CHARS = 3_000
        private const val MAX_PROMPT_CHARS = 4_200

        fun checkConnectivity(context: Context): Boolean {
            return runCatching {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return false
                val network = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(network) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }.getOrDefault(false)
        }
    }
}

data class OrchestratedResult(
    val generationResult: GemmaRuntimeManager.AssistantGenerationResult,
    val citations: List<WebSourceCitation>,
    val effectivePromptSentToModel: String = ""
)
