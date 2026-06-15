package com.forgeandfable.ui.theme

import androidx.compose.ui.graphics.Color

// Dark editorial archive palette inspired by aged paper, brass, and ink.

// Surface & Background
val SurfaceDim            = Color(0xFF080807)
val Surface               = Color(0xFF0B0B0A)
val SurfaceBright         = Color(0xFF272622)
val SurfaceContainerLowest = Color(0xFF060605)
val SurfaceContainerLow   = Color(0xFF10100E)
val SurfaceContainer      = Color(0xFF151411)
val SurfaceContainerHigh  = Color(0xFF1C1B17)
val SurfaceContainerHighest = Color(0xFF25231D)
val Background             = Color(0xFF0B0B0A)
val SurfaceVariant        = Color(0xFF2C2921)

// On-Surface / On-Background
val OnSurface             = Color(0xFFF1EEE6)
val OnSurfaceVariant       = Color(0xFFA9A196)
val OnBackground          = Color(0xFFF1EEE6)
val InverseSurface        = Color(0xFFF6F2E8)
val InverseOnSurface      = Color(0xFF171511)
val InversePrimary        = Color(0xFF725012)

// Primary (Amber / Gold)
val Primary               = Color(0xFFD8B15F)
val PrimaryContainer      = Color(0xFFB98C2F)
val OnPrimary             = Color(0xFF181207)
val OnPrimaryContainer    = Color(0xFF241907)
val PrimaryFixed          = Color(0xFFE4C887)
val PrimaryFixedDim       = Color(0xFFCDA451)
val OnPrimaryFixed        = Color(0xFF161005)
val OnPrimaryFixedVariant = Color(0xFF4A350C)
val SurfaceTint           = Color(0xFFD8B15F)

// Secondary (muted vellum)
val Secondary             = Color(0xFFC8BEA8)
val SecondaryContainer    = Color(0xFF5E5544)
val OnSecondary           = Color(0xFF17140F)
val OnSecondaryContainer  = Color(0xFFE6DCC7)
val SecondaryFixed        = Color(0xFFE6DCC7)
val SecondaryFixedDim     = Color(0xFFC8BEA8)
val OnSecondaryFixed      = Color(0xFF15120D)
val OnSecondaryFixedVariant = Color(0xFF4C4436)

// Tertiary (soft graphite)
val Tertiary              = Color(0xFF8B8981)
val TertiaryContainer     = Color(0xFF3B3830)
val OnTertiary            = Color(0xFF12110F)
val OnTertiaryContainer   = Color(0xFFE3DFD3)
val TertiaryFixed         = Color(0xFFE3DFD3)
val TertiaryFixedDim      = Color(0xFFBDB6A6)
val OnTertiaryFixed       = Color(0xFF15130F)
val OnTertiaryFixedVariant = Color(0xFF504A3B)

// Error
val Error                 = Color(0xFFFFB4AB)
val ErrorContainer        = Color(0xFF93000A)
val OnError               = Color(0xFF690005)
val OnErrorContainer      = Color(0xFFFFDAD6)

// Warning / caution (medium-confidence sources, non-blocking advisories)
val Warning               = Color(0xFFFFB86C)

// Source match confidence
val ConfidenceHigh        = Primary   // amber/gold
val ConfidenceMedium      = Warning   // caution orange
val ConfidenceLow         = Error     // M3 error tone

// Outline
val Outline               = Color(0xFF6F6553)
val OutlineVariant        = Color(0xFF2F2C25)

// White overlay utilities (for borders / scrims)
val WhiteOverlay5  = Color(0x0DFFFFFF)
val WhiteOverlay10 = Color(0x1AFFFFFF)
val WhiteOverlay20 = Color(0x33FFFFFF)
val WhiteOverlay30 = Color(0x4DFFFFFF)
