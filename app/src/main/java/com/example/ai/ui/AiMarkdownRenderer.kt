package com.example.ai.ui

import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.browsing.SourceManager
import com.example.ai.browsing.WebSourceCitation
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import kotlinx.coroutines.delay
import java.util.Locale

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletItem(val text: String, val indentLevel: Int = 0) : MarkdownBlock
    data class OrderedItem(val numberLabel: String, val text: String, val indentLevel: Int = 0) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data object HorizontalRule : MarkdownBlock
    data class CodeBlock(val language: String, val code: String, val isClosed: Boolean = true) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
}

object AiMarkdownParser {
    private val HEADING_RE = Regex("^(#{1,4})\\s+(.+)$")
    private val ORDERED_RE = Regex("^(\\s*)(\\d+[.)])\\s+(.+)$")
    private val BULLET_RE = Regex("^(\\s*)[-*•]\\s+(.+)$")
    private val RULE_RE = Regex("^\\s*([-*_])\\1{2,}\\s*$")
    private val TABLE_SEP_CELL_RE = Regex("^:?-{2,}:?$")

    private val parsedBlockCache = LruCache<String, List<MarkdownBlock>>(64)

    fun parseCached(rawMarkdown: String): List<MarkdownBlock> {
        if (rawMarkdown.isBlank()) return emptyList()
        if (rawMarkdown.length > 24_000) return parse(rawMarkdown)
        parsedBlockCache.get(rawMarkdown)?.let { return it }
        return parse(rawMarkdown).also { parsedBlockCache.put(rawMarkdown, it) }
    }

    fun parse(rawMarkdown: String): List<MarkdownBlock> {
        if (rawMarkdown.isBlank()) return emptyList()
        val lines = rawMarkdown.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim().take(24)
                val codeLines = mutableListOf<String>()
                i++
                var closed = false
                while (i < lines.size) {
                    if (lines[i].trim().startsWith("```")) {
                        closed = true
                        i++
                        break
                    }
                    codeLines.add(lines[i])
                    i++
                }
                blocks.add(
                    MarkdownBlock.CodeBlock(
                        language = lang,
                        code = codeLines.joinToString("\n"),
                        isClosed = closed
                    )
                )
                continue
            }

            if (trimmed.contains('|') && i + 1 < lines.size && isTableSeparatorLine(lines[i + 1])) {
                val headers = splitTableRow(trimmed)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size) {
                    val rowTrimmed = lines[i].trim()
                    if (rowTrimmed.isEmpty() || !rowTrimmed.contains('|')) break
                    rows.add(splitTableRow(rowTrimmed))
                    i++
                }
                if (headers.isNotEmpty()) {
                    blocks.add(MarkdownBlock.Table(headers = headers, rows = rows))
                    continue
                }
            }

            if (RULE_RE.matches(trimmed)) {
                blocks.add(MarkdownBlock.HorizontalRule)
                i++
                continue
            }

            val headingMatch = HEADING_RE.matchEntire(trimmed)
            if (headingMatch != null) {
                blocks.add(
                    MarkdownBlock.Heading(
                        level = headingMatch.groupValues[1].length.coerceIn(1, 4),
                        text = headingMatch.groupValues[2].trim()
                    )
                )
                i++
                continue
            }

            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
                    i++
                }
                blocks.add(MarkdownBlock.Quote(quoteLines.joinToString("\n")))
                continue
            }

            val bulletMatch = BULLET_RE.matchEntire(line)
            if (bulletMatch != null) {
                val indent = (bulletMatch.groupValues[1].length / 2).coerceAtMost(3)
                blocks.add(MarkdownBlock.BulletItem(text = bulletMatch.groupValues[2].trim(), indentLevel = indent))
                i++
                continue
            }

            val orderedMatch = ORDERED_RE.matchEntire(line)
            if (orderedMatch != null) {
                val indent = (orderedMatch.groupValues[1].length / 2).coerceAtMost(3)
                blocks.add(
                    MarkdownBlock.OrderedItem(
                        numberLabel = orderedMatch.groupValues[2],
                        text = orderedMatch.groupValues[3].trim(),
                        indentLevel = indent
                    )
                )
                i++
                continue
            }

            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i]
                val curTrimmed = cur.trim()
                if (curTrimmed.isEmpty() ||
                    curTrimmed.startsWith("```") ||
                    curTrimmed.startsWith(">") ||
                    RULE_RE.matches(curTrimmed) ||
                    HEADING_RE.matches(curTrimmed) ||
                    BULLET_RE.matches(cur) ||
                    ORDERED_RE.matches(cur) ||
                    (curTrimmed.contains('|') && i + 1 < lines.size && isTableSeparatorLine(lines[i + 1]))
                ) {
                    break
                }
                paraLines.add(curTrimmed)
                i++
            }
            if (paraLines.isNotEmpty()) {
                blocks.add(MarkdownBlock.Paragraph(paraLines.joinToString(" ")))
            } else {
                i++
            }
        }
        return blocks
    }

    private fun isTableSeparatorLine(line: String): Boolean {
        val trimmed = line.trim()
        if (!trimmed.contains('-') || !trimmed.contains('|')) return false
        val cells = splitTableRow(trimmed)
        return cells.isNotEmpty() && cells.all { TABLE_SEP_CELL_RE.matches(it.trim()) }
    }

    private fun splitTableRow(raw: String): List<String> {
        val normalized = raw.trim().removePrefix("|").removeSuffix("|")
        return normalized.split('|').map { it.trim() }
    }
}

