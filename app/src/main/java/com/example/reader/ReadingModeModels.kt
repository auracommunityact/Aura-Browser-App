package com.example.reader

import androidx.compose.ui.graphics.Color
import kotlin.math.ceil

/**
 * Chrome Android Simplified View / Reading Mode theme presets:
 * - Light: Crisp white (#FFFFFF) with Chrome dark ink (#202124)
 * - Sepia: Warm paper (#F8F1E3) with rich espresso ink (#3D2E1E)
 * - Dark:  Chrome dark surface (#202124) with soft white ink (#E8EAED)
 */
enum class ReadingModeTheme(
    val label: String,
    val backgroundColor: Color,
    val surfaceColor: Color,
    val primaryTextColor: Color,
    val secondaryTextColor: Color,
    val accentColor: Color,
    val dividerColor: Color,
    val quoteBackgroundColor: Color,
    val codeBackgroundColor: Color,
    val isDarkSurface: Boolean
) {
    LIGHT(
        label = "Light",
        backgroundColor = Color(0xFFFFFFFF),
        surfaceColor = Color(0xFFF1F3F4),
        primaryTextColor = Color(0xFF202124),
        secondaryTextColor = Color(0xFF5F6368),
        accentColor = Color(0xFF1A73E8),
        dividerColor = Color(0xFFE8EAED),
        quoteBackgroundColor = Color(0xFFF8F9FA),
        codeBackgroundColor = Color(0xFFF1F3F4),
        isDarkSurface = false
    ),
    SEPIA(
        label = "Sepia",
        backgroundColor = Color(0xFFF8F1E3),
        surfaceColor = Color(0xFFEDE2CC),
        primaryTextColor = Color(0xFF3D2E1E),
        secondaryTextColor = Color(0xFF6E5840),
        accentColor = Color(0xFF8A5A1E),
        dividerColor = Color(0xFFE2D4B7),
        quoteBackgroundColor = Color(0xFFF1E7D2),
        codeBackgroundColor = Color(0xFFEDE2CC),
        isDarkSurface = false
    ),
    DARK(
        label = "Dark",
        backgroundColor = Color(0xFF202124),
        surfaceColor = Color(0xFF303134),
        primaryTextColor = Color(0xFFE8EAED),
        secondaryTextColor = Color(0xFF9AA0A6),
        accentColor = Color(0xFF8AB4F8),
        dividerColor = Color(0xFF3C4043),
        quoteBackgroundColor = Color(0xFF292A2D),
        codeBackgroundColor = Color(0xFF2D2E31),
        isDarkSurface = true
    );

    companion object {
        fun fromRaw(raw: String?): ReadingModeTheme {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: LIGHT
        }
    }
}

/**
 * Exact Chrome Reading Mode typeface choices.
 */
enum class ReadingModeFontFamily(val label: String) {
    SANS_SERIF("Sans-serif"),
    SERIF("Serif"),
    MONOSPACE("Monospace");

    companion object {
        fun fromRaw(raw: String?): ReadingModeFontFamily {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: SANS_SERIF
        }
    }
}

/**
 * Comfortable editorial line-spacing presets.
 */
enum class ReadingModeLineSpacing(val label: String, val multiplier: Float) {
    COMPACT("Compact", 1.40f),
    STANDARD("Standard", 1.65f),
    RELAXED("Relaxed", 1.95f);

    companion object {
        fun fromRaw(raw: String?): ReadingModeLineSpacing {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: STANDARD
        }
    }
}

data class ReadingModeAppearance(
    val theme: ReadingModeTheme = ReadingModeTheme.LIGHT,
    val fontFamily: ReadingModeFontFamily = ReadingModeFontFamily.SANS_SERIF,
    val fontSizePercent: Int = DEFAULT_FONT_SIZE_PERCENT,
    val lineSpacing: ReadingModeLineSpacing = ReadingModeLineSpacing.STANDARD
) {
    val sanitizedFontSizePercent: Int
        get() = fontSizePercent.coerceIn(MIN_FONT_SIZE_PERCENT, MAX_FONT_SIZE_PERCENT)

    val fontScale: Float
        get() = sanitizedFontSizePercent / 100f

    companion object {
        const val MIN_FONT_SIZE_PERCENT = 75
        const val MAX_FONT_SIZE_PERCENT = 200
        const val DEFAULT_FONT_SIZE_PERCENT = 100
    }
}

/**
 * Structured content block extracted from a real webpage article.
 */
sealed class ArticleBlock {
    data class Heading(val level: Int, val text: String) : ArticleBlock()
    data class Paragraph(val text: String) : ArticleBlock()
    data class Quote(val text: String) : ArticleBlock()
    data class ListBlock(val ordered: Boolean, val items: List<String>) : ArticleBlock()
    data class CodeBlock(val text: String) : ArticleBlock()
    data class ImageBlock(val url: String, val caption: String = "") : ArticleBlock()
}

data class ExtractedArticle(
    val url: String,
    val title: String,
    val siteName: String,
    val byline: String? = null,
    val publishedDate: String? = null,
    val leadImageUrl: String? = null,
    val wordCount: Int = 0,
    val blocks: List<ArticleBlock> = emptyList()
) {
    val estimatedReadMinutes: Int
        get() = if (wordCount <= 0) 1 else ceil(wordCount / 220.0).toInt().coerceAtLeast(1)
}

sealed class ReadingModeUiState {
    data object Inactive : ReadingModeUiState()

    data class Loading(
        val tabId: String,
        val url: String,
        val pageTitle: String
    ) : ReadingModeUiState()

    data class Ready(
        val tabId: String,
        val article: ExtractedArticle
    ) : ReadingModeUiState()

    data class Unavailable(
        val tabId: String,
        val url: String,
        val pageTitle: String,
        val reason: String
    ) : ReadingModeUiState()

    val isActive: Boolean
        get() = this !is Inactive

    val activeTabId: String?
        get() = when (this) {
            Inactive -> null
            is Loading -> tabId
            is Ready -> tabId
            is Unavailable -> tabId
        }
}
