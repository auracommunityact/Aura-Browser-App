package com.example.ai.orchestrator

import android.content.Context
import com.example.ai.browsing.DuckDuckGoSearchProvider
import com.example.ai.browsing.SearchProvider
import com.example.ai.browsing.SourceManager
import com.example.ai.browsing.WebReader
import com.example.ai.browsing.WebSourceCitation
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.GenerationState
import com.example.ai.runtime.RgbImagePayload

class AiOrchestrator(
    private val context: Context,
    private val runtimeManager: GemmaRuntimeManager,
    private val searchProvider: SearchProvider = DuckDuckGoSearchProvider(),
    private val webReader: WebReader = WebReader()
) {
    suspend fun executeOrchestratedQuery(
        userPrompt: String,
        enableWebSearch: Boolean,
        systemPrompt: String,
        maxTokens: Int,
        temperature: Float,
        imagePayload: RgbImagePayload?,
        onActivityStateChanged: (com.example.ai.assistant.AiActivityState, String?) -> Unit,
        onStreamingText: (String, Int) -> Unit
    ): OrchestratedResult {
        val citations = mutableListOf<WebSourceCitation>()
        var enhancedPrompt = userPrompt

        val needsSearch = QueryIntentClassifier.shouldSearch(userPrompt, enableWebSearch)
        if (needsSearch) {
            onActivityStateChanged(com.example.ai.assistant.AiActivityState.SEARCHING, "Searching live web for '$userPrompt'…")
            val searchResults = runCatching { searchProvider.search(userPrompt, maxResults = 5) }.getOrDefault(emptyList())
            if (searchResults.isNotEmpty()) {
                val mappedCitations = SourceManager.deduplicateAndAssign(searchResults)
                citations.addAll(mappedCitations)
                val sourcesBlock = SourceManager.formatCitationsForPrompt(mappedCitations)
                enhancedPrompt = "$userPrompt\n\n$sourcesBlock"
            }
        }

        onActivityStateChanged(com.example.ai.assistant.AiActivityState.GENERATING, "Generating response via Gemma 4…")

        val generationResult = runtimeManager.runAssistantGeneration(
            userPrompt = enhancedPrompt,
            systemPrompt = systemPrompt,
            maxTokens = maxTokens,
            temperature = temperature,
            imagePayload = imagePayload,
            onStreamingText = onStreamingText
        )

        return OrchestratedResult(
            generationResult = generationResult,
            citations = citations
        )
    }
}

data class OrchestratedResult(
    val generationResult: GemmaRuntimeManager.AssistantGenerationResult,
    val citations: List<WebSourceCitation>
)