@Composable
fun AiMarkdownContent(
    markdown: String,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onCopyCode: (String) -> Unit,
    onOpenSafeUrl: ((String) -> Unit)? = null,
    citations: List<WebSourceCitation> = emptyList(),
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown, isStreaming) {
        if (isStreaming) AiMarkdownParser.parse(markdown) else AiMarkdownParser.parseCached(markdown)
    }
    val colorScheme = MaterialTheme.colorScheme
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(
        lineHeight = 23.sp,
        color = textColor
    )

    val content: @Composable () -> Unit = {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (blocks.isEmpty() && markdown.isNotEmpty()) {
                Text(
                    text = rememberInlineAnnotatedString(
                        raw = markdown,
                        colorScheme = colorScheme,
                        citations = citations,
                        onOpenSafeUrl = onOpenSafeUrl,
                        appendStreamingCursor = isStreaming
                    ),
                    style = bodyStyle
                )
            } else {
                blocks.forEachIndexed { idx, block ->
                    val appendStreamingCursor = isStreaming && idx == blocks.lastIndex
                    when (block) {
                        is MarkdownBlock.Heading -> {
                            val style = when (block.level) {
                                1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, color = textColor)
                                2 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = textColor)
                                3 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, color = textColor)
                                else -> MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, color = textColor)
                            }
                            Text(
                                text = rememberInlineAnnotatedString(block.text, colorScheme, citations, onOpenSafeUrl, appendStreamingCursor),
                                style = style,
                                modifier = Modifier.padding(top = if (idx == 0) 0.dp else 4.dp)
                            )
                        }

                        is MarkdownBlock.Paragraph -> {
                            Text(
                                text = rememberInlineAnnotatedString(block.text, colorScheme, citations, onOpenSafeUrl, appendStreamingCursor),
                                style = bodyStyle
                            )
                        }

                        is MarkdownBlock.BulletItem -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (block.indentLevel * 14).dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = if (block.indentLevel == 0) "•" else "◦",
                                    style = bodyStyle.copy(fontWeight = FontWeight.Bold, color = colorScheme.primary)
                                )
                                Text(
                                    text = rememberInlineAnnotatedString(block.text, colorScheme, citations, onOpenSafeUrl, appendStreamingCursor),
                                    style = bodyStyle,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        is MarkdownBlock.OrderedItem -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (block.indentLevel * 14).dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = block.numberLabel,
                                    style = bodyStyle.copy(fontWeight = FontWeight.SemiBold, color = colorScheme.primary)
                                )
                                Text(
                                    text = rememberInlineAnnotatedString(block.text, colorScheme, citations, onOpenSafeUrl, appendStreamingCursor),
                                    style = bodyStyle,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        is MarkdownBlock.Quote -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
                                    .padding(end = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .background(colorScheme.primary)
                                )
                                Text(
                                    text = rememberInlineAnnotatedString(block.text, colorScheme, citations, onOpenSafeUrl, appendStreamingCursor),
                                    style = bodyStyle.copy(fontStyle = FontStyle.Italic, color = colorScheme.onSurfaceVariant),
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }

                        MarkdownBlock.HorizontalRule -> {
                            HorizontalDivider(
                                color = colorScheme.outlineVariant,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }

                        is MarkdownBlock.CodeBlock -> {
                            MarkdownCodeBlockCard(
                                language = block.language,
                                code = block.code,
                                isStreamingUnclosed = isStreaming && !block.isClosed,
                                onCopyCode = onCopyCode
                            )
                        }

                        is MarkdownBlock.Table -> {
                            MarkdownTableCard(
                                headers = block.headers,
                                rows = block.rows,
                                colorScheme = colorScheme,
                                citations = citations,
                                onOpenSafeUrl = onOpenSafeUrl
                            )
                        }
                    }
                }
            }
        }
    }

    if (isStreaming) {
        content()
    } else {
        SelectionContainer { content() }
    }
}

