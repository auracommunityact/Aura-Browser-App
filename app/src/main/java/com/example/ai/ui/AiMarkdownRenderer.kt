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
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import kotlinx.coroutines.delay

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
                Text(text = markdown, style = bodyStyle)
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
                                text = rememberInlineAnnotatedString(block.text, colorScheme, onOpenSafeUrl, appendStreamingCursor),
                                style = style,
                                modifier = Modifier.padding(top = if (idx == 0) 0.dp else 4.dp)
                            )
                        }

                        is MarkdownBlock.Paragraph -> {
                            Text(
                                text = rememberInlineAnnotatedString(block.text, colorScheme, onOpenSafeUrl, appendStreamingCursor),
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
                                    text = rememberInlineAnnotatedString(block.text, colorScheme, onOpenSafeUrl, appendStreamingCursor),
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
                                    text = rememberInlineAnnotatedString(block.text, colorScheme, onOpenSafeUrl, appendStreamingCursor),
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
                                    text = rememberInlineAnnotatedString(block.text, colorScheme, onOpenSafeUrl, appendStreamingCursor),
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
    onOpenSafeUrl: ((String) -> Unit)?,
    appendStreamingCursor: Boolean
): AnnotatedString {
    return remember(raw, colorScheme, appendStreamingCursor, onOpenSafeUrl != null) {
        buildMarkdownInlineAnnotatedString(
            text = raw,
            colorScheme = colorScheme,
            onOpenSafeUrl = onOpenSafeUrl,
            appendStreamingCursor = appendStreamingCursor
        )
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
    onOpenSafeUrl: ((String) -> Unit)? = null,
    appendStreamingCursor: Boolean = false
): AnnotatedString {
    return buildAnnotatedString {
        var cursor = 0
        for (match in INLINE_TOKEN_RE.findAll(text)) {
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            when {
                match.groups[1] != null -> {
                    val label = match.groupValues[2]
                    val rawUrl = match.groupValues[3]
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
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                        append(match.groupValues[8])
                    }
                }

                match.groups[9] != null -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(match.groupValues[10])
                    }
                }

                match.groups[11] != null -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(match.groupValues[12])
                    }
                }

                match.groups[13] != null -> {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        append(match.groupValues[14])
                    }
                }

                match.groups[15] != null -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(match.groupValues[16])
                    }
                }

                match.groups[17] != null -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(match.groupValues[18])
                    }
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(text.substring(cursor))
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
