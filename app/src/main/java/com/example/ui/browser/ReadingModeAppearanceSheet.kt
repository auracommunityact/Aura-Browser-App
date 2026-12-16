package com.example.ui.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.reader.ReadingModeAppearance
import com.example.reader.ReadingModeFontFamily
import com.example.reader.ReadingModeLineSpacing
import com.example.reader.ReadingModeTheme
import com.example.ui.theme.InterFamily
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraChromeBlue
import kotlin.math.roundToInt

/**
 * Exact Chrome Android Material 3 Reading Mode Appearance Bottom Sheet:
 * - Page Color Theme: Light (#FFFFFF), Sepia (#F8F1E3), Dark (#202124)
 * - Font Family: Sans-serif, Serif, Monospace
 * - Text Size: A- / 75%..200% Slider / A+ with live percentage
 * - Line Spacing: Compact, Standard, Relaxed
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingModeAppearanceSheet(
    appearance: ReadingModeAppearance,
    onSelectTheme: (ReadingModeTheme) -> Unit,
    onSelectFontFamily: (ReadingModeFontFamily) -> Unit,
    onFontSizePercentChange: (Int) -> Unit,
    onSelectLineSpacing: (ReadingModeLineSpacing) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetContainerColor = if (appearance.theme.isDarkSurface) {
        Color(0xFF28292C)
    } else {
        Color(0xFFFFFFFF)
    }
    val sheetPrimaryText = if (appearance.theme.isDarkSurface) {
        Color(0xFFE8EAED)
    } else {
        Color(0xFF202124)
    }
    val sheetSecondaryText = if (appearance.theme.isDarkSurface) {
        Color(0xFF9AA0A6)
    } else {
        Color(0xFF5F6368)
    }
    val sheetAccent = if (appearance.theme.isDarkSurface) Color(0xFF8AB4F8) else VeyraChromeBlue
    val chipUnselectedBg = if (appearance.theme.isDarkSurface) Color(0xFF35363A) else Color(0xFFF1F3F4)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetContainerColor,
        contentColor = sheetPrimaryText,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier.testTag("reading_mode_appearance_sheet")
    ) {
        ReadingModeAppearanceContent(
            appearance = appearance,
            primaryText = sheetPrimaryText,
            secondaryText = sheetSecondaryText,
            accent = sheetAccent,
            chipUnselectedBg = chipUnselectedBg,
            onSelectTheme = onSelectTheme,
            onSelectFontFamily = onSelectFontFamily,
            onFontSizePercentChange = onFontSizePercentChange,
            onSelectLineSpacing = onSelectLineSpacing,
            onDismiss = onDismiss
        )
    }
}

@Composable
internal fun ReadingModeAppearanceContent(
    appearance: ReadingModeAppearance,
    primaryText: Color,
    secondaryText: Color,
    accent: Color,
    chipUnselectedBg: Color,
    onSelectTheme: (ReadingModeTheme) -> Unit,
    onSelectFontFamily: (ReadingModeFontFamily) -> Unit,
    onFontSizePercentChange: (Int) -> Unit,
    onSelectLineSpacing: (ReadingModeLineSpacing) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = primaryText
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("reading_appearance_close_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close appearance controls",
                    tint = secondaryText
                )
            }
        }

        // 1. Chrome Page Color Theme (Light / Sepia / Dark)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Theme",
                style = MaterialTheme.typography.labelLarge,
                color = secondaryText
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReadingModeTheme.entries.forEach { themeOption ->
                    val isSelected = appearance.theme == themeOption
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .semantics { selected = isSelected }
                            .clickable(role = Role.RadioButton) { onSelectTheme(themeOption) }
                            .testTag("reading_theme_${themeOption.name.lowercase()}"),
                        shape = RoundedCornerShape(14.dp),
                        color = themeOption.backgroundColor,
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) accent else themeOption.dividerColor
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = if (appearance.theme.isDarkSurface) Color(0xFF202124) else Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.size(6.dp))
                            }
                            Text(
                                text = themeOption.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = themeOption.primaryTextColor
                            )
                        }
                    }
                }
            }
        }

        // 2. Chrome Font Family Selector (Sans-serif / Serif / Monospace)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Font",
                style = MaterialTheme.typography.labelLarge,
                color = secondaryText
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReadingModeFontFamily.entries.forEach { fontOption ->
                    val isSelected = appearance.fontFamily == fontOption
                    val previewFamily = resolveReadingFontFamily(fontOption)
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .semantics { selected = isSelected }
                            .clickable(role = Role.RadioButton) { onSelectFontFamily(fontOption) }
                            .testTag("reading_font_${fontOption.name.lowercase()}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) accent.copy(alpha = 0.16f) else chipUnselectedBg,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 0.dp,
                            color = if (isSelected) accent else Color.Transparent
                        )
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = fontOption.label,
                                fontFamily = previewFamily,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) accent else primaryText,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 3. Chrome Text Size Slider (A- ... 75% to 200% ... A+)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Text size",
                    style = MaterialTheme.typography.labelLarge,
                    color = secondaryText
                )
                Text(
                    text = "${appearance.sanitizedFontSizePercent}%",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    modifier = Modifier.testTag("reading_font_size_label")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        onFontSizePercentChange(
                            (appearance.sanitizedFontSizePercent - 10).coerceAtLeast(
                                ReadingModeAppearance.MIN_FONT_SIZE_PERCENT
                            )
                        )
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("reading_font_size_decrease")
                ) {
                    Text(
                        text = "A",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryText
                    )
                }

                Slider(
                    value = appearance.sanitizedFontSizePercent.toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(
                            ReadingModeAppearance.MIN_FONT_SIZE_PERCENT,
                            ReadingModeAppearance.MAX_FONT_SIZE_PERCENT
                        )
                        onFontSizePercentChange(snapped)
                    },
                    valueRange = ReadingModeAppearance.MIN_FONT_SIZE_PERCENT.toFloat()..
                        ReadingModeAppearance.MAX_FONT_SIZE_PERCENT.toFloat(),
                    steps = 24,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = chipUnselectedBg
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("reading_font_size_slider")
                )

                IconButton(
                    onClick = {
                        onFontSizePercentChange(
                            (appearance.sanitizedFontSizePercent + 10).coerceAtMost(
                                ReadingModeAppearance.MAX_FONT_SIZE_PERCENT
                            )
                        )
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("reading_font_size_increase")
                ) {
                    Text(
                        text = "A",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText
                    )
                }
            }
        }

        // 4. Line Spacing Control
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Line spacing",
                style = MaterialTheme.typography.labelLarge,
                color = secondaryText
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReadingModeLineSpacing.entries.forEach { spacingOption ->
                    val isSelected = appearance.lineSpacing == spacingOption
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .semantics { selected = isSelected }
                            .clickable(role = Role.RadioButton) { onSelectLineSpacing(spacingOption) }
                            .testTag("reading_spacing_${spacingOption.name.lowercase()}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) accent.copy(alpha = 0.16f) else chipUnselectedBg,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 0.dp,
                            color = if (isSelected) accent else Color.Transparent
                        )
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = spacingOption.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) accent else primaryText,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

internal fun resolveReadingFontFamily(choice: ReadingModeFontFamily): FontFamily = when (choice) {
    ReadingModeFontFamily.SANS_SERIF -> InterFamily
    ReadingModeFontFamily.SERIF -> FontFamily.Serif
    ReadingModeFontFamily.MONOSPACE -> JetBrainsMonoFamily
}