@Composable
private fun MarkdownCodeBlockCard(
    language: String,
    code: String,
    isStreamingUnclosed: Boolean,
    onCopyCode: (String) -> Unit
) {
    var copiedJustNow by remember { mutableStateOf(false) }
    LaunchedEffect(copiedJustNow) {
        if (copiedJustNow) {
            delay(1800L)
            copiedJustNow = false
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val highlighted = remember(code, language, isDark) {
        highlightCodeSyntax(code, language, isDark)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_markdown_code_block")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colorScheme.surfaceContainerHigh)
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language.ifBlank { "code" }.uppercase() + if (isStreamingUnclosed) " •" else "",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(
                    onClick = {
                        onCopyCode(code)
                        copiedJustNow = true
                    },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("ai_code_copy_button")
                ) {
                    Icon(
                        imageVector = if (copiedJustNow) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = "Copy code",
                        tint = if (copiedJustNow) VeyraSuccessGreen else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            HorizontalDivider(color = colorScheme.outlineVariant)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = highlighted,
                    style = TextStyle(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colorScheme.onSurface
                    )
                )
            }
        }
    }
}

@Composable
private fun MarkdownTableCard(
    headers: List<String>,
    rows: List<List<String>>,
    colorScheme: ColorScheme,
    citations: List<WebSourceCitation>,
    onOpenSafeUrl: ((String) -> Unit)?
) {
    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0)
    if (colCount == 0) return

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_markdown_table")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier
                    .background(colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                for (c in 0 until colCount) {
                    Text(
                        text = rememberInlineAnnotatedString(
                            raw = headers.getOrElse(c) { "" },
                            colorScheme = colorScheme,
                            citations = citations,
                            onOpenSafeUrl = onOpenSafeUrl,
                            appendStreamingCursor = false
                        ),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface,
                        modifier = Modifier.widthIn(min = 84.dp, max = 220.dp)
                    )
                }
            }
            rows.forEach { row ->
                HorizontalDivider(color = colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    for (c in 0 until colCount) {
                        Text(
                            text = rememberInlineAnnotatedString(
                                raw = row.getOrElse(c) { "" },
                                colorScheme = colorScheme,
                                citations = citations,
                                onOpenSafeUrl = onOpenSafeUrl,
                                appendStreamingCursor = false
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurface,
                            modifier = Modifier.widthIn(min = 84.dp, max = 220.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberInlineAnnotatedString(
    raw: String,
    colorScheme: ColorScheme,
    citations: List<WebSourceCitation>,
    onOpenSafeUrl: ((String) -> Unit)?,
    appendStreamingCursor: Boolean
): AnnotatedString {
    return remember(raw, citations, colorScheme, appendStreamingCursor, onOpenSafeUrl != null) {
        buildMarkdownInlineAnnotatedString(
            text = raw,
            colorScheme = colorScheme,
            citations = citations,
            onOpenSafeUrl = onOpenSafeUrl,
            appendStreamingCursor = appendStreamingCursor
        )
    }
}

object AiCitationFormatter {
    private val CITATION_GROUP_RE = Regex(
        """[ \t]*(?:\[\s*(S\d+(?:\s*[,;]\s*S\d+)*)\s*\](?!\()[ \t]*)+""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val SINGLE_ID_RE = Regex("""S\d+""", RegexOption.IGNORE_CASE)
    private val LINK_SOURCE_LABEL_RE = Regex("""^\[*\s*(S\d+)\s*\]*$""", RegexOption.IGNORE_CASE)

    fun resolveMarkdownLinkLabel(
        label: String,
        url: String,
        citationsById: Map<String, WebSourceCitation>
    ): String {
        val match = LINK_SOURCE_LABEL_RE.matchEntire(label.trim()) ?: return label
        val idKey = match.groupValues[1].uppercase(Locale.ROOT)
        citationsById[idKey]?.let { citation ->
            val domain = SourceManager.resolveDisplayDomain(citation)
            if (domain.isNotBlank()) return domain
            if (citation.title.isNotBlank()) return citation.title
        }
        val urlHost = runCatching {
            android.net.Uri.parse(url).host?.lowercase(Locale.ROOT)?.removePrefix("www.")
        }.getOrNull()
        return urlHost?.takeIf { it.isNotBlank() } ?: "Source"
    }

    fun formatPlainTextForCopy(
        rawText: String,
        citations: List<WebSourceCitation>
    ): String {
        if (rawText.isBlank()) return rawText
        val citationsById = citations.associateBy { it.id.uppercase(Locale.ROOT) }
        val normalizedLinks = rawText.replace(Regex("""\[(\[*\s*S\d+\s*\]*)\]\(([^)\s]+)\)""", RegexOption.IGNORE_CASE)) { m ->
            val resolvedLabel = resolveMarkdownLinkLabel(m.groupValues[1], m.groupValues[2], citationsById)
            "[$resolvedLabel](${m.groupValues[2]})"
        }
        val sb = StringBuilder()
        var cursor = 0
        for (match in CITATION_GROUP_RE.findAll(normalizedLinks)) {
            if (match.range.first > cursor) {
                sb.append(normalizedLinks.substring(cursor, match.range.first))
            }
            val resolved = resolveMatchedCitations(match.value, citationsById)
            val prevChar = if (sb.isNotEmpty()) sb.last() else null
            val nextChar = normalizedLinks.getOrNull(match.range.last + 1)
            if (resolved.isNotEmpty()) {
                if (prevChar != null && !prevChar.isWhitespace() && prevChar != '(') {
                    sb.append(' ')
                }
                sb.append('(')
                resolved.forEachIndexed { idx, c ->
                    if (idx > 0) sb.append(", ")
                    sb.append(SourceManager.resolveDisplayDomain(c).ifBlank { c.title })
                }
                sb.append(')')
                if (nextChar != null && !nextChar.isWhitespace() && nextChar !in ".,;:!?)]") {
                    sb.append(' ')
                }
            } else if (prevChar != null && !prevChar.isWhitespace() &&
                nextChar != null && !nextChar.isWhitespace() && nextChar !in ".,;:!?)]"
            ) {
                sb.append(' ')
            }
            cursor = match.range.last + 1
        }
        if (cursor < normalizedLinks.length) {
            sb.append(normalizedLinks.substring(cursor))
        }
        return sb.toString()
    }

    internal fun appendSegmentWithCitations(
        builder: AnnotatedString.Builder,
        segment: String,
        baseSpanStyle: SpanStyle?,
        colorScheme: ColorScheme,
        citationsById: Map<String, WebSourceCitation>,
        onOpenSafeUrl: ((String) -> Unit)?
    ) {
        if (segment.isEmpty()) return

        fun appendStyled(text: String) {
            if (text.isEmpty()) return
            if (baseSpanStyle != null) {
                builder.withStyle(baseSpanStyle) { append(text) }
            } else {
                builder.append(text)
            }
        }

        var cursor = 0
        for (match in CITATION_GROUP_RE.findAll(segment)) {
            if (match.range.first > cursor) {
                appendStyled(segment.substring(cursor, match.range.first))
            }
            val resolved = resolveMatchedCitations(match.value, citationsById)
            val prevChar = if (match.range.first > 0) segment[match.range.first - 1] else null
            val nextChar = segment.getOrNull(match.range.last + 1)

            if (resolved.isNotEmpty()) {
                if (prevChar != null && !prevChar.isWhitespace() && prevChar != '(') {
                    appendStyled(" ")
                }
                builder.withStyle(
                    SpanStyle(
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                ) {
                    append("(")
                }
                resolved.forEachIndexed { idx, citation ->
                    if (idx > 0) {
                        builder.withStyle(
                            SpanStyle(
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        ) {
                            append(", ")
                        }
                    }
                    val label = SourceManager.resolveDisplayDomain(citation)
                        .ifBlank { SourceManager.resolvePublisherName(citation) }
                        .ifBlank { citation.title }
                    val chipStyle = SpanStyle(
                        color = colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        background = colorScheme.primaryContainer.copy(alpha = 0.42f)
                    )
                    if (onOpenSafeUrl != null) {
                        builder.withLink(
                            LinkAnnotation.Url(
                                url = citation.url,
                                styles = TextLinkStyles(style = chipStyle),
                                linkInteractionListener = { onOpenSafeUrl(citation.url) }
                            )
                        ) {
                            append(label)
                        }
                    } else {
                        builder.withStyle(chipStyle) { append(label) }
                    }
                }
                builder.withStyle(
                    SpanStyle(
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                ) {
                    append(")")
                }
                if (nextChar != null && !nextChar.isWhitespace() && nextChar !in ".,;:!?)]") {
                    appendStyled(" ")
                }
            } else {
                // Strip raw unmatched [S1]/[S2]/[S3] marker while preserving natural word spacing
                if (prevChar != null && !prevChar.isWhitespace() &&
                    nextChar != null && !nextChar.isWhitespace() && nextChar !in ".,;:!?)]"
                ) {
                    appendStyled(" ")
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < segment.length) {
            appendStyled(segment.substring(cursor))
        }
    }

    private fun resolveMatchedCitations(
        rawTokenGroup: String,
        citationsById: Map<String, WebSourceCitation>
    ): List<WebSourceCitation> {
        if (citationsById.isEmpty()) return emptyList()
        val seenUrls = LinkedHashSet<String>()
        val resolved = mutableListOf<WebSourceCitation>()
        for (idMatch in SINGLE_ID_RE.findAll(rawTokenGroup)) {
            val idKey = idMatch.value.uppercase(Locale.ROOT)
            val citation = citationsById[idKey] ?: continue
            if (seenUrls.add(citation.url)) {
                resolved.add(citation)
            }
        }
        return resolved
    }
}

private val INLINE_TOKEN_RE = Regex(
    "(\\[([^\\]]+)\\]\\(([^)\\s]+)\\))|" +
        "(https?://[^\\s<>\\]\\)\"']+)|" +
        "(`([^`\\n]+)`)|" +
        "(\\*\\*\\*([^*\\n]+)\\*\\*\\*)|" +
        "(\\*\\*([^*\\n]+)\\*\\*)|" +
        "(__([^_\\n]+)__)|" +
        "(~~([^~\\n]+)~~)|" +
        "(\\*([^*\\n]+)\\*)|" +
        "((?<![A-Za-z0-9_])_([^_\\n]+)_(?![A-Za-z0-9_]))"
)

internal fun buildMarkdownInlineAnnotatedString(
    text: String,
    colorScheme: ColorScheme,
    citations: List<WebSourceCitation> = emptyList(),
    onOpenSafeUrl: ((String) -> Unit)? = null,
    appendStreamingCursor: Boolean = false
): AnnotatedString {
    val citationsById = citations.associateBy { it.id.uppercase(Locale.ROOT) }
    return buildAnnotatedString {
        var cursor = 0
        for (match in INLINE_TOKEN_RE.findAll(text)) {
            if (match.range.first > cursor) {
                AiCitationFormatter.appendSegmentWithCitations(
                    builder = this,
                    segment = text.substring(cursor, match.range.first),
                    baseSpanStyle = null,
                    colorScheme = colorScheme,
                    citationsById = citationsById,
                    onOpenSafeUrl = onOpenSafeUrl
                )
            }
            when {
                match.groups[1] != null -> {
                    val rawLabel = match.groupValues[2]
                    val rawUrl = match.groupValues[3]
                    val label = AiCitationFormatter.resolveMarkdownLinkLabel(rawLabel, rawUrl, citationsById)
                    val safeUrl = rawUrl.takeIf {
                        it.startsWith("https://", ignoreCase = true) ||
                            it.startsWith("http://", ignoreCase = true)
                    }
                    if (safeUrl != null && onOpenSafeUrl != null) {
                        withLink(
                            LinkAnnotation.Url(
                                url = safeUrl,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = colorScheme.primary,
                                        textDecoration = TextDecoration.Underline,
                                        fontWeight = FontWeight.Medium
                                    )
                                ),
                                linkInteractionListener = { onOpenSafeUrl(safeUrl) }
                            )
                        ) {
                            append(label)
                        }
                    } else {
                        withStyle(SpanStyle(color = colorScheme.primary, textDecoration = TextDecoration.Underline)) {
                            append(label)
                        }
                    }
                }

                match.groups[4] != null -> {
                    val rawFound = match.groupValues[4]
                    val trimmedUrl = rawFound.trimEnd('.', ',', ';', ':', '!', '?')
                    val trailing = rawFound.substring(trimmedUrl.length)
                    if (onOpenSafeUrl != null) {
                        withLink(
                            LinkAnnotation.Url(
                                url = trimmedUrl,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = colorScheme.primary,
                                        textDecoration = TextDecoration.Underline
                                    )
                                ),
                                linkInteractionListener = { onOpenSafeUrl(trimmedUrl) }
                            )
                        ) {
                            append(trimmedUrl)
                        }
                    } else {
                        withStyle(SpanStyle(color = colorScheme.primary, textDecoration = TextDecoration.Underline)) {
                            append(trimmedUrl)
                        }
                    }
                    if (trailing.isNotEmpty()) append(trailing)
                }

                match.groups[5] != null -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 13.sp,
                            background = colorScheme.surfaceContainerHigh,
                            color = colorScheme.primary
                        )
                    ) {
                        append(" ${match.groupValues[6]} ")
                    }
                }

                match.groups[7] != null -> {
                    AiCitationFormatter.appendSegmentWithCitations(
                        builder = this,
                        segment = match.groupValues[8],
                        baseSpanStyle = SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
                        colorScheme = colorScheme,
                        citationsById = citationsById,
                        onOpenSafeUrl = onOpenSafeUrl
                    )
                }

                match.groups[9] != null -> {
                    AiCitationFormatter.appendSegmentWithCitations(
                        builder = this,
                        segment = match.groupValues[10],
                        baseSpanStyle = SpanStyle(fontWeight = FontWeight.Bold),
                        colorScheme = colorScheme,
                        citationsById = citationsById,
                        onOpenSafeUrl = onOpenSafeUrl
                    )
                }

                match.groups[11] != null -> {
                    AiCitationFormatter.appendSegmentWithCitations(
                        builder = this,
                        segment = match.groupValues[12],
                        baseSpanStyle = SpanStyle(fontWeight = FontWeight.Bold),
                        colorScheme = colorScheme,
                        citationsById = citationsById,
                        onOpenSafeUrl = onOpenSafeUrl
                    )
                }

                match.groups[13] != null -> {
                    AiCitationFormatter.appendSegmentWithCitations(
                        builder = this,
                        segment = match.groupValues[14],
                        baseSpanStyle = SpanStyle(textDecoration = TextDecoration.LineThrough),
                        colorScheme = colorScheme,
                        citationsById = citationsById,
                        onOpenSafeUrl = onOpenSafeUrl
                    )
                }

                match.groups[15] != null -> {
                    AiCitationFormatter.appendSegmentWithCitations(
                        builder = this,
                        segment = match.groupValues[16],
                        baseSpanStyle = SpanStyle(fontStyle = FontStyle.Italic),
                        colorScheme = colorScheme,
                        citationsById = citationsById,
                        onOpenSafeUrl = onOpenSafeUrl
                    )
                }

                match.groups[17] != null -> {
                    AiCitationFormatter.appendSegmentWithCitations(
                        builder = this,
                        segment = match.groupValues[18],
                        baseSpanStyle = SpanStyle(fontStyle = FontStyle.Italic),
                        colorScheme = colorScheme,
                        citationsById = citationsById,
                        onOpenSafeUrl = onOpenSafeUrl
                    )
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            AiCitationFormatter.appendSegmentWithCitations(
                builder = this,
                segment = text.substring(cursor),
                baseSpanStyle = null,
                colorScheme = colorScheme,
                citationsById = citationsById,
                onOpenSafeUrl = onOpenSafeUrl
            )
        }
        if (appendStreamingCursor) {
            withStyle(SpanStyle(color = colorScheme.primary, fontWeight = FontWeight.Bold)) {
                append(" ▌")
            }
        }
    }
}

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "interface", "object", "data", "sealed", "enum",
    "return", "if", "else", "when", "for", "while", "import", "package", "private",
    "public", "internal", "override", "suspend", "true", "false", "null", "def",
    "async", "await", "const", "let", "function", "export", "from", "try", "catch",
    "SELECT", "FROM", "WHERE", "INSERT", "INTO", "UPDATE", "DELETE", "CREATE", "TABLE"
)

private val CODE_HIGHLIGHT_RE = Regex(
    "(//[^\\n]*|#[^\\n]*|/\\*[\\s\\S]*?\\*/)|" +
        "(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|" +
        "(@[A-Za-z_][A-Za-z0-9_]*)|" +
        "(\\b\\d+(?:\\.\\d+)?\\b)|" +
        "(\\b[A-Za-z_][A-Za-z0-9_]*\\b)"
)

internal fun highlightCodeSyntax(
    code: String,
    language: String,
    isDark: Boolean
): AnnotatedString {
    val commentColor = if (isDark) Color(0xFF8A96A8) else Color(0xFF6B7280)
    val stringColor = if (isDark) Color(0xFF8CE0A7) else Color(0xFF047857)
    val keywordColor = if (isDark) Color(0xFF82B1FF) else Color(0xFF1D4ED8)
    val numberColor = if (isDark) Color(0xFFFFB86C) else Color(0xFFB45309)
    val annotationColor = if (isDark) Color(0xFFD2A8FF) else Color(0xFF7C3AED)

    val ignoreHashComments = language.equals("c", true) ||
        language.equals("cpp", true) ||
        language.equals("kotlin", true) ||
        language.equals("java", true) ||
        language.equals("javascript", true) ||
        language.equals("typescript", true)

    return buildAnnotatedString {
        var cursor = 0
        for (match in CODE_HIGHLIGHT_RE.findAll(code)) {
            if (match.range.first > cursor) {
                append(code.substring(cursor, match.range.first))
            }
            val token = match.value
            val style = when {
                match.groups[1] != null && (!token.startsWith("#") || !ignoreHashComments) ->
                    SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)
                match.groups[2] != null ->
                    SpanStyle(color = stringColor)
                match.groups[3] != null ->
                    SpanStyle(color = annotationColor)
                match.groups[4] != null ->
                    SpanStyle(color = numberColor)
                match.groups[5] != null && (token in CODE_KEYWORDS || token.uppercase() in CODE_KEYWORDS) ->
                    SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold)
                else -> null
            }
            if (style != null) {
                withStyle(style) { append(token) }
            } else {
                append(token)
            }
            cursor = match.range.last + 1
        }
        if (cursor < code.length) {
            append(code.substring(cursor))
        }
    }
}
