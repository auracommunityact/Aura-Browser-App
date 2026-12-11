package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.database.BookmarkEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraFaviconIcon
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraLogoMark
import com.example.designsystem.VeyraPrimaryButton
import com.example.designsystem.VeyraSearchBar
import com.example.designsystem.VeyraTabCountButton
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.navigation.LibrarySection
import com.example.search.SearchEngineType
import com.example.search.SearchUrlResolver
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Warning
import com.example.ghost.GhostSessionSnapshot
import com.example.ghost.GhostShieldState
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumFeature
import com.example.settings.BrowserPreferences
import com.example.settings.HomeShortcut
import com.example.settings.HomeWallpaper
import com.example.ui.premium.PremiumCrownBadge
import com.example.ui.premium.VeyraPremiumEntryCard
import com.example.ui.theme.VeyraErrorRed

@OptIn(ExperimentalMaterial3Api::class)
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
    var isAddShortcutOpen by remember { mutableStateOf(false) }
    var isSearchEnginePickerOpen by remember { mutableStateOf(false) }
    var editShortcutsMode by remember { mutableStateOf(false) }

    val bgBrush = when {
        isPrivate -> Brush.verticalGradient(
            listOf(
                MaterialTheme.colorScheme.background,
                MaterialTheme.colorScheme.surfaceContainerLow,
                MaterialTheme.colorScheme.background
            )
        )
        preferences.homeWallpaper == HomeWallpaper.DEEP_OCEAN -> Brush.verticalGradient(
            listOf(
                MaterialTheme.colorScheme.background,
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                MaterialTheme.colorScheme.background
            )
        )
        preferences.homeWallpaper == HomeWallpaper.MIDNIGHT_GRID -> Brush.verticalGradient(
            listOf(
                MaterialTheme.colorScheme.background,
                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f),
                MaterialTheme.colorScheme.background
            )
        )
        else -> Brush.verticalGradient(
            listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background)
        )
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .imePadding()
        ) {
            val isCompactWidth = maxWidth < 360.dp
            val isWideScreen = maxWidth >= 720.dp
            val horizontalPad = when {
                isCompactWidth -> 14.dp
                isWideScreen -> 28.dp
                else -> 20.dp
            }
            val shortcutColumns = when {
                maxWidth >= 720.dp -> 6
                maxWidth >= 520.dp -> 4
                else -> 3
            }
            val recentCardMinWidth = if (isCompactWidth) 176.dp else 196.dp
            val recentCardMaxWidth = if (isWideScreen) 244.dp else 224.dp

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(
                    start = horizontalPad,
                    end = horizontalPad,
                    top = statusBarTop + 10.dp,
                    bottom = navBarBottom + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (isCompactWidth) 16.dp else 20.dp)
            ) {
                // Top action strip
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Interactive Private (Incognito) Mode Toggle Pill (Private mode = Incognito mode)
                        Surface(
                            onClick = { onTogglePrivateMode(!isPrivate) },
                            shape = RoundedCornerShape(999.dp),
                            color = if (isPrivate) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isPrivate) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .defaultMinSize(minHeight = 40.dp)
                                .testTag("home_private_mode_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = if (isPrivate) "Turn off Private Incognito mode" else "Turn on Private Incognito mode",
                                    tint = if (isPrivate) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = when {
                                        isPrivate && isCompactWidth -> "Incognito ON"
                                        isPrivate -> "Incognito • Private"
                                        isCompactWidth -> "Incognito"
                                        else -> "Private / Incognito"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isPrivate) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (isPrivate) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isPrivate) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outline
                                            }
                                        )
                                )
                            }
                        }

                        Spacer(Modifier.width(4.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VeyraIconButton(
                                icon = Icons.Default.Add,
                                contentDescription = "Open new tab",
                                onClick = { onNewTab(isPrivate) },
                                testTag = "home_new_tab_button"
                            )
                            VeyraTabCountButton(
                                tabCount = tabCount,
                                onClick = onOpenTabs,
                                contentDescription = stringResource(R.string.tabs_desc),
                                testTag = "home_tabs_button"
                            )
                            if (!accountInitials.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .clickable(onClick = onOpenAccount)
                                        .testTag("home_account_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = accountInitials,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            } else {
                                VeyraIconButton(
                                    icon = Icons.Default.AccountCircle,
                                    contentDescription = stringResource(R.string.account_desc),
                                    onClick = onOpenAccount,
                                    testTag = "home_account_button"
                                )
                            }
                            VeyraIconButton(
                                icon = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.more_options_desc),
                                onClick = { isMenuOpen = true },
                                testTag = "home_menu_button"
                            )
                        }
                    }
                }

                // VEYRA Brand Header + Search Bar
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (isCompactWidth) 2.dp else 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isPrivate) {
                            Surface(
                                shape = RoundedCornerShape(if (isCompactWidth) 16.dp else 20.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                                modifier = Modifier.size(if (isCompactWidth) 56.dp else 66.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Shield,
                                        contentDescription = "Private Incognito mode shield",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(if (isCompactWidth) 28.dp else 34.dp)
                                    )
                                }
                            }
                        } else {
                            VeyraLogoMark(
                                size = if (isCompactWidth) 54.dp else 64.dp,
                                cornerRadius = if (isCompactWidth) 15.dp else 18.dp
                            )
                        }
                        Spacer(Modifier.height(if (isCompactWidth) 10.dp else 14.dp))
                        Text(
                            text = if (isPrivate) "VEYRA Incognito" else stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (isPrivate) {
                                "Private mode = Incognito mode • Session privacy active."
                            } else {
                                stringResource(R.string.app_tagline)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(Modifier.height(20.dp))

                        VeyraSearchBar(
                            query = searchQuery,
                            onQueryChange = {
                                searchQuery = it
                                if (searchError != null) onClearSearchError()
                            },
                            onSubmit = {
                                focusManager.clearFocus()
                                val submitted = onSearchSubmit(searchQuery)
                                if (submitted) {
                                    searchQuery = ""
                                }
                            },
                            onVoiceSearch = onVoiceSearchClick,
                            placeholder = if (isPrivate) {
                                stringResource(R.string.incognito_search_placeholder)
                            } else {
                                "Search ${preferences.searchEngine.displayName} or enter URL"
                            },
                            isPrivate = isPrivate,
                            isSubmitting = isSearchSubmitting
                        )

                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { isSearchEnginePickerOpen = true },
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.testTag("home_search_engine_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Engine: ${preferences.searchEngine.displayName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ExpandMore,
                                        contentDescription = "Change search engine",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            if (com.example.FeatureFlags.isPcModeEnabled) {
                                Surface(
                                    onClick = { onTogglePcMode(!preferences.pcModeEnabled) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (preferences.pcModeEnabled) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (preferences.pcModeEnabled) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                        }
                                    ),
                                    modifier = Modifier.testTag("home_pc_mode_chip")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Computer,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = stringResource(
                                                if (preferences.pcModeEnabled) {
                                                    R.string.pc_mode_active_chip_label
                                                } else {
                                                    R.string.pc_mode_chip_label
                                                }
                                            ),
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }

                            if (searchQuery.isNotEmpty()) {
                                TextButton(
                                    onClick = onVoiceSearchClick,
                                    modifier = Modifier.testTag("home_voice_search_secondary")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Mic,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Voice", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        if (!searchError.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = searchError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Start,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp)
                                    .testTag("home_search_error")
                            )
                        }
                    }
                }

                // Dark-Themed Private / Incognito Session Privacy Card
                if (isPrivate) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_incognito_privacy_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Shield,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.private_incognito_title),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.private_mode_honest_notice),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        onClick = onOpenGhostControlCenter,
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 40.dp)
                                            .testTag("home_open_ghost_control_button")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = "Ghost Control • ${ghostShield.sessionTrackersBlocked} blocked",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = onOpenPrivateStorage,
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 40.dp)
                                            .testTag("home_open_private_storage_button")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = if (privateStorageFileCount > 0) {
                                                    "Private Storage ($privateStorageFileCount)"
                                                } else {
                                                    "Private Storage"
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onTogglePrivateMode(false) },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 44.dp)
                                            .testTag("home_exit_incognito_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.private_incognito_exit_action),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        onClick = {
                                            onExecuteGhostPanic()
                                            onEndIncognitoSession()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = VeyraErrorRed.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, VeyraErrorRed.copy(alpha = 0.65f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 44.dp)
                                            .testTag("home_close_incognito_tabs_button")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = if (incognitoTabCount > 1) {
                                                    "Ghost Panic ($incognitoTabCount)"
                                                } else {
                                                    "Ghost Panic"
                                                },
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = VeyraErrorRed,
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

                // Customizable Website Shortcuts
                if (preferences.showShortcutsOnHome) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Shortcuts",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (preferences.customShortcuts.isNotEmpty()) {
                                        TextButton(onClick = { editShortcutsMode = !editShortcutsMode }) {
                                            Text(
                                                text = if (editShortcutsMode) "Done" else "Edit",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = { isAddShortcutOpen = true },
                                        modifier = Modifier.testTag("home_add_shortcut_button")
                                    ) {
                                        Text(
                                            text = "+ Add",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }

                            val rows = preferences.customShortcuts.chunked(shortcutColumns)
                            if (rows.isEmpty()) {
                                Surface(
                                    onClick = { isAddShortcutOpen = true },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Add your favorite websites for one-tap access",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    rows.forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            rowItems.forEach { shortcut ->
                                                val shortcutDomain = FaviconDomainKey.normalize(shortcut.url)
                                                ShortcutTile(
                                                    shortcut = shortcut,
                                                    faviconState = shortcutDomain?.let { faviconStates[it] },
                                                    editMode = editShortcutsMode,
                                                    onClick = { onOpenUrl(shortcut.url) },
                                                    onRemove = { onRemoveCustomShortcut(shortcut) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            repeat(shortcutColumns - rowItems.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Recently Visited Websites (Normal mode only)
                if (!isPrivate && recentHistory.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recently Visited",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                TextButton(onClick = { onOpenLibrary(LibrarySection.HISTORY) }) {
                                    Text("See all", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(recentHistory.take(8), key = { it.id }) { item ->
                                    val domainKey = FaviconDomainKey.normalize(item.url)
                                    val hostLabel = SearchUrlResolver.extractHost(item.url)
                                    val displayTitle = item.title.ifBlank { hostLabel }
                                    Surface(
                                        onClick = { onOpenUrl(item.url) },
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .widthIn(min = recentCardMinWidth, max = recentCardMaxWidth)
                                            .testTag("home_recent_${item.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            VeyraFaviconIcon(
                                                siteUrl = item.url,
                                                siteTitle = displayTitle,
                                                faviconState = domainKey?.let { faviconStates[it] },
                                                fallbackIconUrl = item.faviconUrl,
                                                size = 38.dp,
                                                iconPadding = 6.dp,
                                                cornerRadius = 11.dp,
                                                modifier = Modifier.testTag("home_recent_favicon_${item.id}")
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = displayTitle,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = hostLabel,
                                                    style = MaterialTheme.typography.labelSmall,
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
                }

                // Bookmarks Quick Access
                if (preferences.showBookmarksOnHome && bookmarks.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Bookmarks",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                TextButton(onClick = { onOpenLibrary(LibrarySection.BOOKMARKS) }) {
                                    Text("Manage", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(bookmarks.take(8), key = { it.id }) { bookmark ->
                                    val bmDomain = FaviconDomainKey.normalize(bookmark.url)
                                    val bmTitle = bookmark.title.ifBlank { SearchUrlResolver.extractHost(bookmark.url) }
                                    Surface(
                                        onClick = { onOpenUrl(bookmark.url) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            VeyraFaviconIcon(
                                                siteUrl = bookmark.url,
                                                siteTitle = bmTitle,
                                                faviconState = bmDomain?.let { faviconStates[it] },
                                                fallbackIconUrl = bookmark.faviconUrl,
                                                size = 24.dp,
                                                iconPadding = 4.dp,
                                                cornerRadius = 7.dp
                                            )
                                            Text(
                                                text = bmTitle,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.widthIn(max = 148.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Browsing Overview Card (Standard mode only — hidden in Incognito)
                if (!isPrivate) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                BrowsingStatColumn(
                                    value = tabCount.toString(),
                                    label = "Open Tabs",
                                    onClick = onOpenTabs
                                )
                                BrowsingStatColumn(
                                    value = bookmarks.size.toString(),
                                    label = "Bookmarks",
                                    onClick = { onOpenLibrary(LibrarySection.BOOKMARKS) }
                                )
                                BrowsingStatColumn(
                                    value = recentHistory.size.toString(),
                                    label = "Recent Sites",
                                    onClick = { onOpenLibrary(LibrarySection.HISTORY) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Add Custom Shortcut Dialog
    if (isAddShortcutOpen) {
        var titleInput by remember { mutableStateOf("") }
        var urlInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { isAddShortcutOpen = false },
            title = { Text("Add Website Shortcut", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Name") },
                        placeholder = { Text("e.g. Mozilla") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Website URL") },
                        placeholder = { Text("https://mozilla.org") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                VeyraPrimaryButton(
                    text = "Save",
                    onClick = {
                        if (urlInput.isNotBlank()) {
                            onAddCustomShortcut(
                                titleInput.ifBlank { SearchUrlResolver.extractHost(urlInput) },
                                urlInput
                            )
                            isAddShortcutOpen = false
                        }
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { isAddShortcutOpen = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Browser Menu Sheet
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
                    text = "VEYRA Menu",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                VeyraPremiumEntryCard(
                    entitlement = premiumEntitlement,
                    onClick = {
                        isMenuOpen = false
                        onOpenPremium(null)
                    },
                    modifier = Modifier.padding(bottom = 8.dp),
                    testTagName = "home_menu_premium_entry_card"
                )
                if (com.example.FeatureFlags.isPcModeEnabled) {
                    Surface(
                        onClick = {
                            isMenuOpen = false
                            onTogglePcMode(!preferences.pcModeEnabled)
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .testTag("home_menu_pc_mode_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Computer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (preferences.pcModeEnabled) {
                                        "Exit PC Mode (Ubuntu Desktop)"
                                    } else {
                                        stringResource(R.string.pc_mode_title)
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.pc_mode_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                // Private (Incognito) Mode featured toggle card
                Surface(
                    onClick = {
                        isMenuOpen = false
                        onTogglePrivateMode(!isPrivate)
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isPrivate) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isPrivate) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .testTag("home_menu_private_mode_toggle")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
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
                            checked = isPrivate,
                            onCheckedChange = { checked ->
                                isMenuOpen = false
                                onTogglePrivateMode(checked)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }

                HomeMenuRow(Icons.Default.Tab, "New Tab") {
                    isMenuOpen = false
                    onNewTab(false)
                }
                HomeMenuRow(Icons.Default.Shield, stringResource(R.string.new_incognito_tab)) {
                    isMenuOpen = false
                    onNewTab(true)
                }
                if (incognitoTabCount > 0) {
                    HomeMenuRow(
                        Icons.Default.Warning,
                        "${stringResource(R.string.ghost_panic_title)} — Wipe Temp ($incognitoTabCount)"
                    ) {
                        isMenuOpen = false
                        onExecuteGhostPanic()
                        onEndIncognitoSession()
                    }
                }
                val isPremiumLocked = !premiumEntitlement.isPremiumUnlocked()
                HomeMenuRow(
                    icon = Icons.Default.Security,
                    label = stringResource(R.string.ghost_control_center_title),
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "home_menu_ghost_crown_badge"
                        )
                    }
                ) {
                    isMenuOpen = false
                    onOpenGhostControlCenter()
                }
                HomeMenuRow(
                    icon = Icons.Default.Folder,
                    label = if (privateStorageFileCount > 0) {
                        "${stringResource(R.string.private_storage_title)} ($privateStorageFileCount)"
                    } else {
                        stringResource(R.string.private_storage_title)
                    },
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "home_menu_private_storage_crown_badge"
                        )
                    }
                ) {
                    isMenuOpen = false
                    onOpenPrivateStorage()
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                HomeMenuRow(Icons.Default.History, "Browsing History") {
                    isMenuOpen = false
                    onOpenLibrary(LibrarySection.HISTORY)
                }
                HomeMenuRow(Icons.Default.Bookmark, "Bookmarks") {
                    isMenuOpen = false
                    onOpenLibrary(LibrarySection.BOOKMARKS)
                }
                HomeMenuRow(Icons.Default.Download, "Downloads") {
                    isMenuOpen = false
                    onOpenLibrary(LibrarySection.DOWNLOADS)
                }
                HomeMenuRow(
                    Icons.Default.Notifications,
                    if (unreadNotificationCount > 0) "Notifications ($unreadNotificationCount)" else "Notifications"
                ) {
                    isMenuOpen = false
                    onOpenNotificationCenter()
                }
                HomeMenuRow(Icons.Default.Security, "Website Permissions") {
                    isMenuOpen = false
                    onOpenWebsitePermissions()
                }
                HomeMenuRow(
                    Icons.Default.AccountCircle,
                    if (!accountTitle.isNullOrBlank()) "Account ($accountTitle)" else "Sign In / VEYRA Account"
                ) {
                    isMenuOpen = false
                    onOpenAccount()
                }
                HomeMenuRow(Icons.Default.Settings, "Settings") {
                    isMenuOpen = false
                    onOpenSettings()
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Quick Search Engine Picker Dialog
    if (isSearchEnginePickerOpen) {
        AlertDialog(
            onDismissRequest = { isSearchEnginePickerOpen = false },
            title = { Text("Choose Search Engine", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    SearchEngineType.entries.forEach { engine ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSearchEngineSelected(engine)
                                    isSearchEnginePickerOpen = false
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                                .testTag("search_engine_option_${engine.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = engine == preferences.searchEngine,
                                onClick = {
                                    onSearchEngineSelected(engine)
                                    isSearchEnginePickerOpen = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = engine.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = engine.config.authority,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { isSearchEnginePickerOpen = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun ShortcutTile(
    shortcut: HomeShortcut,
    faviconState: FaviconState?,
    editMode: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val domainTag = FaviconDomainKey.normalize(shortcut.url) ?: shortcut.title.lowercase()
    Surface(
        onClick = { if (!editMode) onClick() },
        modifier = modifier
            .height(98.dp)
            .testTag("home_shortcut_$domainTag"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                VeyraFaviconIcon(
                    siteUrl = shortcut.url,
                    siteTitle = shortcut.title,
                    faviconState = faviconState,
                    fallbackIconUrl = shortcut.faviconUrl,
                    size = 42.dp,
                    iconPadding = 7.dp,
                    cornerRadius = 12.dp,
                    modifier = Modifier.testTag("home_shortcut_favicon_$domainTag")
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = shortcut.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            if (editMode) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove ${shortcut.title}",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowsingStatColumn(
    value: String,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HomeMenuRow(
    icon: ImageVector,
    label: String,
    trailingBadge: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 13.dp),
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
