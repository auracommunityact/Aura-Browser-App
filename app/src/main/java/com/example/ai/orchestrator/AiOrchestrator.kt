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
        enableWebSearch: Boolean = true,
        systemPrompt: String,
        maxTokens: Int,
        temperature: Float,
        imagePayload: RgbImagePayload?,
        hasMediaContext: Boolean = imagePayload != null,
        onActivityStateChanged: (AiActivityState, String?) -> Unit,
        onStreamingText: (String, Int) -> Unit
    ): OrchestratedResult {
        val rawCitations = mutableListOf<WebSourceCitation>()
        val statusNotices = mutableListOf<String>()
        var toolCallsUsed = 0

        // Hybrid browsing is permanently active; online queries automatically enrich with live sources,
        // and offline mode cleanly falls back to local Gemma 4 knowledge.
        val hybridActive = true || enableWebSearch
        val extractedUrls = UrlExtractor.extractUrls(userPrompt, allowLocalhostForTesting)
        val hasDirectUrls = extractedUrls.safeUrls.isNotEmpty() || extractedUrls.blockedUrls.isNotEmpty()
        val needsSearch = !hasDirectUrls && QueryIntentClassifier.shouldSearch(
            query = userPrompt,
            userToggledWebSearch = hybridActive,
            hasMediaAttachment = hasMediaContext
        )
        val strictLiveWebAsk = hasDirectUrls || QueryIntentClassifier.requiresStrictLiveWeb(
            userPrompt,
            allowLocalhostForTesting
        )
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

        // Priority 2: Permanent Hybrid Live Web Search + Top Result Reading when online
        if (needsSearch) {
            if (!isOnline) {
                if (strictLiveWebAsk) {
                    statusNotices.add(
                        "OFFLINE: Live web search could not run because the device has no active internet connection."
                    )
                }
            } else if (toolCallsUsed < MAX_TOOL_CALLS) {
                onActivityStateChanged(
                    AiActivityState.SEARCHING,
                    "Searching live web…"
                )
                toolCallsUsed++
                val searchAttempt = runCatching { searchProvider.search(userPrompt, maxResults = 5) }
                val searchResults = searchAttempt.getOrDefault(emptyList())

                if (searchResults.isNotEmpty()) {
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
                } else if (searchAttempt.isFailure) {
                    if (strictLiveWebAsk) {
                        val reason = searchAttempt.exceptionOrNull()?.message?.take(120) ?: "network unavailable"
                        statusNotices.add(
                            "NETWORK_ERROR: Live web search failed ($reason). Answer from local knowledge without inventing URLs or citations."
                        )
                    }
                } else if (strictLiveWebAsk) {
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
            browsingAttempted = hasDirectUrls || (needsSearch && (isOnline || strictLiveWebAsk))
        )

        onActivityStateChanged(AiActivityState.GENERATING, "Writing response…")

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

        val realHost = extractHost(snapshot.url)
        return WebSourceCitation(
            id = "",
            title = snapshot.title.ifBlank { snapshot.siteName.ifBlank { realHost } },
            url = snapshot.url,
            domain = realHost.ifBlank { snapshot.siteName },
            snippet = richSnippet,
            publisherName = snapshot.siteName.ifBlank { realHost },
            faviconUrl = snapshot.faviconUrls.firstOrNull(),
            description = snapshot.description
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
                "\n\nGrounding instructions: Combine the retrieved web sources above with your local reasoning. " +
                    "Cite retrieved web facts inline like [S1], [S2] and clearly distinguish live web-sourced details from general knowledge. " +
                    "Distinguish uploaded release assets from auto-generated source archives (zip/tar.gz). " +
                    "Never invent filenames, file sizes, URLs, or citations not present above. Output only the final user-facing answer."
            )
        } else if (browsingAttempted && statusNotices.isNotEmpty()) {
            sb.append("\n\n=== BROWSING STATUS ===\n")
            statusNotices.forEach { sb.append("- ").append(it).append('\n') }
            sb.append("=== END BROWSING STATUS ===\n")
            sb.append(
                "Explain the retrieval failure or offline status honestly to the user based strictly on the status above, " +
                    "and answer any non-live parts using local Gemma 4 knowledge only if appropriate. " +
                    "Do not pretend retrieval succeeded and do not fabricate URLs, page content, or release assets."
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
