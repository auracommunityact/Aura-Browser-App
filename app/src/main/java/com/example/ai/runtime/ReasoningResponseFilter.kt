package com.example.ai.runtime

/**
 * Stateful streaming & post-generation response sanitizer that prevents Gemma 4 internal
 * reasoning, chain-of-thought preambles, special channel tokens, and internal tool markers
 * from reaching user-visible chat messages while keeping legitimate explanations intact.
 */
class ReasoningResponseFilter {

    private val rawBuffer = StringBuilder()

    @Synchronized
    fun appendChunk(chunk: String): String {
        if (chunk.isNotEmpty()) {
            rawBuffer.append(chunk)
        }
        return filterText(rawBuffer.toString(), isFinal = false)
    }

    @Synchronized
    fun currentVisibleText(): String = filterText(rawBuffer.toString(), isFinal = false)

    @Synchronized
    fun finalizeOutput(): String = filterText(rawBuffer.toString(), isFinal = true).trim()

    companion object {
        private val TAG_BLOCK_PATTERNS = listOf(
            Regex("<\\|channel>thought[\\s\\S]*?<channel\\|>", RegexOption.IGNORE_CASE),
            Regex("<\\|thought\\|>[\\s\\S]*?(?:<\\|/thought\\|>|</\\|thought\\|>|<\\|thought\\|>)", RegexOption.IGNORE_CASE),
            Regex("<thought>[\\s\\S]*?</thought>", RegexOption.IGNORE_CASE),
            Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE),
            Regex("<\\|thinking\\|>[\\s\\S]*?</\\|thinking\\|>", RegexOption.IGNORE_CASE)
        )

        private val OPEN_UNCLOSED_TAG_RE = Regex(
            "(?:<\\|channel>thought|<\\|thought\\|>|<thought>|<think>|<\\|thinking\\|>)[\\s\\S]*$",
            RegexOption.IGNORE_CASE
        )

        private val STRAY_CONTROL_TAGS_RE = Regex(
            "<\\|channel>final|<\\|channel>model|<\\|channel>|<channel\\|>|<\\|turn>model|<\\|turn>user|<\\|turn>|<turn\\|>|<\\|think\\|>|<\\|/?thought\\|>|</?thought>|</?think>|<bos>|<eos>",
            RegexOption.IGNORE_CASE
        )

        private val COMPLETE_TOOL_DIRECTIVE_RE = Regex(
            "\\[TOOL\\s*:\\s*[a-zA-Z0-9_]+[^\\]]*\\]",
            RegexOption.IGNORE_CASE
        )

        private val TRAILING_PARTIAL_TAG_RE = Regex(
            "(?:<\\|(?:c(?:h(?:a(?:n(?:n(?:e(?:l(?:>(?:t(?:h(?:o(?:u(?:g(?:h(?:t)?)?)?)?)?)?)?)?)?)?)?)?)?)?|t(?:h(?:o(?:u(?:g(?:h(?:t(?:\n?)?)?)?)?)?)?)?)?|<t(?:h(?:o(?:u(?:g(?:h(?:t)?)?)?)?|i(?:n(?:k)?)?)?)?|</?[a-z|]{0,12}|\\[T(?:O(?:O(?:L(?::[^\\]]*)?)?)?)?)$",
            RegexOption.IGNORE_CASE
        )

        private val PREAMBLE_TRIGGER_PREFIXES = listOf(
            "thinking process",
            "internal reasoning",
            "chain of thought",
            "chain-of-thought",
            "thought process",
            "reasoning process",
            "analyze the request",
            "analyzing the request",
            "determine capability",
            "determining capability",
            "self-correction",
            "self correction",
            "reasoning:",
            "scratchpad:"
        )

        private val COT_START_RE = Regex(
            "^\\s*(?:#{1,6}\\s*|\\*{1,3}|_{1,2}|\\d+\\.\\s+\\*{0,2})?(?:Thinking\\s+Process|Internal\\s+Reasoning|Chain[-\\s]of[-\\s]Thought|Thought\\s+Process|Reasoning\\s+Process|Analyze\\s+the\\s+Request|Analyzing\\s+the\\s+Request|Determine\\s+Capability|Determining\\s+Capability|Self[-\\s]Correction|Scratchpad|Reasoning)\\s*[:\\-*]*",
            setOf(RegexOption.IGNORE_CASE)
        )

