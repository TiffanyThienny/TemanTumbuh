package id.temantumbuh.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Colours of the cartoon illustrations (TT-027: apel, bola, kucing, mobil, gajah, buku). Built ONLY from
 * the Warm Nature tokens in Color.kt (ADR 0016, docs/design/tokens.md). The one illustration-only token is
 * [TtArtRed] ([red], TT-033), used only to teach the colour red ("Merah").
 * Illustrations are decorative: they never carry text, so no contrast pair applies to these fills.
 */
@Immutable
data class TtIllustrationPalette(
    /** Outlines, eyes and wheels (Warm Cocoa). */
    val ink: Color = TtOnSurface,
    /** Highlights and the paper of the book. */
    val cream: Color = TtSurface,
    /** Soft Terracotta (decoration only). */
    val terracotta: Color = TtAccentDecor,
    val forest: Color = TtPrimary,
    val mustard: Color = TtTertiaryContainer,
    val ochre: Color = TtTertiary,
    val mint: Color = TtPrimaryContainer,
    val sage: Color = TtSecondaryContainer,
    val blush: Color = TtAccentContainer,
    /** Ground shadows. */
    val sand: Color = TtBorder,
    /** Art Red (TT-033): only the "Merah" drawing, to teach the colour red. Never UI, text or state. */
    val red: Color = TtArtRed,
)

val TtIllustration = TtIllustrationPalette()
