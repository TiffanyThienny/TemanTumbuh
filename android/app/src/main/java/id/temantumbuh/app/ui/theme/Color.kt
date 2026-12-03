package id.temantumbuh.app.ui.theme

import androidx.compose.ui.graphics.Color

// Warm Nature palette (ADR 0016). Values from docs/design/tokens.md section (a);
// source of truth and contrast ratios: docs/design/design-system.md section 1.
// These are the only colour literals in ui/** (Theme.kt maps them to roles).

// Base
val TtBackground = Color(0xFFFFF5E9)          // warm cream
val TtSurface = Color(0xFFFFFDF8)
val TtSurfaceVariant = Color(0xFFF6EBDD)
val TtNeutralContainer = Color(0xFFEFE5D8)
val TtOnSurface = Color(0xFF493A32)
val TtOnSurfaceVariant = Color(0xFF5A4A40)
val TtMutedText = Color(0xFF6B5A4E)
val TtBorder = Color(0xFFE8D9C6)              // decorative only
val TtBorderStrong = Color(0xFF8A7767)

// Primary – Forest Green
val TtPrimary = Color(0xFF2F7653)
val TtPrimaryHover = Color(0xFF255F42)
val TtOnPrimary = Color(0xFFFFFFFF)
val TtPrimaryContainer = Color(0xFFCFE5D5)
val TtOnPrimaryContainer = Color(0xFF173D2A)

// Secondary – sage (Sage Green panels)
val TtSecondary = Color(0xFF3E6B55)
val TtOnSecondary = Color(0xFFFFFFFF)
val TtSecondaryContainer = Color(0xFFDCE9D8)
val TtOnSecondaryContainer = Color(0xFF173D2A)

// Tertiary – Soft Mustard
val TtTertiary = Color(0xFF7A5A00)
val TtOnTertiary = Color(0xFFFFFFFF)
val TtTertiaryContainer = Color(0xFFF2CC78)
val TtOnTertiaryContainer = Color(0xFF4A3600)

// Accent – Soft Terracotta (extended)
val TtAccent = Color(0xFFA5492A)
val TtOnAccent = Color(0xFFFFFFFF)
val TtAccentContainer = Color(0xFFF8DCCD)
val TtOnAccentContainer = Color(0xFF5A2410)
val TtAccentDecor = Color(0xFFE99A78)        // Soft Terracotta: illustrations/decoration only, never text
/**
 * Art Red (TT-033, human-approved, docs/design/tokens.md): illustration-only, for teaching the colour red (the
 * "Merah" vocabulary drawing). Never used for UI, text, state or feedback (errors keep the error tokens).
 */
val TtArtRed = Color(0xFFD64541)

// Semantic
val TtError = Color(0xFFB3261E)
val TtOnError = Color(0xFFFFFFFF)
val TtErrorContainer = Color(0xFFF9DEDC)
val TtOnErrorContainer = Color(0xFF601410)
val TtSuccess = Color(0xFF1F7A44)
val TtOnSuccess = Color(0xFFFFFFFF)
val TtSuccessContainer = Color(0xFFD3EEDC)
val TtOnSuccessContainer = Color(0xFF0E3B20)
val TtWarning = Color(0xFF8A5A00)
val TtOnWarning = Color(0xFFFFFFFF)
val TtWarningContainer = Color(0xFFFCE8B8)
val TtOnWarningContainer = Color(0xFF4A3000)
val TtInfo = Color(0xFF2F6A8E)
val TtOnInfo = Color(0xFFFFFFFF)
val TtInfoContainer = Color(0xFFD9E8F2)
val TtOnInfoContainer = Color(0xFF0F3354)

// States
val TtDisabledContainer = Color(0xFFEFE5D8)
val TtDisabledText = Color(0xFF8A7767)
val TtFocusRing = Color(0xFF2F6A8E)
val TtInverseSurface = Color(0xFF493A32)
val TtInverseOnSurface = Color(0xFFFFFFFF)
val TtInversePrimary = Color(0xFFCFE5D5)
val TtScrim = Color(0xFF493A32)              // apply at 40% alpha (TtScrimAlpha)
const val TtScrimAlpha = 0.4f

// Pure white, used only for surfaceContainerLowest (tokens.md Theme.kt mapping).
val TtWhite = Color(0xFFFFFFFF)
