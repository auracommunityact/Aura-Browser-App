package com.example.ui.pcmode

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.ViewSidebar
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.settings.PcPointerMode
import com.example.tabs.WebContextMenuRequest
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import kotlin.math.roundToInt

// Lightweight Windows 12 Fluent Glass / Mica palette (GPU-friendly translucent surfaces, zero blur lag)
internal val Win12MicaTopBg = Color(0xEE111622)
internal val Win12AcrylicToolbarBg = Color(0xF5181E2B)
internal val Win12FloatingDockBg = Color(0xEC131824)
internal val Win12SurfaceCardBg = Color(0xF619202F)
internal val Win12OmniboxBg = Color(0xFF0D111A)
internal val Win12GlassBorder = Color(0x2BFFFFFF)
internal val Win12AccentBlue = Color(0xFF60CDFF)
internal val Win12DangerRed = Color(0xFFE81123)

/**
 * Optional floating Windows 12 bottom mini-taskbar with crisp 150ms auto-hide animation on scroll.
 * Provides instant access to Tab Switcher (with Smart Tab Memory count), Split-View, Speed Boost,
 * Virtual Mouse Cursor toggle, Downloads, History, and instant Exit PC Mode.
 */
@Composable
fun Windows12FloatingTaskbar(
    visible: Boolean,
    tabCount: Int,
    suspendedTabCount: Int,
    isSplitViewEnabled: Boolean,
    isSpeedBoostEnabled: Boolean,
    pointerMode: PcPointerMode,
    onOpenTabSwitcher: () -> Unit,
    onToggleSplitView: () -> Unit,
    onToggleSpeedBoost: () -> Unit,
    onToggleVirtualCursor: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit,
    onExitPcMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) + slideInVertically(
            animationSpec = tween(160),
            initialOffsetY = { it }
        ),
        exit = fadeOut(tween(130)) + slideOutVertically(
            animationSpec = tween(140),
            targetOffsetY = { it }
        ),
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 8.dp)
            .zIndex(99450f)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Win12FloatingDockBg,
            border = BorderStroke(1.dp, Win12GlassBorder),
            shadowElevation = 16.dp,
            modifier = Modifier.testTag("win12_floating_taskbar")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 1. Tab Switcher + Smart Memory badge
                Win12TaskbarPillButton(
                    icon = Icons.Default.Tab,
                    label = if (suspendedTabCount > 0) "$tabCount · ${suspendedTabCount}z" else "$tabCount",
                    contentDescription = "Tab Switcher",
                    isActive = false,
                    accentColor = Win12AccentBlue,
                    testTag = "win12_taskbar_tabs",
                    onClick = onOpenTabSwitcher
                )

                // 2. Split-View Toggle
                Win12TaskbarPillButton(
                    icon = Icons.Default.ViewSidebar,
                    label = "Split",
                    contentDescription = "Toggle Split-View",
                    isActive = isSplitViewEnabled,
                    accentColor = Win12AccentBlue,
                    testTag = "win12_taskbar_split_view",
                    onClick = onToggleSplitView
                )

                // 3. Speed Boost (Ad/Tracker Script Blocker)
                Win12TaskbarPillButton(
                    icon = Icons.Default.Bolt,
                    label = "Boost",
                    contentDescription = "Toggle Speed Boost",
                    isActive = isSpeedBoostEnabled,
                    accentColor = VeyraSuccessGreen,
                    testTag = "win12_taskbar_speed_boost",
                    onClick = onToggleSpeedBoost
                )

                // 4. Optional Virtual Mouse Cursor Quick Toggle
                val cursorOn = pointerMode != PcPointerMode.NORMAL
                Win12TaskbarPillButton(
                    icon = Icons.Default.Mouse,
                    label = if (cursorOn) "Cursor" else "Touch",
                    contentDescription = "Toggle Virtual Mouse Cursor",
                    isActive = cursorOn,
                    accentColor = Win12AccentBlue,
                    testTag = "win12_taskbar_cursor_toggle",
                    onClick = onToggleVirtualCursor
                )

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(Color.White.copy(alpha = 0.14f))
                )

                // 5. Downloads
                Win12TaskbarIconOnlyButton(
                    icon = Icons.Default.Download,
                    contentDescription = "Downloads",
                    testTag = "win12_taskbar_downloads",
                    onClick = onOpenDownloads
                )

                // 6. History
                Win12TaskbarIconOnlyButton(
                    icon = Icons.Default.History,
                    contentDescription = "History",
                    testTag = "win12_taskbar_history",
                    onClick = onOpenHistory
                )

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(Color.White.copy(alpha = 0.14f))
                )

                // 7. Exit PC Mode
                Win12TaskbarPillButton(
                    icon = Icons.Default.PowerSettingsNew,
                    label = "Mobile",
                    contentDescription = "Switch to Mobile Mode",
                    isActive = false,
                    accentColor = Color(0xFFFF8A80),
                    tintOverride = Color(0xFFFF8A80),
                    testTag = "win12_taskbar_exit_pc",
                    onClick = onExitPcMode
                )
            }
        }
    }
}

