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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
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
import com.example.settings.BrowserInputMode
import com.example.settings.PcPointerMode
import com.example.tabs.BrowserTab
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraPrivateAccent
import com.example.ui.theme.VeyraPrivateBackground
import com.example.ui.theme.VeyraPrivateSurface
import com.example.ui.theme.VeyraPrivateSurfaceHigh
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber

internal val DesktopTabStripBg = Win12MicaTopBg
internal val DesktopToolbarBg = Win12AcrylicToolbarBg
internal val DesktopOmniboxBg = Win12OmniboxBg
internal val DesktopPopupBg = Win12SurfaceCardBg
internal val DesktopAccentBlue = Win12AccentBlue
internal val DesktopIncognitoTabStripBg = VeyraPrivateBackground
internal val DesktopIncognitoToolbarBg = VeyraPrivateSurface
internal val DesktopIncognitoOmniboxBg = VeyraPrivateSurfaceHigh
internal val DesktopIncognitoAccent = VeyraPrivateAccent

/**
 * Windows 12 Fluent Glass Top Browser Chrome (lightweight Mica/Acrylic translucent chrome,
 * crisp 120–160ms transitions, zero heavy blur lag):
 * - Row 1 (`35.dp`): Rounded Desktop Tab Strip (favicons, titles, suspended dot, close `×`, `+`),
 *   compact status indicators, and Windows 12 Window Controls (`—`, `□`, `×`).
 * - Row 2 (`42.dp`): Back, Forward, Reload, Home, Compact Omnibox with HTTPS lock, Bookmark star,
 *   interactive Zoom Level indicator (`100%` + quick `75%/100%/125%` presets), Speed Boost badge,
 *   sleek PC Mode toggle badge, Mouse/KB quick pills, and Three-Line Hamburger Menu (`☰`).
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
    inputMode: BrowserInputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
    hasExternalMouseConnected: Boolean = false,
    isTouchpadPanelActive: Boolean = false,
    isNetworkOnline: Boolean,
    batteryPercent: Int,
    timeLabel: String,
    pageZoomPercent: Int = 100,
    isSpeedBoostEnabled: Boolean = true,
    isSplitViewEnabled: Boolean = false,
    isFullscreen: Boolean = false,
    isTaskbarVisible: Boolean = true,
    onPageZoomChanged: (Int) -> Unit = {},
    onToggleSpeedBoost: () -> Unit = {},
    onToggleSplitView: () -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
    onToggleTaskbarVisibility: () -> Unit = {},
    onToggleTouchpadPanel: () -> Unit = {},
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
    onExitPcMode: () -> Unit,
    onTogglePrivateMode: (Boolean) -> Unit = {}
) {
    var showZoomPresets by remember { mutableStateOf(false) }
    val isIncognitoChrome = activeTab?.isIncognito == true
    val activeTabStripBg = if (isIncognitoChrome) DesktopIncognitoTabStripBg else DesktopTabStripBg
    val activeToolbarBg = if (isIncognitoChrome) DesktopIncognitoToolbarBg else DesktopToolbarBg
    val activeOmniboxBg = if (isIncognitoChrome) DesktopIncognitoOmniboxBg else DesktopOmniboxBg
    val activeAccent = if (isIncognitoChrome) DesktopIncognitoAccent else DesktopAccentBlue

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(activeTabStripBg, activeToolbarBg)
                )
            )
            .testTag("pc_mode_desktop_top_chrome")
    ) {
        // ROW 1: Windows 12 Fluent Mica Tab Strip + Window Controls (—, □, ×)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(35.dp)
                .background(activeTabStripBg)
                .padding(start = 8.dp, end = 6.dp, top = 4.dp),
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
                    key(tab.id) {
                        val isSelected = tab.id == activeTab?.id
                        val domainKey = FaviconDomainKey.normalize(tab.url)
                        val tabShape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
                        val tabAccent = if (tab.isIncognito) DesktopIncognitoAccent else Win12AccentBlue
                        Row(
                            modifier = Modifier
                                .widthIn(min = 108.dp, max = 186.dp)
                                .height(31.dp)
                                .clip(tabShape)
                                .background(
                                    when {
                                        isSelected -> activeToolbarBg
                                        tab.isIncognito -> DesktopIncognitoAccent.copy(alpha = 0.08f)
                                        else -> Color.White.copy(alpha = 0.045f)
                                    }
                                )
                                .pcCursorHoverHighlight(
                                    hoverColor = if (isSelected) Color.Transparent else Color.White.copy(alpha = 0.11f),
                                    shape = tabShape
                                )
                                .then(
                                    if (isSelected) {
                                        Modifier.border(
                                            width = 1.dp,
                                            color = tabAccent.copy(alpha = 0.55f),
                                            shape = tabShape
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { onSelectTab(tab.id) }
                                .padding(horizontal = 8.dp)
                                .testTag("pc_window_tab_${tab.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (tab.isIncognito) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "Incognito tab",
                                    tint = DesktopIncognitoAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            } else if (tab.url.isNotBlank() && !tab.isHomePage) {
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
                                color = when {
                                    isSelected -> Color.White
                                    tab.isSuspended -> Color.White.copy(alpha = 0.48f)
                                    else -> Color.White.copy(alpha = 0.76f)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            // Smart Memory indicator for frozen background tabs
                            if (tab.isSuspended && !isSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Win12AccentBlue.copy(alpha = 0.65f))
                                )
                            }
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

            // Right Compact Status & Windows 12 Window Controls (—, □, ×)
            Row(
                modifier = Modifier.padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Windowed Tab Switcher Pill
                Surface(
                    onClick = onOpenTabSwitcher,
                    shape = RoundedCornerShape(7.dp),
                    color = Color.White.copy(alpha = 0.07f),
                    border = BorderStroke(1.dp, Win12GlassBorder),
                    modifier = Modifier
                        .height(22.dp)
                        .pcCursorHoverHighlight(Color.White.copy(alpha = 0.16f), RoundedCornerShape(7.dp))
                        .testTag("pc_mode_tab_switcher_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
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

                // Active Input Mode Quick Pill -> opens Four-Mode Input & Touchpad Settings Modal
                val modeBadgeLabel = when (inputMode) {
                    BrowserInputMode.TOUCH_MOBILE -> "Mobile"
                    BrowserInputMode.PC_TOUCHSCREEN -> "PC Touch"
                    BrowserInputMode.PC_VIRTUAL_TOUCHPAD -> "Touchpad"
                    BrowserInputMode.EXTERNAL_MOUSE -> "USB/BT Mouse"
                }
                val isHighlightedMode = inputMode == BrowserInputMode.PC_VIRTUAL_TOUCHPAD ||
                    inputMode == BrowserInputMode.EXTERNAL_MOUSE
                Surface(
                    onClick = onOpenMouseSettings,
                    shape = RoundedCornerShape(7.dp),
                    color = if (isHighlightedMode) {
                        DesktopAccentBlue.copy(alpha = 0.18f)
                    } else {
                        Color.White.copy(alpha = 0.07f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isHighlightedMode) {
                            DesktopAccentBlue.copy(alpha = 0.55f)
                        } else {
                            Win12GlassBorder
                        }
                    ),
                    modifier = Modifier
                        .height(22.dp)
                        .pcCursorHoverHighlight(DesktopAccentBlue.copy(alpha = 0.25f), RoundedCornerShape(7.dp))
                        .testTag("pc_mode_mouse_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (inputMode == BrowserInputMode.PC_TOUCHSCREEN) {
                                Icons.Default.TouchApp
                            } else {
                                Icons.Default.Mouse
                            },
                            contentDescription = "Input Mode & Mouse Settings",
                            tint = if (isHighlightedMode) DesktopAccentBlue else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = modeBadgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White.copy(alpha = 0.92f)
                        )
                        if (hasExternalMouseConnected) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(VeyraSuccessGreen)
                                    .testTag("pc_mode_external_mouse_dot")
                            )
                        }
                    }
                }

                // 1-Tap Virtual PC Keyboard Quick Pill
                Surface(
                    onClick = onToggleVirtualKeyboard,
                    shape = RoundedCornerShape(7.dp),
                    color = if (isVirtualKeyboardOpen) {
                        VeyraSuccessGreen.copy(alpha = 0.22f)
                    } else {
                        Color.White.copy(alpha = 0.07f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isVirtualKeyboardOpen) {
                            VeyraSuccessGreen.copy(alpha = 0.68f)
                        } else {
                            Win12GlassBorder
                        }
                    ),
                    modifier = Modifier
                        .height(22.dp)
                        .pcCursorHoverHighlight(DesktopAccentBlue.copy(alpha = 0.22f), RoundedCornerShape(7.dp))
                        .testTag("pc_mode_top_keyboard_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 5.dp),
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

                // Windows 12 Window Controls: Minimize/Taskbar (—), Maximize/Fullscreen (□), Close/Exit (×)
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(14.dp)
                        .background(Color.White.copy(alpha = 0.14f))
                )
                Win12CaptionButton(
                    icon = Icons.Default.Remove,
                    contentDescription = if (isTaskbarVisible) "Hide bottom mini-taskbar" else "Show bottom mini-taskbar",
                    hoverColor = Color.White.copy(alpha = 0.16f),
                    testTag = "win12_window_minimize",
                    onClick = onToggleTaskbarVisibility
                )
                Win12CaptionButton(
                    icon = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.CropSquare,
                    contentDescription = if (isFullscreen) "Restore window" else "Maximize fullscreen",
                    hoverColor = Color.White.copy(alpha = 0.16f),
                    testTag = "win12_window_maximize",
                    onClick = onToggleFullscreen
                )
                Win12CaptionButton(
                    icon = Icons.Default.Close,
                    contentDescription = stringResource(R.string.pc_mode_exit_button),
                    hoverColor = Win12DangerRed,
                    baseColor = Win12DangerRed.copy(alpha = 0.22f),
                    testTag = "pc_mode_top_exit_power",
                    onClick = onExitPcMode
                )
            }
        }

        // ROW 2: Fluent Acrylic Navigation Toolbar + Omnibox + Incognito Toggle + Zoom Presets + Speed Boost + PC Mode Badge + Menu (`☰`)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .background(activeToolbarBg)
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

            // Compact Windows 12 Fluent Omnibox Address Bar
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(31.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(activeOmniboxBg)
                    .border(
                        width = 1.dp,
                        color = when {
                            isOmniboxFocused -> activeAccent.copy(alpha = 0.90f)
                            isPrivate -> DesktopIncognitoAccent.copy(alpha = 0.55f)
                            else -> Win12GlassBorder
                        },
                        shape = RoundedCornerShape(16.dp)
                    )
                    .pcCursorZone(PcCursorType.TEXT)
                    .combinedClickable(
                        onClick = { omniboxFocusRequester.requestFocus() },
                        onLongClick = onAddressLongPress
                    )
                    .padding(horizontal = 10.dp)
                    .testTag("pc_mode_url_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                        isPrivate -> DesktopIncognitoAccent
                        !hasWebUrl -> DesktopAccentBlue
                        isSecure -> VeyraSuccessGreen
                        else -> VeyraWarningAmber
                    },
                    modifier = Modifier.size(14.dp)
                )

                Box(modifier = Modifier.weight(1f)) {
                    if (omniboxValue.text.isEmpty()) {
                        Text(
                            text = if (isPrivate) "Search in Incognito or enter URL" else "Search the web or enter URL",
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

                // Interactive Zoom Level Indicator (100% + tap for 75% / 100% / 125% quick presets)
                Surface(
                    onClick = { showZoomPresets = !showZoomPresets },
                    shape = RoundedCornerShape(6.dp),
                    color = if (showZoomPresets || pageZoomPercent != 100) {
                        DesktopAccentBlue.copy(alpha = 0.20f)
                    } else {
                        Color.White.copy(alpha = 0.08f)
                    },
                    modifier = Modifier
                        .height(21.dp)
                        .pcCursorHoverHighlight(DesktopAccentBlue.copy(alpha = 0.25f), RoundedCornerShape(6.dp))
                        .testTag("pc_mode_zoom_indicator")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${pageZoomPercent}%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = JetBrainsMonoFamily
                            ),
                            color = if (pageZoomPercent != 100 || showZoomPresets) DesktopAccentBlue else Color.White.copy(alpha = 0.84f)
                        )
                    }
                }

                if (hasWebUrl) {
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

            // 1-Tap Private / Incognito Mode Toggle Pill (Private mode = Incognito mode)
            Surface(
                onClick = { onTogglePrivateMode(!isPrivate) },
                shape = RoundedCornerShape(8.dp),
                color = if (isPrivate) {
                    DesktopIncognitoAccent.copy(alpha = 0.24f)
                } else {
                    Color.White.copy(alpha = 0.06f)
                },
                border = BorderStroke(
                    1.dp,
                    if (isPrivate) DesktopIncognitoAccent.copy(alpha = 0.72f) else Win12GlassBorder
                ),
                modifier = Modifier
                    .height(28.dp)
                    .pcCursorHoverHighlight(DesktopIncognitoAccent.copy(alpha = 0.26f), RoundedCornerShape(8.dp))
                    .testTag("pc_mode_incognito_toggle_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = if (isPrivate) "Turn off Private Incognito mode" else "Turn on Private Incognito mode",
                        tint = if (isPrivate) DesktopIncognitoAccent else Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (isPrivate) "Incognito" else "Private",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = if (isPrivate) FontWeight.Bold else FontWeight.SemiBold
                        ),
                        color = if (isPrivate) DesktopIncognitoAccent else Color.White.copy(alpha = 0.78f)
                    )
                }
            }

            // Quick Speed Boost Indicator Pill (tracker & ad-script blocking)
            Surface(
                onClick = onToggleSpeedBoost,
                shape = RoundedCornerShape(8.dp),
                color = if (isSpeedBoostEnabled) {
                    VeyraSuccessGreen.copy(alpha = 0.16f)
                } else {
                    Color.White.copy(alpha = 0.06f)
                },
                border = BorderStroke(
                    1.dp,
                    if (isSpeedBoostEnabled) VeyraSuccessGreen.copy(alpha = 0.50f) else Win12GlassBorder
                ),
                modifier = Modifier
                    .height(28.dp)
                    .pcCursorHoverHighlight(VeyraSuccessGreen.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
                    .testTag("pc_mode_speed_boost_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = if (isSpeedBoostEnabled) "Speed Boost On" else "Speed Boost Off",
                        tint = if (isSpeedBoostEnabled) VeyraSuccessGreen else Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (isSpeedBoostEnabled) "Fast" else "Std",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (isSpeedBoostEnabled) VeyraSuccessGreen else Color.White.copy(alpha = 0.65f)
                    )
                }
            }

            // Sleek PC Mode Active Toggle Badge (1-tap seamless switch back to Mobile Mode)
            Surface(
                onClick = onExitPcMode,
                shape = RoundedCornerShape(8.dp),
                color = DesktopAccentBlue.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, DesktopAccentBlue.copy(alpha = 0.52f)),
                modifier = Modifier
                    .height(28.dp)
                    .pcCursorHoverHighlight(DesktopAccentBlue.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                    .testTag("pc_mode_active_toggle_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DesktopWindows,
                        contentDescription = "PC Mode Active — tap to switch to Mobile Mode",
                        tint = DesktopAccentBlue,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "PC",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JetBrainsMonoFamily
                        ),
                        color = Color.White
                    )
                }
            }

            // Dedicated Full-Screen Virtual Touchpad Icon Button in PC Mode Toolbar
            DesktopToolbarIconButton(
                icon = Icons.Default.TouchApp,
                contentDescription = if (isTouchpadPanelActive) {
                    "Exit Full-Screen Virtual Touchpad"
                } else {
                    "Open Full-Screen Virtual Touchpad"
                },
                enabled = true,
                active = isTouchpadPanelActive,
                onClick = onToggleTouchpadPanel,
                testTag = "pc_mode_toolbar_touchpad_button"
            )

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

        // Expandable Inline Zoom Preset Strip (75% / 100% / 125% + fine - / +)
        AnimatedVisibility(
            visible = showZoomPresets,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(110))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Win12MicaTopBg)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
                    .testTag("pc_mode_zoom_preset_strip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Desktop Scale",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = Color.White.copy(alpha = 0.72f)
                )
                Spacer(Modifier.width(4.dp))
                ZoomControlChip(
                    label = "−",
                    selected = false,
                    testTag = "pc_zoom_minus",
                    onClick = { onPageZoomChanged((pageZoomPercent - 10).coerceIn(50, 200)) }
                )
                DesktopSpoofInjector.DESKTOP_ZOOM_PRESETS.forEach { preset ->
                    ZoomControlChip(
                        label = "${preset}%",
                        selected = pageZoomPercent == preset,
                        testTag = "pc_zoom_preset_$preset",
                        onClick = { onPageZoomChanged(preset) }
                    )
                }
                ZoomControlChip(
                    label = "+",
                    selected = false,
                    testTag = "pc_zoom_plus",
                    onClick = { onPageZoomChanged((pageZoomPercent + 10).coerceIn(50, 200)) }
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "Pinch-to-zoom enabled",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontFamily = JetBrainsMonoFamily
                    ),
                    color = DesktopAccentBlue.copy(alpha = 0.75f)
                )
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable { showZoomPresets = false },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Zoom Bar",
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
    }
}

@Composable
private fun ZoomControlChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(7.dp),
        color = if (selected) DesktopAccentBlue.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f),
        border = BorderStroke(
            1.dp,
            if (selected) DesktopAccentBlue.copy(alpha = 0.7f) else Win12GlassBorder
        ),
        modifier = Modifier
            .height(24.dp)
            .pcCursorHoverHighlight(DesktopAccentBlue.copy(alpha = 0.20f), RoundedCornerShape(7.dp))
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = JetBrainsMonoFamily
                ),
                color = if (selected) DesktopAccentBlue else Color.White.copy(alpha = 0.90f)
            )
        }
    }
}

@Composable
private fun Win12CaptionButton(
    icon: ImageVector,
    contentDescription: String,
    hoverColor: Color,
    baseColor: Color = Color.White.copy(alpha = 0.05f),
    testTag: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(width = 24.dp, height = 22.dp)
            .clip(shape)
            .background(baseColor)
            .pcCursorHoverHighlight(hoverColor, shape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = 0.90f),
            modifier = Modifier.size(12.dp)
        )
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
 * Compact, Windows 12 Fluent Glass Floating Popup Dropdown Menu anchored to the top-right corner
 * right below the Three-Line Hamburger Menu button.
 */