        private val EXPLICIT_ANSWER_MARKER_RE = Regex(
            "(?:^|\\n)\\s*(?:#{1,6}\\s*|\\*{1,3}|\\d+\\.\\s+\\*{0,2})?(?:Final\\s+Answer|Final\\s+Response|Answer|Response|Output)\\s*\\*{0,2}\\s*:\\s*",
            RegexOption.IGNORE_CASE
        )

        private val META_STEP_HEADING_RE = Regex(
            "^\\s*(?:[-*•]\\s+|\\d+\\.\\s+|#{1,6}\\s+)?(?:\\*{1,3})?(?:Thinking\\s+Process|Internal\\s+Reasoning|Analyze\\s+(?:the\\s+)?Request|Analyzing\\s+(?:the\\s+)?Request|Determine\\s+Capability|Determining\\s+Capability|Check\\s+Constraints|Constraint\\s+Check|Verify\\s+Sources|Source\\s+Verification|Formulate\\s+(?:the\\s+)?Response|Draft\\s+(?:the\\s+)?Response|Drafting\\s+(?:the\\s+)?Response|Response\\s+Construction|Self[-\\s]Correction|Evaluate\\s+Options|Review\\s+Context|Plan)\\b",
            RegexOption.IGNORE_CASE
        )

        fun sanitizeFinalText(raw: String): String = filterText(raw, isFinal = true).trim()

        internal fun filterText(raw: String, isFinal: Boolean): String {
            if (raw.isEmpty()) return ""

            var text = raw

            // 1. Remove completed <think>/<thought>/<|channel>thought ... tags
            for (pattern in TAG_BLOCK_PATTERNS) {
                text = pattern.replace(text, "")
            }

            // 2. While streaming (or if unclosed), hide unclosed thought block tails
            text = OPEN_UNCLOSED_TAG_RE.replace(text, "")

            // 3. Remove complete [TOOL:...] directives and stray control markers
            text = COMPLETE_TOOL_DIRECTIVE_RE.replace(text, "")
            text = STRAY_CONTROL_TAGS_RE.replace(text, "")

            // 4. Hold back trailing partial tag prefix during streaming so '<th' never flashes
            if (!isFinal) {
                text = TRAILING_PARTIAL_TAG_RE.replace(text, "")
            }

            // 5. Suppress untagged Chain-of-Thought preambles ("Thinking Process:", "Analyze the Request", etc.)
            text = stripReasoningPreamble(text, isFinal)

            return text.trimStart('\r', '\n')
        }

        private fun stripReasoningPreamble(text: String, isFinal: Boolean): String {
            val trimmed = text.trimStart()
            if (trimmed.isEmpty()) return ""

            // During streaming, hold back very short ambiguous prefixes that could still be a CoT header
            if (!isFinal && !trimmed.contains('\n') && trimmed.length < 48) {
                val normalized = normalizePrefixForHeaderCheck(trimmed)
                if (normalized.isNotEmpty() && PREAMBLE_TRIGGER_PREFIXES.any { it.startsWith(normalized) }) {
                    return ""
                }
            }

            if (!COT_START_RE.containsMatchIn(trimmed)) {
                return text
            }

            // Check if an explicit answer transition ("Final Answer:", "Final Response:", "Answer:", etc.) exists
            val explicitMatch = EXPLICIT_ANSWER_MARKER_RE.findAll(trimmed).lastOrNull()
            if (explicitMatch != null) {
                val afterMarker = trimmed.substring(explicitMatch.range.last + 1).trimStart()
                return stripLeadingMetaLines(afterMarker, isFinal)
            }

            // Otherwise, scan paragraphs after the opening CoT block until a clean user-facing paragraph begins
            val paragraphs = trimmed.split(Regex("\\r?\\n\\s*\\r?\\n"))
            if (paragraphs.size == 1) {
                // Single paragraph starting with CoT: try line-by-line scan inside it
                return extractAnswerAfterMetaLines(trimmed, isFinal)
            }

            val answerIndex = paragraphs.indexOfFirst { para ->
                isUserFacingParagraphAfterCot(para, isFinal)
            }

            return if (answerIndex >= 0) {
                paragraphs.subList(answerIndex, paragraphs.size).joinToString("\n\n").trimStart()
            } else if (!isFinal) {
                // Still inside the internal reasoning preamble; hold back from UI
                ""
            } else {
                // Generation ended inside a plain-text reasoning block without an explicit separator.
                // Check if the last paragraph has non-meta text (e.g., quoted final draft), otherwise return clean fallback.
                extractAnswerAfterMetaLines(trimmed, isFinal = true)
            }
        }

