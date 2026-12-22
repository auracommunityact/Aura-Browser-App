package com.example.veyrasearch.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.search.SearchResultCategory
import com.example.search.SearchUrlResolver
import com.example.veyrasearch.model.VeyraAiOverview
import com.example.veyrasearch.model.VeyraImageResult
import com.example.veyrasearch.model.VeyraNewsResult
import com.example.veyrasearch.model.VeyraWebResult
import org.mozilla.geckoview.GeckoView

/**
 * Compact horizontally scrollable search category bar with thin active underline indicator.
 * Renders only categories supported by the currently selected default search engine.
 */
@Composable
internal fun SearchCategoryTabStrip(
    categories: List<SearchResultCategory>,
    selectedCategory: SearchResultCategory,
    onSelectCategory: (SearchResultCategory) -> Unit,
    horizontalPadding: Dp,
    maxContentWidth: Dp,
    modifier: Modifier = Modifier
) {
    if (categories.isEmpty()) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("veyra_search_category_strip"),
        contentAlignment = Alignment.Center
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxContentWidth)
                    .align(Alignment.CenterHorizontally)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                categories.forEach { category ->
                    val selected = category == selectedCategory
                    Column(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onSelectCategory(category) }
                            .padding(horizontal = 2.dp)
                            .testTag("veyra_search_category_${category.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = category.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 14.sp
                            ),
                            color = if (selected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(9.dp))
                        Box(
                            modifier = Modifier
                                .height(2.5.dp)
                                .width(if (selected) 32.dp else 0.dp)
                                .background(
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)
                                )
                        )
                    }
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
            )
        }
    }
}

/**
 * Google-inspired AI Overview section. Rendered ONLY when a real AI overview provider supplies
 * non-blank summary content; never fabricated.
 */
