package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color

// =============================================================================
// VJ AGENCY — High-Contrast Light & OLED Dark Semantic Palette
// =============================================================================

// Static Brand Accent & On-Brand White Tokens
val ForestGreen = Color(0xFF1D5B37)        // Top app bars, primary CTAs, brand accent
val ForestGreenDark = Color(0xFF16472B)    // Pressed / deep accent green
val ForestGreenLight = Color(0xFF287347)   // Supporting green highlight
val PureWhite = Color(0xFFFFFFFF)          // Crisp white ink on brand green headers/buttons & light cards

// Crisp High-Contrast Light Palette Tokens
val LightCanvas = Color(0xFFF8FAFC)        // Clean off-white canvas (#F8FAFC)
val LightCard = Color(0xFFFFFFFF)          // Pure white elevated card (#FFFFFF)
val LightInk = Color(0xFF0F172A)           // High-contrast slate text (#0F172A)
val LightMuted = Color(0xFF64748B)         // WCAG AA slate secondary ink (#64748B)
val LightBorder = Color(0xFFE2E8F0)        // Clear 1dp hairline border (#E2E8F0)
val LightSegmentedTrack = Color(0xFFEFF3F8)
val LightSoftSage = Color(0xFFE8F5EE)
val LightAlertAmber = Color(0xFFB45309)
val LightAlertAmberBg = Color(0xFFFEF3C7)
val LightCrimsonError = Color(0xFFB91C1C)
val LightCrimsonErrorBg = Color(0xFFFEE2E2)
val LightSlate300 = Color(0xFFCBD5E1)
val LightCyanAccent = Color(0xFF0F766E)

// True OLED-Friendly Dark Palette Tokens
val DarkCanvas = Color(0xFF0B1120)         // Deep slate canvas (#0B1120)
val DarkCard = Color(0xFF1E293B)           // Elevated dark surface (#1E293B)
val DarkInk = Color(0xFFF8FAFC)            // Crisp off-white text (#F8FAFC)
val DarkMuted = Color(0xFF94A3B8)          // WCAG AA muted slate text (#94A3B8)
val DarkBorder = Color(0xFF334155)         // Subtle dark hairline border (#334155)
val DarkSegmentedTrack = Color(0xFF152033)
val DarkSoftSage = Color(0xFF132E22)
val DarkAccentGreen = Color(0xFF34D399)    // WCAG AAA emerald ink on dark surfaces
val DarkTopBarSurface = Color(0xFF113522)  // Harmonized dark brand header bar
val DarkAlertAmber = Color(0xFFFBBF24)     // WCAG AAA amber ink on dark surfaces
val DarkAlertAmberBg = Color(0xFF3B2406)
val DarkCrimsonError = Color(0xFFF87171)   // WCAG AA+ crimson ink on dark surfaces
val DarkCrimsonErrorBg = Color(0xFF3F1215)
val DarkSlate300 = Color(0xFF475569)
val DarkCyanAccent = Color(0xFF2DD4BF)

/**
 * Semantic color bundle provided via [LocalAgencyColors] and mirrored in Compose snapshot state
 * so every screen, card, badge, toggle, and chart adapts immediately to Light and Dark modes.
 */
@Immutable
data class AgencySemanticColors(
    val isDark: Boolean,
    val canvas: Color,
    val card: Color,
    val ink: Color,
    val muted: Color,
    val border: Color,
    val segmentedTrack: Color,
    val softSage: Color,
    val accentInk: Color,
    val topBarContainer: Color,
    val alertAmber: Color,
    val alertAmberBg: Color,
    val crimsonError: Color,
    val crimsonErrorBg: Color,
    val slate300: Color,
    val cyanAccent: Color
)

val LightAgencySemanticColors = AgencySemanticColors(
    isDark = false,
    canvas = LightCanvas,
    card = LightCard,
    ink = LightInk,
    muted = LightMuted,
    border = LightBorder,
    segmentedTrack = LightSegmentedTrack,
    softSage = LightSoftSage,
    accentInk = ForestGreen,
    topBarContainer = ForestGreen,
    alertAmber = LightAlertAmber,
    alertAmberBg = LightAlertAmberBg,
    crimsonError = LightCrimsonError,
    crimsonErrorBg = LightCrimsonErrorBg,
    slate300 = LightSlate300,
    cyanAccent = LightCyanAccent
)

