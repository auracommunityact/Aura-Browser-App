package com.example.ai.assistant

import com.example.ai.data.AiActionType
import com.example.ai.data.AiMessageRole
import com.example.database.AiMessageEntity
import com.example.reader.ArticleBlock
import com.example.reader.ExtractedArticle

data class BuiltLocalPrompt(
    val systemPrompt: String,
    val userPrompt: String,
    val maxTokens: Int,
    val temperature: Float
)

/**
 * Formats prompts and bounds webpage/history context safely for the Phase 1 2048-token llama.cpp
 * context window while keeping webpage context cleanly isolated from ordinary chat history.
 */
object LocalAiPromptBuilder {

    const val MAX_PAGE_CONTEXT_CHARS = 3_400
    const val MAX_SELECTED_TEXT_CHARS = 1_600
    const val MAX_CHAT_HISTORY_CHARS = 2_000
    private val MULTI_WHITESPACE_RE = Regex("\\s+")

    fun formatArticleForContext(
        article: ExtractedArticle,
        maxChars: Int = MAX_PAGE_CONTEXT_CHARS
    ): String {
        val sb = StringBuilder()
        if (article.title.isNotBlank()) {
            sb.append("Title: ").append(article.title.trim()).append('\n')
        }
        if (article.siteName.isNotBlank()) {
            sb.append("Source: ").append(article.siteName.trim()).append('\n')
        }
        if (!article.byline.isNullOrBlank()) {
            sb.append("Author: ").append(article.byline.trim()).append('\n')
        }
        if (sb.isNotEmpty()) sb.append('\n')

        for (block in article.blocks) {
            if (sb.length >= maxChars) break
            val formatted = when (block) {
                is ArticleBlock.Heading -> "## ${block.text.trim()}"
                is ArticleBlock.Paragraph -> block.text.trim()
                is ArticleBlock.Quote -> "> ${block.text.trim()}"
                is ArticleBlock.CodeBlock -> block.text.trim().take(500)
                is ArticleBlock.ListBlock -> block.items.joinToString("\n") { "• ${it.trim()}" }
                is ArticleBlock.ImageBlock -> ""
            }
            if (formatted.isBlank()) continue
            if (sb.length + formatted.length + 2 > maxChars) {
                val remaining = (maxChars - sb.length).coerceAtLeast(0)
                if (remaining > 60) {
                    sb.append(truncateAtWordBoundary(formatted, remaining))
                }
                break
            }
            sb.append(formatted).append("\n\n")
        }

        return sb.toString().trim()
    }

    fun buildChatPrompt(
        userMessage: String,
        historyMessages: List<AiMessageEntity>
    ): BuiltLocalPrompt {
        val cleanQuery = normalizeSingleInput(userMessage, maxChars = 1_400)
        val historyBlock = buildHistoryContext(
            messages = historyMessages,
            maxChars = MAX_CHAT_HISTORY_CHARS,
            includeOnlyPageActions = false
        )
        val systemPrompt = buildString {
            append(
                "You are VEYRA AI, a helpful assistant running 100% offline on the user's Android device via Gemma 4. " +
                    "Give clear, accurate, concise answers. Do not claim to browse the live internet."
            )
            if (historyBlock.isNotBlank()) {
                append("\n\nRecent conversation context:\n")
                append(historyBlock)
            }
        }
        return BuiltLocalPrompt(
            systemPrompt = systemPrompt,
            userPrompt = cleanQuery,
            maxTokens = 384,
            temperature = 0.25f
        )
    }

    fun buildSummarizePagePrompt(
        pageTitle: String?,
        pageUrl: String?,
        pageText: String
    ): BuiltLocalPrompt {
        val boundedPage = truncateAtWordBoundary(pageText.trim(), MAX_PAGE_CONTEXT_CHARS)
        val header = buildString {
            if (!pageTitle.isNullOrBlank()) append("Title: ").append(pageTitle.trim()).append('\n')
            if (!pageUrl.isNullOrBlank()) append("URL: ").append(pageUrl.trim()).append('\n')
        }
        val systemPrompt =
            "You are VEYRA AI running offline on Android. Summarize ONLY the provided webpage content cleanly into a short overview followed by 3 to 5 concise bullet takeaways. Never invent details that are not present in the webpage text."

        val userPrompt = buildString {
            append("Summarize this webpage:\n\n")
            if (header.isNotBlank()) append(header).append('\n')
            append(boundedPage)
        }
        return BuiltLocalPrompt(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = 360,
            temperature = 0.15f
        )
    }

