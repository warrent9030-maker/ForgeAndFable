package com.forgeandfable.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * Editorial archive typography.
 *   Literata -> serif display / headline faces
 *   ArchiveSans -> compact sans body / label faces
 */

// --- Font families (override at APK level via R.font) ---
val Literata = FontFamily.Serif    // Replace with loaded Literata font
val ArchiveSans = FontFamily.SansSerif

val ForgeAndFableTypography = Typography(
    // Headline Large  (32px / 40px, Literata 600)
    headlineLarge = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
    ),
    // Headline Medium (24px / 32px, Literata 600)
    headlineMedium = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    ),
    // Headline Small  (20px / 28px, Literata 500)
    headlineSmall = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    ),
    // Display Large  (40px / 48px, Literata 700, -0.02em tracking)
    displayLarge = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 48.sp,
        letterSpacing = (-0.02).sp,
    ),
    // Body Large     (18px / 28px, Inter 400)
    bodyLarge = TextStyle(
        fontFamily = ArchiveSans,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        lineHeight = 28.sp,
    ),
    // Body Medium    (16px / 24px, Inter 400)
    bodyMedium = TextStyle(
        fontFamily = ArchiveSans,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    // Body Small     (14px / 20px, Inter 400)
    bodySmall = TextStyle(
        fontFamily = ArchiveSans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    // Label Large    (14px / 20px, Inter 600, 0.05em tracking)
    labelLarge = TextStyle(
        fontFamily = ArchiveSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.05.sp,
    ),
    // Label Medium   (12px / 16px, Inter 500, 0.05em tracking)
    labelMedium = TextStyle(
        fontFamily = ArchiveSans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.05.sp,
    ),
    // Label Small    (11px / 16px, Inter 500, 0.05em tracking) — MD3 default fine
    labelSmall = TextStyle(
        fontFamily = ArchiveSans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.05.sp,
    ),
)
