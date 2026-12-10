package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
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
        onPrimary = VeyraMidnightNavy,
        primaryContainer = VeyraDeepBlueHighest,
        onPrimaryContainer = VeyraIceWhite,
        secondary = VeyraElectricCyanSoft,
        onSecondary = VeyraMidnightNavy,
        secondaryContainer = VeyraDeepBlueElevated,
        onSecondaryContainer = VeyraIceWhite,
        tertiary = VeyraSuccessGreen,
        onTertiary = VeyraMidnightNavy,
        background = VeyraMidnightNavy,
        onBackground = VeyraIceWhite,
        surface = VeyraMidnightNavy,
        onSurface = VeyraIceWhite,
        surfaceVariant = VeyraDeepBlue,
        onSurfaceVariant = VeyraIceMuted,
        surfaceContainerLowest = Color(0xFF040E18),
        surfaceContainerLow = VeyraDeepBlue,
        surfaceContainer = VeyraDeepBlueElevated,
        surfaceContainerHigh = VeyraDeepBlueHighest,
        surfaceContainerHighest = Color(0xFF1C476E),
        outline = VeyraSubtleBorder,
        outlineVariant = Color(0xFF12304B),
        error = VeyraErrorRed,
        onError = VeyraMidnightNavy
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
        primaryContainer = Color(0xFFD5F3FC),
        onPrimaryContainer = VeyraMidnightNavy,
        secondary = VeyraDeepBlue,
        onSecondary = VeyraIceWhite,
        secondaryContainer = VeyraLightSurfaceHigh,
        onSecondaryContainer = VeyraMidnightNavy,
        tertiary = Color(0xFF0D9488),
        onTertiary = Color.White,
        background = VeyraLightBackground,
        onBackground = VeyraLightOnSurface,
        surface = VeyraLightSurface,
        onSurface = VeyraLightOnSurface,
        surfaceVariant = VeyraLightSurfaceLow,
        onSurfaceVariant = VeyraLightOnSurfaceVariant,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = VeyraLightSurfaceLow,
        surfaceContainer = Color(0xFFEDF7FC),
        surfaceContainerHigh = VeyraLightSurfaceHigh,
        surfaceContainerHighest = Color(0xFFC5E1F0),
        outline = VeyraLightBorder,
        outlineVariant = Color(0xFFDCEBF3),
        error = Color(0xFFDC2626),
        onError = Color.White
    )
}

internal val VeyraPrivateColorScheme = darkColorScheme(
    primary = VeyraPrivateAccent,
    onPrimary = VeyraPrivateBackground,
    primaryContainer = Color(0xFF2B265E),
    onPrimaryContainer = VeyraPrivateOnSurface,
    secondary = VeyraPrivateAccentSoft,
    onSecondary = VeyraPrivateBackground,
    secondaryContainer = VeyraPrivateSurfaceHigh,
    onSecondaryContainer = VeyraPrivateOnSurface,
    tertiary = VeyraSuccessGreen,
    onTertiary = VeyraPrivateBackground,
    background = VeyraPrivateBackground,
    onBackground = VeyraPrivateOnSurface,
    surface = VeyraPrivateBackground,
    onSurface = VeyraPrivateOnSurface,
    surfaceVariant = VeyraPrivateSurface,
    onSurfaceVariant = VeyraPrivateOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF05060D),
    surfaceContainerLow = VeyraPrivateSurface,
    surfaceContainer = VeyraPrivateSurfaceHigh,
    surfaceContainerHigh = Color(0xFF23284A),
    surfaceContainerHighest = Color(0xFF2E3460),
    outline = VeyraPrivateBorder,
    outlineVariant = Color(0xFF21264A),
    error = VeyraErrorRed,
    onError = VeyraPrivateBackground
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
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VeyraBrowserTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentPreset: AccentPreset = AccentPreset.ELECTRIC_CYAN,
    isPrivate: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = resolveVeyraDarkState(
        themeMode = themeMode,
        isPrivate = isPrivate,
        systemDark = systemDark
    )

    val colorScheme = resolveVeyraColorScheme(
        themeMode = themeMode,
        accentPreset = accentPreset,
        isPrivate = isPrivate,
        systemDark = systemDark
    )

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
    themeMode: ThemeMode = ThemeMode.DARK,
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
