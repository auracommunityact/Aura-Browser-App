package com.example.ui.pcmode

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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.designsystem.VeyraFaviconIcon
import com.example.designsystem.VeyraLogoMark
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.settings.PcModeStore
import com.example.settings.PcPointerMode
import com.example.tabs.BrowserTab
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import java.util.Locale
import kotlin.math.roundToInt

internal val XfceTopBarBg = Color(0xE61E1E24)
internal val XfceWindowHeaderBg = Color(0xFF23232B)
internal val XfceNavBarBg = Color(0xFF1A1A22)

/**
 * Top System Panel (`30.dp` height, `#E61E1E24`):
 * - Left: 'Applications' menu button, active page/window title, Pointer Mode Quick-Switcher (Normal | Classic | Advance).
 * - Right: Wi-Fi/Network icon, Battery status, Live Digital Clock, and red Exit PC Mode power icon.
 */
@Composable
fun UbuntuTopSystemPanel(
    windowTitle: String,
    isPrivate: Boolean,
    pointerMode: PcPointerMode,
    isApplicationsOpen: Boolean,
    isNetworkOnline: Boolean,
    batteryPercent: Int,
    timeLabel: String,
    onToggleApplicationsMenu: () -> Unit,
    onSelectPointerMode: (PcPointerMode) -> Unit,
    onExitPcMode: () -> Unit
) {
    Surface(
        color = XfceTopBarBg,
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .testTag("pc_mode_top_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Applications Menu Button
                Surface(
                    onClick = onToggleApplicationsMenu,
                    shape = RoundedCornerShape(6.dp),
                    color = if (isApplicationsOpen) UbuntuOrange else Color.White.copy(alpha = 0.09f),
                    border = BorderStroke(
                        1.dp,
                        if (isApplicationsOpen) UbuntuOrange else Color.White.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier
                        .height(22.dp)
                        .testTag("pc_mode_applications_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Apps,
                            contentDescription = "Applications menu",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Applications",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White
                        )
                    }
                }

                // Active Window Title
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isPrivate) Color(0xFFBA68C8) else UbuntuOrange)
                    )
                    Text(
                        text = windowTitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = Color.White.copy(alpha = 0.90f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // 3-Tier Pointer Mode Quick-Switcher (Normal | Classic | Advance)
                Row(
                    modifier = Modifier
                        .height(22.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(7.dp))
                        .padding(2.dp)
                        .testTag("pc_mode_pointer_switcher"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Mouse,
                        contentDescription = "Pointer mode switcher",
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier
                            .padding(start = 3.dp, end = 2.dp)
                            .size(11.dp)
                    )
                    PcPointerMode.entries.forEach { mode ->
                        val selected = mode == pointerMode
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (selected) UbuntuOrange else Color.Transparent)
                                .clickable { onSelectPointerMode(mode) }
                                .padding(horizontal = 7.dp)
                                .testTag("pc_pointer_mode_${mode.storageKey}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.75f)
                            )
                        }
                    }
                }

                // System Status Tray: Wi-Fi, Battery, Clock, Exit PC Mode Power Button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = if (isNetworkOnline) Icons.Default.Wifi else Icons.Default.WifiOff,
                        contentDescription = if (isNetworkOnline) "Network connected" else "Network offline",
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
                                tint = if (batteryPercent <= 15) VeyraWarningAmber else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "$batteryPercent%",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = Color.White.copy(alpha = 0.88f)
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
                        color = Color.White
                    )
                    Box(
                        modifier = Modifier
                            .size(21.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFD32F2F))
                            .border(1.dp, Color(0xFFFF8A80).copy(alpha = 0.65f), CircleShape)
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
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        }
    }
}

/**
 * Ubuntu-style Left Vertical Dock (`52.dp` width) with New Tab, running tab favicons,
 * Bookmarks Manager, Downloads, History, Split-Screen toggle, Settings, and Cursor Sensitivity control.
 */
