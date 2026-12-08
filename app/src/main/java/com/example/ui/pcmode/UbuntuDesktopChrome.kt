package com.example.ui.pcmode

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.designsystem.VeyraFaviconIcon
import com.example.designsystem.VeyraLogoMark
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.settings.PcPointerMode
import com.example.tabs.BrowserTab
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber

internal val DesktopTabStripBg = Color(0xFF14161D)
internal val DesktopToolbarBg = Color(0xFF1E212B)
internal val DesktopOmniboxBg = Color(0xFF11131A)
internal val DesktopPopupBg = Color(0xFA1B1E28)
internal val DesktopAccentBlue = Color(0xFF38BDF8)

/**
 * Genuine Desktop Chrome / Edge style Top Browser Chrome (ZERO side toolbar — full landscape width):
 * - Row 1 (`34.dp`): Desktop Tab Strip + New Tab `+` + Tab Switcher Pill + Pointer Mode Quick Badge + Status + Exit PC Mode.
 * - Row 2 (`42.dp`): Back, Forward, Reload/Stop, Home, Live Synced Desktop Omnibox Address Bar, Bookmark Star,
 *   and Three-Line Hamburger Menu (`☰`) immediately to the right of the URL bar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DesktopBrowserTopChrome(
    tabs: List<BrowserTab>,
    activeTab: BrowserTab?,
    faviconStates: Map<String, FaviconState>,
    omniboxValue: TextFieldValue,
    isOmniboxFocused: Boolean,
    omniboxFocusRequester: FocusRequester,
    isBookmarked: Boolean,
    isHamburgerMenuOpen: Boolean,
    isVirtualKeyboardOpen: Boolean = false,
    pointerMode: PcPointerMode,
    isNetworkOnline: Boolean,
    batteryPercent: Int,
    timeLabel: String,
    onOmniboxValueChange: (TextFieldValue) -> Unit,
    onOmniboxFocusChanged: (Boolean) -> Unit,
    onOmniboxSubmit: (String) -> Unit,
    onAddressLongPress: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onToggleVirtualKeyboard: () -> Unit = {},
    onOpenMouseSettings: () -> Unit,
    onGoBack: () -> Unit,
    onGoForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onGoHome: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleHamburgerMenu: () -> Unit,
    onExitPcMode: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DesktopToolbarBg)
            .testTag("pc_mode_desktop_top_chrome")
    ) {
        // ROW 1: Desktop Tab Strip (Chrome / Edge style)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(DesktopTabStripBg)
                .padding(start = 8.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEach { tab ->
                    val isSelected = tab.id == activeTab?.id
                    val domainKey = FaviconDomainKey.normalize(tab.url)
                    val tabShape = RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp)
                    Row(
                        modifier = Modifier
                            .widthIn(min = 112.dp, max = 186.dp)
                            .height(30.dp)
                            .clip(tabShape)
                            .background(if (isSelected) DesktopToolbarBg else Color.White.copy(alpha = 0.045f))
                            .then(
                                if (!isSelected) {
                                    Modifier.pcCursorHoverHighlight(
                                        hoverColor = Color.White.copy(alpha = 0.10f),
                                        shape = tabShape
                                    )
                                } else {
                                    Modifier.border(
                                        width = 1.dp,
                                        color = Color.White.copy(alpha = 0.12f),
                                        shape = tabShape
                                    )
                                }
                            )
                            .clickable { onSelectTab(tab.id) }
                            .padding(horizontal = 8.dp)
                            .testTag("pc_window_tab_${tab.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (tab.url.isNotBlank() && !tab.isHomePage) {
                            VeyraFaviconIcon(
                                siteUrl = tab.url,
                                siteTitle = tab.title,
                                faviconState = domainKey?.let { faviconStates[it] },
                                size = 14.dp,
                                iconPadding = 1.dp,
                                cornerRadius = 3.dp
                            )
                        } else {
                            VeyraLogoMark(size = 14.dp, cornerRadius = 3.dp, showBorder = false)
                        }
                        Text(
                            text = tab.title.ifBlank { "New Tab" },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .pcCursorHoverHighlight(Color.White.copy(alpha = 0.18f), CircleShape)
                                .clickable { onCloseTab(tab.id) }
                                .testTag("pc_window_close_tab_${tab.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close tab",
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                }

                // New Tab '+' button right next to tabs
                Box(
                    modifier = Modifier
                        .padding(bottom = 3.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.06f))
                        .pcCursorHoverHighlight(Color.White.copy(alpha = 0.18f), CircleShape)
                        .clickable(onClick = onNewTab)
                        .testTag("pc_window_new_tab"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "New Tab",
                        tint = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Right Compact Status & Desktop Controls
            Row(
                modifier = Modifier.padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Windowed Tab Switcher Pill
                Surface(
                    onClick = onOpenTabSwitcher,
                    shape = RoundedCornerShape(7.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier
                        .height(22.dp)
                        .pcCursorHoverHighlight(Color.White.copy(alpha = 0.16f), RoundedCornerShape(7.dp))
                        .testTag("pc_mode_tab_switcher_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tab,
                            contentDescription = "Open Tab Switcher",
                            tint = Color.White.copy(alpha = 0.86f),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "${tabs.size}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JetBrainsMonoFamily
                            ),
                            color = Color.White
                        )
                    }
                }

                // Virtual Mouse Quick Pill -> opens Mouse & Cursor Settings Modal
                val mouseBadgeLabel = when (pointerMode) {
                    PcPointerMode.NORMAL -> "Mouse: Off"
                    PcPointerMode.CLASSIC -> "Trackpad"
                    PcPointerMode.ADVANCE -> "Touch Cursor"
                }
                Surface(
                    onClick = onOpenMouseSettings,
                    shape = RoundedCornerShape(7.dp),
                    color = if (pointerMode != PcPointerMode.NORMAL) {
                        DesktopAccentBlue.copy(alpha = 0.18f)
                    } else {
                        Color.White.copy(alpha = 0.08f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (pointerMode != PcPointerMode.NORMAL) {
                            DesktopAccentBlue.copy(alpha = 0.55f)
                        } else {
                            Color.White.copy(alpha = 0.14f)
                        }
                    ),
                    modifier = Modifier
                        .height(22.dp)
                        .pcCursorHoverHighlight(DesktopAccentBlue.copy(alpha = 0.25f), RoundedCornerShape(7.dp))
                        .testTag("pc_mode_mouse_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mouse,
                            contentDescription = "Mouse & Cursor Settings",
                            tint = if (pointerMode != PcPointerMode.NORMAL) DesktopAccentBlue else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = mouseBadgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White.copy(alpha = 0.92f)
                        )
                    }
                }

                // 1-Tap Virtual PC Keyboard Quick Pill
                Surface(
                    onClick = onToggleVirtualKeyboard,
                    shape = RoundedCornerShape(7.dp),
                    color = if (isVirtualKeyboardOpen) {
                        VeyraSuccessGreen.copy(alpha = 0.22f)
                    } else {
                        Color.White.copy(alpha = 0.08f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isVirtualKeyboardOpen) {
                            VeyraSuccessGreen.copy(alpha = 0.68f)
                        } else {
                            Color.White.copy(alpha = 0.14f)
                        }
                    ),
                    modifier = Modifier
                        .height(22.dp)
                        .pcCursorHoverHighlight(DesktopAccentBlue.copy(alpha = 0.22f), RoundedCornerShape(7.dp))
                        .testTag("pc_mode_top_keyboard_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Keyboard,
                            contentDescription = "Toggle Virtual PC Keyboard",
                            tint = if (isVirtualKeyboardOpen) VeyraSuccessGreen else Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "KB",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JetBrainsMonoFamily
                            ),
                            color = if (isVirtualKeyboardOpen) VeyraSuccessGreen else Color.White.copy(alpha = 0.88f)
                        )
                    }
                }

                // Live Wi-Fi, Battery & Clock
                Icon(
                    imageVector = if (isNetworkOnline) Icons.Default.Wifi else Icons.Default.WifiOff,
                    contentDescription = if (isNetworkOnline) "Connected" else "Offline",
                    tint = if (isNetworkOnline) Color(0xFF7BE8A6) else VeyraWarningAmber,
                    modifier = Modifier.size(13.dp)
                )
                if (batteryPercent in 0..100) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = if (batteryPercent <= 15) Icons.Default.BatteryAlert else Icons.Default.BatteryFull,
                            contentDescription = "Battery $batteryPercent%",
                            tint = if (batteryPercent <= 15) VeyraWarningAmber else Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "$batteryPercent%",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = Color.White.copy(alpha = 0.84f)
                        )
                    }
                }
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = JetBrainsMonoFamily
                    ),
                    color = Color.White.copy(alpha = 0.92f)
                )

                // Compact Exit PC Mode Power Button
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFD32F2F))
                        .pcCursorHoverHighlight(Color(0xFFFF5252), CircleShape)
                        .clickable(onClick = onExitPcMode)
                        .testTag("pc_mode_top_exit_power"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = stringResource(R.string.pc_mode_exit_button),
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }

        // ROW 2: Desktop Navigation Toolbar + Synced Address Bar + Three-Line Menu (`☰`)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .background(DesktopToolbarBg)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            val canGoBack = activeTab?.canGoBack == true
            val canGoForward = activeTab?.canGoForward == true
            val isLoading = activeTab?.isLoading == true
            val isPrivate = activeTab?.isIncognito == true
            val isSecure = activeTab?.isSecure == true
            val hasWebUrl = activeTab != null && !activeTab.isHomePage && activeTab.url.isNotBlank()

            DesktopToolbarIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                enabled = canGoBack,
                onClick = onGoBack,
                testTag = "pc_nav_back"
            )
            DesktopToolbarIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Forward",
                enabled = canGoForward,
                onClick = onGoForward,
                testTag = "pc_nav_forward"
            )
            DesktopToolbarIconButton(
                icon = if (isLoading) Icons.Default.Close else Icons.Default.Refresh,
                contentDescription = if (isLoading) "Stop" else "Reload",
                enabled = true,
                onClick = onReloadOrStop,
                testTag = "pc_nav_reload"
            )
            DesktopToolbarIconButton(
                icon = Icons.Default.Home,
                contentDescription = "Home",
                enabled = true,
                onClick = onGoHome,
                testTag = "pc_nav_home"
            )

            // Synced Desktop Omnibox Address Bar
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(31.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(DesktopOmniboxBg)
                    .border(
                        width = 1.dp,
                        color = if (isOmniboxFocused) {
                            DesktopAccentBlue.copy(alpha = 0.85f)
                        } else {
                            Color.White.copy(alpha = 0.14f)
                        },
                        shape = RoundedCornerShape(16.dp)
                    )
                    .pcCursorZone(PcCursorType.TEXT)
                    .combinedClickable(
                        onClick = { omniboxFocusRequester.requestFocus() },
                        onLongClick = onAddressLongPress
                    )
                    .padding(horizontal = 11.dp)
                    .testTag("pc_mode_url_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = when {
                        isPrivate -> Icons.Default.Shield
                        !hasWebUrl -> Icons.Default.Search
                        isSecure -> Icons.Default.Lock
                        else -> Icons.Default.LockOpen
                    },
                    contentDescription = null,
                    tint = when {
                        isPrivate -> Color(0xFFCE93D8)
                        !hasWebUrl -> DesktopAccentBlue
                        isSecure -> VeyraSuccessGreen
                        else -> VeyraWarningAmber
                    },
                    modifier = Modifier.size(14.dp)
                )

                Box(modifier = Modifier.weight(1f)) {
                    if (omniboxValue.text.isEmpty()) {
                        Text(
                            text = "Search the web or enter URL",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = Color.White.copy(alpha = 0.48f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = omniboxValue,
                        onValueChange = onOmniboxValueChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = if (hasWebUrl && !isOmniboxFocused) JetBrainsMonoFamily else MaterialTheme.typography.bodySmall.fontFamily,
                            fontSize = 12.sp,
                            color = Color.White
                        ),
                        cursorBrush = SolidColor(DesktopAccentBlue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                if (omniboxValue.text.isNotBlank()) {
                                    onOmniboxSubmit(omniboxValue.text)
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(omniboxFocusRequester)
                            .onFocusChanged { onOmniboxFocusChanged(it.isFocused) }
                            .testTag("pc_mode_omnibox_input")
                    )
                }

                if (omniboxValue.text.isNotEmpty() && isOmniboxFocused) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.16f), CircleShape)
                            .clickable { onOmniboxValueChange(TextFieldValue("")) }
                            .testTag("pc_mode_omnibox_clear"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear address bar",
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                if (hasWebUrl) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(DesktopAccentBlue.copy(alpha = 0.16f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "1280px",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontFamily = JetBrainsMonoFamily
                            ),
                            color = DesktopAccentBlue
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.14f), CircleShape)
                            .clickable(onClick = onToggleBookmark)
                            .testTag("pc_mode_bookmark_star"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = if (isBookmarked) "Remove bookmark" else "Save bookmark",
                            tint = if (isBookmarked) DesktopAccentBlue else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // Three-Line Hamburger Menu (`☰`) positioned immediately to the right of the URL address bar
            DesktopToolbarIconButton(
                icon = Icons.Default.Menu,
                contentDescription = "Browser Menu",
                enabled = true,
                active = isHamburgerMenuOpen,
                onClick = onToggleHamburgerMenu,
                testTag = "pc_mode_hamburger_menu_button"
            )
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
    }
}

@Composable
private fun DesktopToolbarIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    active: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val shape = CircleShape
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(shape)
            .background(
                when {
                    active -> DesktopAccentBlue.copy(alpha = 0.24f)
                    else -> Color.Transparent
                }
            )
            .then(
                if (enabled) {
                    Modifier.pcCursorHoverHighlight(Color.White.copy(alpha = 0.15f), shape)
                } else {
                    Modifier
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = when {
                !enabled -> Color.White.copy(alpha = 0.25f)
                active -> DesktopAccentBlue
                else -> Color.White.copy(alpha = 0.90f)
            },
            modifier = Modifier.size(17.dp)
        )
    }
}

/**
 * Compact, Chrome / Edge style Floating Popup Dropdown Menu anchored to the top-right corner
 * right below the Three-Line Hamburger Menu button.
 * Includes virtual mouse hover highlights and desktop keyboard-shortcut alignment.
 */