        private fun isUserFacingParagraphAfterCot(para: String, isFinal: Boolean): Boolean {
            val clean = para.trim()
            if (clean.isEmpty()) return false
            if (clean == "---" || clean == "***") return false
            if (COT_START_RE.containsMatchIn(clean) || META_STEP_HEADING_RE.containsMatchIn(clean)) {
                return false
            }
            // Numbered or bulleted lines inside a CoT list are still part of the reasoning unless explicitly marked
            val firstLine = clean.lineSequence().first().trim()
            if (firstLine.matches(Regex("^(?:\\d+\\.|[-*•])\\s+.*"))) {
                // If it's a quoted/bulleted analysis note like "* User asks..." keep treating as CoT
                return false
            }
            // While streaming, ensure we have enough characters to be sure it isn't a partial numbered/CoT prefix
            if (!isFinal && clean.length < 24 && !clean.contains('\n')) {
                val normalized = normalizePrefixForHeaderCheck(clean)
                if (normalized.isEmpty() || PREAMBLE_TRIGGER_PREFIXES.any { it.startsWith(normalized) }) {
                    return false
                }
            }
            // Lines starting with typical internal monologue markers
            if (firstLine.matches(Regex("^(?:Wait,|Okay,|So,|Let's|Let me|I need to|I should|First,|Looking at the context).*$", RegexOption.IGNORE_CASE))) {
                return false
            }
            return true
        }

        private fun extractAnswerAfterMetaLines(text: String, isFinal: Boolean): String {
            val lines = text.lines()
            var startIdx = -1
            for (i in lines.indices) {
                val line = lines[i].trim()
                if (line.isEmpty() || line == "---" || line == "***") continue
                if (COT_START_RE.containsMatchIn(line) || META_STEP_HEADING_RE.containsMatchIn(line)) {
                    startIdx = -1
                    continue
                }
                if (line.matches(Regex("^(?:\\d+\\.|[-*•])\\s+.*")) ||
                    line.matches(Regex("^(?:Wait,|Okay,|So,|Let's|Let me|I need to|I should|The user (?:is asking|wants|provided)).*$", RegexOption.IGNORE_CASE))
                ) {
                    startIdx = -1
                    continue
                }
                if (startIdx == -1) {
                    startIdx = i
                }
            }
            if (startIdx >= 0) {
                val candidate = lines.subList(startIdx, lines.size).joinToString("\n").trim()
                if (!isFinal && candidate.length < 16) return ""
                return candidate
            }
            return ""
        }

        private fun stripLeadingMetaLines(text: String, isFinal: Boolean): String {
            if (text.isEmpty()) return ""
            val trimmed = text.trimStart()
            if (COT_START_RE.containsMatchIn(trimmed) || META_STEP_HEADING_RE.containsMatchIn(trimmed)) {
                return extractAnswerAfterMetaLines(trimmed, isFinal)
            }
            return text
        }

        private fun normalizePrefixForHeaderCheck(input: String): String {
            return input
                .trimStart('#', '*', '_', '-', '•', ' ', '\t', '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '.')
                .lowercase()
                .replace(Regex("\\s+"), " ")
        }
    }
}