@Composable
fun UbuntuLeftDock(
    tabs: List<BrowserTab>,
    activeTabId: String?,
    faviconStates: Map<String, FaviconState>,
    isSplitScreen: Boolean,
    isSensitivityOpen: Boolean,
    cursorSensitivity: Float,
    onNewTab: () -> Unit,
    onSelectTab: (String) -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit,
    onToggleSplitScreen: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleSensitivityPanel: () -> Unit
) {
    Surface(
        color = Color(0xE62C001E),
        modifier = Modifier
            .width(52.dp)
            .fillMaxHeight()
            .testTag("pc_mode_left_dock")
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                DockActionButton(
                    icon = Icons.Default.Add,
                    contentDescription = "New Tab",
                    tint = Color.White,
                    bgColor = UbuntuOrange,
                    isActive = false,
                    onClick = onNewTab,
                    testTag = "pc_dock_new_tab"
                )

                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )

                // Open Tab App Icons
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(tabs, key = { it.id }) { tab ->
                        val isActive = tab.id == activeTabId
                        val domainKey = FaviconDomainKey.normalize(tab.url)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isActive) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f)
                                )
                                .border(
                                    width = if (isActive) 1.5.dp else 0.dp,
                                    color = if (isActive) UbuntuOrange else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelectTab(tab.id) }
                                .testTag("pc_dock_tab_${tab.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (tab.url.isNotBlank() && !tab.isHomePage) {
                                VeyraFaviconIcon(
                                    siteUrl = tab.url,
                                    siteTitle = tab.title,
                                    faviconState = domainKey?.let { faviconStates[it] },
                                    size = 26.dp,
                                    iconPadding = 3.dp,
                                    cornerRadius = 7.dp
                                )
                            } else {
                                VeyraLogoMark(size = 24.dp, cornerRadius = 7.dp, showBorder = false)
                            }
                            if (isActive) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .width(3.dp)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(UbuntuOrange)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )

                DockActionButton(
                    icon = Icons.Default.Bookmark,
                    contentDescription = "Bookmarks Manager",
                    tint = Color.White.copy(alpha = 0.92f),
                    bgColor = Color.White.copy(alpha = 0.08f),
                    isActive = false,
                    onClick = onOpenBookmarks,
                    testTag = "pc_dock_bookmarks"
                )
                DockActionButton(
                    icon = Icons.Default.Download,
                    contentDescription = "Downloads",
                    tint = Color.White.copy(alpha = 0.92f),
                    bgColor = Color.White.copy(alpha = 0.08f),
                    isActive = false,
                    onClick = onOpenDownloads,
                    testTag = "pc_dock_downloads"
                )
                DockActionButton(
                    icon = Icons.Default.History,
                    contentDescription = "History",
                    tint = Color.White.copy(alpha = 0.92f),
                    bgColor = Color.White.copy(alpha = 0.08f),
                    isActive = false,
                    onClick = onOpenHistory,
                    testTag = "pc_dock_history"
                )
                DockActionButton(
                    icon = Icons.Default.VerticalSplit,
                    contentDescription = "Split-Screen / Window Mode",
                    tint = if (isSplitScreen) Color.White else Color.White.copy(alpha = 0.92f),
                    bgColor = if (isSplitScreen) UbuntuOrange else Color.White.copy(alpha = 0.08f),
                    isActive = isSplitScreen,
                    onClick = onToggleSplitScreen,
                    testTag = "pc_dock_split_screen"
                )
                DockActionButton(
                    icon = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.settings_title),
                    tint = Color.White.copy(alpha = 0.92f),
                    bgColor = Color.White.copy(alpha = 0.08f),
                    isActive = false,
                    onClick = onOpenSettings,
                    testTag = "pc_dock_settings"
                )

                // Cursor Sensitivity quick-slider button
                Box(
                    modifier = Modifier
                        .size(width = 38.dp, height = 38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSensitivityOpen) UbuntuOrange else Color.White.copy(alpha = 0.10f))
                        .border(
                            width = 1.dp,
                            color = if (isSensitivityOpen) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable(onClick = onToggleSensitivityPanel)
                        .testTag("pc_dock_sensitivity"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Cursor Sensitivity",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = String.format(Locale.US, "%.1fx", cursorSensitivity),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                            color = Color.White.copy(alpha = 0.92f)
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(Color.White.copy(alpha = 0.12f))
            )
        }
    }
}

