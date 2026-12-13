package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.database.BookmarkEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraFaviconIcon
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraLogoMark
import com.example.designsystem.VeyraTabCountButton
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.ghost.GhostSessionSnapshot
import com.example.ghost.GhostShieldState
import com.example.navigation.LibrarySection
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumFeature
import com.example.search.SearchEngineType
import com.example.search.SearchUrlResolver
import com.example.settings.BrowserPreferences
import com.example.settings.HomeShortcut
import com.example.ui.browser.ChromeOverflowMenu
import com.example.ui.browser.OmniboxAutocompleteEngine
import com.example.ui.theme.VeyraChromeBlue
import com.example.ui.theme.VeyraErrorRed

/**
 * Exact Material 3 New Tab Page (NTP) strictly preserving Veyra branding:
 * - Minimal top bar: Incognito toggle, Account avatar, Rounded-Square Tab Counter, 3-Dot Overflow Menu.
 * - Centered Veyra logo + wordmark above a crisp pill search bar (#F1F3F4 light / #303134 dark)
 *   with instant sub-50ms local autocomplete suggestions & voice search.
 * - Clean 2x4 circular icon grid for Shortcuts / Most Visited sites with real favicons,
 *   long-press to edit/remove, and a circular "+" Add shortcut tile.
 * - In Incognito Mode: exact dark charcoal (#202124) NTP with Incognito emblem and clear
 *   "You've gone Incognito" explanation card.
 */
