package com.example.ui.settings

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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.ai.ui.LocalAiDiagnosticDialog
import com.example.browser.GeckoEngineInfo
import com.example.browser.PasskeyCapabilityReport
import com.example.browser.WebAuthDiagnostics
import com.example.designsystem.VeyraPrimaryButton
import com.example.search.SearchEngineType
import com.example.settings.AccentPreset
import com.example.settings.BrowserInputMode
import com.example.settings.BrowserPreferences
import com.example.settings.HomeWallpaper
import com.example.settings.PcModeStore
import com.example.settings.PcPointerMode
import com.example.settings.SafeBrowsingLevel
import com.example.settings.StartupBehavior
import com.example.settings.ThemeMode
import com.example.settings.ToolbarShortcutAction
import com.example.ui.pcmode.drawDesktopArrowPointer
import com.example.ui.theme.AccentAzureDark
import com.example.ui.theme.AccentCyanDark
import com.example.ui.theme.AccentTealDark
import com.example.ui.theme.AccentVioletDark
import com.example.ui.theme.AuraDangerRed
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Locale
import kotlin.math.roundToInt

internal enum class SettingsDialogType {
    NONE,
    SEARCH_ENGINE,
    STARTUP_BEHAVIOR,
    DEFAULT_HOMEPAGE,
    SAFE_BROWSING,
    THEME_MODE,
    ACCENT_COLOR,
    WALLPAPER,
    TEXT_SCALING,
    TOOLBAR_SHORTCUT,
    PREFERRED_LANGUAGE,
    DOWNLOAD_LOCATION,
    MAX_SIMULTANEOUS_DOWNLOADS,
    LARGE_FILE_THRESHOLD,
    RESET_ALL_SETTINGS,
    BROWSER_INPUT_MODE,
    PC_POINTER_MODE,
    PC_CURSOR_SIZE,
    PC_CURSOR_SENSITIVITY,
    PASSKEYS_AND_AUTOFILL,
    ENGINE_INFO,
    DEBUG_INFO,
    LOCAL_AI_DIAGNOSTIC,
    AI_CHAT_PRIVACY,
    OPEN_SOURCE,
    PRIVACY_POLICY,
    TERMS,
    CONTACT_SUPPORT
}

internal val SupportedDisplayLanguages = listOf(
    "System default",
    "English (United States)",
    "English (India)",
    "Hindi (हिन्दी)",
    "Spanish (Español)",
    "French (Français)",
    "German (Deutsch)",
    "Japanese (日本語)",
    "Arabic (العربية)"
)

