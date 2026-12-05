package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.settings.ThemeMode

private val AuraDarkColorScheme = darkColorScheme(
    primary = AuraPrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0A397A),
    onPrimaryContainer = Color(0xFFD6E7FF),
    secondary = AuraSecondaryBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF173155),
    onSecondaryContainer = Color(0xFFD0E4FF),
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF042230),
    background = AuraBackgroundDark,
    onBackground = AuraTextPrimaryDark,
    surface = AuraCardDark,
    onSurface = AuraTextPrimaryDark,
    surfaceVariant = AuraCardElevatedDark,
    onSurfaceVariant = AuraTextSecondaryDark,
    outline = AuraBorderDark,
    outlineVariant = Color(0xFF2B3547),
    error = AuraDangerRed,
    onError = Color.White
)

private val AuraLightColorScheme = lightColorScheme(
    primary = AuraPrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDAE9FF),
    onPrimaryContainer = Color(0xFF002454),
    secondary = AuraSecondaryBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5F0FF),
    onSecondaryContainer = Color(0xFF0A2D5C),
    tertiary = Color(0xFF0284C7),
    onTertiary = Color.White,
    background = AuraBackgroundLight,
    onBackground = AuraTextPrimaryLight,
    surface = AuraCardLight,
    onSurface = AuraTextPrimaryLight,
    surfaceVariant = AuraCardElevatedLight,
    onSurfaceVariant = AuraTextSecondaryLight,
    outline = AuraBorderLight,
    outlineVariant = Color(0xFFE2E8F0),
    error = AuraDangerRed,
    onError = Color.White
)

private val AuraIncognitoColorScheme = darkColorScheme(
    primary = AuraIncognitoAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF332166),
    onPrimaryContainer = Color(0xFFE9DDFF),
    secondary = Color(0xFFA78BFA),
    onSecondary = Color.White,
    background = AuraIncognitoBackground,
    onBackground = Color.White,
    surface = AuraIncognitoSurface,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF252B42),
    onSurfaceVariant = Color(0xFFA5B0C7),
    outline = Color(0xFF3B4261),
    outlineVariant = Color(0xFF282F47),
    error = AuraDangerRed,
    onError = Color.White
)

val AuraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AuraBrowserTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    isIncognito: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = when {
        isIncognito -> AuraIncognitoColorScheme
        useDark -> AuraDarkColorScheme
        else -> AuraLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AuraTypography,
        shapes = AuraShapes,
        content = content
    )
}