@Composable
fun HomeScreen(
    preferences: BrowserPreferences,
    isPrivate: Boolean,
    tabCount: Int,
    recentHistory: List<HistoryEntity>,
    bookmarks: List<BookmarkEntity>,
    unreadNotificationCount: Int,
    faviconStates: Map<String, FaviconState> = emptyMap(),
    isSearchSubmitting: Boolean = false,
    searchError: String? = null,
    accountTitle: String? = null,
    accountInitials: String? = null,
    onClearSearchError: () -> Unit = {},
    onSearchEngineSelected: (SearchEngineType) -> Unit = {},
    onOpenAccount: () -> Unit = {},
    onSearchSubmit: (String) -> Boolean,
    onVoiceSearchClick: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onOpenTabs: () -> Unit,
    onOpenLibrary: (LibrarySection) -> Unit,
    onOpenNotificationCenter: () -> Unit,
    onOpenWebsitePermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddCustomShortcut: (String, String) -> Unit,
    onRemoveCustomShortcut: (HomeShortcut) -> Unit,
    onEditCustomShortcut: (HomeShortcut, String, String) -> Unit = { original, title, url ->
        onRemoveCustomShortcut(original)
        onAddCustomShortcut(title, url)
    },
    onTogglePcMode: (Boolean) -> Unit = {},
    incognitoTabCount: Int = 0,
    onTogglePrivateMode: (Boolean) -> Unit = {},
    onEndIncognitoSession: () -> Unit = {},
    ghostSession: GhostSessionSnapshot = GhostSessionSnapshot(),
    ghostShield: GhostShieldState = GhostShieldState(),
    privateStorageFileCount: Int = 0,
    onOpenGhostControlCenter: () -> Unit = {},
    onExecuteGhostPanic: () -> Unit = {},
    onOpenPrivateStorage: () -> Unit = {},
    premiumEntitlement: PremiumEntitlementSnapshot = PremiumEntitlementSnapshot(),
    onOpenPremium: (PremiumFeature?) -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isMenuOpen by remember { mutableStateOf(false) }
    var isAddShortcutDialogOpen by remember { mutableStateOf(false) }
    var shortcutToEditOrRemove by remember { mutableStateOf<HomeShortcut?>(null) }
    var shortcutTitleDraft by remember { mutableStateOf("") }
    var shortcutUrlDraft by remember { mutableStateOf("") }

    fun submitQuery(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        focusManager.clearFocus()
        if (onSearchSubmit(trimmed)) {
            searchQuery = ""
        }
    }

    // Sub-50ms local Omnibox autocomplete & dropdown suggestions while typing on NTP
    val inlineAutocomplete = remember(searchQuery, bookmarks, recentHistory, isPrivate) {
        if (searchQuery.trim().length < 2) null
        else OmniboxAutocompleteEngine.computeInlineAutocomplete(
            typedInput = searchQuery,
            bookmarks = bookmarks,
            history = recentHistory,
            isPrivate = isPrivate
        )
    }

    val liveSuggestions = remember(searchQuery, bookmarks, recentHistory, isPrivate) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else {
            val seen = LinkedHashSet<String>()
            buildList {
                bookmarks.filter {
                    it.title.contains(q, ignoreCase = true) || it.url.contains(q, ignoreCase = true)
                }.take(3).forEach { b ->
                    if (seen.add(b.url)) add(b.title.ifBlank { SearchUrlResolver.extractHost(b.url) } to b.url)
                }
                if (!isPrivate) {
                    recentHistory.filter {
                        it.title.contains(q, ignoreCase = true) || it.url.contains(q, ignoreCase = true)
                    }.take(3).forEach { h ->
                        if (seen.add(h.url)) add(h.title.ifBlank { SearchUrlResolver.extractHost(h.url) } to h.url)
                    }
                }
            }.take(5)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            // Clean Minimal NTP Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Subtle Incognito toggle / indicator
                Surface(
                    onClick = { onTogglePrivateMode(!isPrivate) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (isPrivate) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.background
                    },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("home_private_mode_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = if (isPrivate) "Exit Incognito" else "Switch to Incognito",
                            tint = if (isPrivate) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                        if (isPrivate) {
                            Text(
                                text = "Incognito",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                // Right: Account Avatar | Tab Counter (:D for 100+) | 3-Dot Overflow Menu
                IconButton(
                    onClick = onOpenAccount,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("home_account_button")
                ) {
                    if (!accountInitials.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(VeyraChromeBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = accountInitials.take(2).uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                ),
                                color = androidx.compose.ui.graphics.Color.White
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = stringResource(R.string.account_desc),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                VeyraTabCountButton(
                    tabCount = tabCount,
                    onClick = onOpenTabs,
                    contentDescription = stringResource(R.string.tabs_desc),
                    testTag = "home_tabs_button"
                )

                Box {
                    VeyraIconButton(
                        icon = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.more_options_desc),
                        onClick = { isMenuOpen = true },
                        testTag = "home_menu_button"
                    )
                    ChromeOverflowMenu(
                        expanded = isMenuOpen,
                        onDismiss = { isMenuOpen = false },
                        canGoForward = false,
                        isBookmarked = false,
                        isLoading = false,
                        isDesktopMode = false,
                        isOnWebPage = false,
                        onGoForward = {},
                        onToggleBookmark = {},
                        onDownloadPage = {},
                        onOpenPageInfo = {},
                        onReloadOrStop = {},
                        onNewTab = { onNewTab(false) },
                        onNewIncognitoTab = { onNewTab(true) },
                        onOpenHistory = { onOpenLibrary(LibrarySection.HISTORY) },
                        onOpenDownloads = { onOpenLibrary(LibrarySection.DOWNLOADS) },
                        onOpenBookmarks = { onOpenLibrary(LibrarySection.BOOKMARKS) },
                        onOpenRecentTabs = { onOpenLibrary(LibrarySection.CLOSED_TABS) },
                        onShare = {},
                        onFindInPage = {},
                        onToggleDesktopSite = {},
                        onOpenSettings = onOpenSettings
                    )
                }
            }

            // Scrollable Main New Tab Page Canvas
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isWide = maxWidth >= 600.dp
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = if (isWide) 40.dp else 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 540.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isPrivate) {
                            Spacer(Modifier.height(28.dp))
                            IncognitoNewTabContent(
                                incognitoTabCount = incognitoTabCount.coerceAtLeast(1),
                                searchQuery = searchQuery,
                                isSearchSubmitting = isSearchSubmitting,
                                onQueryChange = {
                                    searchQuery = it
                                    if (searchError != null) onClearSearchError()
                                },
                                onSubmit = { submitQuery(searchQuery) },
                                onVoiceSearch = onVoiceSearchClick,
                                onExitIncognito = { onTogglePrivateMode(false) },
                                onEndIncognitoSession = onEndIncognitoSession
                            )
                        } else {
                            Spacer(Modifier.height(if (isWide) 48.dp else 44.dp))

                            // Centered Official Veyra Brand Mark & Wordmark
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.testTag("ntp_veyra_brand_header")
                            ) {
                                VeyraLogoMark(
                                    size = 60.dp,
                                    cornerRadius = 16.dp,
                                    showBorder = false
                                )
                                Text(
                                    text = "Veyra",
                                    style = MaterialTheme.typography.displaySmall.copy(
                                        fontSize = 34.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = (-0.8).sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Spacer(Modifier.height(28.dp))

                            // Exact Material 3 Pill Search Bar (#F1F3F4 light / #303134 dark)
                            ChromeNtpSearchPill(
                                query = searchQuery,
                                inlineAutocompleteSuffix = inlineAutocomplete?.completionSuffix,
                                isPrivate = false,
                                isSubmitting = isSearchSubmitting,
                                onQueryChange = {
                                    searchQuery = it
                                    if (searchError != null) onClearSearchError()
                                },
                                onSubmit = { submitQuery(searchQuery) },
                                onVoiceSearch = onVoiceSearchClick
                            )

                            if (!searchError.isNullOrBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = searchError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VeyraErrorRed,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp)
                                )
                            }

                            // Instant dropdown suggestions when typing in NTP search bar
                            if (liveSuggestions.isNotEmpty() || inlineAutocomplete != null) {
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shadowElevation = 2.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ntp_autocomplete_dropdown")
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        if (inlineAutocomplete != null) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { submitQuery(inlineAutocomplete.fullUrl) }
                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Language,
                                                    contentDescription = null,
                                                    tint = VeyraChromeBlue,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = inlineAutocomplete.displayDomain,
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = inlineAutocomplete.fullUrl,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                        liveSuggestions.forEach { (title, url) ->
                                            if (url != inlineAutocomplete?.fullUrl) {
                                                HorizontalDivider(
                                                    thickness = 0.5.dp,
                                                    color = MaterialTheme.colorScheme.outlineVariant
                                                )
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { submitQuery(url) }
                                                        .padding(horizontal = 16.dp, vertical = 11.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    val domainKey = FaviconDomainKey.normalize(url)
                                                    VeyraFaviconIcon(
                                                        siteUrl = url,
                                                        siteTitle = title,
                                                        faviconState = domainKey?.let { faviconStates[it] },
                                                        size = 24.dp,
                                                        iconPadding = 3.dp,
                                                        cornerRadius = 6.dp
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = title,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = SearchUrlResolver.extractHost(url),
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
                                }
                            }

                            Spacer(Modifier.height(28.dp))

                            // Exact 2x4 Circular Icon Grid (Up to 7 Shortcuts + Circular "+" Add Shortcut)
                            if (preferences.showShortcutsOnHome) {
                                val displayedShortcuts = preferences.customShortcuts.take(7)
                                val gridItems: List<HomeShortcut?> = buildList {
                                    addAll(displayedShortcuts)
                                    add(null) // "+" Add shortcut circular tile
                                }
                                val rows = gridItems.chunked(4)

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ntp_shortcuts_grid"),
                                    verticalArrangement = Arrangement.spacedBy(18.dp)
                                ) {
                                    rows.forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            rowItems.forEach { shortcut ->
                                                if (shortcut != null) {
                                                    NtpCircularShortcutTile(
                                                        shortcut = shortcut,
                                                        faviconState = FaviconDomainKey.normalize(shortcut.url)
                                                            ?.let { faviconStates[it] },
                                                        onClick = { onOpenUrl(shortcut.url) },
                                                        onLongPress = {
                                                            shortcutTitleDraft = shortcut.title
                                                            shortcutUrlDraft = shortcut.url
                                                            shortcutToEditOrRemove = shortcut
                                                        },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                } else {
                                                    NtpAddShortcutTile(
                                                        onClick = {
                                                            shortcutTitleDraft = ""
                                                            shortcutUrlDraft = ""
                                                            isAddShortcutDialogOpen = true
                                                        },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                            repeat(4 - rowItems.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(40.dp))
                    }
                }
            }
        }
    }

    // Add Shortcut Dialog
    if (isAddShortcutDialogOpen) {
        AlertDialog(
            onDismissRequest = { isAddShortcutDialogOpen = false },
            title = { Text("Add shortcut") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = shortcutTitleDraft,
                        onValueChange = { shortcutTitleDraft = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ntp_shortcut_name_input")
                    )
                    OutlinedTextField(
                        value = shortcutUrlDraft,
                        onValueChange = { shortcutUrlDraft = it },
                        label = { Text("URL") },
                        placeholder = { Text("https://example.com") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ntp_shortcut_url_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (shortcutUrlDraft.isNotBlank()) {
                            onAddCustomShortcut(shortcutTitleDraft, shortcutUrlDraft)
                            isAddShortcutDialogOpen = false
                        }
                    }
                ) {
                    Text("Done", color = VeyraChromeBlue)
                }
            },
            dismissButton = {
                TextButton(onClick = { isAddShortcutDialogOpen = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Long-Press Edit / Remove Shortcut Dialog
    shortcutToEditOrRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { shortcutToEditOrRemove = null },
            title = { Text("Edit shortcut") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = shortcutTitleDraft,
                        onValueChange = { shortcutTitleDraft = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = shortcutUrlDraft,
                        onValueChange = { shortcutUrlDraft = it },
                        label = { Text("URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (shortcutUrlDraft.isNotBlank()) {
                            onEditCustomShortcut(target, shortcutTitleDraft, shortcutUrlDraft)
                            shortcutToEditOrRemove = null
                        }
                    }
                ) {
                    Text("Save", color = VeyraChromeBlue)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            onRemoveCustomShortcut(target)
                            shortcutToEditOrRemove = null
                        }
                    ) {
                        Text("Remove", color = VeyraErrorRed)
                    }
                    TextButton(onClick = { shortcutToEditOrRemove = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

@Composable
private fun ChromeNtpSearchPill(
    query: String,
    inlineAutocompleteSuffix: String?,
    isPrivate: Boolean,
    isSubmitting: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onVoiceSearch: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("ntp_search_pill")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 18.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isPrivate) Icons.Default.Shield else Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = if (isPrivate) "Search or type URL" else "Search or type URL",
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (!inlineAutocompleteSuffix.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = query,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                color = androidx.compose.ui.graphics.Color.Transparent
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = inlineAutocompleteSuffix,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            ),
                            maxLines = 1
                        )
                    }
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    enabled = !isSubmitting,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(VeyraChromeBlue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyUp &&
                                (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                            ) {
                                onSubmit()
                                true
                            } else {
                                false
                            }
                        }
                        .testTag("home_search_input")
                )
            }

            if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(20.dp),
                    strokeWidth = 2.2.dp,
                    color = VeyraChromeBlue
                )
            } else if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("home_search_clear")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.search_clear_desc),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = onSubmit,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("home_search_submit")
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.search_submit_desc),
                        tint = VeyraChromeBlue,
                        modifier = Modifier.size(21.dp)
                    )
                }
            } else {
                IconButton(
                    onClick = onVoiceSearch,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("home_voice_search")
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = stringResource(R.string.voice_search_desc),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NtpCircularShortcutTile(
    shortcut: HomeShortcut,
    faviconState: FaviconState?,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val domainKey = remember(shortcut.url) {
        FaviconDomainKey.normalize(shortcut.url) ?: shortcut.title.lowercase()
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClickLabel = "Open ${shortcut.title}",
                onLongClickLabel = "Edit or remove ${shortcut.title}",
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            )
            .padding(vertical = 6.dp, horizontal = 4.dp)
            .testTag("home_shortcut_$domainKey"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            VeyraFaviconIcon(
                siteUrl = shortcut.url,
                siteTitle = shortcut.title,
                faviconState = faviconState,
                fallbackIconUrl = shortcut.faviconUrl ?: SearchUrlResolver.buildFaviconUrl(shortcut.url),
                size = 30.dp,
                iconPadding = 3.dp,
                cornerRadius = 15.dp,
                modifier = Modifier.testTag("home_shortcut_favicon_$domainKey")
            )
        }
        Text(
            text = shortcut.title,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun NtpAddShortcutTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp)
            .testTag("home_add_shortcut_tile"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Add shortcut",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = "Add shortcut",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun IncognitoNewTabContent(
    incognitoTabCount: Int,
    searchQuery: String,
    isSearchSubmitting: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onVoiceSearch: () -> Unit,
    onExitIncognito: () -> Unit,
    onEndIncognitoSession: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Dark charcoal Incognito emblem
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = "Incognito mode",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(36.dp)
            )
        }

        Text(
            text = "You've gone Incognito",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Normal,
                fontSize = 23.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        ChromeNtpSearchPill(
            query = searchQuery,
            inlineAutocompleteSuffix = null,
            isPrivate = true,
            isSubmitting = isSearchSubmitting,
            onQueryChange = onQueryChange,
            onSubmit = onSubmit,
            onVoiceSearch = onVoiceSearch
        )

        // Exact Incognito explanation card (Veyra won't save vs Might still be visible)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_incognito_privacy_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Others who use this device won't see your activity, so you can browse more privately in Veyra.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Veyra won't save:",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "• Your browsing history\n• Cookies and site data\n• Information entered in forms",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Your activity might still be visible to:",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "• Websites you visit\n• Your employer or school\n• Your internet service provider",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onExitIncognito,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("home_exit_incognito_button")
                    ) {
                        Text(
                            text = "Standard Mode",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = onEndIncognitoSession,
                        border = BorderStroke(1.dp, VeyraErrorRed.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("home_close_incognito_tabs_button")
                    ) {
                        Text(
                            text = "Close Incognito ($incognitoTabCount)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