val DarkAgencySemanticColors = AgencySemanticColors(
    isDark = true,
    canvas = DarkCanvas,
    card = DarkCard,
    ink = DarkInk,
    muted = DarkMuted,
    border = DarkBorder,
    segmentedTrack = DarkSegmentedTrack,
    softSage = DarkSoftSage,
    accentInk = DarkAccentGreen,
    topBarContainer = DarkTopBarSurface,
    alertAmber = DarkAlertAmber,
    alertAmberBg = DarkAlertAmberBg,
    crimsonError = DarkCrimsonError,
    crimsonErrorBg = DarkCrimsonErrorBg,
    slate300 = DarkSlate300,
    cyanAccent = DarkCyanAccent
)

internal val ActiveAgencyPaletteState = mutableStateOf(LightAgencySemanticColors)

// Snapshot-backed semantic tokens: automatically recompose and adapt to Light & Dark mode
val WarmOffWhite: Color get() = ActiveAgencyPaletteState.value.canvas
val CardSurface: Color get() = ActiveAgencyPaletteState.value.card
val HairlineBorder: Color get() = ActiveAgencyPaletteState.value.border
val SegmentedTrack: Color get() = ActiveAgencyPaletteState.value.segmentedTrack
val SoftSage: Color get() = ActiveAgencyPaletteState.value.softSage

// Typography & Semantic Ink
val PrimaryInk: Color get() = ActiveAgencyPaletteState.value.ink
val SecondaryMuted: Color get() = ActiveAgencyPaletteState.value.muted
val AlertAmber: Color get() = ActiveAgencyPaletteState.value.alertAmber
val AlertAmberBg: Color get() = ActiveAgencyPaletteState.value.alertAmberBg
val CrimsonError: Color get() = ActiveAgencyPaletteState.value.crimsonError
val CrimsonErrorBg: Color get() = ActiveAgencyPaletteState.value.crimsonErrorBg

// Legacy Aliases mapped cleanly to the active Light/Dark semantic palette
val DeepPastureGreen = ForestGreen
val PastureGreenLight = ForestGreenLight
val WarmMilkCream: Color get() = WarmOffWhite

val DeepNavy = ForestGreen
val RoyalBlue = ForestGreen
val VjBluePrimary = ForestGreen
val NavyPrimary = ForestGreen
val VjBlueDark = ForestGreenDark
val VjBlueLight = ForestGreenLight
val VjCyanAccent: Color get() = ActiveAgencyPaletteState.value.cyanAccent

val GoldAccent: Color get() = AlertAmber
val GoldLight = Color(0xFFF59E0B)
val AmberAccent: Color get() = AlertAmber
val AmberLight = Color(0xFFF59E0B)
val AmberGold: Color get() = AlertAmber

val ArokyaGreenAccent: Color get() = ActiveAgencyPaletteState.value.accentInk
val ArokyaGreenLight: Color get() = SoftSage

val EmeraldSuccess: Color get() = ActiveAgencyPaletteState.value.accentInk
val SuccessGreen: Color get() = ActiveAgencyPaletteState.value.accentInk

val Slate50: Color get() = WarmOffWhite
val Slate100: Color get() = WarmOffWhite
val Slate200: Color get() = HairlineBorder
val Slate300: Color get() = ActiveAgencyPaletteState.value.slate300
val Slate600: Color get() = SecondaryMuted
val Slate800: Color get() = PrimaryInk
val Slate900: Color get() = PrimaryInk

// Role Badge Colors
val AdminBadgeBg: Color get() = AlertAmberBg
val AdminBadgeText: Color get() = AlertAmber
val StaffBadgeBg: Color get() = SoftSage
val StaffBadgeText: Color get() = ActiveAgencyPaletteState.value.accentInk
