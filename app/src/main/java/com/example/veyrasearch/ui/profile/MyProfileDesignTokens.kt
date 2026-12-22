package com.example.veyrasearch.ui.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Exact Light & Dark design tokens for the redesigned VEYRA My Profile screen.
 * Animated over 200ms so theme changes transition smoothly without flicker or state loss.
 */
@Immutable
data class MyProfilePalette(
    val isDark: Boolean,
    val background: Color,
    val surfaceElevated: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val chevron: Color,
    val divider: Color,
    val cameraBadgeBackground: Color,
    val cameraBadgeBorder: Color,
    val cameraBadgeIcon: Color,
    val editButtonBackground: Color,
    val editButtonPressed: Color,
    val editButtonText: Color,
    val logoutIcon: Color,
    val pressedRowBackground: Color,
    val footerText: Color,
    val avatarFallbackBackground: Color
)

private val MyProfileColorTween = tween<Color>(durationMillis = 200)

@Composable
fun rememberMyProfilePalette(): MyProfilePalette {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val background by animateColorAsState(
        targetValue = if (isDark) Color(0xFF0F1115) else Color(0xFFFFFFFF),
        animationSpec = MyProfileColorTween,
        label = "my_profile_bg"
    )
    val surfaceElevated by animateColorAsState(
        targetValue = if (isDark) Color(0xFF171A21) else Color(0xFFFFFFFF),
        animationSpec = MyProfileColorTween,
        label = "my_profile_surface"
    )
    val primaryText by animateColorAsState(
        targetValue = if (isDark) Color(0xFFF3F4F6) else Color(0xFF1F2937),
        animationSpec = MyProfileColorTween,
        label = "my_profile_primary_text"
    )
    val secondaryText by animateColorAsState(
        targetValue = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280),
        animationSpec = MyProfileColorTween,
        label = "my_profile_secondary_text"
    )
    val chevron by animateColorAsState(
        targetValue = if (isDark) Color(0xFF6B7280) else Color(0xFF9CA3AF),
        animationSpec = MyProfileColorTween,
        label = "my_profile_chevron"
    )
    val divider by animateColorAsState(
        targetValue = if (isDark) Color(0xFF1F242D) else Color(0xFFF1F5F9),
        animationSpec = MyProfileColorTween,
        label = "my_profile_divider"
    )
    val cameraBadgeBackground by animateColorAsState(
        targetValue = if (isDark) Color(0xFF1E222B) else Color(0xFFFFFFFF),
        animationSpec = MyProfileColorTween,
        label = "my_profile_badge_bg"
    )
    val cameraBadgeBorder by animateColorAsState(
        targetValue = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB),
        animationSpec = MyProfileColorTween,
        label = "my_profile_badge_border"
    )
    val cameraBadgeIcon by animateColorAsState(
        targetValue = if (isDark) Color(0xFFF3F4F6) else Color(0xFF1F2937),
        animationSpec = MyProfileColorTween,
        label = "my_profile_badge_icon"
    )
    val editButtonPressed by animateColorAsState(
        targetValue = if (isDark) Color(0xFF22C55E) else Color(0xFF15803D),
        animationSpec = MyProfileColorTween,
        label = "my_profile_edit_pressed"
    )
    val logoutIcon by animateColorAsState(
        targetValue = if (isDark) Color(0xFFF87171) else Color(0xFFE15258),
        animationSpec = MyProfileColorTween,
        label = "my_profile_logout_icon"
    )
    val pressedRowBackground by animateColorAsState(
        targetValue = if (isDark) Color(0xFF191D26) else Color(0xFFF8FAFC),
        animationSpec = MyProfileColorTween,
        label = "my_profile_row_pressed"
    )
    val footerText by animateColorAsState(
        targetValue = if (isDark) Color(0xFF525866) else Color(0xFFB0B7C3),
        animationSpec = MyProfileColorTween,
        label = "my_profile_footer"
    )
    val avatarFallbackBackground by animateColorAsState(
        targetValue = if (isDark) Color(0xFF1E222B) else Color(0xFFF1F5F9),
        animationSpec = MyProfileColorTween,
        label = "my_profile_avatar_bg"
    )

    return MyProfilePalette(
        isDark = isDark,
        background = background,
        surfaceElevated = surfaceElevated,
        primaryText = primaryText,
        secondaryText = secondaryText,
        chevron = chevron,
        divider = divider,
        cameraBadgeBackground = cameraBadgeBackground,
        cameraBadgeBorder = cameraBadgeBorder,
        cameraBadgeIcon = cameraBadgeIcon,
        editButtonBackground = Color(0xFF16A34A),
        editButtonPressed = editButtonPressed,
        editButtonText = Color(0xFFFFFFFF),
        logoutIcon = logoutIcon,
        pressedRowBackground = pressedRowBackground,
        footerText = footerText,
        avatarFallbackBackground = avatarFallbackBackground
    )
}
