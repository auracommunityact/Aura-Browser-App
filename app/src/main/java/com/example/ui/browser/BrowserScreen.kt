package com.example.ui.browser

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.designsystem.VeyraAddressBar
import com.example.designsystem.VeyraErrorState
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraLoadingIndicator
import com.example.navigation.LibrarySection
import com.example.tabs.BrowserTab
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    tab: BrowserTab,
    tabCount: Int,
    isBookmarked: Boolean,
    isFindInPageVisible: Boolean,
    toolbarAtBottom: Boolean,
    unreadNotificationCount: Int,
    getOrCreateGeckoSession: (String) -> GeckoSession?,
    onRegisterActiveGeckoView: (GeckoView?) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onGoBack: () -> Boolean,
    onGoForward: () -> Unit,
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
    onOpenInCustomTab: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var isEditingUrl by remember { mutableStateOf(false) }
    var urlInput by remember(tab.id, tab.url) { mutableStateOf(tab.url) }
    var findQuery by remember { mutableStateOf("") }
    var isMenuOpen by remember { mutableStateOf(false) }

    BackHandler {
        when {
            isFindInPageVisible -> onToggleFindInPage(false)
            isEditingUrl -> {
                focusManager.clearFocus()
                isEditingUrl = false
                urlInput = tab.url
            }
            else -> onGoBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose { onRegisterActiveGeckoView(null) }
    }

    val addressBarContent: @Composable () -> Unit = {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (!toolbarAtBottom) it.statusBarsPadding() else it }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VeyraAddressBar(
                        value = if (isEditingUrl) urlInput else tab.url.ifBlank { tab.title },
                        onValueChange = { urlInput = it },
                        isEditing = isEditingUrl,
                        onFocusChanged = { focused ->
                            isEditingUrl = focused
                            if (focused) urlInput = tab.url
                        },
                        onSubmit = {
                            if (urlInput.isNotBlank()) {
                                focusManager.clearFocus()
                                isEditingUrl = false
                                onSubmitUrl(urlInput)
                            }
                        },
                        isSecure = tab.isSecure,
                        isLoading = tab.isLoading,
                        isPrivate = tab.isIncognito,
                        onSiteInfoClick = onOpenSiteSettings,
                        onReloadOrStop = onReloadOrStop,
                        modifier = Modifier.weight(1f)
                    )
                }
                VeyraLoadingIndicator(progress = tab.progress, visible = tab.isLoading)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }

    val navControlsContent: @Composable () -> Unit = {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VeyraIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back_desc),
                        enabled = tab.canGoBack || !tab.isHomePage,
                        onClick = { onGoBack() },
                        testTag = "browser_back_button"
                    )
                    VeyraIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.forward_desc),
                        enabled = tab.canGoForward,
                        onClick = onGoForward,
                        testTag = "browser_forward_button"
                    )
                    VeyraIconButton(
                        icon = Icons.Default.Home,
                        contentDescription = stringResource(R.string.home_desc),
                        onClick = onGoHome,
                        testTag = "browser_home_button"
                    )
                    IconButton(
                        onClick = onOpenTabs,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("browser_tabs_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(24.dp)
                                .border(
                                    width = 1.6.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = RoundedCornerShape(7.dp)
                                )
                        ) {
                            Text(
                                text = if (tabCount > 99) "99" else tabCount.coerceAtLeast(1).toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    VeyraIconButton(
                        icon = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.more_options_desc),
                        onClick = { isMenuOpen = true },
                        testTag = "browser_menu_button"
                    )
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (!toolbarAtBottom) {
            addressBarContent()
        } else {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
            )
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

        // Real Mozilla GeckoView Web Rendering Surface
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("veyra_geckoview_surface"),
                factory = { ctx ->
                    GeckoView(ctx).also { gv ->
                        onRegisterActiveGeckoView(gv)
                        getOrCreateGeckoSession(tab.id)?.let { session ->
                            if (gv.session !== session) {
                                gv.setSession(session)
                            }
                        }
                    }
                },
                update = { gv ->
                    onRegisterActiveGeckoView(gv)
                    val targetSession = getOrCreateGeckoSession(tab.id)
                    if (targetSession != null && gv.session !== targetSession) {
                        gv.releaseSession()
                        gv.setSession(targetSession)
                    }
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

        if (toolbarAtBottom) {
            addressBarContent()
        }
        navControlsContent()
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

    // Browser Actions Menu Sheet
    if (isMenuOpen) {
        ModalBottomSheet(
            onDismissRequest = { isMenuOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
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
                                context.startActivity(Intent.createChooser(shareIntent, "Share via VEYRA Browser"))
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

                BrowserMenuRow(Icons.Default.Add, "New Tab") {
                    isMenuOpen = false
                    onNewTab(false)
                }
                BrowserMenuRow(Icons.Default.Shield, "New Private Tab") {
                    isMenuOpen = false
                    onNewTab(true)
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
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
