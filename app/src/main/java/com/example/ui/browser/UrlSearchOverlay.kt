package com.example.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.database.BookmarkEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraFaviconIcon
import com.example.designsystem.VeyraIconButton
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.search.SearchUrlResolver
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay

/**
 * Copies [url] to the system clipboard and displays a native Android Toast confirmation.
 */
internal fun copyUrlWithToast(context: Context, url: String) {
    val cleanUrl = url.trim()
    if (cleanUrl.isEmpty()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("URL", cleanUrl))
    Toast.makeText(
        context,
        context.getString(R.string.url_copied_toast),
        Toast.LENGTH_SHORT
    ).show()
}

/**
 * Opens the native Android Intent.ACTION_SEND share sheet for [url].
 */
internal fun shareUrlViaAndroidSheet(context: Context, url: String, title: String) {
    val cleanUrl = url.trim()
    if (cleanUrl.isEmpty()) return
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { cleanUrl })
        putExtra(Intent.EXTRA_TEXT, cleanUrl)
    }
    runCatching {
        context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.url_menu_share)))
    }
}

/**
 * Reads an HTTP/HTTPS link currently held in the Android clipboard, if any.
 */
private fun readClipboardHttpUrl(context: Context): String? {
    return runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        text?.takeIf {
            (it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)) &&
                !it.any { ch -> ch.isWhitespace() }
        }
    }.getOrNull()
}

/**
 * Chrome-style bottom sheet triggered by long-pressing (holding) the top URL bar.
 * Provides Copy (clipboard + Toast) and Share (Android Intent.ACTION_SEND) actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UrlLongPressBottomSheet(
    url: String,
    title: String,
    faviconState: FaviconState?,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Page identity header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                VeyraFaviconIcon(
                    siteUrl = url,
                    siteTitle = title,
                    faviconState = faviconState,
                    size = 40.dp,
                    iconPadding = 6.dp,
                    cornerRadius = 11.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { SearchUrlResolver.extractHost(url) },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.5.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Action 1: Copy URL to Clipboard + Toast
            UrlActionSheetRow(
                icon = Icons.Default.ContentCopy,
                title = stringResource(R.string.url_menu_copy),
                subtitle = stringResource(R.string.url_menu_copy_desc),
                testTag = "url_long_press_copy",
                onClick = onCopy
            )

            // Action 2: Share URL via Android ACTION_SEND
            UrlActionSheetRow(
                icon = Icons.Default.Share,
                title = stringResource(R.string.url_menu_share),
                subtitle = stringResource(R.string.url_menu_share_desc),
                testTag = "url_long_press_share",
                onClick = onShare
            )

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun UrlActionSheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private data class QuickSiteSuggestion(
    val title: String,
    val url: String,
    val isBookmark: Boolean,
    val fallbackIconUrl: String?
)

internal data class OmniboxInlineAutocomplete(
    val typedPrefix: String,
    val completionSuffix: String,
    val fullUrl: String,
    val displayDomain: String
)

internal object OmniboxAutocompleteEngine {
    private val popularHosts = listOf(
        "wikipedia.org",
        "github.com",
        "youtube.com",
        "developer.mozilla.org",
        "duckduckgo.com",
        "reddit.com",
        "news.ycombinator.com",
        "stackoverflow.com",
        "google.com"
    )

    /**
     * Computes a sub-millisecond inline domain/URL autocomplete suggestion from local
     * Bookmarks, History (omitted in Incognito), and well-known hosts.
     */
    fun computeInlineAutocomplete(
        typedInput: String,
        bookmarks: List<BookmarkEntity>,
        history: List<HistoryEntity>,
        isPrivate: Boolean
    ): OmniboxInlineAutocomplete? {
        val raw = typedInput.trim()
        if (raw.length < 2 || raw.any { it.isWhitespace() }) return null
        val lowered = raw.lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
        if (lowered.length < 2) return null

        val candidateUrls = buildList {
            bookmarks.forEach { add(it.url) }
            if (!isPrivate) {
                history.forEach { add(it.url) }
            }
            popularHosts.forEach { add("https://$it") }
        }

        for (candidate in candidateUrls) {
            val host = SearchUrlResolver.extractHost(candidate)
                .lowercase()
                .removePrefix("www.")
            if (host.startsWith(lowered) && host.length > lowered.length) {
                val suffix = host.substring(lowered.length)
                return OmniboxInlineAutocomplete(
                    typedPrefix = raw,
                    completionSuffix = suffix,
                    fullUrl = candidate,
                    displayDomain = host
                )
            }
        }
        return null
    }
}