@Composable
internal fun AiOverviewSection(
    overview: VeyraAiOverview,
    onOpenSource: (String) -> Unit,
    onPlayAudio: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (overview.summary.isBlank()) return
    var expanded by remember(overview.summary) { mutableStateOf(false) }
    val canExpand = overview.summary.length > 260 || overview.sources.size > 2

    val styledSummary = remember(overview.summary, overview.emphasizedPhrases) {
        buildAnnotatedString {
            append(overview.summary)
            overview.emphasizedPhrases.forEach { phrase ->
                val target = phrase.trim()
                if (target.isNotEmpty()) {
                    var start = overview.summary.indexOf(target, ignoreCase = true)
                    while (start >= 0) {
                        addStyle(
                            style = SpanStyle(fontWeight = FontWeight.SemiBold),
                            start = start,
                            end = start + target.length
                        )
                        start = overview.summary.indexOf(target, startIndex = start + target.length, ignoreCase = true)
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220))
            .padding(vertical = 12.dp)
            .testTag("veyra_search_ai_overview"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "AI Overview",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (overview.supportsAudioPlayback && onPlayAudio != null) {
                IconButton(
                    onClick = onPlayAudio,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("veyra_search_ai_overview_audio")
                ) {
                    Icon(
                        imageVector = Icons.Default.VolumeUp,
                        contentDescription = "Listen to AI Overview",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Text(
            text = styledSummary,
            style = MaterialTheme.typography.bodyLarge.copy(
                lineHeight = 23.sp,
                fontSize = 15.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (expanded || !canExpand) Int.MAX_VALUE else 5,
            overflow = TextOverflow.Ellipsis
        )

        val visibleSources = if (expanded) overview.sources else overview.sources.take(2)
        if (visibleSources.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                visibleSources.forEach { source ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onOpenSource(source.url) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SiteFaviconAvatar(url = source.url, size = 18.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = source.title,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = source.domain,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Open source ${source.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        if (canExpand) {
            Surface(
                onClick = { expanded = !expanded },
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("veyra_search_ai_overview_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (expanded) "Show less" else "Show more",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        HorizontalDivider(
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

/**
 * Flat, divider-separated Google-style organic search result row.
 * No heavy rounded card wrapper; displays favicon, domain, URL, optional 3-dot menu,
 * prominent clickable link title, readable snippet, and genuine expandable details.
 */
@Composable
internal fun GoogleStyleWebResultRow(
    result: VeyraWebResult,
    onClick: () -> Unit,
    onOpenInNewTab: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var expanded by remember(result.id) { mutableStateOf(false) }

    val cleanDesc = result.description.trim()
    val cleanSnippet = result.snippet.trim()
    val primaryText = when {
        cleanDesc.isNotBlank() -> cleanDesc
        else -> cleanSnippet
    }
    val hasDistinctExtraText = cleanDesc.isNotBlank() &&
        cleanSnippet.isNotBlank() &&
        !cleanSnippet.equals(cleanDesc, ignoreCase = true)
    val dateLabel = result.lastCrawledAt?.take(10)?.takeIf { it.isNotBlank() }
        ?: result.publishedAt?.takeIf { it.isNotBlank() }
    val canExpand = hasDistinctExtraText || primaryText.length > 180

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(200))
            .clickable(onClick = onClick)
            .padding(top = 12.dp)
            .testTag("veyra_web_result_row")
    ) {
        // Website identity row (favicon + domain + URL + optional 3-dot menu)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SiteFaviconAvatar(
                url = result.url,
                explicitFaviconUrl = result.faviconUrl,
                size = 24.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result.displayDomain,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = result.url,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onOpenInNewTab != null) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("veyra_result_menu_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Result options for ${result.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open") },
                            onClick = {
                                menuExpanded = false
                                onClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Open in new tab") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenInNewTab()
                            },
                            modifier = Modifier.testTag("veyra_result_open_new_tab")
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Large readable blue/light-blue clickable title
        Text(
            text = result.title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Normal,
                fontSize = 19.sp,
                lineHeight = 25.sp
            ),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        // Snippet / description
        if (primaryText.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (!dateLabel.isNullOrBlank()) "$dateLabel — $primaryText" else primaryText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (expanded && hasDistinctExtraText) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = cleanSnippet,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("veyra_result_expanded_snippet")
            )
        }

        if (canExpand) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { expanded = !expanded }
                    .padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (expanded) "Show less" else "Show more",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            Spacer(modifier = Modifier.height(12.dp))
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    }
}

@Composable
internal fun GoogleStyleNewsResultRow(
    result: VeyraNewsResult,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(top = 12.dp)
            .testTag("veyra_news_result_row")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SiteFaviconAvatar(url = result.url, size = 18.dp)
            Text(
                text = result.publisherName,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (result.publishedAt.isNotBlank()) {
                Text(
                    text = result.publishedAt,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = result.headline,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Normal,
                fontSize = 18.sp,
                lineHeight = 23.sp
            ),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (result.summary.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = result.summary,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    }
}

@Composable
internal fun GoogleStyleImageResultTile(
    result: VeyraImageResult,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        AsyncImage(
            model = result.imageUrl,
            contentDescription = result.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        )
        Text(
            text = result.sourceDomain,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = result.title,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SiteFaviconAvatar(
    url: String,
    explicitFaviconUrl: String? = null,
    size: Dp
) {
    val faviconModel = explicitFaviconUrl?.takeIf { it.isNotBlank() }
        ?: remember(url) { SearchUrlResolver.buildFaviconUrl(url) }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Language,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size * 0.62f)
        )
        if (!faviconModel.isNullOrBlank()) {
            AsyncImage(
                model = faviconModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        }
    }
}

/**
 * Hosts VEYRA's real GeckoView session directly below the Search Bar and category tabs
 * so external default engines (Google, Bing, DuckDuckGo, Brave, Yandex, Yahoo, Custom)
 * render their genuine live HTML results inside VEYRA with full cookie, auth, ad-block,
 * and Incognito isolation preserved.
 */
@Composable
internal fun ProviderGeckoResultsPane(
    providerName: String,
    resolvedUrl: String,
    tabId: String?,
    progress: Int,
    isLoading: Boolean,
    isOffline: Boolean,
    errorMessage: String?,
    onAttachGeckoView: (String, GeckoView) -> Unit,
    onDetachGeckoView: (GeckoView) -> Unit,
    onReload: () -> Unit,
    onOpenInFullBrowser: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("veyra_provider_gecko_results")
    ) {
        if (tabId != null && errorMessage.isNullOrBlank() && !isOffline) {
            var attachedView by remember { mutableStateOf<GeckoView?>(null) }
            AndroidView(
                factory = { ctx ->
                    GeckoView(ctx).also { gv ->
                        onAttachGeckoView(tabId, gv)
                        attachedView = gv
                    }
                },
                update = { gv ->
                    if (attachedView !== gv) {
                        onAttachGeckoView(tabId, gv)
                        attachedView = gv
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            DisposableEffect(tabId) {
                onDispose {
                    attachedView?.let(onDetachGeckoView)
                    attachedView = null
                }
            }
        }

        if (isLoading && errorMessage.isNullOrBlank()) {
            val fraction = (progress / 100f).coerceIn(0.05f, 1f)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .align(Alignment.TopCenter)
                    .testTag("veyra_provider_loading_bar")
            )
        }

        if (isOffline || !errorMessage.isNullOrBlank() || tabId == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                SearchStatusBlock(
                    icon = if (isOffline) Icons.Default.WifiOff else Icons.Default.ErrorOutline,
                    title = when {
                        isOffline -> "You're offline"
                        !errorMessage.isNullOrBlank() -> "Unable to load $providerName results"
                        else -> "Opening $providerName results"
                    },
                    body = errorMessage?.takeIf { it.isNotBlank() }
                        ?: if (isOffline) "Check your internet connection and retry."
                        else "Target URL: $resolvedUrl",
                    primaryActionLabel = if (tabId != null) "Retry" else "Open in browser",
                    onPrimaryAction = if (tabId != null) onReload else onOpenInFullBrowser,
                    secondaryActionLabel = if (tabId != null) "Full browser" else null,
                    onSecondaryAction = if (tabId != null) onOpenInFullBrowser else null,
                    isError = !errorMessage.isNullOrBlank() && !isOffline,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .testTag(if (isOffline) "veyra_search_offline_state" else "veyra_search_error_state")
                )
            }
        }
    }
}

@Composable
internal fun SearchPaginationRow(
    currentPage: Int,
    totalPages: Int,
    hasNextPage: Boolean,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 12.dp)
            .testTag("veyra_search_pagination_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { onSelectPage((currentPage - 1).coerceAtLeast(1)) },
                enabled = currentPage > 1,
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Previous")
            }
            Text(
                text = "Page $currentPage of ${totalPages.coerceAtLeast(currentPage)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { onSelectPage(currentPage + 1) },
                enabled = hasNextPage,
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Next")
            }
        }
    }
}

@Composable
internal fun SearchStatusBlock(
    icon: ImageVector,
    title: String,
    body: String,
    primaryActionLabel: String?,
    onPrimaryAction: (() -> Unit)?,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    isError: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isError) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            0.75.dp,
            if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (primaryActionLabel != null || secondaryActionLabel != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (primaryActionLabel != null && onPrimaryAction != null) {
                        Button(
                            onClick = onPrimaryAction,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(primaryActionLabel)
                        }
                    }
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        OutlinedButton(
                            onClick = onSecondaryAction,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(secondaryActionLabel)
                        }
                    }
                }
            }
        }
    }
}