@Composable
fun DesktopHamburgerMenuPopup(
    visible: Boolean,
    tabCount: Int,
    isTerminalOpen: Boolean,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSavesBookmarks: () -> Unit,
    onToggleTerminal: () -> Unit,
    onOpenMouseSettings: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitPcMode: () -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)) + scaleIn(
            initialScale = 0.94f,
            transformOrigin = TransformOrigin(1f, 0f),
            animationSpec = tween(160)
        ),
        exit = fadeOut(tween(120)) + scaleOut(
            targetScale = 0.95f,
            transformOrigin = TransformOrigin(1f, 0f),
            animationSpec = tween(120)
        ),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(99860f)
    ) {
        CompositionLocalProvider(LocalCursorUiLayer provides CursorUiLayer.DROPDOWN_MENU) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss)
                .testTag("pc_mode_hamburger_backdrop")
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = DesktopPopupBg,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                shadowElevation = 20.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-10).dp, y = 78.dp)
                    .width(268.dp)
                    .clickable(enabled = false) {}
                    .testTag("pc_mode_hamburger_menu_popup")
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    DesktopDropdownItem(
                        icon = Icons.Default.Add,
                        label = "New Tab",
                        shortcut = "Ctrl+T",
                        testTag = "pc_menu_new_tab",
                        onClick = { onDismiss(); onNewTab() }
                    )
                    DesktopDropdownItem(
                        icon = Icons.Default.Shield,
                        label = "New Private Window",
                        shortcut = "Ctrl+Shift+N",
                        testTag = "pc_menu_private_tab",
                        onClick = { onDismiss(); onNewPrivateTab() }
                    )
                    DesktopDropdownItem(
                        icon = Icons.Default.Tab,
                        label = "Open Tabs ($tabCount)",
                        shortcut = "Ctrl+Tab",
                        testTag = "pc_menu_tab_switcher",
                        onClick = { onDismiss(); onOpenTabSwitcher() }
                    )
                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    DesktopDropdownItem(
                        icon = Icons.Default.History,
                        label = "History",
                        shortcut = "Ctrl+H",
                        testTag = "pc_menu_history",
                        onClick = { onDismiss(); onOpenHistory() }
                    )
                    DesktopDropdownItem(
                        icon = Icons.Default.Download,
                        label = "Downloads",
                        shortcut = "Ctrl+J",
                        testTag = "pc_menu_downloads",
                        onClick = { onDismiss(); onOpenDownloads() }
                    )
                    DesktopDropdownItem(
                        icon = Icons.Default.Bookmark,
                        label = "Saves & Bookmarks",
                        shortcut = "Ctrl+Shift+O",
                        testTag = "pc_menu_saves",
                        onClick = { onDismiss(); onOpenSavesBookmarks() }
                    )
                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    DesktopDropdownItem(
                        icon = Icons.Default.Mouse,
                        label = "Mouse & Cursor Settings",
                        shortcut = "Alt+M",
                        accentTint = DesktopAccentBlue,
                        testTag = "pc_menu_mouse_settings",
                        onClick = { onDismiss(); onOpenMouseSettings() }
                    )
                    DesktopDropdownItem(
                        icon = Icons.Default.Settings,
                        label = "Settings",
                        shortcut = "Ctrl+,",
                        testTag = "pc_menu_settings",
                        onClick = { onDismiss(); onOpenSettings() }
                    )
                    DesktopDropdownItem(
                        icon = Icons.Default.Terminal,
                        label = if (isTerminalOpen) "Hide DevTools Console" else "DevTools Console",
                        shortcut = "F12",
                        testTag = "pc_menu_devtools",
                        onClick = { onDismiss(); onToggleTerminal() }
                    )
                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    DesktopDropdownItem(
                        icon = Icons.Default.PowerSettingsNew,
                        label = "Exit PC Mode",
                        shortcut = "Alt+F4",
                        accentTint = Color(0xFFFF8A80),
                        testTag = "pc_menu_exit_pc_mode",
                        onClick = { onDismiss(); onExitPcMode() }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun DesktopDropdownItem(
    icon: ImageVector,
    label: String,
    shortcut: String,
    accentTint: Color = Color.White.copy(alpha = 0.85f),
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.13f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accentTint,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            ),
            color = Color.White.copy(alpha = 0.94f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = shortcut,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontFamily = JetBrainsMonoFamily
            ),
            color = Color.White.copy(alpha = 0.44f)
        )
    }
}
