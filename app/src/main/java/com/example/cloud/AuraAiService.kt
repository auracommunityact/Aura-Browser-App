package com.example.cloud

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

enum class AuraAiMode(val label: String, val subtitle: String) {
    WEB_SEARCH("Web Search", "Live Google Search grounding"),
    MAPS_PLACES("Places", "Google Maps & local discovery"),
    VISUAL_LENS("Visual Lens", "Upload & analyze photos"),
    DEEP_THINK("Deep Think", "High-reasoning complex research")
}

data class GroundingSource(
    val title: String,
    val url: String
)

sealed interface AuraAiUiState {
    data object Idle : AuraAiUiState
    data object Loading : AuraAiUiState
    data class Streaming(
        val text: String,
        val sources: List<GroundingSource> = emptyList()
    ) : AuraAiUiState
    data class Success(
        val text: String,
        val sources: List<GroundingSource> = emptyList()
    ) : AuraAiUiState
    data class Error(val message: String) : AuraAiUiState
}

class AuraAiService {

    companion object {
        private const val TAG = "AuraAiService"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val DEEP_THINK_TIMEOUT_MS = 55_000L
        private const val MAX_IMAGE_EDGE = 1280

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded",
        )
    }

    // 1. Search Grounding model (gemini-4-hydrogen + Google Search tool)
    private val searchGroundedModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            tools = listOf(Tool.googleSearch()),
            systemInstruction = content {
                text(
                    "You are Aura Assist inside Aura Browser by Aura Community ACT. " +
                        "Use Google Search grounding to give crisp, accurate, up-to-date answers with key facts."
                )
            }
        )
    }

    // 2. Maps Grounding model (gemini-4-hydrogen + Google Maps tool)
    private val mapsGroundedModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            tools = listOf(Tool.googleMaps()),
            systemInstruction = content {
                text(
                    "You are Aura Places inside Aura Browser. Use Google Maps grounding to provide accurate " +
                        "location details, highlights, addresses, and helpful place recommendations."
                )
            }
        )
    }

    // 3. Visual Image Understanding model (gemini-4-neon)
    private val imageAnalysisModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-neon",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = content {
                text(
                    "You are Aura Visual Lens inside Aura Browser. Analyze uploaded photos or web captures " +
                        "thoroughly, identify objects, read visible text accurately, and answer the user's question."
                )
            }
        )
    }

    // 4. High Thinking Mode model (gemini-4-carbon with ThinkingLevel.HIGH and NO maxOutputTokens)
    private val deepThinkingModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-carbon",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
            systemInstruction = content {
                text(
                    "You are Aura Deep Think inside Aura Browser. Reason step by step through complex queries, " +
                        "technical problems, comparisons, and research synthesis clearly and thoroughly."
                )
            }
        )
    }

    // Fast automatic failover model (gemini-3.5-flash-lite with ThinkingLevel.MINIMAL)
    private val fastFallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content {
                text("You are Aura Assist inside Aura Browser. Provide clear, helpful, accurate answers.")
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryTimeoutMs: Long = PRIMARY_TIMEOUT_MS,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(primaryTimeoutMs) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${primaryTimeoutMs}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun extractGroundingSources(response: GenerateContentResponse): List<GroundingSource> {
        val result = LinkedHashMap<String, GroundingSource>()
        response.candidates.forEach { candidate ->
            candidate.groundingMetadata?.groundingChunks?.forEach { chunk ->
                val web = chunk.web
                val webUri = web?.uri
                if (!webUri.isNullOrBlank()) {
                    result[webUri] = GroundingSource(
                        title = web.title?.takeIf { it.isNotBlank() } ?: webUri,
                        url = webUri
                    )
                }
                val maps = chunk.maps
                val mapsUri = maps?.uri
                if (!mapsUri.isNullOrBlank()) {
                    result[mapsUri] = GroundingSource(
                        title = maps.title?.takeIf { it.isNotBlank() } ?: "View on Google Maps",
                        url = mapsUri
                    )
                }
            }
        }
        return result.values.toList()
    }

    private fun scaleBitmapSafely(bitmap: Bitmap): Bitmap {
        val maxDim = maxOf(bitmap.width, bitmap.height)
        if (maxDim <= MAX_IMAGE_EDGE) return bitmap
        val scale = MAX_IMAGE_EDGE.toFloat() / maxDim.toFloat()
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    suspend fun runSearchGroundedQuery(
        query: String,
        onStreamUpdate: (String, List<GroundingSource>) -> Unit
    ): Pair<String, List<GroundingSource>> {
        return runWithFallback(searchGroundedModel, fastFallbackModel) { model ->
            val buffer = StringBuilder()
            val sources = LinkedHashMap<String, GroundingSource>()
            model.generateContentStream(query).collect { chunk ->
                extractGroundingSources(chunk).forEach { sources[it.url] = it }
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamUpdate(buffer.toString(), sources.values.toList())
                }
            }
            buffer.toString() to sources.values.toList()
        }
    }

    suspend fun runMapsGroundedQuery(
        query: String,
        onStreamUpdate: (String, List<GroundingSource>) -> Unit
    ): Pair<String, List<GroundingSource>> {
        return runWithFallback(mapsGroundedModel, searchGroundedModel) { model ->
            val buffer = StringBuilder()
            val sources = LinkedHashMap<String, GroundingSource>()
            model.generateContentStream(query).collect { chunk ->
                extractGroundingSources(chunk).forEach { sources[it.url] = it }
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamUpdate(buffer.toString(), sources.values.toList())
                }
            }
            buffer.toString() to sources.values.toList()
        }
    }

    suspend fun analyzeImage(
        bitmap: Bitmap,
        prompt: String,
        onStreamUpdate: (String) -> Unit
    ): String {
        val safeBitmap = scaleBitmapSafely(bitmap)
        val multimodalPrompt = content {
            image(safeBitmap)
            text(prompt.ifBlank { "Describe this image in detail, extract any visible text, and highlight key insights." })
        }
        return runWithFallback(imageAnalysisModel, fastFallbackModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(multimodalPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamUpdate(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun runDeepThinkingQuery(
        query: String,
        currentPageContext: String?,
        onStreamUpdate: (String) -> Unit
    ): String {
        val fullPrompt = if (!currentPageContext.isNullOrBlank()) {
            "Current webpage context: $currentPageContext\n\nUser request: $query"
        } else {
            query
        }
        return runWithFallback(
            primary = deepThinkingModel,
            fallback = fastFallbackModel,
            primaryTimeoutMs = DEEP_THINK_TIMEOUT_MS
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(fullPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamUpdate(buffer.toString())
                }
            }
            buffer.toString()
        }
    }
}
