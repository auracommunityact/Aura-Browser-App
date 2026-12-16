package com.example.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ChromeReaderMode
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.reader.ArticleBlock
import com.example.reader.ExtractedArticle
import com.example.reader.ReadingModeAppearance
import com.example.reader.ReadingModeFontFamily
import com.example.reader.ReadingModeLineSpacing
import com.example.reader.ReadingModeTheme
import com.example.reader.ReadingModeUiState
import com.example.ui.theme.JetBrainsMonoFamily

/**
 * Exact Chrome Android Simplified View / Reading Mode surface rendered over the active browser tab.
 *
 * Keeps the underlying GeckoView webpage session completely intact (no reload, no scroll reset)
 * and provides Chrome's clean distraction-free reading layout plus the `Aa` Appearance sheet.
 */
@Composable
fun ChromeReadingModeView(
    state: ReadingModeUiState,
    appearance: ReadingModeAppearance,
    onExitReadingMode: () -> Unit,
    onRetryExtraction: () -> Unit,
    onShareArticle: (title: String, url: String) -> Unit,
    onSelectTheme: (ReadingModeTheme) -> Unit,
    onSelectFontFamily: (ReadingModeFontFamily) -> Unit,
    onFontSizePercentChange: (Int) -> Unit,
    onSelectLineSpacing: (ReadingModeLineSpacing) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.isActive) return

    var isAppearanceSheetOpen by remember { mutableStateOf(false) }

    BackHandler {
        if (isAppearanceSheetOpen) {
            isAppearanceSheetOpen = false
        } else {
            onExitReadingMode()
        }
    }

    val theme = appearance.theme
    val bgColor by animateColorAsState(
        targetValue = theme.backgroundColor,
        animationSpec = tween(200),
        label = "reader_bg"
    )
    val primaryText by animateColorAsState(
        targetValue = theme.primaryTextColor,
        animationSpec = tween(200),
        label = "reader_primary_text"
    )
    val secondaryText by animateColorAsState(
        targetValue = theme.secondaryTextColor,
        animationSpec = tween(200),
        label = "reader_secondary_text"
    )

    val listState = rememberLazyListState()
    val readProgress by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total <= 1) {
                0f
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                ((lastVisible + 1).toFloat() / total.toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    val headerDomain = when (state) {
        is ReadingModeUiState.Ready -> state.article.siteName
        is ReadingModeUiState.Loading -> state.pageTitle
        is ReadingModeUiState.Unavailable -> state.pageTitle
        ReadingModeUiState.Inactive -> ""
    }
    val headerSubtitle = when (state) {
        is ReadingModeUiState.Ready -> "Simplified view • ${state.article.estimatedReadMinutes} min read"
        is ReadingModeUiState.Loading -> "Simplifying page..."
        is ReadingModeUiState.Unavailable -> "Simplified view"
        ReadingModeUiState.Inactive -> ""
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("chrome_reading_mode_view")
            .semantics {
                contentDescription = "Reading mode (${theme.label} theme, ${appearance.fontFamily.label}, ${appearance.sanitizedFontSizePercent}%)"
            },
        color = bgColor
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Chrome Reading Mode Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .height(52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onExitReadingMode,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("reading_mode_close_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Exit reading mode",
                        tint = primaryText
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = headerDomain,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = headerSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { isAppearanceSheetOpen = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("reading_mode_appearance_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.FormatSize,
                        contentDescription = "Reading mode appearance",
                        tint = primaryText
                    )
                }

                if (state is ReadingModeUiState.Ready) {
                    IconButton(
                        onClick = { onShareArticle(state.article.title, state.article.url) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("reading_mode_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share article",
                            tint = primaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Sleek 2dp Chrome Reading Progress Bar
            if (state is ReadingModeUiState.Ready) {
                LinearProgressIndicator(
                    progress = { readProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .testTag("reading_mode_progress_bar"),
                    color = theme.accentColor,
                    trackColor = theme.dividerColor.copy(alpha = 0.45f)
                )
            } else {
                HorizontalDivider(thickness = 0.5.dp, color = theme.dividerColor)
            }

            // Content Body
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.TopCenter
            ) {
                when (state) {
                    is ReadingModeUiState.Loading -> {
                        ReadingModeLoadingState(
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            accentColor = theme.accentColor,
                            onCancel = onExitReadingMode
                        )
                    }

                    is ReadingModeUiState.Unavailable -> {
                        ReadingModeUnavailableState(
                            reason = state.reason,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            accentColor = theme.accentColor,
                            surfaceColor = theme.surfaceColor,
                            onRetry = onRetryExtraction,
                            onViewOriginal = onExitReadingMode
                        )
                    }

                    is ReadingModeUiState.Ready -> {
                        ReadingModeArticleBody(
                            article = state.article,
                            appearance = appearance,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            listState = listState,
                            onViewOriginal = onExitReadingMode
                        )
                    }

                    ReadingModeUiState.Inactive -> Unit
                }
            }
        }
    }

    if (isAppearanceSheetOpen) {
        ReadingModeAppearanceSheet(
            appearance = appearance,
            onSelectTheme = onSelectTheme,
            onSelectFontFamily = onSelectFontFamily,
            onFontSizePercentChange = onFontSizePercentChange,
            onSelectLineSpacing = onSelectLineSpacing,
            onDismiss = { isAppearanceSheetOpen = false }
        )
    }
}

@Composable
private fun ReadingModeArticleBody(
    article: ExtractedArticle,
    appearance: ReadingModeAppearance,
    primaryText: Color,
    secondaryText: Color,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onViewOriginal: () -> Unit
) {
    val theme = appearance.theme
    val fontFamily = resolveReadingFontFamily(appearance.fontFamily)
    val scale = appearance.fontScale
    val lineMultiplier = appearance.lineSpacing.multiplier

    val bodyFontSize = (17f * scale).sp
    val bodyLineHeight = (17f * scale * lineMultiplier).sp
    val titleFontSize = (26f * scale).coerceAtMost(42f).sp
    val titleLineHeight = (26f * scale * 1.25f).coerceAtMost(50f).sp

    val hasInlineImages = remember(article.blocks) {
        article.blocks.any { it is ArticleBlock.ImageBlock }
    }

    SelectionContainer {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .navigationBarsPadding()
                .testTag("reading_mode_article_list"),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Article Header (Publisher, Headline, Byline, Date, Read Time)
            item(key = "article_header") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = article.siteName.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = theme.accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onViewOriginal,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "View original",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = theme.accentColor
                            )
                        }
                    }

                    Text(
                        text = article.title,
                        fontFamily = fontFamily,
                        fontSize = titleFontSize,
                        lineHeight = titleLineHeight,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        modifier = Modifier.testTag("reading_mode_article_title")
                    )

                    val metaParts = buildList {
                        article.byline?.takeIf { it.isNotBlank() }?.let { add(it) }
                        article.publishedDate?.takeIf { it.isNotBlank() }?.let { add(it) }
                        add("${article.estimatedReadMinutes} min read")
                        if (article.wordCount > 0) add("${article.wordCount} words")
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryText,
                            modifier = Modifier.testTag("reading_mode_article_meta")
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(top = 6.dp),
                        thickness = 1.dp,
                        color = theme.dividerColor
                    )
                }
            }

            // Optional Lead Hero Image when no inline images were extracted
            if (!article.leadImageUrl.isNullOrBlank() && !hasInlineImages) {
                item(key = "article_lead_image") {
                    AsyncImage(
                        model = article.leadImageUrl,
                        contentDescription = article.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 260.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(theme.surfaceColor)
                    )
                }
            }

            // Structured Article Blocks
            itemsIndexed(
                items = article.blocks,
                key = { index, _ -> "block_$index" }
            ) { index, block ->
                when (block) {
                    is ArticleBlock.Heading -> {
                        val headingScale = when (block.level) {
                            1, 2 -> 1.28f
                            3 -> 1.15f
                            else -> 1.06f
                        }
                        Text(
                            text = block.text,
                            fontFamily = fontFamily,
                            fontSize = (17f * scale * headingScale).coerceAtMost(32f).sp,
                            lineHeight = (17f * scale * headingScale * 1.3f).coerceAtMost(40f).sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .testTag("reading_block_heading_$index")
                        )
                    }

                    is ArticleBlock.Paragraph -> {
                        Text(
                            text = block.text,
                            fontFamily = fontFamily,
                            fontSize = bodyFontSize,
                            lineHeight = bodyLineHeight,
                            color = primaryText,
                            modifier = Modifier.testTag("reading_block_paragraph_$index")
                        )
                    }

                    is ArticleBlock.Quote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(theme.quoteBackgroundColor)
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("reading_block_quote_$index"),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .heightIn(min = 24.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(theme.accentColor)
                            )
                            Text(
                                text = block.text,
                                fontFamily = fontFamily,
                                fontSize = (16f * scale).sp,
                                lineHeight = (16f * scale * lineMultiplier).sp,
                                fontStyle = FontStyle.Italic,
                                color = secondaryText,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is ArticleBlock.ListBlock -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 6.dp)
                                .testTag("reading_block_list_$index"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            block.items.forEachIndexed { itemIdx, itemText ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = if (block.ordered) "${itemIdx + 1}." else "•",
                                        fontFamily = fontFamily,
                                        fontSize = bodyFontSize,
                                        lineHeight = bodyLineHeight,
                                        fontWeight = FontWeight.SemiBold,
                                        color = theme.accentColor
                                    )
                                    Text(
                                        text = itemText,
                                        fontFamily = fontFamily,
                                        fontSize = bodyFontSize,
                                        lineHeight = bodyLineHeight,
                                        color = primaryText,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    is ArticleBlock.CodeBlock -> {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reading_block_code_$index"),
                            shape = RoundedCornerShape(10.dp),
                            color = theme.codeBackgroundColor,
                            border = BorderStroke(1.dp, theme.dividerColor)
                        ) {
                            Text(
                                text = block.text,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = (13.5f * scale).coerceIn(11f, 22f).sp,
                                lineHeight = (13.5f * scale * 1.45f).coerceIn(16f, 32f).sp,
                                color = primaryText,
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(14.dp)
                            )
                        }
                    }

                    is ArticleBlock.ImageBlock -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reading_block_image_$index"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AsyncImage(
                                model = block.url,
                                contentDescription = block.caption.ifBlank { article.title },
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(theme.surfaceColor)
                            )
                            if (block.caption.isNotBlank()) {
                                Text(
                                    text = block.caption,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryText
                                )
                            }
                        }
                    }
                }
            }

            // End-of-article Footer
            item(key = "article_footer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider(thickness = 1.dp, color = theme.dividerColor)
                    OutlinedButton(
                        onClick = onViewOriginal,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, theme.dividerColor),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("reading_mode_view_original_button")
                    ) {
                        Text(
                            text = "View original page",
                            color = theme.accentColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadingModeLoadingState(
    primaryText: Color,
    secondaryText: Color,
    accentColor: Color,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp)
            .testTag("reading_mode_loading"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = accentColor)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Simplifying page...",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = primaryText
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Extracting main article text for comfortable reading",
            style = MaterialTheme.typography.bodySmall,
            color = secondaryText,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        TextButton(onClick = onCancel) {
            Text(text = "Cancel", color = accentColor)
        }
    }
}

@Composable
private fun ReadingModeUnavailableState(
    reason: String,
    primaryText: Color,
    secondaryText: Color,
    accentColor: Color,
    surfaceColor: Color,
    onRetry: () -> Unit,
    onViewOriginal: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 420.dp)
            .padding(32.dp)
            .testTag("reading_mode_unavailable"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = surfaceColor,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ChromeReaderMode,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "Simplified view isn't available",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = primaryText,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = reason,
            style = MaterialTheme.typography.bodyMedium,
            color = secondaryText,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onRetry,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("reading_mode_retry_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Retry", color = accentColor)
            }
            Button(
                onClick = onViewOriginal,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("reading_mode_fallback_original_button")
            ) {
                Text(text = "View original")
            }
        }
    }
}
