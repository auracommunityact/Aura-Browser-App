package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Exact Material 3 / Material You Browser Palette (Veyra Brand)
// Light Mode: #FFFFFF surface/bg, #F1F3F4 omnibox pill & subtle containers, #1A73E8 accent
val VeyraChromeBlue = Color(0xFF1A73E8)
val VeyraChromeBlueDark = Color(0xFF8AB4F8)
val VeyraChromeBlueContainerLight = Color(0xFFD3E3FD)
val VeyraChromeBlueContainerDark = Color(0xFF004A77)
val VeyraChromeBlueOnContainerLight = Color(0xFF041E49)
val VeyraChromeBlueOnContainerDark = Color(0xFFC2E7FF)

// Light Mode Palette (#FFFFFF / #F1F3F4)
val VeyraLightBackground = Color(0xFFFFFFFF)
val VeyraLightSurface = Color(0xFFFFFFFF)
val VeyraLightSurfaceLow = Color(0xFFF1F3F4)
val VeyraLightSurfaceContainer = Color(0xFFF1F3F4)
val VeyraLightSurfaceHigh = Color(0xFFE8EAED)
val VeyraLightSurfaceHighest = Color(0xFFDADCE0)
val VeyraLightOnSurface = Color(0xFF202124)
val VeyraLightOnSurfaceVariant = Color(0xFF5F6368)
val VeyraLightBorder = Color(0xFFDADCE0)
val VeyraLightPrimary = VeyraChromeBlue

// Dark Mode Palette (#202124 / #303134)
val VeyraMidnightNavy = Color(0xFF202124)
val VeyraDeepBlue = Color(0xFF303134)
val VeyraDeepBlueElevated = Color(0xFF35363A)
val VeyraDeepBlueHighest = Color(0xFF3C4043)
val VeyraIceWhite = Color(0xFFE8EAED)
val VeyraIceMuted = Color(0xFF9AA0A6)
val VeyraSubtleBorder = Color(0xFF3C4043)

// Incognito Mode Palette (#202124 / #303134 dark charcoal with crisp contrast)
val VeyraPrivateBackground = Color(0xFF202124)
val VeyraPrivateSurface = Color(0xFF303134)
val VeyraPrivateSurfaceHigh = Color(0xFF3C4043)
val VeyraPrivateAccent = Color(0xFF8AB4F8)
val VeyraPrivateAccentSoft = Color(0xFFAECbfa)
val VeyraPrivateOnSurface = Color(0xFFE8EAED)
val VeyraPrivateOnSurfaceVariant = Color(0xFFBDC1C6)
val VeyraPrivateBorder = Color(0xFF5F6368)

// Semantic Status Indicators
val VeyraSuccessGreen = Color(0xFF1E8E3E)
val VeyraSuccessGreenDark = Color(0xFF81C995)
val VeyraWarningAmber = Color(0xFFF9AB00)
val VeyraErrorRed = Color(0xFFD93025)
val VeyraErrorRedDark = Color(0xFFF28B82)

// Customizable Accent Presets (Settings -> Appearance; default uses #1A73E8 / #8AB4F8)
val AccentCyanDark = VeyraChromeBlueDark
val AccentCyanLight = VeyraChromeBlue
val AccentAzureDark = Color(0xFF7FCFFF)
val AccentAzureLight = Color(0xFF0B57D0)
val AccentTealDark = Color(0xFF78D9EC)
val AccentTealLight = Color(0xFF007B83)
val AccentVioletDark = Color(0xFFD7AEFB)
val AccentVioletLight = Color(0xFF8430CE)

// Backwards-compatible semantic references for auxiliary views
val VeyraElectricCyan = VeyraChromeBlue
val VeyraElectricCyanDark = Color(0xFF1557B0)
val VeyraElectricCyanSoft = VeyraChromeBlueDark
val AuraPrimaryBlue = VeyraChromeBlue
val AuraSecondaryBlue = VeyraChromeBlue
val AuraPurple = VeyraPrivateAccent
val AuraCyan = VeyraChromeBlue
val AuraSuccessGreen = VeyraSuccessGreen
val AuraSecureGreen = VeyraSuccessGreen
val AuraWarningAmber = VeyraWarningAmber
val AuraErrorRed = VeyraErrorRed
val AuraDangerRed = VeyraErrorRed
val AuraIncognitoAccent = VeyraPrivateAccent
val AuraBackgroundDark = VeyraMidnightNavy
val AuraIncognitoBackground = VeyraPrivateBackground