@Composable
private fun DockActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    bgColor: Color,
    isActive: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(
                width = if (isActive) 1.dp else 0.dp,
                color = if (isActive) Color.White.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Desktop Browser Window Frame Chrome:
 * - Row 1: Browser Tab Strip (titles, favicons, close buttons) + Window Controls (Minimize, Maximize/Restore, Close).
 * - Row 2: Back, Forward, Reload/Stop, Home, Desktop Address Bar (1280px simulation badge), and DevTools toggle.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UbuntuBrowserWindowChrome(
    tabs: List<BrowserTab>,
    activeTab: BrowserTab?,
    faviconStates: Map<String, FaviconState>,
    isMaximized: Boolean,
    isTerminalOpen: Boolean,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onMinimizeWindow: () -> Unit,
    onMaximizeWindow: () -> Unit,
    onCloseWindow: () -> Unit,
    onGoBack: () -> Unit,
    onGoForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onGoHome: () -> Unit,
    onAddressClick: () -> Unit,
    onAddressLongPress: () -> Unit,
    onToggleTerminal: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pc_mode_window_chrome")
    ) {
        // Desktop Tab Strip + Xfce Window Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(XfceWindowHeaderBg)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEach { tab ->
                    val isSelected = tab.id == activeTab?.id
                    val domainKey = FaviconDomainKey.normalize(tab.url)
                    Row(
                        modifier = Modifier
                            .widthIn(min = 98.dp, max = 165.dp)
                            .height(24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isSelected) XfceNavBarBg else Color.White.copy(alpha = 0.06f)
                            )
                            .border(
                                1.dp,
                                if (isSelected) UbuntuOrange.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                                RoundedCornerShape(6.dp)
                            )
                            .clickable { onSelectTab(tab.id) }
                            .padding(horizontal = 6.dp)
                            .testTag("pc_window_tab_${tab.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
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
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .clickable { onCloseTab(tab.id) }
                                .testTag("pc_window_close_tab_${tab.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close tab",
                                tint = Color.White.copy(alpha = 0.70f),
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(onClick = onNewTab)
                        .testTag("pc_window_new_tab"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "New browser tab",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            // Classic Window Controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                WindowControlDot(
                    icon = Icons.Default.Minimize,
                    contentDescription = "Minimize window",
                    bgColor = Color(0xFF47474F),
                    onClick = onMinimizeWindow,
                    testTag = "pc_mode_window_minimize"
                )
                WindowControlDot(
                    icon = Icons.Default.CropSquare,
                    contentDescription = if (isMaximized) "Restore window" else "Maximize window",
                    bgColor = Color(0xFF47474F),
                    onClick = onMaximizeWindow,
                    testTag = "pc_mode_window_maximize"
                )
                WindowControlDot(
                    icon = Icons.Default.Close,
                    contentDescription = "Close window",
                    bgColor = UbuntuOrange,
                    onClick = onCloseWindow,
                    testTag = "pc_mode_window_close"
                )
            }
        }

        // Desktop Navigation + Address Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .background(XfceNavBarBg)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            val canGoBack = activeTab?.canGoBack == true
            val canGoForward = activeTab?.canGoForward == true
            val isLoading = activeTab?.isLoading == true
            val isPrivate = activeTab?.isIncognito == true
            val isSecure = activeTab?.isSecure == true
            val url = activeTab?.url.orEmpty()

            NavBarIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                enabled = canGoBack,
                onClick = onGoBack,
                testTag = "pc_nav_back"
            )
            NavBarIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Forward",
                enabled = canGoForward,
                onClick = onGoForward,
                testTag = "pc_nav_forward"
            )
            NavBarIconButton(
                icon = if (isLoading) Icons.Default.Close else Icons.Default.Refresh,
                contentDescription = if (isLoading) "Stop" else "Reload",
                enabled = true,
                onClick = onReloadOrStop,
                testTag = "pc_nav_reload"
            )
            NavBarIconButton(
                icon = Icons.Default.Home,
                contentDescription = "Home",
                enabled = true,
                onClick = onGoHome,
                testTag = "pc_nav_home"
            )

            // Address Bar
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.White.copy(alpha = 0.09f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(13.dp))
                    .combinedClickable(
                        onClick = onAddressClick,
                        onLongClick = onAddressLongPress
                    )
                    .padding(horizontal = 10.dp)
                    .testTag("pc_mode_url_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (isPrivate) Icons.Default.Shield else if (isSecure) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = null,
                    tint = if (isSecure) VeyraSuccessGreen else VeyraWarningAmber,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = url.ifBlank { "Search or enter desktop website URL…" },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp
                    ),
                    color = if (url.isNotBlank()) Color.White else Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(UbuntuOrange.copy(alpha = 0.24f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "1280px",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontFamily = JetBrainsMonoFamily
                        ),
                        color = Color(0xFFFFD8C8)
                    )
                }
            }

            // DevTools / Terminal toggle
            NavBarIconButton(
                icon = Icons.Default.Terminal,
                contentDescription = "Toggle DevTools Terminal",
                enabled = true,
                active = isTerminalOpen,
                onClick = onToggleTerminal,
                testTag = "pc_nav_terminal"
            )
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
    }
}

