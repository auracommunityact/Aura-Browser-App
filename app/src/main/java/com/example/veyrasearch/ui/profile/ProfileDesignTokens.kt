package com.example.veyrasearch.ui.profile

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

@Immutable
data class ProfilePalette(
    val isDark: Boolean,
    val background: Color,
    val card: Color,
    val cardSubtle: Color,
    val primary: Color,
    val primaryContainer: Color,
    val onPrimary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val border: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val error: Color,
    val errorContainer: Color
)

@Composable
fun rememberProfilePalette(): ProfilePalette {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) {
        ProfilePalette(
            isDark = true,
            background = Color(0xFF171717),
            card = Color(0xFF252629),
            cardSubtle = Color(0xFF1E1F22),
            primary = Color(0xFF8AB4F8),
            primaryContainer = Color(0xFF1B3152),
            onPrimary = Color(0xFF0D2240),
            textPrimary = Color(0xFFE8EAED),
            textSecondary = Color(0xFFBDC1C6),
            border = Color(0xFF3C4043),
            success = Color(0xFF81C995),
            successContainer = Color(0xFF173A24),
            warning = Color(0xFFFDD663),
            warningContainer = Color(0xFF3D3112),
            error = Color(0xFFF28B82),
            errorContainer = Color(0xFF421C1A)
        )
    } else {
        ProfilePalette(
            isDark = false,
            background = Color(0xFFF8F9FA),
            card = Color(0xFFFFFFFF),
            cardSubtle = Color(0xFFF1F3F4),
            primary = Color(0xFF1A73E8),
            primaryContainer = Color(0xFFE8F0FE),
            onPrimary = Color(0xFFFFFFFF),
            textPrimary = Color(0xFF202124),
            textSecondary = Color(0xFF5F6368),
            border = Color(0xFFDADCE0),
            success = Color(0xFF137333),
            successContainer = Color(0xFFE6F4EA),
            warning = Color(0xFFB06000),
            warningContainer = Color(0xFFFEF7E0),
            error = Color(0xFFC5221F),
            errorContainer = Color(0xFFFCE8E6)
        )
    }
}
