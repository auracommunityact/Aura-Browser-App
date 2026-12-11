package com.example.ui.browser

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.GeckoViewAuthConfigurator
import com.example.database.BookmarkEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraAddressBar
import com.example.designsystem.VeyraErrorState
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraLoadingIndicator
import com.example.designsystem.VeyraTabCountButton
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.text.font.FontWeight
import com.example.ghost.GhostSessionSnapshot
import com.example.ghost.GhostShieldState
import com.example.navigation.LibrarySection
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumFeature
import com.example.tabs.BrowserTab
import com.example.ui.premium.PremiumCrownBadge
import com.example.ui.premium.VeyraPremiumEntryCard
import com.example.ui.theme.VeyraErrorRed
import org.mozilla.geckoview.GeckoView

/**
 * Minimal top-toolbar browser interface powered by Mozilla GeckoView.
 *
 * Design contract:
 * - All browser controls (Home, Address/Search bar, Tabs switcher, 3-dot Overflow menu)
 *   live cleanly in the single top toolbar.
 * - No bottom browser navigation toolbar and no Back/Forward arrow buttons.
 * - Android system Back navigation remains fully supported via [BackHandler].
 * - Full remaining viewport is dedicated to the GeckoView web content surface while
 *   preserving Android system navigation bar functionality via [navigationBarsPadding].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    tab: BrowserTab,
    tabCount: Int,
    isBookmarked: Boolean,
    isFindInPageVisible: Boolean,
    unreadNotificationCount: Int,
    accountTitle: String? = null,
    onOpenAccount: () -> Unit = {},
    onAttachGeckoView: (String, GeckoView) -> Unit,
    onDetachGeckoView: (GeckoView) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onGoBack: () -> Boolean,
    onGoHome: () -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onOpenTabs: () -> Unit,
    onNewTab: (Boolean) -> Unit,
    onOpenLibrary: (LibrarySection) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSiteSettings: () -> Unit,
    onOpenNotificationCenter: () -> Unit,
    onToggleFindInPage: (Boolean) -> Unit,
    onUpdateFindQuery: (String) -> Unit,
    onFindNext: (Boolean) -> Unit,
    onResolveSslError: (Boolean) -> Unit,
    onOpenInCustomTab: () -> Unit,
    onOpenShortcutSheet: () -> Unit = {},
    adBlockerMenuSummary: String? = null,
    onOpenPrivateDnsAdBlocker: () -> Unit = {},
    searchEngineName: String = "Google",
    recentSearches: List<String> = emptyList(),
    history: List<HistoryEntity> = emptyList(),
    bookmarks: List<BookmarkEntity> = emptyList(),
    faviconStates: Map<String, FaviconState> = emptyMap(),
    onVoiceSearchClick: () -> Unit = {},
    onRemoveRecentSearch: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    isPcModeEnabled: Boolean = false,
    onTogglePcMode: (Boolean) -> Unit = {},
    incognitoTabCount: Int = 0,
    onTogglePrivateMode: (Boolean) -> Unit = {},
    onEndIncognitoSession: () -> Unit = {},
    ghostSession: GhostSessionSnapshot = GhostSessionSnapshot(),
    ghostShield: GhostShieldState = GhostShieldState(),
    onOpenGhostControlCenter: () -> Unit = {},
    onExecuteGhostPanic: () -> Unit = {},
    onSavePageToPrivateStorage: () -> Unit = {},
    onSaveBookmarkToPrivateStorage: () -> Unit = {},
    onOpenPrivateStorage: () -> Unit = {},
    onLockGhostNow: () -> Unit = {},
    premiumEntitlement: PremiumEntitlementSnapshot = PremiumEntitlementSnapshot(),
    onOpenPremium: (PremiumFeature?) -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var isSearchOverlayOpen by remember { mutableStateOf(false) }
    var isUrlLongPressSheetOpen by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var isMenuOpen by remember { mutableStateOf(false) }

    BackHandler {
        when {
            isUrlLongPressSheetOpen -> isUrlLongPressSheetOpen = false
            isSearchOverlayOpen -> {
                focusManager.clearFocus()
                isSearchOverlayOpen = false
            }
            isFindInPageVisible -> onToggleFindInPage(false)
            else -> onGoBack()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .imePadding()
        ) {
            // Unified Minimal Top Browser Toolbar: Home | Address/Search Bar | Tabs | Overflow Menu
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("browser_top_toolbar")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        VeyraIconButton(
                            icon = Icons.Default.Home,
                            contentDescription = stringResource(R.string.home_desc),
                            onClick = onGoHome,
                            testTag = "browser_home_button"
                        )
                        VeyraAddressBar(
                            url = tab.url,
                            title = tab.title,
                            isSecure = tab.isSecure,
                            isLoading = tab.isLoading,
                            isPrivate = tab.isIncognito,
                            onAddressClick = {
                                isUrlLongPressSheetOpen = false
                                isSearchOverlayOpen = true
                            },
                            onAddressLongPress = {
                                if (tab.url.isNotBlank()) {
                                    isUrlLongPressSheetOpen = true
                                }
                            },
                            onSiteInfoClick = onOpenSiteSettings,
                            onReloadOrStop = onReloadOrStop,
                            modifier = Modifier.weight(1f)
                        )
                        VeyraTabCountButton(
                            tabCount = tabCount,
                            onClick = onOpenTabs,
                            contentDescription = stringResource(R.string.tabs_desc),
                            testTag = "browser_tabs_button"
                        )
                    VeyraIconButton(
                        icon = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.more_options_desc),
                        onClick = { isMenuOpen = true },
                        testTag = "browser_menu_button"
                    )
                }
                VeyraLoadingIndicator(progress = tab.progress, visible = tab.isLoading)
                HorizontalDivider(
                    color = if (tab.isIncognito) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                )
                if (tab.isIncognito) {
                    val activeIdentityLabel = ghostSession.identities
                        .firstOrNull { it.id == tab.ghostIdentityId }
                        ?.displayName
                        ?: "Ghost"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("browser_ghost_hud_strip"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = onOpenGhostControlCenter,
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            modifier = Modifier.testTag("browser_ghost_hud_control")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "Open Ghost Control Center",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "$activeIdentityLabel • ${ghostShield.sessionTrackersBlocked} blocked",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = onSavePageToPrivateStorage,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("browser_ghost_save_private_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SaveAlt,
                                contentDescription = "Save page to VEYRA Private Storage",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onLockGhostNow,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("browser_ghost_lock_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Lock Ghost Mode",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Surface(
                            onClick = {
                                onExecuteGhostPanic()
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = VeyraErrorRed.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, VeyraErrorRed.copy(alpha = 0.65f)),
                            modifier = Modifier.testTag("browser_ghost_panic_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = "Ghost Panic",
                                    tint = VeyraErrorRed,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Panic",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = VeyraErrorRed
                                )
                            }
                        }
                    }
                }
            }
        }

        // Find in page bar
        AnimatedVisibility(visible = isFindInPageVisible) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BasicTextField(
                        value = findQuery,
                        onValueChange = {
                            findQuery = it
                            onUpdateFindQuery(it)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        decorationBox = { inner ->
                            if (findQuery.isEmpty()) {
                                Text(
                                    text = "Find in page…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            inner()
                        }
                    )
                    IconButton(onClick = { onFindNext(false) }) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match")
                    }
                    IconButton(onClick = { onFindNext(true) }) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match")
                    }
                    IconButton(onClick = {
                        findQuery = ""
                        onToggleFindInPage(false)
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Close find in page")
                    }
                }
            }
        }

        // Full-Height Mozilla GeckoView Web Rendering Surface (no bottom browser toolbar)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("veyra_geckoview_surface"),
                factory = { ctx ->
                    GeckoView(ctx).also { gv ->
                        GeckoViewAuthConfigurator.configureForAuthAndAutofill(
                            geckoView = gv,
                            hostContext = ctx,
                            isIncognito = tab.isIncognito
                        )
                        gv.tag = tab.id
                        onAttachGeckoView(tab.id, gv)
                    }
                },
                update = { gv ->
                    GeckoViewAuthConfigurator.configureForAuthAndAutofill(
                        geckoView = gv,
                        hostContext = context,
                        isIncognito = tab.isIncognito
                    )
                    if (gv.tag != tab.id || gv.session == null) {
                        gv.tag = tab.id
                        onAttachGeckoView(tab.id, gv)
                    }
                },
                onRelease = { gv ->
                    gv.tag = null
                    GeckoViewAuthConfigurator.clearActivityContextDelegate(gv)
                    onDetachGeckoView(gv)
                }
            )

            // Recoverable page load error state overlay
            tab.errorState?.let { errorState ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f)),
                    contentAlignment = Alignment.Center
                ) {
                    VeyraErrorState(
                        title = "Page Could Not Be Loaded",
                        message = "${errorState.description}\n${errorState.failingUrl}",
                        retryLabel = "Reload Page",
                        onRetry = onReloadOrStop
                    )
                }
            }
        }
        }

        // Full-Screen Chrome-Style Search Page / URL Edit Mode Overlay
        AnimatedVisibility(
            visible = isSearchOverlayOpen,
            enter = fadeIn(animationSpec = tween(150)),
            exit = fadeOut(animationSpec = tween(120))
        ) {
            ChromeStyleUrlSearchOverlay(
                currentUrl = tab.url,
                currentTitle = tab.title,
                isPrivate = tab.isIncognito,
                searchEngineName = searchEngineName,
                recentSearches = recentSearches,
                history = history,
                bookmarks = bookmarks,
                faviconStates = faviconStates,
                onSubmitQueryOrUrl = { query -> onSubmitUrl(query) },
                onVoiceSearchClick = onVoiceSearchClick,
                onRemoveRecentSearch = onRemoveRecentSearch,
                onClearRecentSearches = onClearRecentSearches,
                onDismiss = { isSearchOverlayOpen = false }
            )
        }
    }

    // Long-Press (Hold) URL Bar Bottom Sheet: Copy (Clipboard + Toast) & Share (ACTION_SEND)
    if (isUrlLongPressSheetOpen && tab.url.isNotBlank()) {
        val currentDomainKey = FaviconDomainKey.normalize(tab.url)
        UrlLongPressBottomSheet(
            url = tab.url,
            title = tab.title,
            faviconState = currentDomainKey?.let { faviconStates[it] },
            onDismiss = { isUrlLongPressSheetOpen = false },
            onCopy = {
                isUrlLongPressSheetOpen = false
                copyUrlWithToast(context, tab.url)
            },
            onShare = {
                isUrlLongPressSheetOpen = false
                shareUrlViaAndroidSheet(context, tab.url, tab.title)
            }
        )
    }

    // SSL Warning Dialog
    if (tab.pendingSslError != null) {
        AlertDialog(
            onDismissRequest = { onResolveSslError(false) },
            title = { Text(stringResource(R.string.ssl_warning_title)) },
            text = { Text(stringResource(R.string.ssl_warning_message)) },
            confirmButton = {
                TextButton(onClick = { onResolveSslError(false) }) {
                    Text(stringResource(R.string.go_back_safety))
                }
            },
            dismissButton = {
                TextButton(onClick = { onResolveSslError(true) }) {
                    Text(
                        text = stringResource(R.string.proceed_anyway),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        )
    }

    // Browser Overflow Actions Menu Sheet
    if (isMenuOpen) {
        ModalBottomSheet(
            onDismissRequest = { isMenuOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = tab.title.ifBlank { "Page Options" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tab.url,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                // Quick icon bar: Bookmark, Share, Find, Custom Tab
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickSheetAction(
                        icon = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        label = if (isBookmarked) "Saved" else "Bookmark",
                        onClick = {
                            onToggleBookmark()
                            isMenuOpen = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickSheetAction(
                        icon = Icons.Default.Share,
                        label = "Share",
                        onClick = {
                            isMenuOpen = false
                            if (tab.url.isNotBlank()) {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, tab.title)
                                    putExtra(Intent.EXTRA_TEXT, tab.url)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share via VEYRA"))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickSheetAction(
                        icon = Icons.Default.FindInPage,
                        label = "Find",
                        onClick = {
                            isMenuOpen = false
                            onToggleFindInPage(true)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickSheetAction(
                        icon = Icons.Default.OpenInBrowser,
                        label = "Custom Tab",
                        onClick = {
                            isMenuOpen = false
                            onOpenInCustomTab()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(6.dp))

                VeyraPremiumEntryCard(
                    entitlement = premiumEntitlement,
                    onClick = {
                        isMenuOpen = false
                        onOpenPremium(null)
                    },
                    modifier = Modifier.padding(vertical = 4.dp),
                    testTagName = "browser_menu_premium_entry_card"
                )

                // PC Mode (Ubuntu / Xfce Desktop Environment) featured toggle card
                if (com.example.FeatureFlags.isPcModeEnabled) {
                    Surface(
                        onClick = {
                            isMenuOpen = false
                            onTogglePcMode(!isPcModeEnabled)
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .testTag("browser_menu_pc_mode_row")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Computer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.pc_mode_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Ubuntu / Xfce desktop UI & virtual mouse",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = isPcModeEnabled,
                                onCheckedChange = null
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Desktop site toggle row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onToggleDesktopMode()
                            isMenuOpen = false
                        }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DesktopWindows,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.desktop_site),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = tab.isDesktopMode,
                        onCheckedChange = {
                            onToggleDesktopMode()
                            isMenuOpen = false
                        }
                    )
                }

                // Private (Incognito) Mode toggle card (Private mode = Incognito mode)
                Surface(
                    onClick = {
                        isMenuOpen = false
                        onTogglePrivateMode(!tab.isIncognito)
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = if (tab.isIncognito) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    border = BorderStroke(
                        1.dp,
                        if (tab.isIncognito) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .testTag("browser_menu_private_mode_toggle")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.private_incognito_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.private_incognito_toggle_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = tab.isIncognito,
                            onCheckedChange = { checked ->
                                isMenuOpen = false
                                onTogglePrivateMode(checked)
                            }
                        )
                    }
                }

                BrowserMenuRow(Icons.Default.Home, "Home") {
                    isMenuOpen = false
                    onGoHome()
                }
                BrowserMenuRow(Icons.Default.Add, "New Tab") {
                    isMenuOpen = false
                    onNewTab(false)
                }
                BrowserMenuRow(Icons.Default.Shield, stringResource(R.string.new_incognito_tab)) {
                    isMenuOpen = false
                    onNewTab(true)
                }
                if (incognitoTabCount > 0) {
                    BrowserMenuRow(
                        icon = Icons.Default.Warning,
                        label = "${stringResource(R.string.ghost_panic_title)} — Wipe Temp ($incognitoTabCount)",
                        testTag = "browser_menu_end_incognito_session"
                    ) {
                        isMenuOpen = false
                        onExecuteGhostPanic()
                    }
                }
                val isPremiumLocked = !premiumEntitlement.isPremiumUnlocked()
                BrowserMenuRow(
                    icon = Icons.Default.Security,
                    label = stringResource(R.string.ghost_control_center_title),
                    testTag = "browser_menu_ghost_control",
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "browser_menu_ghost_crown_badge"
                        )
                    }
                ) {
                    isMenuOpen = false
                    onOpenGhostControlCenter()
                }
                BrowserMenuRow(
                    icon = Icons.Default.Folder,
                    label = stringResource(R.string.private_storage_title),
                    testTag = "browser_menu_private_storage",
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "browser_menu_private_storage_crown_badge"
                        )
                    }
                ) {
                    isMenuOpen = false
                    onOpenPrivateStorage()
                }
                BrowserMenuRow(
                    icon = Icons.Default.SaveAlt,
                    label = "Save Page to VEYRA Private Storage",
                    testTag = "browser_menu_save_page_private",
                    trailingBadge = {
                        PremiumCrownBadge(isLocked = isPremiumLocked)
                    }
                ) {
                    isMenuOpen = false
                    onSavePageToPrivateStorage()
                }
                BrowserMenuRow(
                    icon = Icons.Default.Bookmark,
                    label = "Save Bookmark to Private Storage",
                    testTag = "browser_menu_save_bookmark_private",
                    trailingBadge = {
                        PremiumCrownBadge(isLocked = isPremiumLocked)
                    }
                ) {
                    isMenuOpen = false
                    onSaveBookmarkToPrivateStorage()
                }
                BrowserMenuRow(
                    icon = Icons.Rounded.AddToHomeScreen,
                    label = stringResource(R.string.menu_shortcut),
                    testTag = "menu_shortcut_item"
                ) {
                    isMenuOpen = false
                    onOpenShortcutSheet()
                }
                BrowserMenuRow(
                    icon = Icons.Default.Dns,
                    label = if (!adBlockerMenuSummary.isNullOrBlank()) {
                        "${stringResource(R.string.menu_private_dns_adblocker)} ($adBlockerMenuSummary)"
                    } else {
                        stringResource(R.string.menu_private_dns_adblocker)
                    },
                    testTag = "menu_private_dns_item",
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "browser_menu_private_dns_crown_badge"
                        )
                    }
                ) {
                    isMenuOpen = false
                    onOpenPrivateDnsAdBlocker()
                }
                BrowserMenuRow(Icons.Default.Security, "Site Info & Permissions") {
                    isMenuOpen = false
                    onOpenSiteSettings()
                }
                BrowserMenuRow(Icons.Default.History, "History") {
                    isMenuOpen = false
                    onOpenLibrary(LibrarySection.HISTORY)
                }
                BrowserMenuRow(Icons.Default.Bookmark, "Bookmarks") {
                    isMenuOpen = false
                    onOpenLibrary(LibrarySection.BOOKMARKS)
                }
                BrowserMenuRow(Icons.Default.Download, "Downloads") {
                    isMenuOpen = false
                    onOpenLibrary(LibrarySection.DOWNLOADS)
                }
                BrowserMenuRow(
                    Icons.Default.Notifications,
                    if (unreadNotificationCount > 0) "Notifications ($unreadNotificationCount)" else "Notifications"
                ) {
                    isMenuOpen = false
                    onOpenNotificationCenter()
                }
                BrowserMenuRow(Icons.Default.AccountCircle, accountTitle ?: "Sign in to VEYRA Account") {
                    isMenuOpen = false
                    onOpenAccount()
                }
                BrowserMenuRow(Icons.Default.Settings, "Settings") {
                    isMenuOpen = false
                    onOpenSettings()
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun QuickSheetAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(68.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BrowserMenuRow(
    icon: ImageVector,
    label: String,
    testTag: String? = null,
    trailingBadge: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { base -> if (testTag != null) base.testTag(testTag) else base }
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (trailingBadge != null) {
            trailingBadge()
        }
    }
}