@Composable
private fun NavBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    active: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) UbuntuOrange.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.06f))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = when {
                !enabled -> Color.White.copy(alpha = 0.26f)
                active -> Color.White
                else -> Color.White.copy(alpha = 0.88f)
            },
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun WindowControlDot(
    icon: ImageVector,
    contentDescription: String,
    bgColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(11.dp)
        )
    }
}

/**
 * Inline Xfce Applications Launcher Menu anchored below the top-left Applications button.
 * Stays inside the desktop root Box so PcModeInputEngine cursor clicks interact with it seamlessly.
 */
@Composable
fun ApplicationsLauncherMenu(
    isSplitScreen: Boolean,
    isTerminalOpen: Boolean,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit,
    onToggleSplitScreen: () -> Unit,
    onToggleTerminal: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitPcMode: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(99850f)
            .clickable(onClick = onDismiss)
            .testTag("pc_mode_applications_backdrop")
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xF51E1E24),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
            shadowElevation = 16.dp,
            modifier = Modifier
                .offset(x = 8.dp, y = 34.dp)
                .width(236.dp)
                .clickable(enabled = false) {}
                .testTag("pc_mode_applications_menu")
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Text(
                    text = "Xfce Applications",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = UbuntuOrange,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                LauncherMenuRow(Icons.Default.Add, "New Desktop Tab") { onDismiss(); onNewTab() }
                LauncherMenuRow(Icons.Default.Shield, "New Private Window") { onDismiss(); onNewPrivateTab() }
                LauncherMenuRow(Icons.Default.Bookmark, "Bookmarks Manager") { onDismiss(); onOpenBookmarks() }
                LauncherMenuRow(Icons.Default.Download, "Downloads") { onDismiss(); onOpenDownloads() }
                LauncherMenuRow(Icons.Default.History, "History") { onDismiss(); onOpenHistory() }
                LauncherMenuRow(
                    Icons.Default.VerticalSplit,
                    if (isSplitScreen) "Exit Split-Screen Mode" else "Split-Screen Workspace"
                ) { onDismiss(); onToggleSplitScreen() }
                LauncherMenuRow(
                    Icons.Default.Terminal,
                    if (isTerminalOpen) "Close Xfce Terminal" else "Open Xfce Terminal"
                ) { onDismiss(); onToggleTerminal() }
                LauncherMenuRow(Icons.Default.Settings, "VEYRA Settings") { onDismiss(); onOpenSettings() }
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.10f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                LauncherMenuRow(Icons.Default.PowerSettingsNew, "Exit PC Mode", tint = Color(0xFFFF8A80)) {
                    onDismiss()
                    onExitPcMode()
                }
            }
        }
    }
}

@Composable
private fun LauncherMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color = UbuntuOrange,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = Color.White
        )
    }
}

/**
 * Inline Cursor Sensitivity Popover anchored beside the Left Dock sensitivity button.
 * Includes clickable preset chips (`0.8x`..`2.5x`) and a Slider so it works via touch OR cursor.
 */
@Composable
fun DockSensitivityPopover(
    cursorSensitivity: Float,
    onSensitivityChanged: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(99840f)
            .clickable(onClick = onDismiss)
            .testTag("pc_mode_sensitivity_backdrop")
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xF51E1E24),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
            shadowElevation = 16.dp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 60.dp, y = (-12).dp)
                .width(248.dp)
                .clickable(enabled = false) {}
                .testTag("pc_mode_sensitivity_popover")
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Cursor Sensitivity",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Text(
                        text = String.format(Locale.US, "%.2fx", cursorSensitivity),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = UbuntuOrange
                    )
                }
                Slider(
                    value = cursorSensitivity,
                    onValueChange = { onSensitivityChanged((it * 20f).roundToInt() / 20f) },
                    valueRange = PcModeStore.MIN_SENSITIVITY..PcModeStore.MAX_SENSITIVITY,
                    colors = SliderDefaults.colors(
                        thumbColor = UbuntuOrange,
                        activeTrackColor = UbuntuOrange
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(0.8f, 1.2f, 1.45f, 2.0f, 2.6f).forEach { preset ->
                        val selected = kotlin.math.abs(cursorSensitivity - preset) < 0.08f
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(26.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) UbuntuOrange else Color.White.copy(alpha = 0.10f))
                                .clickable { onSensitivityChanged(preset) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.1fx", preset),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}