    fun buildAskAboutPagePrompt(
        question: String,
        pageTitle: String?,
        pageUrl: String?,
        pageText: String,
        pageHistoryMessages: List<AiMessageEntity>
    ): BuiltLocalPrompt {
        val cleanQuestion = normalizeSingleInput(question, maxChars = 700)
        val boundedPage = truncateAtWordBoundary(pageText.trim(), MAX_PAGE_CONTEXT_CHARS)
        val pageHistory = buildHistoryContext(
            messages = pageHistoryMessages,
            maxChars = 800,
            includeOnlyPageActions = true
        )
        val systemPrompt = buildString {
            append(
                "You are VEYRA AI running offline on Android. Answer the user's question based strictly on the attached webpage content below. " +
                    "If the webpage content does not state the answer, say so clearly instead of guessing."
            )
            append("\n\n=== ATTACHED WEBPAGE CONTENT ===\n")
            if (!pageTitle.isNullOrBlank()) append("Title: ").append(pageTitle.trim()).append('\n')
            if (!pageUrl.isNullOrBlank()) append("URL: ").append(pageUrl.trim()).append('\n')
            append(boundedPage)
            append("\n=== END WEBPAGE CONTENT ===")
            if (pageHistory.isNotBlank()) {
                append("\n\nEarlier questions about this page:\n")
                append(pageHistory)
            }
        }
        return BuiltLocalPrompt(
            systemPrompt = systemPrompt,
            userPrompt = cleanQuestion,
            maxTokens = 360,
            temperature = 0.18f
        )
    }

    fun buildExplainTextPrompt(
        selectedText: String,
        pageTitle: String? = null
    ): BuiltLocalPrompt {
        val snippet = truncateAtWordBoundary(
            MULTI_WHITESPACE_RE.replace(selectedText.trim(), " "),
            MAX_SELECTED_TEXT_CHARS
        )
        val systemPrompt =
            "You are VEYRA AI running offline on Android. Explain the user's selected text in clear, simple, everyday language. Keep it accurate, brief, and easy to understand."
        val userPrompt = buildString {
            if (!pageTitle.isNullOrBlank()) {
                append("From webpage \"").append(pageTitle.trim().take(80)).append("\":\n\n")
            }
            append("Explain this text clearly:\n\"\"\"\n")
            append(snippet)
            append("\n\"\"\"")
        }
        return BuiltLocalPrompt(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = 320,
            temperature = 0.2f
        )
    }

    fun buildTranslateTextPrompt(
        selectedText: String,
        targetLanguage: String
    ): BuiltLocalPrompt {
        val cleanLang = targetLanguage.trim().ifBlank { "English" }.take(40)
        val snippet = truncateAtWordBoundary(
            MULTI_WHITESPACE_RE.replace(selectedText.trim(), " "),
            MAX_SELECTED_TEXT_CHARS
        )
        val systemPrompt =
            "You are VEYRA AI, an accurate offline translator. Translate the provided text faithfully into $cleanLang. Output the translation directly without extra commentary."
        val userPrompt = buildString {
            append("Translate into ").append(cleanLang).append(":\n\"\"\"\n")
            append(snippet)
            append("\n\"\"\"")
        }
        return BuiltLocalPrompt(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = 360,
            temperature = 0.1f
        )
    }

    private fun buildHistoryContext(
        messages: List<AiMessageEntity>,
        maxChars: Int,
        includeOnlyPageActions: Boolean
    ): String {
        val filtered = messages.filter { msg ->
            if (msg.content.isBlank()) return@filter false
            val action = AiActionType.fromDb(msg.actionType)
            if (includeOnlyPageActions) {
                action == AiActionType.SUMMARIZE_PAGE || action == AiActionType.ASK_PAGE
            } else {
                // Keep ordinary chat turns separated from webpage-injected prompts
                action == AiActionType.CHAT
            }
        }
        if (filtered.isEmpty()) return ""

        val selectedReversed = mutableListOf<String>()
        var usedChars = 0
        for (msg in filtered.asReversed().take(8)) {
            val speaker = if (AiMessageRole.fromDb(msg.role) == AiMessageRole.USER) "User" else "Assistant"
            val snippet = truncateAtWordBoundary(
                MULTI_WHITESPACE_RE.replace(msg.content.trim(), " "),
                520
            )
            val line = "$speaker: $snippet"
            if (usedChars + line.length + 1 > maxChars) break
            selectedReversed.add(line)
            usedChars += line.length + 1
        }
        return selectedReversed.asReversed().joinToString("\n")
    }

    private fun normalizeSingleInput(raw: String, maxChars: Int): String {
        val collapsed = raw.trim()
        return truncateAtWordBoundary(collapsed, maxChars)
    }

    internal fun truncateAtWordBoundary(text: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (text.length <= maxChars) return text
        val sliced = text.substring(0, maxChars)
        val lastSpace = sliced.lastIndexOfAny(charArrayOf(' ', '\n', '.', '!', '?'))
        return if (lastSpace > (maxChars * 0.65).toInt()) {
            sliced.substring(0, lastSpace).trimEnd() + "…"
        } else {
            sliced.trimEnd() + "…"
        }
    }
}
