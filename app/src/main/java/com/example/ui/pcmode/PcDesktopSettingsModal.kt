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
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.search.SearchEngineType
import com.example.settings.BrowserInputMode
import com.example.settings.BrowserPreferences
import com.example.settings.PcModeStore
import com.example.settings.PcPointerMode
import com.example.settings.ThemeMode
import com.example.settings.TouchpadSettings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class DesktopSettingsSection(val label: String, val icon: ImageVector) {
    MOUSE_CURSOR("Input & Mouse", Icons.Default.Mouse),
    GENERAL("General", Icons.Default.Search),
    PRIVACY("Privacy & DNS", Icons.Default.Security),
    APPEARANCE("Appearance", Icons.Default.Palette)
}

/**
 * Desktop Chrome / Edge style two-column floating Settings window for PC Mode.
 * Features the unified Four-Mode Input Control System selector, real hardware mouse status
 * via Android InputManager, and full Virtual Touchpad Settings (all persisted).
 */
@Composable
fun DesktopSettingsModalContent(
    initialSection: DesktopSettingsSection,
    preferences: BrowserPreferences,
    adBlockerSummary: String,
    connectedExternalMice: List<ConnectedExternalMouse> = emptyList(),
    onSelectInputMode: (BrowserInputMode) -> Unit = {},
    onTouchpadSettingsChanged: (TouchpadSettings) -> Unit = {},
    onToggleVirtualMouse: (Boolean) -> Unit,
    onSelectPointerMode: (PcPointerMode) -> Unit,
    onSensitivityChanged: (Float) -> Unit,
    onCursorSizePxChanged: (Int) -> Unit,
    onSearchEngineSelected: (SearchEngineType) -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onTrackingProtectionChanged: (Boolean) -> Unit,
    onHttpsOnlyChanged: (Boolean) -> Unit,
    onPageZoomChanged: (Int) -> Unit,
    onClearCacheOnly: () -> Unit,
    onRequestExitPcMode: () -> Unit,
    onReplayGestureTutorial: () -> Unit = {},
    onResetPcOnboarding: () -> Unit = {}
) {
    val context = LocalContext.current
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
                    val activeInputMode = preferences.inputMode
                    val tpSettings = preferences.touchpadSettings

                    Text(
                        text = "Input Control Mode",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )

                    // 1. Professional Four-Mode Input Selector
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Select Browsing Input Mode",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = DesktopAccentBlue.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, DesktopAccentBlue.copy(alpha = 0.50f))
                            ) {
                                Text(
                                    text = activeInputMode.shortLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = JetBrainsMonoFamily
                                    ),
                                    color = DesktopAccentBlue,
                                    modifier = Modifier
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                        .testTag("pc_settings_active_input_mode_badge")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MouseModeOptionCard(
                                title = "Touch Mode",
                                subtitle = "Normal mobile browsing with direct touch",
                                icon = Icons.Default.PhoneAndroid,
                                selected = activeInputMode == BrowserInputMode.TOUCH_MOBILE,
                                onClick = { onSelectInputMode(BrowserInputMode.TOUCH_MOBILE) },
                                modifier = Modifier.weight(1f),
                                testTag = "pc_settings_input_mode_touch_mobile"
                            )
                            MouseModeOptionCard(
                                title = "Direct Touch Mode",
                                subtitle = "Hide cursor & interact directly with desktop websites",
                                icon = Icons.Default.TouchApp,
                                selected = activeInputMode == BrowserInputMode.PC_TOUCHSCREEN,
                                onClick = { onSelectInputMode(BrowserInputMode.PC_TOUCHSCREEN) },
                                modifier = Modifier.weight(1f),
                                testTag = "pc_settings_input_mode_pc_touchscreen"
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MouseModeOptionCard(
                                title = "Precision Touchpad Mode",
                                subtitle = "Transparent full-screen laptop touchpad & mouse cursor",
                                icon = Icons.Default.Computer,
                                selected = activeInputMode == BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
                                onClick = { onSelectInputMode(BrowserInputMode.PC_VIRTUAL_TOUCHPAD) },
                                modifier = Modifier.weight(1f),
                                testTag = "pc_settings_input_mode_virtual_touchpad"
                            )
                            MouseModeOptionCard(
                                title = "External Mouse",
                                subtitle = if (connectedExternalMice.isNotEmpty()) {
                                    "Connected: ${connectedExternalMice.first().name} (OS pointer)"
                                } else {
                                    "Bluetooth / USB mouse using Android OS pointer"
                                },
                                icon = Icons.Default.Mouse,
                                selected = activeInputMode == BrowserInputMode.EXTERNAL_MOUSE,
                                onClick = { onSelectInputMode(BrowserInputMode.EXTERNAL_MOUSE) },
                                modifier = Modifier.weight(1f),
                                testTag = "pc_settings_input_mode_external_mouse"
                            )
                        }
                    }

                    // 2. Live External Mouse Hardware Detection Card (Android InputManager — never auto-switches mode)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(
                                width = 1.dp,
                                color = if (connectedExternalMice.isNotEmpty()) {
                                    VeyraSuccessGreen.copy(alpha = 0.50f)
                                } else {
                                    Color.White.copy(alpha = 0.10f)
                                },
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (connectedExternalMice.isNotEmpty()) Icons.Default.CheckCircle else Icons.Default.Bluetooth,
                            contentDescription = "External Mouse Status",
                            tint = if (connectedExternalMice.isNotEmpty()) VeyraSuccessGreen else DesktopAccentBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (connectedExternalMice.isNotEmpty()) {
                                    "External Mouse Detected (${connectedExternalMice.size})"
                                } else {
                                    "No External USB / Bluetooth Mouse Detected"
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                modifier = Modifier.testTag("pc_settings_external_mouse_status")
                            )
                            Text(
                                text = if (connectedExternalMice.isNotEmpty()) {
                                    "${connectedExternalMice.joinToString(", ") { it.name }} • Uses native Android OS pointer in External Mouse mode (simulated browser cursor hidden)."
                                } else {
                                    "Connect a USB or Bluetooth mouse via Android Settings. Connecting a mouse never overrides your chosen mode automatically."
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = Color.White.copy(alpha = 0.62f)
                            )
                        }
                        ModalActionPill(
                            label = "Bluetooth",
                            icon = Icons.Default.Bluetooth,
                            onClick = { ExternalMouseDetector.openSystemBluetoothSettings(context) },
                            testTag = "pc_settings_open_bluetooth_settings"
                        )
                    }

                    // 3. Virtual Touchpad Settings (All 7 Persisted Controls)
                    Text(
                        text = "Virtual Touchpad Settings",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )

                    // Pointer Speed Slider (0.5x – 2.5x)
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
                                text = "Pointer Speed",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                            Text(
                                text = String.format(Locale.US, "%.2fx", tpSettings.pointerSpeed),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = DesktopAccentBlue,
                                modifier = Modifier.testTag("pc_settings_pointer_speed_label")
                            )
                        }
                        Slider(
                            value = tpSettings.pointerSpeed.coerceIn(
                                PcModeStore.MIN_POINTER_SPEED,
                                PcModeStore.MAX_POINTER_SPEED
                            ),
                            onValueChange = { raw ->
                                val rounded = (raw * 20f).roundToInt() / 20f
                                onTouchpadSettingsChanged(tpSettings.copy(pointerSpeed = rounded))
                            },
                            valueRange = PcModeStore.MIN_POINTER_SPEED..PcModeStore.MAX_POINTER_SPEED,
                            colors = SliderDefaults.colors(
                                thumbColor = DesktopAccentBlue,
                                activeTrackColor = DesktopAccentBlue
                            ),
                            modifier = Modifier.testTag("pc_settings_pointer_speed_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0.6f to "Slow", 1.0f to "Normal", 1.5f to "Brisk", 2.0f to "Fast").forEach { (preset, label) ->
                                PresetChip(
                                    label = label,
                                    selected = abs(tpSettings.pointerSpeed - preset) < 0.08f,
                                    onClick = { onTouchpadSettingsChanged(tpSettings.copy(pointerSpeed = preset)) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Pointer Sensitivity Slider (0.8x – 3.0x)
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
                                text = "Pointer Sensitivity",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                            Text(
                                text = String.format(Locale.US, "%.2fx", tpSettings.pointerSensitivity),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = DesktopAccentBlue
                            )
                        }
                        Slider(
                            value = tpSettings.pointerSensitivity.coerceIn(
                                PcModeStore.MIN_SENSITIVITY,
                                PcModeStore.MAX_SENSITIVITY
                            ),
                            onValueChange = { raw ->
                                val rounded = (raw * 20f).roundToInt() / 20f
                                onSensitivityChanged(rounded)
                                onTouchpadSettingsChanged(tpSettings.copy(pointerSensitivity = rounded))
                            },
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
                            listOf(0.8f to "Low", 1.2f to "Steady", 1.6f to "Default", 2.2f to "High", 2.8f to "Max").forEach { (valPreset, label) ->
                                PresetChip(
                                    label = label,
                                    selected = abs(tpSettings.pointerSensitivity - valPreset) < 0.08f,
                                    onClick = {
                                        onSensitivityChanged(valPreset)
                                        onTouchpadSettingsChanged(tpSettings.copy(pointerSensitivity = valPreset))
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // 5 Touchpad Gesture Toggles
                    SettingsToggleCard(
                        title = "Tap to Click",
                        subtitle = "Single tap on touchpad performs Left Click; double tap performs Double Click",
                        checked = tpSettings.tapToClick,
                        onCheckedChange = { onTouchpadSettingsChanged(tpSettings.copy(tapToClick = it)) },
                        testTag = "pc_settings_tp_tap_to_click"
                    )
                    SettingsToggleCard(
                        title = "Natural Scrolling",
                        subtitle = if (tpSettings.naturalScrolling) {
                            "Content follows your fingers (laptop/touchpad style)"
                        } else {
                            "Traditional PC scroll wheel direction"
                        },
                        checked = tpSettings.naturalScrolling,
                        onCheckedChange = { onTouchpadSettingsChanged(tpSettings.copy(naturalScrolling = it)) },
                        testTag = "pc_settings_tp_natural_scrolling"
                    )
                    SettingsToggleCard(
                        title = "Two-Finger Scrolling",
                        subtitle = "Slide two fingers vertically or horizontally to scroll webpages",
                        checked = tpSettings.twoFingerScrolling,
                        onCheckedChange = { onTouchpadSettingsChanged(tpSettings.copy(twoFingerScrolling = it)) },
                        testTag = "pc_settings_tp_two_finger_scrolling"
                    )
                    SettingsToggleCard(
                        title = "Right-Click Gesture",
                        subtitle = "Two-finger tap opens Right Click; long press activates native browser text selection",
                        checked = tpSettings.rightClickGesture,
                        onCheckedChange = { onTouchpadSettingsChanged(tpSettings.copy(rightClickGesture = it)) },
                        testTag = "pc_settings_tp_right_click_gesture"
                    )
                    SettingsToggleCard(
                        title = "Drag and Drop",
                        subtitle = "Double tap and hold on the touchpad to drag elements, sliders, or text",
                        checked = tpSettings.dragAndDrop,
                        onCheckedChange = { onTouchpadSettingsChanged(tpSettings.copy(dragAndDrop = it)) },
                        testTag = "pc_settings_tp_drag_and_drop"
                    )
                    SettingsToggleCard(
                        title = "Three-Finger Hold Exit",
                        subtitle = "Hold three fingers steady on the transparent touchpad to exit (Android Back always exits)",
                        checked = tpSettings.threeFingerHoldExit,
                        onCheckedChange = { onTouchpadSettingsChanged(tpSettings.copy(threeFingerHoldExit = it)) },
                        testTag = "pc_settings_tp_three_finger_exit"
                    )

                    // PC Mode Onboarding & Interactive Gesture Tutorial Controls
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "PC Mode Onboarding & Gesture Guide",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                            Text(
                                text = "Replay the animated finger-gesture tutorial or reset your first-time PC Mode choice",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = Color.White.copy(alpha = 0.60f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ModalActionPill(
                                label = "Replay Tutorial",
                                icon = Icons.Default.PlayArrow,
                                onClick = onReplayGestureTutorial,
                                testTag = "pc_settings_replay_tutorial"
                            )
                            ModalActionPill(
                                label = "Reset Onboarding",
                                icon = Icons.Default.Refresh,
                                onClick = onResetPcOnboarding,
                                testTag = "pc_settings_reset_onboarding"
                            )
                        }
                    }

                    // Simulated Browser Pointer Arrow Size Slider (16px - 48px, default 24px) with Real-Time Vector Preview
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopModalCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val sizePx = preferences.pcCursorSizePx.coerceIn(
                            PcModeStore.MIN_CURSOR_SIZE_PX,
                            PcModeStore.MAX_CURSOR_SIZE_PX
                        )
                        val previewScale = PcModeStore.cursorSizePxToScale(sizePx)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Simulated Pointer Arrow Size",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                                Text(
                                    text = "Applies to Virtual Touchpad cursor (16px – 48px • Default 24px)",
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
                                    text = "${sizePx}px",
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
                            Box(
                                modifier = Modifier
                                    .size(width = 96.dp, height = 74.dp)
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

                                    val unitPx = (24f / 21.5f).dp.toPx() * previewScale
                                    val arrowWidth = 13.5f * unitPx
                                    val arrowHeight = 21.5f * unitPx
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
                                    value = sizePx.toFloat(),
                                    onValueChange = { raw ->
                                        onCursorSizePxChanged(
                                            raw.roundToInt().coerceIn(
                                                PcModeStore.MIN_CURSOR_SIZE_PX,
                                                PcModeStore.MAX_CURSOR_SIZE_PX
                                            )
                                        )
                                    },
                                    valueRange = PcModeStore.MIN_CURSOR_SIZE_PX.toFloat()..
                                        PcModeStore.MAX_CURSOR_SIZE_PX.toFloat(),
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
                                        text = "16px",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontFamily = JetBrainsMonoFamily
                                        ),
                                        color = Color.White.copy(alpha = 0.48f)
                                    )
                                    Text(
                                        text = "24px",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontFamily = JetBrainsMonoFamily
                                        ),
                                        color = Color.White.copy(alpha = 0.48f)
                                    )
                                    Text(
                                        text = "48px",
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
                            listOf(16 to "16px", 24 to "24px", 32 to "32px", 40 to "40px", 48 to "48px").forEach { (pxVal, label) ->
                                PresetChip(
                                    label = label,
                                    selected = abs(sizePx - pxVal) <= 1,
                                    onClick = { onCursorSizePxChanged(pxVal) },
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
                            value = preferences.pageZoomPercent.toFloat().coerceIn(75f, 150f),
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
