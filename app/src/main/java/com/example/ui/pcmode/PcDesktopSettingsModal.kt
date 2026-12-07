package com.example.ui.pcmode

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.search.SearchEngineType
import com.example.settings.BrowserPreferences
import com.example.settings.PcModeStore
import com.example.settings.PcPointerMode
import com.example.settings.ThemeMode
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class DesktopSettingsSection(val label: String, val icon: ImageVector) {
    MOUSE_CURSOR("Mouse & Cursor", Icons.Default.Mouse),
    GENERAL("General", Icons.Default.Search),
    PRIVACY("Privacy & DNS", Icons.Default.Security),
    APPEARANCE("Appearance", Icons.Default.Palette)
}

/**
 * Desktop Chrome / Edge style two-column floating Settings window for PC Mode.
 * Includes the dedicated "Mouse & Cursor Settings" section:
 * 1. Virtual Mouse ON/OFF toggle
 * 2. Mouse Mode Switcher: Trackpad Mode (Classic) vs Direct Touch Cursor Mode (Advance)
 * 3. Cursor Arrow Size slider (1% - 100%) with live percentage label and real-time vector preview
 * 4. Cursor Speed / Sensitivity slider (0.8x - 3.0x)
 */
@Composable
fun DesktopSettingsModalContent(
    initialSection: DesktopSettingsSection,
    preferences: BrowserPreferences,
    adBlockerSummary: String,
    onToggleVirtualMouse: (Boolean) -> Unit,
    onSelectPointerMode: (PcPointerMode) -> Unit,
    onSensitivityChanged: (Float) -> Unit,
    onCursorSizePercentChanged: (Int) -> Unit,
    onSearchEngineSelected: (SearchEngineType) -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onTrackingProtectionChanged: (Boolean) -> Unit,
    onHttpsOnlyChanged: (Boolean) -> Unit,
    onPageZoomChanged: (Int) -> Unit,
    onClearCacheOnly: () -> Unit,
    onRequestExitPcMode: () -> Unit
) {
    var activeSection by remember(initialSection) { mutableStateOf(initialSection) }

    Row(modifier = Modifier.fillMaxSize()) {
        // Left Desktop Settings Sidebar
        Column(
            modifier = Modifier
                .width(166.dp)
                .fillMaxHeight()
                .background(Color(0xFF151821))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DesktopSettingsSection.entries.forEach { sec ->
                val selected = sec == activeSection
                val shape = RoundedCornerShape(9.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (selected) DesktopAccentBlue.copy(alpha = 0.20f) else Color.Transparent)
                        .pcCursorHoverHighlight(Color.White.copy(alpha = 0.10f), shape)
                        .clickable { activeSection = sec }
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                        .testTag("pc_settings_nav_${sec.name.lowercase(Locale.US)}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = sec.icon,
                        contentDescription = null,
                        tint = if (selected) DesktopAccentBlue else Color.White.copy(alpha = 0.68f),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = sec.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.78f)
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
            Spacer(Modifier.height(6.dp))
            ModalActionPill(
                label = "Exit PC Mode",
                icon = Icons.Default.Computer,
                onClick = onRequestExitPcMode,
                testTag = "pc_settings_exit_pc_mode"
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(Color.White.copy(alpha = 0.10f))
        )

        // Right Settings Content Pane
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activeSection) {
                DesktopSettingsSection.MOUSE_CURSOR -> {
                    val isVirtualMouseOn = preferences.pcPointerMode != PcPointerMode.NORMAL
                    Text(
                        text = "Mouse & Cursor Settings",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )

                    // 1. Virtual Mouse ON/OFF Toggle
                    SettingsToggleCard(
                        title = "Enable Virtual Mouse in PC Mode",
                        subtitle = if (isVirtualMouseOn) {
                            "Virtual arrow pointer active across menus, modals, and webpages"
                        } else {
                            "Virtual cursor hidden • Using direct native mobile touch"
                        },
                        checked = isVirtualMouseOn,
                        onCheckedChange = onToggleVirtualMouse,
                        testTag = "pc_settings_virtual_mouse_toggle"
                    )

                    // 2. Mouse Mode Switcher: Trackpad Mode vs Direct Touch Cursor Mode
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Mouse Control Mode",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MouseModeOptionCard(
                                title = "Trackpad Mode",
                                subtitle = "Floating glassmorphic trackpad widget + scroll strip",
                                icon = Icons.Default.Mouse,
                                selected = preferences.pcPointerMode == PcPointerMode.CLASSIC,
                                onClick = { onSelectPointerMode(PcPointerMode.CLASSIC) },
                                modifier = Modifier.weight(1f),
                                testTag = "pc_settings_mode_trackpad"
                            )
                            MouseModeOptionCard(
                                title = "Direct Touch Cursor",
                                subtitle = "Full-screen invisible touchpad: 1F move/tap, 2F scroll",
                                icon = Icons.Default.TouchApp,
                                selected = preferences.pcPointerMode == PcPointerMode.ADVANCE,
                                onClick = { onSelectPointerMode(PcPointerMode.ADVANCE) },
                                modifier = Modifier.weight(1f),
                                testTag = "pc_settings_mode_direct_cursor"
                            )
                        }
                    }

                    // 3. Cursor Arrow Size Slider (1% - 100%) with Real-Time Vector Preview
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val sizePercent = preferences.pcCursorSizePercent.coerceIn(
                            PcModeStore.MIN_CURSOR_SIZE_PERCENT,
                            PcModeStore.MAX_CURSOR_SIZE_PERCENT
                        )
                        val previewScale = PcModeStore.cursorSizePercentToScale(sizePercent)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Cursor Arrow Size",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                                Text(
                                    text = "Smooth vector scaling (1% – 100%, zero pixelation)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = Color.White.copy(alpha = 0.56f)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = DesktopAccentBlue.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, DesktopAccentBlue.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = "$sizePercent%",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = DesktopAccentBlue,
                                    modifier = Modifier
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                        .testTag("pc_settings_cursor_size_label")
                                )
                            }
                        }

                        // Real-Time Vector Cursor Preview + Slider
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Live Vector Arrow Preview Stage
                            Box(
                                modifier = Modifier
                                    .size(width = 96.dp, height = 66.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(Color(0xFF1E2638), Color(0xFF111520))
                                        )
                                    )
                                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                    .testTag("pc_settings_cursor_live_preview"),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    // Subtle desktop grid lines for crisp size reference
                                    val gridStep = 14.dp.toPx()
                                    val gridColor = Color.White.copy(alpha = 0.06f)
                                    var gx = gridStep
                                    while (gx < size.width) {
                                        drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                                        gx += gridStep
                                    }
                                    var gy = gridStep
                                    while (gy < size.height) {
                                        drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                                        gy += gridStep
                                    }

                                    // Center the vector arrow cleanly inside the preview stage
                                    val arrowWidth = 13.5f * 1.18.dp.toPx() * previewScale
                                    val arrowHeight = 21.5f * 1.18.dp.toPx() * previewScale
                                    val tip = Offset(
                                        x = (size.width - arrowWidth) * 0.5f,
                                        y = (size.height - arrowHeight) * 0.44f
                                    )
                                    drawDesktopArrowPointer(tip = tip, cursorScale = previewScale)
                                }
                                Text(
                                    text = "LIVE",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 8.sp,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = DesktopAccentBlue.copy(alpha = 0.78f),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 6.dp, bottom = 3.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Slider(
                                    value = sizePercent.toFloat(),
                                    onValueChange = { raw ->
                                        onCursorSizePercentChanged(
                                            raw.roundToInt().coerceIn(
                                                PcModeStore.MIN_CURSOR_SIZE_PERCENT,
                                                PcModeStore.MAX_CURSOR_SIZE_PERCENT
                                            )
                                        )
                                    },
                                    valueRange = PcModeStore.MIN_CURSOR_SIZE_PERCENT.toFloat()..
                                        PcModeStore.MAX_CURSOR_SIZE_PERCENT.toFloat(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = DesktopAccentBlue,
                                        activeTrackColor = DesktopAccentBlue
                                    ),
                                    modifier = Modifier.testTag("pc_settings_cursor_size_slider")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "1%",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontFamily = JetBrainsMonoFamily
                                        ),
                                        color = Color.White.copy(alpha = 0.48f)
                                    )
                                    Text(
                                        text = "50%",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontFamily = JetBrainsMonoFamily
                                        ),
                                        color = Color.White.copy(alpha = 0.48f)
                                    )
                                    Text(
                                        text = "100%",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontFamily = JetBrainsMonoFamily
                                        ),
                                        color = Color.White.copy(alpha = 0.48f)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(1 to "1%", 25 to "25%", 50 to "50%", 75 to "75%", 100 to "100%").forEach { (pct, label) ->
                                PresetChip(
                                    label = label,
                                    selected = abs(sizePercent - pct) <= 2,
                                    onClick = { onCursorSizePercentChanged(pct) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // 4. Cursor Speed / Sensitivity Slider
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cursor Speed / Sensitivity",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                            Text(
                                text = String.format(Locale.US, "%.2fx", preferences.pcCursorSensitivity),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = DesktopAccentBlue
                            )
                        }
                        Slider(
                            value = preferences.pcCursorSensitivity,
                            onValueChange = { onSensitivityChanged((it * 20f).roundToInt() / 20f) },
                            valueRange = PcModeStore.MIN_SENSITIVITY..PcModeStore.MAX_SENSITIVITY,
                            colors = SliderDefaults.colors(
                                thumbColor = DesktopAccentBlue,
                                activeTrackColor = DesktopAccentBlue
                            ),
                            modifier = Modifier.testTag("pc_settings_sensitivity_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0.8f to "Slow", 1.2f to "Steady", 1.6f to "Default", 2.2f to "Fast", 2.8f to "Turbo").forEach { (valPreset, label) ->
                                PresetChip(
                                    label = label,
                                    selected = abs(preferences.pcCursorSensitivity - valPreset) < 0.08f,
                                    onClick = { onSensitivityChanged(valPreset) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                DesktopSettingsSection.GENERAL -> {
                    Text(
                        text = "General & Search Engine",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Default Search Engine",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SearchEngineType.entries.forEach { engine ->
                                PresetChip(
                                    label = engine.displayName,
                                    selected = preferences.searchEngine == engine,
                                    onClick = { onSearchEngineSelected(engine) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                DesktopSettingsSection.PRIVACY -> {
                    Text(
                        text = "Privacy & Built-in Private DNS",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    SettingsToggleCard(
                        title = "Enhanced Tracking Protection",
                        subtitle = "Block cross-site trackers and fingerprinting scripts in GeckoView",
                        checked = preferences.trackingProtectionEnabled,
                        onCheckedChange = onTrackingProtectionChanged,
                        testTag = "pc_settings_tracking_toggle"
                    )
                    SettingsToggleCard(
                        title = "HTTPS-Only Mode",
                        subtitle = "Automatically upgrade connections to encrypted HTTPS",
                        checked = preferences.httpsOnly,
                        onCheckedChange = onHttpsOnlyChanged,
                        testTag = "pc_settings_https_toggle"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Dns,
                            contentDescription = null,
                            tint = DesktopAccentBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "VEYRA Private DNS Ad Blocker",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                            Text(
                                text = adBlockerSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.60f)
                            )
                        }
                        ModalActionPill(
                            label = "Clear Cache",
                            icon = Icons.Default.CleaningServices,
                            onClick = onClearCacheOnly,
                            testTag = "pc_settings_clear_cache"
                        )
                    }
                }

                DesktopSettingsSection.APPEARANCE -> {
                    Text(
                        text = "Appearance & Desktop Scaling",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Browser Theme",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                PresetChip(
                                    label = mode.label,
                                    selected = preferences.themeMode == mode,
                                    onClick = { onThemeModeSelected(mode) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Webpage Zoom",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                            Text(
                                text = "${preferences.pageZoomPercent}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                                color = DesktopAccentBlue
                            )
                        }
                        Slider(
                            value = preferences.pageZoomPercent.toFloat(),
                            onValueChange = { onPageZoomChanged((it / 5f).roundToInt() * 5) },
                            valueRange = 75f..150f,
                            colors = SliderDefaults.colors(
                                thumbColor = DesktopAccentBlue,
                                activeTrackColor = DesktopAccentBlue
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(DesktopModalCardBg)
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.08f), shape)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = Color.White.copy(alpha = 0.58f)
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = DesktopAccentBlue
            )
        )
    }
}

@Composable
private fun MouseModeOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (selected) DesktopAccentBlue.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.04f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) DesktopAccentBlue else Color.White.copy(alpha = 0.12f)
        ),
        modifier = modifier
            .pcCursorHoverHighlight(Color.White.copy(alpha = 0.10f), shape)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) DesktopAccentBlue else Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = Color.White.copy(alpha = 0.62f)
            )
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier = modifier
            .height(26.dp)
            .clip(shape)
            .background(if (selected) DesktopAccentBlue else Color.White.copy(alpha = 0.08f))
            .pcCursorHoverHighlight(
                hoverColor = if (selected) DesktopAccentBlue else Color.White.copy(alpha = 0.18f),
                shape = shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) Color(0xFF0A1420) else Color.White.copy(alpha = 0.88f),
            maxLines = 1
        )
    }
}
