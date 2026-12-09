package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// =============================================================================
// VJ AGENCY — Calm Dairy & Financial Clarity (Apple HIG Design System)
// =============================================================================

// Core Brand & Surface Tokens
val ForestGreen = Color(0xFF1D5B37)        // Top app bars, primary CTAs, active nav tabs, progress fills
val ForestGreenDark = Color(0xFF16472B)    // Pressed / deep accent green
val ForestGreenLight = Color(0xFF287347)   // Supporting green highlight
val SoftSage = Color(0xFFE8F1EC)           // Icon badges, active nav pill indicator, subtle sage surface
val WarmOffWhite = Color(0xFFF7F6F2)       // Primary screen background (reduces outdoor glare & eye strain)
val PureWhite = Color(0xFFFFFFFF)          // Card surface (#FFFFFF)
val HairlineBorder = Color(0xFFE5E3DC)     // 1.dp hairline card & divider border
val SegmentedTrack = Color(0xFFECEAE3)     // Apple-style segmented control pill track

// Typography & Semantic Ink
val PrimaryInk = Color(0xFF181A18)         // High-contrast dark ink
val SecondaryMuted = Color(0xFF6B706B)     // Muted captions & secondary metadata
val AlertAmber = Color(0xFFB45309)         // Warning text & icon ink
val AlertAmberBg = Color(0xFFFEF3C7)       // Warning pill badge background
val CrimsonError = Color(0xFFB91C1C)       // Error / critical stock state
val CrimsonErrorBg = Color(0xFFFEE2E2)     // Soft critical badge background

// Legacy Aliases mapped cleanly to the Calm Dairy & Financial Clarity system
val DeepPastureGreen = ForestGreen
val PastureGreenLight = ForestGreenLight
val WarmMilkCream = WarmOffWhite

val DeepNavy = ForestGreen
val RoyalBlue = ForestGreen
val VjBluePrimary = ForestGreen
val NavyPrimary = ForestGreen
val VjBlueDark = ForestGreenDark
val VjBlueLight = ForestGreenLight
val VjCyanAccent = Color(0xFF0F766E)

val GoldAccent = AlertAmber
val GoldLight = Color(0xFFF59E0B)
val AmberAccent = AlertAmber
val AmberLight = Color(0xFFF59E0B)
val AmberGold = AlertAmber

val ArokyaGreenAccent = ForestGreen
val ArokyaGreenLight = SoftSage

val EmeraldSuccess = ForestGreen
val SuccessGreen = ForestGreen

val Slate50 = WarmOffWhite
val Slate100 = WarmOffWhite
val Slate200 = HairlineBorder
val Slate300 = Color(0xFFD6D3CA)
val Slate600 = SecondaryMuted
val Slate800 = PrimaryInk
val Slate900 = PrimaryInk

// Role Badge Colors
val AdminBadgeBg = AlertAmberBg
val AdminBadgeText = AlertAmber
val StaffBadgeBg = SoftSage
val StaffBadgeText = ForestGreen