@Composable
private fun Win12TaskbarPillButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    isActive: Boolean,
    accentColor: Color,
    tintOverride: Color? = null,
    testTag: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .height(30.dp)
            .clip(shape)
            .background(
                if (isActive) accentColor.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.04f)
            )
            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.14f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tintOverride ?: if (isActive) accentColor else Color.White.copy(alpha = 0.86f),
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                fontFamily = JetBrainsMonoFamily
            ),
            color = tintOverride ?: if (isActive) accentColor else Color.White.copy(alpha = 0.88f),
            maxLines = 1
        )
    }
}

@Composable
private fun Win12TaskbarIconOnlyButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.04f))
            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.14f), shape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = 0.86f),
            modifier = Modifier.size(15.dp)
        )
    }
}

/**
 * Windows 12 Fluent Glass Desktop Context Menu triggered by either virtual right-click or
 * long-pressing any link/image/webpage in PC Mode.
 * Supports: Open link in new desktop tab, Copy link address, Save image, Back/Forward/Reload,
 * Copy/Paste, View Page Source, and Inspect / DevTools.
 */
@Composable
fun Windows12ContextMenuPopup(
    visible: Boolean,
    anchorX: Float,
    anchorY: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    webContextRequest: WebContextMenuRequest?,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onOpenLinkInNewDesktopTab: (String) -> Unit,
    onCopyLinkAddress: (String) -> Unit,
    onSaveImage: (String) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onViewSource: () -> Unit,
    onInspectDevTools: () -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val menuWidthPx = with(density) { 256.dp.toPx() }
    val estimatedHeightPx = with(density) {
        var h = 232.dp
        if (!webContextRequest?.linkUri.isNullOrBlank()) h += 80.dp
        if (webContextRequest?.isImage == true && !webContextRequest.mediaUri.isNullOrBlank()) h += 44.dp
        h.toPx()
    }

    val clampedX = anchorX.coerceIn(12f, (viewportWidthPx - menuWidthPx - 12f).coerceAtLeast(12f))
    val clampedY = anchorY.coerceIn(82f, (viewportHeightPx - estimatedHeightPx - 16f).coerceAtLeast(82f))

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)) + scaleIn(
            initialScale = 0.94f,
            transformOrigin = TransformOrigin(0f, 0f),
            animationSpec = tween(140)
        ),
        exit = fadeOut(tween(110)) + scaleOut(
            targetScale = 0.95f,
            transformOrigin = TransformOrigin(0f, 0f),
            animationSpec = tween(110)
        ),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(99870f)
    ) {
        CompositionLocalProvider(LocalCursorUiLayer provides CursorUiLayer.DROPDOWN_MENU) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onDismiss)
                    .testTag("win12_context_menu_backdrop")
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Win12SurfaceCardBg,
                    border = BorderStroke(1.dp, Win12GlassBorder),
                    shadowElevation = 22.dp,
                    modifier = Modifier
                        .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                        .width(256.dp)
                        .clickable(enabled = false) {}
                        .testTag("win12_context_menu_popup")
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        // Link actions when right-clicking / long-pressing a link
                        val linkUri = webContextRequest?.linkUri?.takeIf { it.isNotBlank() }
                        if (linkUri != null) {
                            Text(
                                text = linkUri,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontFamily = JetBrainsMonoFamily
                                ),
                                color = Win12AccentBlue.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                            )
                            Win12ContextMenuItem(
                                icon = Icons.Default.OpenInNew,
                                label = "Open link in new desktop tab",
                                accentTint = Win12AccentBlue,
                                testTag = "win12_ctx_open_link_tab",
                                onClick = {
                                    onDismiss()
                                    onOpenLinkInNewDesktopTab(linkUri)
                                }
                            )
                            Win12ContextMenuItem(
                                icon = Icons.Default.Link,
                                label = "Copy link address",
                                testTag = "win12_ctx_copy_link",
                                onClick = {
                                    onDismiss()
                                    onCopyLinkAddress(linkUri)
                                }
                            )
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.10f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }

                        // Image actions when right-clicking / long-pressing an image
                        val mediaUri = webContextRequest?.mediaUri?.takeIf { it.isNotBlank() }
                        if (webContextRequest?.isImage == true && mediaUri != null) {
                            Win12ContextMenuItem(
                                icon = Icons.Default.Image,
                                label = "Save image",
                                accentTint = VeyraSuccessGreen,
                                testTag = "win12_ctx_save_image",
                                onClick = {
                                    onDismiss()
                                    onSaveImage(mediaUri)
                                }
                            )
                            if (mediaUri != linkUri) {
                                Win12ContextMenuItem(
                                    icon = Icons.Default.OpenInNew,
                                    label = "Open image in new desktop tab",
                                    testTag = "win12_ctx_open_image_tab",
                                    onClick = {
                                        onDismiss()
                                        onOpenLinkInNewDesktopTab(mediaUri)
                                    }
                                )
                            }
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.10f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }

                        // Compact quick navigation bar (Back, Forward, Reload)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Win12ContextQuickIcon(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                enabled = canGoBack,
                                testTag = "win12_ctx_back",
                                onClick = { onDismiss(); onBack() }
                            )
                            Win12ContextQuickIcon(
                                icon = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Forward",
                                enabled = canGoForward,
                                testTag = "win12_ctx_forward",
                                onClick = { onDismiss(); onForward() }
                            )
                            Win12ContextQuickIcon(
                                icon = Icons.Default.Refresh,
                                contentDescription = "Reload",
                                enabled = true,
                                testTag = "win12_ctx_reload",
                                onClick = { onDismiss(); onReload() }
                            )
                        }

                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        Win12ContextMenuItem(
                            icon = Icons.Default.ContentCopy,
                            label = "Copy",
                            shortcut = "Ctrl+C",
                            testTag = "win12_ctx_copy",
                            onClick = { onDismiss(); onCopy() }
                        )
                        Win12ContextMenuItem(
                            icon = Icons.Default.ContentPaste,
                            label = "Paste",
                            shortcut = "Ctrl+V",
                            testTag = "win12_ctx_paste",
                            onClick = { onDismiss(); onPaste() }
                        )

                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        Win12ContextMenuItem(
                            icon = Icons.Default.Code,
                            label = "View Page Source",
                            shortcut = "Ctrl+U",
                            testTag = "win12_ctx_view_source",
                            onClick = { onDismiss(); onViewSource() }
                        )
                        Win12ContextMenuItem(
                            icon = Icons.Default.Terminal,
                            label = "Inspect / DevTools",
                            shortcut = "F12",
                            accentTint = Win12AccentBlue,
                            testTag = "win12_ctx_inspect",
                            onClick = { onDismiss(); onInspectDevTools() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Win12ContextQuickIcon(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .then(
                if (enabled) {
                    Modifier.pcCursorHoverHighlight(Color.White.copy(alpha = 0.14f), CircleShape)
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
            tint = if (enabled) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.25f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun Win12ContextMenuItem(
    icon: ImageVector,
    label: String,
    shortcut: String = "",
    accentTint: Color = Color.White.copy(alpha = 0.86f),
    testTag: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(shape)
            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.13f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accentTint,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            ),
            color = Color.White.copy(alpha = 0.94f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (shortcut.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = shortcut,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontFamily = JetBrainsMonoFamily
                ),
                color = Color.White.copy(alpha = 0.44f)
            )
        }
    }
}
