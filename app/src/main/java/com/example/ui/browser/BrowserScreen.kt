package com.example.ui.browser

import android.content.Intent
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.navigation.LibrarySection
import com.example.search.SearchUrlResolver
import com.example.tabs.BrowserTab
import com.example.ui.components.SslErrorDialog
import com.example.ui.components.TabCounterButton
import com.example.ui.components.WebErrorOverlay
import com.example.ui.theme.AuraIncognitoAccent
import com.example.ui.theme.AuraPrimaryBlue
import com.example.ui.theme.AuraSecondaryBlue
import com.example.ui.theme.AuraSecureGreen
import com.example.ui.theme.AuraWarningAmber

@Composable
fun BrowserScreen(
    tab: BrowserTab,
    tabCount: Int,
    isBookmarked: Boolean,
    isFindInPageVisible: Boolean,
    getOrCreateWebView: (String) -> WebView?,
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
    unreadNotificationCount: Int,
    onOpenAiAssist: () -> Unit,
    onCapturePageForVisualLens: () -> Unit,
    onToggleFindInPage: (Boolean) -> Unit,
    onUpdateFindQuery: (String) -> Unit,
    onFindNext: (Boolean) -> Unit,
    onResolveSslError: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    var isUrlFocused by remember { mutableStateOf(false) }
    var addressInput by remember(tab.id, tab.url) { mutableStateOf(tab.url) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }

    LaunchedEffect(tab.url, isUrlFocused) {
        if (!isUrlFocused) {
            addressInput = tab.url
        }
    }

    BackHandler(enabled = true) {
        if (isFindInPageVisible) {
            findQuery = ""
            onToggleFindInPage(false)
        } else {
            onGoBack()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top Browser Address & Security Chrome
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Address Bar Pill
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(
                            1.dp,
                            when {
                                isUrlFocused -> AuraSecondaryBlue
                                tab.isIncognito -> AuraIncognitoAccent.copy(alpha = 0.7f)
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isHttps = SearchUrlResolver.isSecureUrl(tab.url)
                            IconButton(
                                onClick = onOpenSiteSettings,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("browser_site_info_button")
                            ) {
                                Icon(
                                    imageVector = when {
                                        tab.isIncognito -> Icons.Filled.Shield
                                        isHttps -> Icons.Filled.Lock
                                        else -> Icons.Filled.LockOpen
                                    },
                                    contentDescription = stringResource(R.string.site_info_desc),
                                    tint = when {
                                        tab.isIncognito -> AuraIncognitoAccent
                                        isHttps -> AuraSecureGreen
                                        else -> AuraWarningAmber
                                    },
                                    modifier = Modifier.size(17.dp)
                                )
                            }

                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (!isUrlFocused && tab.url.isNotBlank()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { isUrlFocused = true }
                                    ) {
                                        Text(
                                            text = SearchUrlResolver.extractHost(tab.url),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (tab.title.isNotBlank() && tab.title != tab.url) {
                                            Text(
                                                text = tab.title,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                BasicTextField(
                                    value = if (isUrlFocused) addressInput else "",
                                    onValueChange = { addressInput = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(AuraSecondaryBlue),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(
                                        onGo = {
                                            focusManager.clearFocus()
                                            isUrlFocused = false
                                            if (addressInput.isNotBlank()) {
                                                onSubmitUrl(addressInput)
                                            }
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { state ->
                                            isUrlFocused = state.isFocused
                                            if (state.isFocused) {
                                                addressInput = tab.url
                                            }
                                        }
                                        .testTag("browser_url_input")
                                )
                            }

                            if (tab.isDesktopMode && !isUrlFocused) {
                                Icon(
                                    imageVector = Icons.Filled.Computer,
                                    contentDescription = "Desktop mode active",
                                    tint = AuraSecondaryBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            if (isUrlFocused && addressInput.isNotEmpty()) {
                                IconButton(
                                    onClick = { addressInput = "" },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Clear URL",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = onReloadOrStop,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("browser_reload_stop_button")
                                ) {
                                    Icon(
                                        imageVector = if (tab.isLoading) Icons.Filled.Close else Icons.Filled.Refresh,
                                        contentDescription = if (tab.isLoading) {
                                            stringResource(R.string.stop_loading_desc)
                                        } else {
                                            stringResource(R.string.reload_desc)
                                        },
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bookmark Star Shortcut
                    IconButton(
                        onClick = onToggleBookmark,
                        modifier = Modifier.testTag("browser_bookmark_button")
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = stringResource(R.string.bookmark_desc),
                            tint = if (isBookmarked) AuraSecondaryBlue else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Find in Page Bar
                AnimatedVisibility(visible = isFindInPageVisible) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                            cursorBrush = SolidColor(AuraSecondaryBlue),
                            decorationBox = { inner ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (findQuery.isEmpty()) {
                                        Text(
                                            text = "Find in page...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                                .testTag("find_in_page_input")
                        )
                        IconButton(onClick = { onFindNext(false) }) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous match")
                        }
                        IconButton(onClick = { onFindNext(true) }) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next match")
                        }
                        IconButton(
                            onClick = {
                                findQuery = ""
                                onToggleFindInPage(false)
                            }
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close find bar")
                        }
                    }
                }

                // Smooth Page Loading Progress Bar
                if (tab.isLoading && tab.progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { tab.progress / 100f },
                        color = if (tab.isIncognito) AuraIncognitoAccent else AuraSecondaryBlue,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.8.dp)
                }
            }
        }

        // Main Real Android WebView Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AndroidView(
                factory = { ctx ->
                    android.widget.FrameLayout(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { container ->
                    val webView = getOrCreateWebView(tab.id)
                    if (webView != null) {
                        val needsAttach = container.childCount != 1 || container.getChildAt(0) !== webView
                        if (needsAttach) {
                            container.removeAllViews()
                            (webView.parent as? ViewGroup)?.removeView(webView)
                            container.addView(
                                webView,
                                ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("aura_webview_container")
            )

            tab.errorState?.let { errorState ->
                WebErrorOverlay(
                    errorState = errorState,
                    onRetry = onReloadOrStop,
                    onGoHome = onGoHome
                )
            }
        }

        // Bottom Browser Control Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.8.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IconButton(
                        onClick = { onGoBack() },
                        enabled = tab.canGoBack || !tab.isHomePage,
                        modifier = Modifier.testTag("browser_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_desc),
                            tint = if (tab.canGoBack || !tab.isHomePage) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            }
                        )
                    }

                    IconButton(
                        onClick = onGoForward,
                        enabled = tab.canGoForward,
                        modifier = Modifier.testTag("browser_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.forward_desc),
                            tint = if (tab.canGoForward) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            }
                        )
                    }

                    IconButton(
                        onClick = onGoHome,
                        modifier = Modifier.testTag("browser_home_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Home,
                            contentDescription = stringResource(R.string.home_desc),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    IconButton(
                        onClick = onOpenAiAssist,
                        modifier = Modifier.testTag("browser_ai_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = stringResource(R.string.ai_assist_desc),
                            tint = AuraSecondaryBlue
                        )
                    }

                    TabCounterButton(
                        count = tabCount,
                        isIncognito = tab.isIncognito,
                        onClick = onOpenTabs
                    )

                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("browser_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.more_options_desc),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.new_tab)) },
                                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onNewTab(false)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.new_incognito_tab)) },
                                leadingIcon = { Icon(Icons.Filled.PrivacyTip, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onNewTab(true)
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (tab.isDesktopMode) "Mobile Site" else stringResource(R.string.desktop_site)
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Computer,
                                        contentDescription = null,
                                        tint = if (tab.isDesktopMode) AuraSecondaryBlue else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleDesktopMode()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share_desc)) },
                                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, tab.title)
                                        putExtra(Intent.EXTRA_TEXT, tab.url)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share via"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.find_in_page)) },
                                leadingIcon = { Icon(Icons.Filled.FindInPage, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleFindInPage(true)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Analyze Page with Visual Lens") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Screenshot,
                                        contentDescription = null,
                                        tint = AuraSecondaryBlue
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onCapturePageForVisualLens()
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.history_tab)) },
                                leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenLibrary(LibrarySection.HISTORY)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.bookmarks_tab)) },
                                leadingIcon = { Icon(Icons.Filled.Bookmarks, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenLibrary(LibrarySection.BOOKMARKS)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.downloads_tab)) },
                                leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenLibrary(LibrarySection.DOWNLOADS)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Site Settings & Permissions") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Security,
                                        contentDescription = null,
                                        tint = AuraSecondaryBlue
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenSiteSettings()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (unreadNotificationCount > 0) {
                                            "Notifications ($unreadNotificationCount)"
                                        } else {
                                            stringResource(R.string.notification_center_title)
                                        }
                                    )
                                },
                                leadingIcon = { Icon(Icons.Filled.Notifications, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenNotificationCenter()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Site Settings & Permissions") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Security,
                                        contentDescription = null,
                                        tint = AuraSecondaryBlue
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenSiteSettings()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (unreadNotificationCount > 0) {
                                            "Notifications ($unreadNotificationCount)"
                                        } else {
                                            stringResource(R.string.notification_center_title)
                                        }
                                    )
                                },
                                leadingIcon = { Icon(Icons.Filled.Notifications, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenNotificationCenter()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_title)) },
                                leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenSettings()
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    tab.pendingSslError?.let { sslError ->
        SslErrorDialog(
            sslError = sslError,
            onBackToSafety = { onResolveSslError(false) },
            onProceedAnyway = { onResolveSslError(true) }
        )
    }
}
