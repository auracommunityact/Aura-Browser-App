package com.example.veyrasearch.ui.devcenter

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class DevCenterPalette(
    val isDark: Boolean,
    val background: Color,
    val sidebarBg: Color,
    val surface: Color,
    val codeBg: Color,
    val border: Color,
    val primary: Color,
    val primaryContainer: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val errorContainer: Color,
    val codeKey: Color,
    val codeString: Color,
    val codeNumber: Color,
    val codeKeyword: Color,
    val codeText: Color
)

@Composable
fun rememberDevCenterPalette(): DevCenterPalette {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.background.luminance() < 0.5f
    return remember(cs, isDark) {
        if (isDark) {
            DevCenterPalette(
                isDark = true,
                background = Color(0xFF0E1117),
                sidebarBg = Color(0xFF131820),
                surface = Color(0xFF181E29),
                codeBg = Color(0xFF0B0E14),
                border = Color(0xFF2B3445),
                primary = Color(0xFF7AB7FF),
                primaryContainer = Color(0xFF193252),
                textPrimary = Color(0xFFE8EEF7),
                textSecondary = Color(0xFF9AA8BE),
                success = Color(0xFF56D364),
                warning = Color(0xFFE3B341),
                error = Color(0xFFFF7B72),
                errorContainer = Color(0xFF3E1C1D),
                codeKey = Color(0xFF79C0FF),
                codeString = Color(0xFFA5D6FF),
                codeNumber = Color(0xFFF2CC60),
                codeKeyword = Color(0xFFFFA198),
                codeText = Color(0xFFE6EDF3)
            )
        } else {
            DevCenterPalette(
                isDark = false,
                background = Color(0xFFF6F8FB),
                sidebarBg = Color(0xFFFFFFFF),
                surface = Color(0xFFFFFFFF),
                codeBg = Color(0xFF111827),
                border = Color(0xFFDDE3EC),
                primary = Color(0xFF1A56DB),
                primaryContainer = Color(0xFFE8F0FE),
                textPrimary = Color(0xFF111827),
                textSecondary = Color(0xFF556070),
                success = Color(0xFF137333),
                warning = Color(0xFFB06000),
                error = Color(0xFFC5221F),
                errorContainer = Color(0xFFFCE8E6),
                codeKey = Color(0xFF7DD3FC),
                codeString = Color(0xFF86EFAC),
                codeNumber = Color(0xFFFCD34D),
                codeKeyword = Color(0xFFFCA5A5),
                codeText = Color(0xFFF3F4F6)
            )
        }
    }
}

@Composable
fun DevDocCard(
    palette: DevCenterPalette,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun DevSectionHeading(
    palette: DevCenterPalette,
    title: String,
    subtitle: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = palette.textPrimary
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
        }
    }
}

@Composable
fun DevSubHeading(palette: DevCenterPalette, text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = palette.textPrimary
    )
}

@Composable
fun DevEndpointBadge(
    palette: DevCenterPalette,
    method: String,
    path: String,
    isPublic: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.codeBg,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = palette.success.copy(alpha = 0.22f)
            ) {
                Text(
                    text = method,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (palette.isDark) palette.success else Color(0xFF4ADE80),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Text(
                text = path,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium
                ),
                color = palette.codeText
            )
            Spacer(modifier = Modifier.width(4.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (isPublic) Color(0xFF334155) else Color(0xFF1E3A8A)
            ) {
                Text(
                    text = if (isPublic) "PUBLIC" else "API KEY",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

enum class DevCalloutTone { INFO, WARNING, SECURITY }

@Composable
fun DevCalloutCard(
    palette: DevCenterPalette,
    tone: DevCalloutTone,
    title: String,
    body: String
) {
    val accent = when (tone) {
        DevCalloutTone.INFO -> palette.primary
        DevCalloutTone.WARNING -> palette.warning
        DevCalloutTone.SECURITY -> palette.error
    }
    val icon = when (tone) {
        DevCalloutTone.INFO -> Icons.Default.Info
        DevCalloutTone.WARNING -> Icons.Default.Warning
        DevCalloutTone.SECURITY -> Icons.Default.Security
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = if (palette.isDark) 0.14f else 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
        }
    }
}

@Composable
fun DevParameterRow(
    palette: DevCenterPalette,
    name: String,
    type: String,
    requirement: String,
    description: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.background, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                color = palette.primary
            )
            Text(
                text = type,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = palette.textSecondary
            )
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (requirement.equals("Required", ignoreCase = true)) {
                    palette.errorContainer
                } else {
                    palette.primaryContainer
                }
            ) {
                Text(
                    text = requirement,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (requirement.equals("Required", ignoreCase = true)) palette.error else palette.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
    }
}

@Composable
fun DevStatusPill(
    palette: DevCenterPalette,
    text: String,
    tone: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = tone.copy(alpha = if (palette.isDark) 0.2f else 0.12f),
        border = BorderStroke(1.dp, tone.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            ),
            color = tone,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun DevCodeBlock(
    palette: DevCenterPalette,
    label: String,
    code: String,
    language: String = "json",
    onCopy: (String, String) -> Unit
) {
    val highlighted = remember(code, language, palette) {
        highlightCode(code, language, palette)
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.codeBg,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.05f))
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = Color(0xFFCBD5E1)
                )
                IconButton(
                    onClick = { onCopy(label, code) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy $label",
                        tint = Color(0xFFE2E8F0),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = highlighted,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            )
        }
    }
}

private val jsonKeyRegex = Regex("\"([^\"\\\\]|\\\\.)*\"(?=\\s*:)")
private val stringRegex = Regex("\"([^\"\\\\]|\\\\.)*\"")
private val numberRegex = Regex("(?<![A-Za-z0-9_])-?\\d+(\\.\\d+)?(?![A-Za-z0-9_])")
private val keywordRegex = Regex("\\b(true|false|null|const|await|import|from|val|fun|if|else|return|throw|new|use|print|curl)\\b")
private val xmlTagRegex = Regex("</?[A-Za-z][A-Za-z0-9:_-]*")

private fun highlightCode(
    code: String,
    language: String,
    palette: DevCenterPalette
): AnnotatedString = buildAnnotatedString {
    append(code)
    addStyle(SpanStyle(color = palette.codeText), 0, code.length)

    when (language.lowercase()) {
        "json" -> {
            stringRegex.findAll(code).forEach { m ->
                addStyle(SpanStyle(color = palette.codeString), m.range.first, m.range.last + 1)
            }
            jsonKeyRegex.findAll(code).forEach { m ->
                addStyle(SpanStyle(color = palette.codeKey, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
            }
            numberRegex.findAll(code).forEach { m ->
                addStyle(SpanStyle(color = palette.codeNumber), m.range.first, m.range.last + 1)
            }
            keywordRegex.findAll(code).forEach { m ->
                addStyle(SpanStyle(color = palette.codeKeyword), m.range.first, m.range.last + 1)
            }
        }
        "xml" -> {
            stringRegex.findAll(code).forEach { m ->
                addStyle(SpanStyle(color = palette.codeString), m.range.first, m.range.last + 1)
            }
            xmlTagRegex.findAll(code).forEach { m ->
                addStyle(SpanStyle(color = palette.codeKey, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
            }
        }
        else -> {
            keywordRegex.findAll(code).forEach { m ->
                addStyle(SpanStyle(color = palette.codeKeyword), m.range.first, m.range.last + 1)
            }
            stringRegex.findAll(code).forEach { m ->
                addStyle(SpanStyle(color = palette.codeString), m.range.first, m.range.last + 1)
            }
        }
    }
}
