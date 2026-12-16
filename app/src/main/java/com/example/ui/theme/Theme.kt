package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.settings.AccentPreset
import com.example.settings.ThemeMode

private fun veyraDarkColorScheme(accent: AccentPreset): ColorScheme {
    val primary = when (accent) {
        AccentPreset.ELECTRIC_CYAN -> AccentCyanDark
        AccentPreset.SKY_AZURE -> AccentAzureDark
        AccentPreset.MINT_TEAL -> AccentTealDark
        AccentPreset.NEON_VIOLET -> AccentVioletDark
    }
    return darkColorScheme(
        primary = primary,
        onPrimary = Color(0xFF062E6F),
        primaryContainer = VeyraChromeBlueContainerDark,
        onPrimaryContainer = VeyraChromeBlueOnContainerDark,
        secondary = VeyraChromeBlueDark,
        onSecondary = Color(0xFF062E6F),
        secondaryContainer = Color(0xFF394457),
        onSecondaryContainer = VeyraIceWhite,
        tertiary = VeyraSuccessGreenDark,
        onTertiary = Color(0xFF0D3818),
        background = VeyraMidnightNavy,
        onBackground = VeyraIceWhite,
        surface = VeyraMidnightNavy,
        onSurface = VeyraIceWhite,
        surfaceVariant = VeyraDeepBlue,
        onSurfaceVariant = VeyraIceMuted,
        surfaceContainerLowest = Color(0xFF17181B),
        surfaceContainerLow = VeyraDeepBlue,
        surfaceContainer = VeyraDeepBlueElevated,
        surfaceContainerHigh = VeyraDeepBlueHighest,
        surfaceContainerHighest = Color(0xFF4A4D51),
        outline = VeyraSubtleBorder,
        outlineVariant = Color(0xFF35363A),
        error = VeyraErrorRedDark,
        onError = Color(0xFF601410)
    )
}

private fun veyraLightColorScheme(accent: AccentPreset): ColorScheme {
    val primary = when (accent) {
        AccentPreset.ELECTRIC_CYAN -> AccentCyanLight
        AccentPreset.SKY_AZURE -> AccentAzureLight
        AccentPreset.MINT_TEAL -> AccentTealLight
        AccentPreset.NEON_VIOLET -> AccentVioletLight
    }
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = VeyraChromeBlueContainerLight,
        onPrimaryContainer = VeyraChromeBlueOnContainerLight,
        secondary = Color(0xFF5F6368),
        onSecondary = Color.White,
        secondaryContainer = VeyraLightSurfaceHigh,
        onSecondaryContainer = VeyraLightOnSurface,
        tertiary = VeyraSuccessGreen,
        onTertiary = Color.White,
        background = VeyraLightBackground,
        onBackground = VeyraLightOnSurface,
        surface = VeyraLightSurface,
        onSurface = VeyraLightOnSurface,
        surfaceVariant = VeyraLightSurfaceLow,
        onSurfaceVariant = VeyraLightOnSurfaceVariant,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = VeyraLightSurfaceLow,
        surfaceContainer = VeyraLightSurfaceContainer,
        surfaceContainerHigh = VeyraLightSurfaceHigh,
        surfaceContainerHighest = VeyraLightSurfaceHighest,
        outline = VeyraLightBorder,
        outlineVariant = Color(0xFFE8EAED),
        error = VeyraErrorRed,
        onError = Color.White
    )
}

internal val VeyraPrivateColorScheme = darkColorScheme(
    primary = VeyraPrivateAccent,
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF394457),
    onPrimaryContainer = VeyraPrivateOnSurface,
    secondary = VeyraPrivateAccentSoft,
    onSecondary = VeyraPrivateBackground,
    secondaryContainer = VeyraPrivateSurfaceHigh,
    onSecondaryContainer = VeyraPrivateOnSurface,
    tertiary = VeyraSuccessGreenDark,
    onTertiary = Color(0xFF0D3818),
    background = VeyraPrivateBackground,
    onBackground = VeyraPrivateOnSurface,
    surface = VeyraPrivateBackground,
    onSurface = VeyraPrivateOnSurface,
    surfaceVariant = VeyraPrivateSurface,
    onSurfaceVariant = VeyraPrivateOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF17181B),
    surfaceContainerLow = VeyraPrivateSurface,
    surfaceContainer = Color(0xFF35363A),
    surfaceContainerHigh = VeyraPrivateSurfaceHigh,
    surfaceContainerHighest = Color(0xFF4A4D51),
    outline = VeyraPrivateBorder,
    outlineVariant = Color(0xFF3C4043),
    error = VeyraErrorRedDark,
    onError = Color(0xFF601410)
)

internal fun resolveVeyraDarkState(
    themeMode: ThemeMode,
    isPrivate: Boolean,
    systemDark: Boolean
): Boolean = when {
    isPrivate -> true
    themeMode == ThemeMode.DARK -> true
    themeMode == ThemeMode.LIGHT -> false
    else -> systemDark
}

internal fun resolveVeyraColorScheme(
    themeMode: ThemeMode,
    accentPreset: AccentPreset,
    isPrivate: Boolean,
    systemDark: Boolean
): ColorScheme {
    val useDark = resolveVeyraDarkState(themeMode, isPrivate, systemDark)
    return when {
        isPrivate -> VeyraPrivateColorScheme
        useDark -> veyraDarkColorScheme(accentPreset)
        else -> veyraLightColorScheme(accentPreset)
    }
}

val VeyraShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VeyraBrowserTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accentPreset: AccentPreset = AccentPreset.ELECTRIC_CYAN,
    isPrivate: Boolean = false,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val useDark = resolveVeyraDarkState(
        themeMode = themeMode,
        isPrivate = isPrivate,
        systemDark = systemDark
    )

    val colorScheme = if (
        dynamicColor &&
        !isPrivate &&
        themeMode == ThemeMode.SYSTEM &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ) {
        if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        resolveVeyraColorScheme(
            themeMode = themeMode,
            accentPreset = accentPreset,
            isPrivate = isPrivate,
            systemDark = systemDark
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VeyraTypography,
        shapes = VeyraShapes,
        content = content
    )
}

@Composable
fun AuraBrowserTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    isIncognito: Boolean = false,
    content: @Composable () -> Unit
) {
    VeyraBrowserTheme(
        themeMode = themeMode,
        accentPreset = AccentPreset.ELECTRIC_CYAN,
        isPrivate = isIncognito,
        content = content
    )
}