@Composable
fun DesktopHamburgerMenuPopup(
    visible: Boolean,
    tabCount: Int,
    isTerminalOpen: Boolean,
    isSplitViewEnabled: Boolean = false,
    isSpeedBoostEnabled: Boolean = true,
    pageZoomPercent: Int = 100,
    onPageZoomChanged: (Int) -> Unit = {},
    onToggleSplitView: () -> Unit = {},
    onToggleSpeedBoost: () -> Unit = {},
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
    onDismiss: () -> Unit,
    isPrivateModeActive: Boolean = false,
    incognitoTabCount: Int = 0,
    onTogglePrivateMode: (Boolean) -> Unit = { if (it) onNewPrivateTab() },
    onEndIncognitoSession: () -> Unit = {},
    onOpenGhostControlCenter: () -> Unit = {},
    onExecuteGhostPanic: () -> Unit = {},
    onOpenPrivateStorage: () -> Unit = {},
    onSavePageToPrivateStorage: () -> Unit = {}
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(130)) + scaleIn(
            initialScale = 0.94f,
            transformOrigin = TransformOrigin(1f, 0f),
            animationSpec = tween(150)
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
                    shape = RoundedCornerShape(14.dp),
                    color = if (isPrivateModeActive) DesktopIncognitoToolbarBg else DesktopPopupBg,
                    border = BorderStroke(
                        1.dp,
                        if (isPrivateModeActive) DesktopIncognitoAccent.copy(alpha = 0.50f) else Win12GlassBorder
                    ),
                    shadowElevation = 22.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 79.dp, end = 10.dp, bottom = 12.dp)
                        .width(284.dp)
                        .heightIn(max = 480.dp)
                        .clickable(enabled = false) {}
                        .testTag("pc_mode_hamburger_menu_popup")
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp)
                    ) {
                        DesktopDropdownItem(
                            icon = Icons.Default.Add,
                            label = "New Tab",
                            shortcut = "Ctrl+T",
                            testTag = "pc_menu_new_tab",
                            onClick = { onDismiss(); onNewTab() }
                        )
                        DesktopDropdownItem(
                            icon = Icons.Default.Shield,
                            label = if (isPrivateModeActive) "Private / Incognito: ON" else "Private / Incognito: OFF",
                            shortcut = if (isPrivateModeActive) "Exit" else "Toggle",
                            accentTint = if (isPrivateModeActive) DesktopIncognitoAccent else Color.White.copy(alpha = 0.85f),
                            testTag = "pc_menu_toggle_private_mode",
                            onClick = { onDismiss(); onTogglePrivateMode(!isPrivateModeActive) }
                        )
                        DesktopDropdownItem(
                            icon = Icons.Default.Shield,
                            label = "New Private (Incognito) Window",
                            shortcut = "Ctrl+Shift+N",
                            accentTint = DesktopIncognitoAccent,
                            testTag = "pc_menu_private_tab",
                            onClick = { onDismiss(); onNewPrivateTab() }
                        )
                        if (incognitoTabCount > 0) {
                            DesktopDropdownItem(
                                icon = Icons.Default.Close,
                                label = "Ghost Panic — Wipe Temp Session ($incognitoTabCount)",
                                shortcut = "Panic",
                                accentTint = Color(0xFFFF6B8A),
                                testTag = "pc_menu_end_incognito_session",
                                onClick = { onDismiss(); onExecuteGhostPanic(); onEndIncognitoSession() }
                            )
                        }
                        DesktopDropdownItem(
                            icon = Icons.Default.Security,
                            label = "VEYRA Ghost Control Center",
                            shortcut = "Ghost",
                            accentTint = DesktopIncognitoAccent,
                            testTag = "pc_menu_ghost_control_center",
                            onClick = { onDismiss(); onOpenGhostControlCenter() }
                        )
                        DesktopDropdownItem(
                            icon = Icons.Default.Folder,
                            label = "VEYRA Private Storage",
                            shortcut = "Vault",
                            accentTint = DesktopAccentBlue,
                            testTag = "pc_menu_private_storage",
                            onClick = { onDismiss(); onOpenPrivateStorage() }
                        )
                        DesktopDropdownItem(
                            icon = Icons.Default.Download,
                            label = "Save Page to Private Storage",
                            shortcut = "Encrypt",
                            accentTint = DesktopAccentBlue,
                            testTag = "pc_menu_save_page_private",
                            onClick = { onDismiss(); onSavePageToPrivateStorage() }
                        )
                        DesktopDropdownItem(
                            icon = Icons.Default.Tab,
                            label = "Open Tabs ($tabCount)",
                            shortcut = "Ctrl+Tab",
                            testTag = "pc_menu_tab_switcher",
                            onClick = { onDismiss(); onOpenTabSwitcher() }
                        )
                        DesktopDropdownItem(
                            icon = Icons.Default.ViewSidebar,
                            label = if (isSplitViewEnabled) "Close Split-View" else "Split-View Screen",
                            shortcut = "Win+Left",
                            accentTint = if (isSplitViewEnabled) DesktopAccentBlue else Color.White.copy(alpha = 0.85f),
                            testTag = "pc_menu_split_view",
                            onClick = { onDismiss(); onToggleSplitView() }
                        )

                        // Inline Zoom row inside menu (Chrome / Edge style)
                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "Zoom",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = Color.White.copy(alpha = 0.86f),
                                modifier = Modifier.weight(1f)
                            )
                            DesktopSpoofInjector.DESKTOP_ZOOM_PRESETS.forEach { preset ->
                                ZoomControlChip(
                                    label = "${preset}%",
                                    selected = pageZoomPercent == preset,
                                    testTag = "pc_menu_zoom_$preset",
                                    onClick = { onPageZoomChanged(preset) }
                                )
                            }
                        }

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
                            icon = Icons.Default.Bolt,
                            label = if (isSpeedBoostEnabled) "Speed Boost: ON" else "Speed Boost: OFF",
                            shortcut = "AdBlock",
                            accentTint = if (isSpeedBoostEnabled) VeyraSuccessGreen else Color.White.copy(alpha = 0.65f),
                            testTag = "pc_menu_speed_boost",
                            onClick = { onDismiss(); onToggleSpeedBoost() }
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
                            label = "Switch to Mobile Mode",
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
            .padding(horizontal = 10.dp, vertical = 7.dp)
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