@Composable
internal fun SettingsDialogHost(
    activeDialog: SettingsDialogType,
    preferences: BrowserPreferences,
    engineInfo: GeckoEngineInfo,
    passkeyCapabilities: PasskeyCapabilityReport?,
    onSearchEngineSelected: (SearchEngineType) -> Unit,
    onCustomSearchEngineSaved: (String) -> Unit,
    onStartupBehaviorSelected: (StartupBehavior) -> Unit,
    onDefaultHomepageSaved: (String) -> Unit,
    onSafeBrowsingSelected: (SafeBrowsingLevel) -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onAccentPresetSelected: (AccentPreset) -> Unit,
    onHomeWallpaperSelected: (HomeWallpaper) -> Unit,
    onPageZoomChanged: (Int) -> Unit,
    onToolbarShortcutSelected: (ToolbarShortcutAction) -> Unit,
    onPreferredLanguageSelected: (String) -> Unit,
    onDefaultDownloadLocationSelected: (String) -> Unit,
    onPickCustomDownloadFolder: () -> Unit,
    onMaxSimultaneousDownloadsChanged: (Int) -> Unit,
    onLargeFileThresholdMbChanged: (Int) -> Unit,
    onResetAllSettingsConfirmed: () -> Unit,
    onInputModeSelected: (BrowserInputMode) -> Unit,
    onPcPointerModeSelected: (PcPointerMode) -> Unit,
    onPcCursorSizePxChanged: (Int) -> Unit,
    onPcCursorSensitivityChanged: (Float) -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenSavedPasswords: () -> Unit = {},
    onClearAllLocalAiChats: () -> Unit = {},
    onDismiss: () -> Unit
) {
    when (activeDialog) {
        SettingsDialogType.NONE -> Unit

        SettingsDialogType.SEARCH_ENGINE -> {
            var customUrl by remember { mutableStateOf(preferences.customSearchEngineUrl) }
            var selectedEngine by remember { mutableStateOf(preferences.searchEngine) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Search engine") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SearchEngineType.entries.forEach { engine ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedEngine = engine
                                        if (engine != SearchEngineType.CUSTOM) {
                                            onSearchEngineSelected(engine)
                                            onDismiss()
                                        }
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                    .testTag("search_engine_opt_${engine.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selectedEngine == engine,
                                    onClick = {
                                        selectedEngine = engine
                                        if (engine != SearchEngineType.CUSTOM) {
                                            onSearchEngineSelected(engine)
                                            onDismiss()
                                        }
                                    }
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(text = engine.displayName, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        if (selectedEngine == SearchEngineType.CUSTOM) {
                            OutlinedTextField(
                                value = customUrl,
                                onValueChange = { customUrl = it },
                                label = { Text("Custom search URL (%s for query)") },
                                placeholder = { Text("https://kagi.com/search?q=%s") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .testTag("settings_custom_search_url_input")
                            )
                        }
                    }
                },
                confirmButton = {
                    if (selectedEngine == SearchEngineType.CUSTOM) {
                        VeyraPrimaryButton(
                            text = "Save",
                            onClick = {
                                onCustomSearchEngineSaved(customUrl.trim())
                                onDismiss()
                            }
                        )
                    } else {
                        TextButton(onClick = onDismiss) { Text("Close") }
                    }
                },
                dismissButton = {
                    if (selectedEngine == SearchEngineType.CUSTOM) {
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                    }
                }
            )
        }

        SettingsDialogType.DEFAULT_HOMEPAGE -> {
            var useCustom by remember { mutableStateOf(preferences.defaultHomepageUrl.isNotBlank()) }
            var input by remember { mutableStateOf(preferences.defaultHomepageUrl) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Homepage") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { useCustom = false }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = !useCustom, onClick = { useCustom = false })
                            Spacer(Modifier.width(8.dp))
                            Text("Veyra New Tab Page", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { useCustom = true }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = useCustom, onClick = { useCustom = true })
                            Spacer(Modifier.width(8.dp))
                            Text("Enter custom web address", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (useCustom) {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { input = it },
                                placeholder = { Text("https://www.wikipedia.org") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = "Save",
                        onClick = {
                            onDefaultHomepageSaved(if (useCustom) input.trim() else "")
                            onDismiss()
                        }
                    )
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            )
        }

        SettingsDialogType.STARTUP_BEHAVIOR -> {
            SingleChoiceDialog(
                title = "On startup",
                options = StartupBehavior.entries,
                selected = preferences.startupBehavior,
                labelOf = {
                    when (it) {
                        StartupBehavior.OPEN_HOME -> "Open the New Tab Page"
                        StartupBehavior.RESTORE_LAST_SESSION -> "Continue where you left off"
                        StartupBehavior.OPEN_HOMEPAGE -> "Open custom homepage"
                    }
                },
                onSelect = {
                    onStartupBehaviorSelected(it)
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.SAFE_BROWSING -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Safe Browsing") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SafeBrowsingLevel.entries.forEach { level ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSafeBrowsingSelected(level)
                                        onDismiss()
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp)
                                    .testTag("safe_browsing_opt_${level.name.lowercase()}"),
                                verticalAlignment = Alignment.Top
                            ) {
                                RadioButton(
                                    selected = level == preferences.safeBrowsingLevel,
                                    onClick = {
                                        onSafeBrowsingSelected(level)
                                        onDismiss()
                                    }
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = level.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                                    )
                                    Text(
                                        text = level.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
            )
        }

        SettingsDialogType.THEME_MODE -> {
            SingleChoiceDialog(
                title = "Theme",
                options = ThemeMode.entries,
                selected = preferences.themeMode,
                labelOf = { it.label },
                onSelect = {
                    onThemeModeSelected(it)
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.TEXT_SCALING -> {
            var sliderVal by remember { mutableFloatStateOf(preferences.pageZoomPercent.toFloat()) }
            val rounded = ((sliderVal / 5f).roundToInt() * 5).coerceIn(50, 200)
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Text scaling") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${rounded}%",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            TextButton(onClick = { sliderVal = 100f }) {
                                Text("Reset to 100%")
                            }
                        }
                        Slider(
                            value = sliderVal,
                            onValueChange = { sliderVal = it },
                            valueRange = 50f..200f,
                            steps = 29,
                            modifier = Modifier.testTag("settings_text_scaling_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("50%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("100%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("200%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_text_scaling_preview")
                        ) {
                            Text(
                                text = "Preview text — Drag the slider to adjust how text scales across webpages in Veyra.",
                                fontSize = (14f * (rounded / 100f)).coerceIn(8f, 28f).sp,
                                lineHeight = (20f * (rounded / 100f)).coerceIn(12f, 36f).sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = "Apply",
                        onClick = {
                            onPageZoomChanged(rounded)
                            onDismiss()
                        }
                    )
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            )
        }

        SettingsDialogType.TOOLBAR_SHORTCUT -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Toolbar shortcut") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ToolbarShortcutAction.entries.forEach { action ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onToolbarShortcutSelected(action)
                                        onDismiss()
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp)
                                    .testTag("toolbar_shortcut_opt_${action.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = action == preferences.toolbarShortcut,
                                    onClick = {
                                        onToolbarShortcutSelected(action)
                                        onDismiss()
                                    }
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(action.label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                                    Text(action.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
            )
        }

        SettingsDialogType.PREFERRED_LANGUAGE -> {
            SingleChoiceDialog(
                title = "Display language",
                options = SupportedDisplayLanguages,
                selected = preferences.preferredLanguage,
                labelOf = { it },
                onSelect = {
                    onPreferredLanguageSelected(it)
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.RESET_ALL_SETTINGS -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Reset all settings to default?") },
                text = {
                    Text("This resets your search engine, homepage, theme, text scaling, privacy toggles, toolbar shortcut, and all per-site permission overrides back to Veyra defaults. Bookmarks and downloads are kept.")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onResetAllSettingsConfirmed()
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed, contentColor = Color.White),
                        modifier = Modifier.testTag("settings_reset_all_confirm_button")
                    ) {
                        Text("Reset settings")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            )
        }

        SettingsDialogType.ACCENT_COLOR -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Accent color") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccentPreset.entries.forEach { preset ->
                            val swatch = when (preset) {
                                AccentPreset.ELECTRIC_CYAN -> AccentCyanDark
                                AccentPreset.SKY_AZURE -> AccentAzureDark
                                AccentPreset.MINT_TEAL -> AccentTealDark
                                AccentPreset.NEON_VIOLET -> AccentVioletDark
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onAccentPresetSelected(preset)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                                )
                                Text(preset.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                RadioButton(
                                    selected = preset == preferences.accentPreset,
                                    onClick = {
                                        onAccentPresetSelected(preset)
                                        onDismiss()
                                    }
                                )
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
            )
        }

        SettingsDialogType.WALLPAPER -> {
            SingleChoiceDialog(
                title = "Homepage background",
                options = HomeWallpaper.entries,
                selected = preferences.homeWallpaper,
                labelOf = { it.label },
                onSelect = {
                    onHomeWallpaperSelected(it)
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.DOWNLOAD_LOCATION -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Default download location") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "public_downloads" to "Downloads / VEYRA (Recommended)",
                            "app_private" to "App-Scoped VEYRA Folder",
                            "custom" to "Custom Folder (Android Picker)"
                        ).forEach { (key, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (key == "custom") {
                                            onDismiss()
                                            onPickCustomDownloadFolder()
                                        } else {
                                            onDefaultDownloadLocationSelected(key)
                                            onDismiss()
                                        }
                                    }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = preferences.defaultDownloadLocation == key,
                                    onClick = {
                                        if (key == "custom") {
                                            onDismiss()
                                            onPickCustomDownloadFolder()
                                        } else {
                                            onDefaultDownloadLocationSelected(key)
                                            onDismiss()
                                        }
                                    }
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(text = label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
            )
        }

        SettingsDialogType.MAX_SIMULTANEOUS_DOWNLOADS -> {
            SingleChoiceDialog(
                title = "Maximum simultaneous downloads",
                options = listOf(1, 2, 3, 4, 5),
                selected = preferences.maxSimultaneousDownloads,
                labelOf = { "$it simultaneous download${if (it == 1) "" else "s"}" },
                onSelect = {
                    onMaxSimultaneousDownloadsChanged(it)
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.LARGE_FILE_THRESHOLD -> {
            SingleChoiceDialog(
                title = "Large file warning threshold",
                options = listOf(25, 50, 100, 250, 500),
                selected = preferences.largeFileThresholdMb,
                labelOf = { "$it MB" },
                onSelect = {
                    onLargeFileThresholdMbChanged(it)
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.BROWSER_INPUT_MODE -> {
            if (!com.example.FeatureFlags.isPcModeEnabled) {
                onDismiss()
            } else {
                SingleChoiceDialog(
                    title = "Input Control Mode",
                    options = BrowserInputMode.entries,
                    selected = preferences.inputMode,
                    labelOf = { "${it.label} — ${it.shortDescription}" },
                    onSelect = {
                        onInputModeSelected(it)
                        onDismiss()
                    },
                    onDismiss = onDismiss
                )
            }
        }

        SettingsDialogType.PC_POINTER_MODE -> {
            if (!com.example.FeatureFlags.isPcModeEnabled) {
                onDismiss()
            } else {
                SingleChoiceDialog(
                    title = "PC Pointer / Cursor Mode",
                    options = PcPointerMode.entries,
                    selected = preferences.pcPointerMode,
                    labelOf = { "${it.label} — ${it.shortDescription}" },
                    onSelect = {
                        onPcPointerModeSelected(it)
                        onDismiss()
                    },
                    onDismiss = onDismiss
                )
            }
        }

        SettingsDialogType.PC_CURSOR_SIZE -> {
            if (!com.example.FeatureFlags.isPcModeEnabled) {
                onDismiss()
            } else {
                var sizePxSlider by remember { mutableIntStateOf(preferences.pcCursorSizePx) }
                val previewScale = PcModeStore.cursorSizePxToScale(sizePxSlider)
                AlertDialog(
                    onDismissRequest = onDismiss,
                    title = { Text("PC Arrow Size") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 88.dp, height = 74.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Brush.radialGradient(listOf(Color(0xFF1E2638), Color(0xFF111520))))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                        .testTag("settings_pc_arrow_size_preview"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val unitPx = (24f / 21.5f).dp.toPx() * previewScale
                                        val arrowW = 13.5f * unitPx
                                        val arrowH = 21.5f * unitPx
                                        val tip = Offset((size.width - arrowW) * 0.5f, (size.height - arrowH) * 0.46f)
                                        drawDesktopArrowPointer(tip = tip, cursorScale = previewScale)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${sizePxSlider}px", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                                    Slider(
                                        value = sizePxSlider.toFloat(),
                                        onValueChange = { raw ->
                                            sizePxSlider = raw.roundToInt().coerceIn(PcModeStore.MIN_CURSOR_SIZE_PX, PcModeStore.MAX_CURSOR_SIZE_PX)
                                        },
                                        valueRange = PcModeStore.MIN_CURSOR_SIZE_PX.toFloat()..PcModeStore.MAX_CURSOR_SIZE_PX.toFloat(),
                                        modifier = Modifier.testTag("settings_pc_arrow_size_slider")
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        VeyraPrimaryButton(
                            text = "Apply",
                            onClick = {
                                onPcCursorSizePxChanged(sizePxSlider)
                                onDismiss()
                            }
                        )
                    },
                    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
                )
            }
        }

        SettingsDialogType.PC_CURSOR_SENSITIVITY -> {
            if (!com.example.FeatureFlags.isPcModeEnabled) {
                onDismiss()
            } else {
                var sensSlider by remember { mutableFloatStateOf(preferences.pcCursorSensitivity) }
                AlertDialog(
                    onDismissRequest = onDismiss,
                    title = { Text("PC Cursor Sensitivity") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(String.format(Locale.US, "%.2fx", sensSlider), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                            Slider(
                                value = sensSlider,
                                onValueChange = { sensSlider = (it * 20f).roundToInt() / 20f },
                                valueRange = PcModeStore.MIN_SENSITIVITY..PcModeStore.MAX_SENSITIVITY
                            )
                        }
                    },
                    confirmButton = {
                        VeyraPrimaryButton(
                            text = "Apply",
                            onClick = {
                                onPcCursorSensitivityChanged(sensSlider)
                                onDismiss()
                            }
                        )
                    },
                    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
                )
            }
        }

        SettingsDialogType.PASSKEYS_AND_AUTOFILL -> {
            val report = passkeyCapabilities
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.passkeys_and_autofill_title)) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = buildString {
                                if (report != null) {
                                    appendLine("Android API Level: ${report.androidApiLevel}")
                                    appendLine("GeckoView WebAuthn Bridge: ${if (report.geckoActivityDelegateBound) "Active" else "Waiting"}")
                                    appendLine("Android Credential Manager: ${if (report.credentialManagerApiAvailable) "Available" else "FIDO2 Bridge"}")
                                    appendLine("Device Screen Lock / Biometrics: ${if (report.deviceScreenLockConfigured) "Configured" else "Not Set"}")
                                    appendLine("Android Autofill Service: ${if (report.autofillEnabled) "Enabled" else if (report.autofillSupported) "Supported (Off)" else "Unavailable"}")
                                } else {
                                    appendLine("GeckoView WebAuthn/FIDO2 Bridge & Autofill are ready.")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                onDismiss()
                                onOpenSavedPasswords()
                            },
                            modifier = Modifier.testTag("passkeys_dialog_open_vault_button")
                        ) {
                            Text("Open Saved Passwords Vault")
                        }
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = stringResource(R.string.manage_android_passkey_providers),
                        onClick = {
                            onDismiss()
                            onOpenAutofillSettings()
                        }
                    )
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
            )
        }

        SettingsDialogType.ENGINE_INFO -> {
            InfoTextDialog(
                title = "Browser Engine Information",
                body = buildString {
                    appendLine("Engine: ${engineInfo.engineName}")
                    appendLine("Version: ${engineInfo.version}")
                    appendLine("Runtime Active: ${if (engineInfo.runtimeInitialized) "Yes" else "Lazy (Ready)"}")
                    appendLine("Tracking Protection: ${if (engineInfo.trackingProtectionActive) "Enabled" else "Off"}")
                    appendLine("HTTPS-First Mode: ${if (engineInfo.httpsOnlyActive) "Enabled" else "Standard"}")
                    appendLine("Cookie Policy: ${engineInfo.cookiePolicyLabel}")
                    appendLine("Text Scaling: ${engineInfo.pageZoomPercent}%")
                },
                mono = true,
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.DEBUG_INFO -> {
            val recentEvents = WebAuthDiagnostics.getRecentEvents().takeLast(8)
            InfoTextDialog(
                title = "Diagnostics & Debug Info",
                body = buildString {
                    appendLine("App: VEYRA Browser ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    appendLine("Package: ${BuildConfig.APPLICATION_ID}")
                    appendLine("Engine: Mozilla GeckoView ${engineInfo.version}")
                    appendLine("Recent Redacted Events (${recentEvents.size}):")
                    if (recentEvents.isEmpty()) {
                        appendLine("No recent diagnostic events recorded.")
                    } else {
                        recentEvents.forEach { ev -> appendLine("• [${ev.category}] ${ev.message}") }
                    }
                },
                mono = true,
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.LOCAL_AI_DIAGNOSTIC -> {
            LocalAiDiagnosticDialog(onDismiss = onDismiss)
        }

        SettingsDialogType.AI_CHAT_PRIVACY -> {
            var confirmWipe by remember { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("AI Chat Storage: Local Only") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "VEYRA AI conversations and prompts are encrypted exclusively on your device inside an isolated SQLCipher AES-256 database protected by Android Keystore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "• Never synced to Google accounts, Firebase, or cloud servers.\n" +
                                "• Excluded from Android Cloud Backup and device transfers.\n" +
                                "• Isolated from browser tabs, bookmarks, and browsing history.\n" +
                                "• Gemma 4 E2B runs 100% locally offline on your device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!confirmWipe) {
                            Button(
                                onClick = { confirmWipe = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AuraDangerRed,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("settings_ai_chat_privacy_clear_button")
                            ) {
                                Text("Clear All Local AI Chats")
                            }
                        } else {
                            Button(
                                onClick = {
                                    onClearAllLocalAiChats()
                                    onDismiss()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AuraDangerRed,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("settings_ai_chat_privacy_confirm_clear_button")
                            ) {
                                Text("Confirm Wipe All Local AI Chats")
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Close")
                    }
                },
                modifier = Modifier.testTag("settings_ai_chat_privacy_dialog")
            )
        }

        SettingsDialogType.OPEN_SOURCE -> {
            InfoTextDialog(
                title = "Open-Source Notices",
                body = "VEYRA Browser uses Mozilla GeckoView (${engineInfo.version}) under MPL-2.0, AndroidX Jetpack Compose, Room, DataStore, Kotlin Coroutines, and Coil under Apache 2.0.",
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.PRIVACY_POLICY -> {
            InfoTextDialog(
                title = "VEYRA Privacy Policy",
                body = "VEYRA Browser is built with a local-first privacy architecture by Aura Community ACT. Bookmarks, history, preferences, and per-site rules are stored locally on your device. Private / Incognito sessions run in isolated GeckoView private contexts.",
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.TERMS -> {
            InfoTextDialog(
                title = "Terms & Conditions",
                body = "VEYRA Browser — Published by Aura Community ACT. VEYRA renders third-party websites using Mozilla GeckoView and is not responsible for external site content or policies.",
                onDismiss = onDismiss
            )
        }

        SettingsDialogType.CONTACT_SUPPORT -> {
            InfoTextDialog(
                title = "Contact & Support",
                body = "Publisher: Aura Community ACT\nApplication: VEYRA Browser (v${BuildConfig.VERSION_NAME})\nPackage ID: ${BuildConfig.APPLICATION_ID}",
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun <T> SingleChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { opt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(opt) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = opt == selected, onClick = { onSelect(opt) })
                        Spacer(Modifier.width(8.dp))
                        Text(text = labelOf(opt), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun InfoTextDialog(
    title: String,
    body: String,
    mono: Boolean = false,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = body,
                    style = if (mono) MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily)
                    else MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