private val defaultQuickSuggestions = listOf(
    "Google" to "https://www.google.com",
    "YouTube" to "https://www.youtube.com",
    "Wikipedia" to "https://www.wikipedia.org",
    "GitHub" to "https://github.com",
    "Reddit" to "https://www.reddit.com"
)

/**
 * Full-screen Google Chrome-style Search Page / Edit Mode opened when the user single-clicks
 * the top address bar:
 * - Auto-focuses input, pre-fills current URL, selects all text (selectAll equivalent),
 *   and opens the soft keyboard immediately.
 * - Shows Chrome-style current page card (Copy / Share / Edit), clipboard link shortcut,
 *   recent searches, matching bookmarks & history with real favicons, and quick suggestions.
 */
@Composable
fun ChromeStyleUrlSearchOverlay(
    currentUrl: String,
    currentTitle: String,
    isPrivate: Boolean,
    searchEngineName: String,
    recentSearches: List<String>,
    history: List<HistoryEntity>,
    bookmarks: List<BookmarkEntity>,
    faviconStates: Map<String, FaviconState>,
    liveSearchSuggestions: List<String> = emptyList(),
    onLiveSearchQueryChanged: (String) -> Unit = {},
    onSubmitQueryOrUrl: (String) -> Unit,
    onVoiceSearchClick: () -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    // Pre-fill current URL and auto-select all text (Compose equivalent of EditText.selectAll())
    var textFieldValue by remember(currentUrl) {
        mutableStateOf(
            TextFieldValue(
                text = currentUrl,
                selection = TextRange(0, currentUrl.length)
            )
        )
    }

    val clipboardUrl = remember(currentUrl) {
        readClipboardHttpUrl(context)?.takeIf { !it.equals(currentUrl, ignoreCase = true) }
    }

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { focusRequester.requestFocus() }
        textFieldValue = textFieldValue.copy(
            selection = TextRange(0, textFieldValue.text.length)
        )
        keyboardController?.show()
    }

    fun closeOverlay() {
        keyboardController?.hide()
        onDismiss()
    }

    fun submitInput(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        keyboardController?.hide()
        onDismiss()
        onSubmitQueryOrUrl(trimmed)
    }

    BackHandler {
        closeOverlay()
    }

    val rawInput = textFieldValue.text
    val trimmedInput = rawInput.trim()
    val isUnmodifiedCurrentUrl = currentUrl.isNotBlank() && trimmedInput.equals(currentUrl.trim(), ignoreCase = true)
    val filterQuery = if (isUnmodifiedCurrentUrl) "" else trimmedInput

    LaunchedEffect(filterQuery) {
        if (filterQuery.length < 2 || SearchUrlResolver.isLikelyUrl(filterQuery)) {
            onLiveSearchQueryChanged("")
        } else {
            delay(200)
            onLiveSearchQueryChanged(filterQuery)
        }
    }

    val inlineAutocomplete = remember(filterQuery, bookmarks, history, isPrivate) {
        if (filterQuery.isBlank()) {
            null
        } else {
            OmniboxAutocompleteEngine.computeInlineAutocomplete(
                typedInput = filterQuery,
                bookmarks = bookmarks,
                history = history,
                isPrivate = isPrivate
            )
        }
    }

    val filteredRecentSearches = remember(recentSearches, filterQuery, isPrivate) {
        if (isPrivate) {
            emptyList()
        } else if (filterQuery.isBlank()) {
            recentSearches.take(6)
        } else {
            recentSearches.filter { it.contains(filterQuery, ignoreCase = true) }.take(5)
        }
    }

    val matchingSites = remember(bookmarks, history, filterQuery, isPrivate) {
        val seen = LinkedHashSet<String>()
        val results = mutableListOf<QuickSiteSuggestion>()

        bookmarks.forEach { b ->
            val matches = filterQuery.isBlank() ||
                b.title.contains(filterQuery, ignoreCase = true) ||
                b.url.contains(filterQuery, ignoreCase = true)
            if (matches && seen.add(b.url)) {
                results += QuickSiteSuggestion(
                    title = b.title.ifBlank { SearchUrlResolver.extractHost(b.url) },
                    url = b.url,
                    isBookmark = true,
                    fallbackIconUrl = b.faviconUrl
                )
            }
        }

        if (!isPrivate) {
            history.forEach { h ->
                val matches = filterQuery.isBlank() ||
                    h.title.contains(filterQuery, ignoreCase = true) ||
                    h.url.contains(filterQuery, ignoreCase = true)
                if (matches && seen.add(h.url)) {
                    results += QuickSiteSuggestion(
                        title = h.title.ifBlank { SearchUrlResolver.extractHost(h.url) },
                        url = h.url,
                        isBookmark = false,
                        fallbackIconUrl = h.faviconUrl
                    )
                }
            }
        }

        results.take(6)
    }

    val quickQuerySuggestions = remember(filterQuery, matchingSites, liveSearchSuggestions) {
        if (filterQuery.isNotBlank()) {
            val cleanedLive = liveSearchSuggestions
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals(filterQuery, ignoreCase = true) }
                .distinctBy { it.lowercase() }
            if (cleanedLive.isNotEmpty()) {
                cleanedLive.take(6)
            } else {
                buildList {
                    if (!SearchUrlResolver.isLikelyUrl(filterQuery)) {
                        val singleWord = !filterQuery.any { it.isWhitespace() } &&
                            !filterQuery.contains('.') &&
                            filterQuery.length in 2..30 &&
                            filterQuery.all { it.isLetterOrDigit() || it == '-' }
                        if (singleWord) {
                            add("${filterQuery.lowercase()}.com")
                        }
                        add("$filterQuery meaning")
                        add("$filterQuery news")
                        add("$filterQuery wikipedia")
                    }
                }
            }
        } else {
            emptyList()
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .testTag("url_search_full_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            // Top Chrome-style Search / URL Edit Header
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        VeyraIconButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_desc),
                            onClick = ::closeOverlay,
                            testTag = "url_search_back_button"
                        )

                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 46.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isPrivate) Icons.Default.Shield else Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (textFieldValue.text.isEmpty()) {
                                        Text(
                                            text = if (isPrivate) {
                                                stringResource(R.string.incognito_search_placeholder)
                                            } else {
                                                stringResource(R.string.search_placeholder)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    } else if (inlineAutocomplete != null &&
                                        textFieldValue.selection.collapsed &&
                                        textFieldValue.selection.end == textFieldValue.text.length
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = textFieldValue.text,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    color = androidx.compose.ui.graphics.Color.Transparent,
                                                    fontFamily = if (SearchUrlResolver.isLikelyUrl(textFieldValue.text) ||
                                                        textFieldValue.text.startsWith("http", ignoreCase = true)
                                                    ) {
                                                        JetBrainsMonoFamily
                                                    } else {
                                                        MaterialTheme.typography.bodyMedium.fontFamily
                                                    },
                                                    fontSize = 14.sp
                                                ),
                                                maxLines = 1
                                            )
                                            Text(
                                                text = inlineAutocomplete.completionSuffix,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                                    fontSize = 14.sp
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Clip,
                                                modifier = Modifier.testTag("url_search_inline_autocomplete")
                                            )
                                        }
                                    }
                                    BasicTextField(
                                        value = textFieldValue,
                                        onValueChange = { textFieldValue = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontFamily = if (SearchUrlResolver.isLikelyUrl(textFieldValue.text) ||
                                                textFieldValue.text.startsWith("http", ignoreCase = true)
                                            ) {
                                                JetBrainsMonoFamily
                                            } else {
                                                MaterialTheme.typography.bodyMedium.fontFamily
                                            },
                                            fontSize = 14.sp
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                        keyboardActions = KeyboardActions(
                                            onGo = { submitInput(textFieldValue.text) }
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester)
                                            .onPreviewKeyEvent { event ->
                                                if (event.type == KeyEventType.KeyUp &&
                                                    (event.key == Key.Enter || event.key == Key.NumPadEnter)
                                                ) {
                                                    submitInput(textFieldValue.text)
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            .testTag("url_search_edit_field")
                                    )
                                }

                                if (textFieldValue.text.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            textFieldValue = TextFieldValue("")
                                            runCatching { focusRequester.requestFocus() }
                                            keyboardController?.show()
                                        },
                                        modifier = Modifier
                                            .size(44.dp)
                                            .testTag("url_search_clear_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = stringResource(R.string.search_clear_desc),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else {
                                    IconButton(
                                        onClick = {
                                            closeOverlay()
                                            onVoiceSearchClick()
                                        },
                                        modifier = Modifier
                                            .size(44.dp)
                                            .testTag("url_search_voice_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Mic,
                                            contentDescription = stringResource(R.string.voice_search_desc),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            // Scrollable Recent Searches & Quick Suggestions List
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isPrivate) {
                    item(key = "incognito_search_banner") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("url_search_incognito_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Private (Incognito) Search — queries and visited pages are never saved.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Chrome-style Current Page Card (Copy, Share, Edit URL inline)
                if (isUnmodifiedCurrentUrl && currentUrl.isNotBlank()) {
                    item(key = "current_page_card") {
                        val currentDomainKey = FaviconDomainKey.normalize(currentUrl)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                VeyraFaviconIcon(
                                    siteUrl = currentUrl,
                                    siteTitle = currentTitle,
                                    faviconState = currentDomainKey?.let { faviconStates[it] },
                                    size = 36.dp,
                                    iconPadding = 5.dp,
                                    cornerRadius = 10.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = currentTitle.ifBlank { SearchUrlResolver.extractHost(currentUrl) },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = currentUrl,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { shareUrlViaAndroidSheet(context, currentUrl, currentTitle) },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("url_search_current_share")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = stringResource(R.string.url_menu_share),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { copyUrlWithToast(context, currentUrl) },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("url_search_current_copy")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = stringResource(R.string.url_menu_copy),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        textFieldValue = TextFieldValue(
                                            text = currentUrl,
                                            selection = TextRange(currentUrl.length)
                                        )
                                        runCatching { focusRequester.requestFocus() }
                                        keyboardController?.show()
                                    },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("url_search_current_edit")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = stringResource(R.string.url_search_edit_url_desc),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Copied link shortcut (Chrome "Link you copied")
                if (!clipboardUrl.isNullOrBlank() && filterQuery.isBlank()) {
                    item(key = "clipboard_link") {
                        Surface(
                            onClick = { submitInput(clipboardUrl) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("url_search_clipboard_link")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentPaste,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.url_search_copied_link),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = clipboardUrl,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Primary live action row when user types a search term or URL
                if (filterQuery.isNotBlank()) {
                    item(key = "primary_submit_suggestion") {
                        val looksLikeUrl = SearchUrlResolver.isLikelyUrl(filterQuery) ||
                            filterQuery.startsWith("http://", ignoreCase = true) ||
                            filterQuery.startsWith("https://", ignoreCase = true)
                        SuggestionActionRow(
                            icon = if (looksLikeUrl) Icons.Default.Language else Icons.Default.Search,
                            title = filterQuery,
                            subtitle = if (looksLikeUrl) {
                                "Go to website"
                            } else {
                                "Search with $searchEngineName"
                            },
                            onClick = { submitInput(filterQuery) },
                            trailingActionIcon = null,
                            onTrailingAction = null,
                            testTag = "url_search_primary_action"
                        )
                    }
                }

                // Recent Searches Section
                if (filteredRecentSearches.isNotEmpty()) {
                    item(key = "recent_searches_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.url_search_recent_header),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (filterQuery.isBlank()) {
                                TextButton(
                                    onClick = onClearRecentSearches,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.url_search_clear_recent),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    items(
                        items = filteredRecentSearches,
                        key = { "recent_$it" }
                    ) { query ->
                        RecentSearchRow(
                            query = query,
                            onClick = { submitInput(query) },
                            onFillQuery = {
                                textFieldValue = TextFieldValue(
                                    text = query,
                                    selection = TextRange(query.length)
                                )
                                runCatching { focusRequester.requestFocus() }
                                keyboardController?.show()
                            },
                            onRemove = { onRemoveRecentSearch(query) }
                        )
                    }
                }

                // Quick Suggestions Header
                val showQuickSuggestionsHeader =
                    quickQuerySuggestions.isNotEmpty() || matchingSites.isNotEmpty() || filterQuery.isBlank()
                if (showQuickSuggestionsHeader) {
                    item(key = "quick_suggestions_header") {
                        Text(
                            text = stringResource(R.string.url_search_suggestions_header),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }
                }

                // Live typed query suggestions
                items(
                    items = quickQuerySuggestions,
                    key = { "quick_$it" }
                ) { suggestion ->
                    val isDomain = SearchUrlResolver.isLikelyUrl(suggestion)
                    SuggestionActionRow(
                        icon = if (isDomain) Icons.Default.Language else Icons.Default.Search,
                        title = suggestion,
                        subtitle = if (isDomain) "Open https://$suggestion" else "$searchEngineName suggestion",
                        onClick = { submitInput(suggestion) },
                        trailingActionIcon = Icons.Rounded.NorthWest,
                        onTrailingAction = {
                            textFieldValue = TextFieldValue(
                                text = suggestion,
                                selection = TextRange(suggestion.length)
                            )
                            runCatching { focusRequester.requestFocus() }
                        }
                    )
                }

                // Matching Bookmarks & Visited Sites with real cached Favicons
                items(
                    items = matchingSites,
                    key = { "site_${it.url}" }
                ) { site ->
                    val domainKey = FaviconDomainKey.normalize(site.url)
                    SiteSuggestionRow(
                        site = site,
                        faviconState = domainKey?.let { faviconStates[it] },
                        onClick = { submitInput(site.url) },
                        onFillUrl = {
                            textFieldValue = TextFieldValue(
                                text = site.url,
                                selection = TextRange(site.url.length)
                            )
                            runCatching { focusRequester.requestFocus() }
                        }
                    )
                }

                // Default quick-access destinations when user has sparse history on fresh install
                if (filterQuery.isBlank() && matchingSites.size < 3) {
                    val existingUrls = matchingSites.map { it.url }.toSet()
                    val fallbackSites = defaultQuickSuggestions.filterNot { (_, url) -> url in existingUrls }
                    items(
                        items = fallbackSites,
                        key = { "default_${it.second}" }
                    ) { (name, url) ->
                        val domainKey = FaviconDomainKey.normalize(url)
                        SiteSuggestionRow(
                            site = QuickSiteSuggestion(
                                title = name,
                                url = url,
                                isBookmark = false,
                                fallbackIconUrl = SearchUrlResolver.buildFaviconUrl(url)
                            ),
                            faviconState = domainKey?.let { faviconStates[it] },
                            onClick = { submitInput(url) },
                            onFillUrl = {
                                textFieldValue = TextFieldValue(
                                    text = url,
                                    selection = TextRange(url.length)
                                )
                                runCatching { focusRequester.requestFocus() }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSearchRow(
    query: String,
    onClick: () -> Unit,
    onFillQuery: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 50.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = query,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remove recent search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(
                onClick = onFillQuery,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NorthWest,
                    contentDescription = stringResource(R.string.url_search_fill_query_desc),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SuggestionActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailingActionIcon: ImageVector?,
    onTrailingAction: (() -> Unit)?,
    testTag: String? = null
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (trailingActionIcon != null && onTrailingAction != null) {
                IconButton(
                    onClick = onTrailingAction,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = trailingActionIcon,
                        contentDescription = stringResource(R.string.url_search_fill_query_desc),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SiteSuggestionRow(
    site: QuickSiteSuggestion,
    faviconState: FaviconState?,
    onClick: () -> Unit,
    onFillUrl: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 54.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            VeyraFaviconIcon(
                siteUrl = site.url,
                siteTitle = site.title,
                faviconState = faviconState,
                fallbackIconUrl = site.fallbackIconUrl,
                size = 36.dp,
                iconPadding = 5.dp,
                cornerRadius = 10.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = site.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (site.isBookmark) {
                        Icon(
                            imageVector = Icons.Default.Bookmark,
                            contentDescription = "Bookmarked site",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                Text(
                    text = site.url,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onFillUrl,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NorthWest,
                    contentDescription = stringResource(R.string.url_search_fill_query_desc),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
