package id.temantumbuh.app.ui.theme

import androidx.compose.ui.graphics.Color

// Warm Nature palette (ADR 0016), soft sage revision (TT-045, human request 2026-12-09). Values from docs/design/tokens.md section (a);
// source of truth and contrast ratios: docs/design/design-system.md section 1.
// These are the only colour literals in ui/** (Theme.kt maps them to roles).

// Base
val TtBackground = Color(0xFFF7F4EC)          // soft cream
val TtSurface = Color(0xFFFFFEFA)
val TtSurfaceVariant = Color(0xFFF0ECE1)
val TtNeutralContainer = Color(0xFFE9E4D7)
val TtOnSurface = Color(0xFF2F3B30)
val TtOnSurfaceVariant = Color(0xFF56604F)
val TtMutedText = Color(0xFF5E6356)
val TtBorder = Color(0xFFE5E0D2)              // decorative only
val TtBorderStrong = Color(0xFF858373)

// Primary – soft forest sage (TT-045)
val TtPrimary = Color(0xFF4A704E)
val TtPrimaryHover = Color(0xFF3F6143)
val TtOnPrimary = Color(0xFFFFFFFF)
val TtPrimaryContainer = Color(0xFFE1EAD9)
val TtOnPrimaryContainer = Color(0xFF24402A)

// Secondary – sage (Sage Green panels)
val TtSecondary = Color(0xFF527553)
val TtOnSecondary = Color(0xFFFFFFFF)
val TtSecondaryContainer = Color(0xFFDCE7D3)
val TtOnSecondaryContainer = Color(0xFF24402A)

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
val TtDisabledContainer = Color(0xFFE9E4D7)
val TtDisabledText = Color(0xFF7D7B6C)
val TtFocusRing = Color(0xFF2F6A8E)
val TtInverseSurface = Color(0xFF33433A)
val TtInverseOnSurface = Color(0xFFFFFFFF)
val TtInversePrimary = Color(0xFFC9DCBF)
val TtScrim = Color(0xFF2F3B30)              // apply at 40% alpha (TtScrimAlpha)
const val TtScrimAlpha = 0.4f

// Pure white, used only for surfaceContainerLowest (tokens.md Theme.kt mapping).
val TtWhite = Color(0xFFFFFFFF)
