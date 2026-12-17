package com.example.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ChromeReaderMode
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.VeyraChromeBlue

/**
 * Exact Material 3 browser 3-dot overflow popup menu:
 * - Top 5-icon action bar: Forward, Bookmark Star, Download, Page Info (i), Reload / Stop
 * - Exact 10 menu items in canonical order:
 *   1. New tab
 *   2. New Incognito tab
 *   3. History
 *   4. Downloads
 *   5. Bookmarks
 *   6. Recent tabs
 *   7. Share
 *   8. Find in page
 *   9. Desktop site (checkbox toggle)
 *   10. Settings
 */
@Composable
fun ChromeOverflowMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    canGoForward: Boolean,
    isBookmarked: Boolean,
    isLoading: Boolean,
    isDesktopMode: Boolean,
    isOnWebPage: Boolean,
    onGoForward: () -> Unit,
    onToggleBookmark: () -> Unit,
    onDownloadPage: () -> Unit,
    onOpenPageInfo: () -> Unit,
    onReloadOrStop: () -> Unit,
    onNewTab: () -> Unit,
    onNewIncognitoTab: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenRecentTabs: () -> Unit,
    onShare: () -> Unit,
    onFindInPage: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onOpenSettings: () -> Unit,
    isReadingModeActive: Boolean = false,
    onToggleReadingMode: () -> Unit = {},
    onOpenAiAssistant: (() -> Unit)? = null,
    onSummarizePageWithAi: (() -> Unit)? = null,
    onAskAiAboutPage: (() -> Unit)? = null,
    onExplainSelectedTextWithAi: (() -> Unit)? = null,
    onTranslateSelectedTextWithAi: (() -> Unit)? = null
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = DpOffset(x = (-8).dp, y = 2.dp),
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 8.dp,
        modifier = Modifier
            .width(268.dp)
            .testTag("chrome_overflow_menu")
    ) {
        // Top 5-Icon Action Row: Forward | Bookmark | Download | Info | Reload
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .testTag("chrome_menu_top_icon_bar"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    onDismiss()
                    onGoForward()
                },
                enabled = canGoForward,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("chrome_menu_action_forward")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Forward",
                    tint = if (canGoForward) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    },
                    modifier = Modifier.size(21.dp)
                )
            }

            IconButton(
                onClick = {
                    onDismiss()
                    onToggleBookmark()
                },
                enabled = isOnWebPage,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("chrome_menu_action_bookmark")
            ) {
                Icon(
                    imageVector = if (isBookmarked) Icons.Default.Star else Icons.Default.StarOutline,
                    contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark page",
                    tint = when {
                        !isOnWebPage -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        isBookmarked -> VeyraChromeBlue
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.size(22.dp)
                )
            }

            IconButton(
                onClick = {
                    onDismiss()
                    onDownloadPage()
                },
                enabled = isOnWebPage,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("chrome_menu_action_download")
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "Download page",
                    tint = if (isOnWebPage) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    },
                    modifier = Modifier.size(21.dp)
                )
            }

            IconButton(
                onClick = {
                    onDismiss()
                    onOpenPageInfo()
                },
                enabled = isOnWebPage,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("chrome_menu_action_info")
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Page info",
                    tint = if (isOnWebPage) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    },
                    modifier = Modifier.size(21.dp)
                )
            }

            IconButton(
                onClick = {
                    onDismiss()
                    onReloadOrStop()
                },
                enabled = isOnWebPage,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("chrome_menu_action_reload")
            ) {
                Icon(
                    imageVector = if (isLoading) Icons.Default.Close else Icons.Default.Refresh,
                    contentDescription = if (isLoading) "Stop loading" else "Reload page",
                    tint = if (isOnWebPage) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    },
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Column(modifier = Modifier.fillMaxWidth()) {
            ChromeMenuItemRow(
                icon = Icons.Default.AddBox,
                label = "New tab",
                testTag = "chrome_menu_new_tab",
                onClick = {
                    onDismiss()
                    onNewTab()
                }
            )
            ChromeMenuItemRow(
                icon = Icons.Default.Shield,
                label = "New Incognito tab",
                testTag = "chrome_menu_new_incognito_tab",
                onClick = {
                    onDismiss()
                    onNewIncognitoTab()
                }
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(vertical = 2.dp)
            )

            ChromeMenuItemRow(
                icon = Icons.Default.History,
                label = "History",
                testTag = "chrome_menu_history",
                onClick = {
                    onDismiss()
                    onOpenHistory()
                }
            )
            ChromeMenuItemRow(
                icon = Icons.Default.Download,
                label = "Downloads",
                testTag = "chrome_menu_downloads",
                onClick = {
                    onDismiss()
                    onOpenDownloads()
                }
            )
            ChromeMenuItemRow(
                icon = Icons.Default.BookmarkBorder,
                label = "Bookmarks",
                testTag = "chrome_menu_bookmarks",
                onClick = {
                    onDismiss()
                    onOpenBookmarks()
                }
            )
            ChromeMenuItemRow(
                icon = Icons.Default.Devices,
                label = "Recent tabs",
                testTag = "chrome_menu_recent_tabs",
                onClick = {
                    onDismiss()
                    onOpenRecentTabs()
                }
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(vertical = 2.dp)
            )

            ChromeMenuItemRow(
                icon = Icons.Default.Share,
                label = "Share",
                enabled = isOnWebPage,
                testTag = "chrome_menu_share",
                onClick = {
                    onDismiss()
                    onShare()
                }
            )
            ChromeMenuItemRow(
                icon = Icons.Default.FindInPage,
                label = "Find in page",
                enabled = isOnWebPage,
                testTag = "chrome_menu_find_in_page",
                onClick = {
                    onDismiss()
                    onFindInPage()
                }
            )
            ChromeMenuItemRow(
                icon = Icons.AutoMirrored.Filled.ChromeReaderMode,
                label = if (isReadingModeActive) "Exit reading mode" else "Reading mode",
                enabled = isOnWebPage,
                testTag = "chrome_menu_reading_mode",
                onClick = {
                    onDismiss()
                    onToggleReadingMode()
                }
            )

            // Desktop site checkbox row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(enabled = isOnWebPage) {
                        onDismiss()
                        onToggleDesktopSite()
                    }
                    .padding(start = 16.dp, end = 8.dp)
                    .testTag("chrome_menu_desktop_site"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DesktopWindows,
                    contentDescription = null,
                    tint = if (isOnWebPage) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    },
                    modifier = Modifier.size(21.dp)
                )
                Text(
                    text = "Desktop site",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    color = if (isOnWebPage) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Checkbox(
                    checked = isDesktopMode,
                    enabled = isOnWebPage,
                    onCheckedChange = {
                        onDismiss()
                        onToggleDesktopSite()
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = VeyraChromeBlue,
                        uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }

            if (onOpenAiAssistant != null ||
                onSummarizePageWithAi != null ||
                onAskAiAboutPage != null ||
                onExplainSelectedTextWithAi != null ||
                onTranslateSelectedTextWithAi != null
            ) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(vertical = 2.dp)
                )

                onOpenAiAssistant?.let { openAi ->
                    ChromeMenuItemRow(
                        icon = Icons.Default.AutoAwesome,
                        label = "VEYRA AI Assistant",
                        testTag = "chrome_menu_ai_assistant",
                        onClick = {
                            onDismiss()
                            openAi()
                        }
                    )
                }
                if (isOnWebPage) {
                    onSummarizePageWithAi?.let { summarize ->
                        ChromeMenuItemRow(
                            icon = Icons.Default.Summarize,
                            label = "Summarize page",
                            testTag = "chrome_menu_ai_summarize",
                            onClick = {
                                onDismiss()
                                summarize()
                            }
                        )
                    }
                    onAskAiAboutPage?.let { askPage ->
                        ChromeMenuItemRow(
                            icon = Icons.Default.QuestionAnswer,
                            label = "Ask AI about this page",
                            testTag = "chrome_menu_ai_ask_page",
                            onClick = {
                                onDismiss()
                                askPage()
                            }
                        )
                    }
                    onExplainSelectedTextWithAi?.let { explain ->
                        ChromeMenuItemRow(
                            icon = Icons.Default.AutoAwesome,
                            label = "Explain selected text",
                            testTag = "chrome_menu_ai_explain",
                            onClick = {
                                onDismiss()
                                explain()
                            }
                        )
                    }
                    onTranslateSelectedTextWithAi?.let { translate ->
                        ChromeMenuItemRow(
                            icon = Icons.Default.Translate,
                            label = "Translate selected text",
                            testTag = "chrome_menu_ai_translate",
                            onClick = {
                                onDismiss()
                                translate()
                            }
                        )
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(vertical = 2.dp)
            )

            ChromeMenuItemRow(
                icon = Icons.Default.Settings,
                label = "Settings",
                testTag = "chrome_menu_settings",
                onClick = {
                    onDismiss()
                    onOpenSettings()
                }
            )
        }
    }
}

@Composable
private fun ChromeMenuItemRow(
    icon: ImageVector,
    label: String,
    testTag: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            },
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal
            ),
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
