package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.designsystem.VeyraPrimaryButton
import com.example.privacy.ClearDataOptions
import com.example.privacy.DeleteBrowsingTimeRange
import com.example.search.SearchEngineType
import com.example.settings.AccentPreset
import com.example.settings.BrowserPreferences
import com.example.settings.PcModeStore
import com.example.ui.pcmode.drawDesktopArrowPointer
import com.example.ui.premium.PremiumCrownBadge
import com.example.ui.theme.AccentAzureDark
import com.example.ui.theme.AccentCyanDark
import com.example.ui.theme.AccentTealDark
import com.example.ui.theme.AccentVioletDark
import com.example.ui.theme.AuraDangerRed
import com.example.ui.theme.JetBrainsMonoFamily
import kotlin.math.roundToInt

@Composable
internal fun DetailPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun DetailGroupLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
    )
}

@Composable
internal fun DetailHeaderSummary(
    icon: ImageVector,
    title: String,
    description: String,
    isDestructive: Boolean = false,
    badgeText: String? = null,
    isPremiumLocked: Boolean = false,
    premiumCrownTag: String? = null
) {
    val accent = if (isDestructive) AuraDangerRed else MaterialTheme.colorScheme.primary
    DetailPanel {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (premiumCrownTag != null) {
                        PremiumCrownBadge(isLocked = isPremiumLocked, testTagName = premiumCrownTag)
                    }
                }
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!badgeText.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.10f)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DetailTogglePanel(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    DetailPanel {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .clickable { onCheckedChange(!checked) }
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
internal fun DetailRadioRow(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (leadingContent != null) {
            leadingContent()
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        RadioButton(selected = selected, onClick = if (enabled) onClick else null, enabled = enabled)
    }
}

@Composable
internal fun DetailPremiumLockCard(
    featureLabel: String,
    onUpgrade: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "VEYRA Premium required",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Unlock $featureLabel with an active subscription.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = onUpgrade,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("settings_detail_upgrade_button")
            ) {
                Text("Upgrade", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun DetailInfoRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = value,
            style = if (mono) {
                MaterialTheme.typography.bodySmall.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Medium
                )
            } else {
                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
            },
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun DetailDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
internal fun SearchEngineDetailBody(
    preferences: BrowserPreferences,
    onSearchEngineSelected: (SearchEngineType) -> Unit,
    onCustomSearchEngineSaved: (String) -> Unit
) {
    var selectedEngine by remember(preferences.searchEngine) { mutableStateOf(preferences.searchEngine) }
    var customUrl by remember(preferences.customSearchEngineUrl) { mutableStateOf(preferences.customSearchEngineUrl) }

    DetailGroupLabel("Available providers")
    DetailPanel {
        SearchEngineType.entries.forEachIndexed { idx, engine ->
            if (idx > 0) DetailDivider()
            DetailRadioRow(
                title = engine.displayName,
                subtitle = if (engine == SearchEngineType.CUSTOM) "Use your own URL template with %s" else null,
                selected = selectedEngine == engine,
                onClick = {
                    selectedEngine = engine
                    if (engine != SearchEngineType.CUSTOM) {
                        onSearchEngineSelected(engine)
                    }
                },
                testTag = "search_engine_opt_${engine.name.lowercase()}"
            )
        }
    }

    if (selectedEngine == SearchEngineType.CUSTOM) {
        DetailGroupLabel("Custom URL template")
        DetailPanel {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = customUrl,
                    onValueChange = { customUrl = it },
                    label = { Text("Custom search URL (%s for query)") },
                    placeholder = { Text("https://kagi.com/search?q=%s") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_custom_search_url_input")
                )
                VeyraPrimaryButton(
                    text = "Save custom engine",
                    onClick = { onCustomSearchEngineSaved(customUrl.trim()) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
internal fun HomepageAddressDetailBody(
    preferences: BrowserPreferences,
    onDefaultHomepageSaved: (String) -> Unit
) {
    var useCustom by remember(preferences.defaultHomepageUrl) {
        mutableStateOf(preferences.defaultHomepageUrl.isNotBlank())
    }
    var input by remember(preferences.defaultHomepageUrl) {
        mutableStateOf(preferences.defaultHomepageUrl)
    }

    DetailGroupLabel("Destination")
    DetailPanel {
        DetailRadioRow(
            title = "VEYRA New Tab Page",
            subtitle = "Use the built-in home experience with search and shortcuts",
            selected = !useCustom,
            onClick = {
                useCustom = false
                onDefaultHomepageSaved("")
            },
            testTag = "settings_homepage_ntp_option"
        )
        DetailDivider()
        DetailRadioRow(
            title = "Custom web address",
            subtitle = "Open a specific webpage when tapping Home",
            selected = useCustom,
            onClick = { useCustom = true },
            testTag = "settings_homepage_custom_option"
        )
    }

    if (useCustom) {
        DetailGroupLabel("Web address")
        DetailPanel {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("Homepage URL") },
                    placeholder = { Text("https://www.wikipedia.org") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_homepage_url_input")
                )
                VeyraPrimaryButton(
                    text = "Save homepage address",
                    onClick = { onDefaultHomepageSaved(input.trim()) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
internal fun TextScalingDetailBody(
    preferences: BrowserPreferences,
    onPageZoomChanged: (Int) -> Unit
) {
    var sliderVal by remember(preferences.pageZoomPercent) {
        mutableFloatStateOf(preferences.pageZoomPercent.toFloat())
    }
    val rounded = ((sliderVal / 5f).roundToInt() * 5).coerceIn(50, 200)

    DetailGroupLabel("Scale control")
    DetailPanel {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$rounded%",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(
                    onClick = { sliderVal = 100f },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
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
        }
    }

    DetailGroupLabel("Live preview")
    DetailPanel(modifier = Modifier.testTag("settings_text_scaling_preview")) {
        Text(
            text = "Preview text — Adjust the slider to control how text and layouts scale across webpages in VEYRA.",
            fontSize = (14f * (rounded / 100f)).coerceIn(8f, 28f).sp,
            lineHeight = (20f * (rounded / 100f)).coerceIn(12f, 36f).sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(16.dp)
        )
    }

    VeyraPrimaryButton(
        text = "Apply scaling ($rounded%)",
        onClick = { onPageZoomChanged(rounded) },
        modifier = Modifier.fillMaxWidth(),
        testTag = "settings_text_scaling_apply"
    )
}

@Composable
internal fun AccentColorDetailBody(
    preferences: BrowserPreferences,
    isPremiumLocked: Boolean,
    onAccentPresetSelected: (AccentPreset) -> Unit,
    onUpgrade: () -> Unit
) {
    if (isPremiumLocked) {
        DetailPremiumLockCard(featureLabel = "custom Accent Colors", onUpgrade = onUpgrade)
    }
    DetailGroupLabel("Color palette")
    DetailPanel {
        AccentPreset.entries.forEachIndexed { idx, preset ->
            if (idx > 0) DetailDivider()
            val swatch = when (preset) {
                AccentPreset.ELECTRIC_CYAN -> AccentCyanDark
                AccentPreset.SKY_AZURE -> AccentAzureDark
                AccentPreset.MINT_TEAL -> AccentTealDark
                AccentPreset.NEON_VIOLET -> AccentVioletDark
            }
            val selected = preset == preferences.accentPreset
            DetailRadioRow(
                title = preset.label,
                subtitle = if (selected) "Current accent" else null,
                selected = selected,
                enabled = !isPremiumLocked,
                leadingContent = {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                },
                onClick = { onAccentPresetSelected(preset) },
                testTag = "accent_color_opt_${preset.name.lowercase()}"
            )
        }
    }
}

@Composable
internal fun DeleteBrowsingDataDetailBody(
    onConfirmDelete: (ClearDataOptions) -> Unit
) {
    var selectedRange by remember { mutableStateOf(DeleteBrowsingTimeRange.LAST_HOUR) }
    var rangeMenuExpanded by remember { mutableStateOf(false) }
    var clearHistory by remember { mutableStateOf(true) }
    var clearCookies by remember { mutableStateOf(true) }
    var clearCache by remember { mutableStateOf(true) }
    var clearSiteSettings by remember { mutableStateOf(false) }
    var clearedConfirmation by remember { mutableStateOf(false) }
    val anySelected = clearHistory || clearCookies || clearCache || clearSiteSettings

    DetailGroupLabel("Time range")
    Box(modifier = Modifier.fillMaxWidth()) {
        DetailPanel(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { rangeMenuExpanded = true }
                .testTag("delete_data_time_range_dropdown")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 54.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("Time range", style = MaterialTheme.typography.bodyMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = selectedRange.label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = "Select time range",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        DropdownMenu(
            expanded = rangeMenuExpanded,
            onDismissRequest = { rangeMenuExpanded = false }
        ) {
            DeleteBrowsingTimeRange.entries.forEach { range ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = range.label,
                            fontWeight = if (range == selectedRange) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    onClick = {
                        selectedRange = range
                        rangeMenuExpanded = false
                        clearedConfirmation = false
                    },
                    modifier = Modifier.testTag("delete_data_range_${range.name.lowercase()}")
                )
            }
        }
    }

    DetailGroupLabel("Items to delete")
    DetailPanel {
        val items = listOf(
            Triple("Browsing history", "Clears visited pages and recent searches", clearHistory to { v: Boolean -> clearHistory = v }) to "delete_data_chk_history",
            Triple("Cookies & site data", "Signs you out of most sites and clears local storage", clearCookies to { v: Boolean -> clearCookies = v }) to "delete_data_chk_cookies",
            Triple("Cached images & files", "Frees up storage; pages may reload slightly slower once", clearCache to { v: Boolean -> clearCache = v }) to "delete_data_chk_cache",
            Triple("Site settings", "Resets per-site permissions, zoom, and desktop overrides", clearSiteSettings to { v: Boolean -> clearSiteSettings = v }) to "delete_data_chk_site_settings"
        )
        items.forEachIndexed { idx, (triple, tag) ->
            if (idx > 0) DetailDivider()
            val (title, subtitle, pair) = triple
            val (checked, onChange) = pair
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 58.dp)
                    .clickable {
                        onChange(!checked)
                        clearedConfirmation = false
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag(tag),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = {
                        onChange(it)
                        clearedConfirmation = false
                    }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    Button(
        onClick = {
            onConfirmDelete(
                ClearDataOptions(
                    clearHistory = clearHistory,
                    clearCookies = clearCookies,
                    clearCache = clearCache,
                    clearSiteStorage = clearCookies,
                    clearSiteSettings = clearSiteSettings,
                    clearClosedTabs = clearHistory,
                    timeRange = selectedRange
                )
            )
            clearedConfirmation = true
        },
        enabled = anySelected,
        colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed, contentColor = Color.White),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 50.dp)
            .testTag("delete_data_confirm_button")
    ) {
        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Delete data", fontWeight = FontWeight.SemiBold)
    }

    if (clearedConfirmation) {
        Text(
            text = "Selected browsing data deletion requested for ${selectedRange.label.lowercase()}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
internal fun AiChatPrivacyDetailBody(
    onClearAllLocalAiChats: () -> Unit
) {
    var confirmWipe by remember { mutableStateOf(false) }
    var wiped by remember { mutableStateOf(false) }

    DetailGroupLabel("Security guarantees")
    DetailPanel {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "VEYRA AI conversations and prompts are encrypted exclusively on your device inside an isolated SQLCipher AES-256 database protected by Android Keystore.",
                style = MaterialTheme.typography.bodyMedium,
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
        }
    }

    DetailGroupLabel("Local data management")
    DetailPanel(modifier = Modifier.testTag("settings_ai_chat_privacy_dialog")) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!confirmWipe) {
                Button(
                    onClick = {
                        confirmWipe = true
                        wiped = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("settings_ai_chat_privacy_clear_button")
                ) {
                    Text("Clear All Local AI Chats", fontWeight = FontWeight.SemiBold)
                }
            } else {
                Text(
                    text = "This permanently wipes every locally stored AI chat conversation on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AuraDangerRed
                )
                Button(
                    onClick = {
                        onClearAllLocalAiChats()
                        confirmWipe = false
                        wiped = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("settings_ai_chat_privacy_confirm_clear_button")
                ) {
                    Text("Confirm Wipe All Local AI Chats", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { confirmWipe = false },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
            if (wiped) {
                Text(
                    text = "All local AI chats have been cleared.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
internal fun PcCursorSizeDetailBody(
    preferences: BrowserPreferences,
    onPcCursorSizePxChanged: (Int) -> Unit
) {
    var sizePxSlider by remember(preferences.pcCursorSizePx) { mutableIntStateOf(preferences.pcCursorSizePx) }
    val previewScale = PcModeStore.cursorSizePxToScale(sizePxSlider)

    DetailGroupLabel("Preview & scale")
    DetailPanel {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 88.dp, height = 74.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.radialGradient(listOf(Color(0xFF1E2638), Color(0xFF111520))))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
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
                Text(
                    text = "${sizePxSlider}px",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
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
    VeyraPrimaryButton(
        text = "Apply cursor size",
        onClick = { onPcCursorSizePxChanged(sizePxSlider) },
        modifier = Modifier.fillMaxWidth()
    )
}
