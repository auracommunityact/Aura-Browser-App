package com.example.ai.orchestrator

import android.content.Context
import com.example.ai.browsing.SearchProvider
import com.example.ai.browsing.SourceManager
import com.example.ai.browsing.UnconfiguredSearchProvider
import com.example.ai.browsing.WebReader
import com.example.ai.browsing.WebSourceCitation
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.GenerationState
import com.example.network.RealConnectivityMonitor
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

class AiOrchestrator(
    private val context: Context,
    private val runtimeManager: GemmaRuntimeManager,
    private val searchProvider: SearchProvider = UnconfiguredSearchProvider(),
    private val webReader: WebReader = WebReader()
) {
    companion object {
        const val MAX_TOOL_CALLS = 3
    }

    suspend fun executeOrchestratedQuery(
        userPrompt: String,
        enableWebSearch: Boolean,
        onActivityStateChanged: (com.example.ai.assistant.AiActivityState, String?) -> Unit,
        onTokenStream: (String) -> Unit
    ): Pair<String, List<WebSourceCitation>> {
        val citations = mutableListOf<WebSourceCitation>()
        var enhancedPrompt = userPrompt

        if (enableWebSearch) {
            onActivityStateChanged(com.example.ai.assistant.AiActivityState.SEARCHING, "Searching the web for '$userPrompt'…")
            val searchResults = runCatching { searchProvider.search(userPrompt, maxResults = 4) }.getOrDefault(emptyList())
            if (searchResults.isNotEmpty()) {
                val mappedCitations = SourceManager.deduplicateAndAssign(searchResults)
                citations.addAll(mappedCitations)
                val sourcesBlock = SourceManager.formatCitationsForPrompt(mappedCitations)
                enhancedPrompt = "$userPrompt\n\n$sourcesBlock"
            }
        }

        onActivityStateChanged(com.example.ai.assistant.AiActivityState.GENERATING, "Generating response…")
        var finalOutput = ""

        runtimeManager.runAssistantGeneration(
            userPrompt = enhancedPrompt,
            systemPrompt = "You are VEYRA AI, a helpful hybrid AI assistant running offline via Gemma 4. Answer accurately using provided web sources and citations [S1], [S2] where applicable.",
            imagePayload = null,
            onStreamingText = { token, _ ->
                finalOutput += token
                onTokenStream(token)
            }
        )

        return finalOutput to citations
    }
}
