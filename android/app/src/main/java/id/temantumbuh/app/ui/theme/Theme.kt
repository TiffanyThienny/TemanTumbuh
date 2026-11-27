package id.temantumbuh.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import id.temantumbuh.app.R

// Warm Nature (ADR 0016), mapping from docs/design/tokens.md section (a).
val TtColorScheme = lightColorScheme(
    primary = TtPrimary,
    onPrimary = TtOnPrimary,
    primaryContainer = TtPrimaryContainer,
    onPrimaryContainer = TtOnPrimaryContainer,
    inversePrimary = TtInversePrimary,
    secondary = TtSecondary,
    onSecondary = TtOnSecondary,
    secondaryContainer = TtSecondaryContainer,
    onSecondaryContainer = TtOnSecondaryContainer,
    tertiary = TtTertiary,
    onTertiary = TtOnTertiary,
    tertiaryContainer = TtTertiaryContainer,
    onTertiaryContainer = TtOnTertiaryContainer,
    background = TtBackground,
    onBackground = TtOnSurface,
    surface = TtSurface,
    onSurface = TtOnSurface,
    surfaceVariant = TtSurfaceVariant,
    onSurfaceVariant = TtOnSurfaceVariant,
    surfaceTint = Color.Transparent,          // tonal elevation off: cards stay `surface`
    inverseSurface = TtInverseSurface,
    inverseOnSurface = TtInverseOnSurface,
    error = TtError,
    onError = TtOnError,
    errorContainer = TtErrorContainer,
    onErrorContainer = TtOnErrorContainer,
    outline = TtBorderStrong,                 // meaningful boundaries (>= 3:1)
    outlineVariant = TtBorder,                // decorative dividers
    scrim = TtScrim,
    surfaceBright = TtSurface,
    surfaceDim = TtSurfaceVariant,
    surfaceContainerLowest = TtWhite,
    surfaceContainerLow = TtSurface,
    surfaceContainer = TtSurface,
    surfaceContainerHigh = TtSurfaceVariant,
    surfaceContainerHighest = TtNeutralContainer,
)

/** Tokens Material 3 has no slot for. */
@Immutable
data class TtExtendedColors(
    val mutedText: Color = TtMutedText,
    val borderStrong: Color = TtBorderStrong,
    val accent: Color = TtAccent,
    val onAccent: Color = TtOnAccent,
    val accentContainer: Color = TtAccentContainer,
    val onAccentContainer: Color = TtOnAccentContainer,
    val accentDecor: Color = TtAccentDecor,
    val success: Color = TtSuccess,
    val onSuccess: Color = TtOnSuccess,
    val successContainer: Color = TtSuccessContainer,
    val onSuccessContainer: Color = TtOnSuccessContainer,
    val warning: Color = TtWarning,
    val onWarning: Color = TtOnWarning,
    val warningContainer: Color = TtWarningContainer,
    val onWarningContainer: Color = TtOnWarningContainer,
    val info: Color = TtInfo,
    val onInfo: Color = TtOnInfo,
    val infoContainer: Color = TtInfoContainer,
    val onInfoContainer: Color = TtOnInfoContainer,
    val neutralContainer: Color = TtNeutralContainer,
    val disabledContainer: Color = TtDisabledContainer,
    val disabledText: Color = TtDisabledText,
    val focusRing: Color = TtFocusRing,
    val primaryHover: Color = TtPrimaryHover,
    val scrim: Color = TtScrim.copy(alpha = TtScrimAlpha),
    // "Simulasi AI · Mode Demo" badge
    val simulationContainer: Color = TtTertiaryContainer,
    val onSimulation: Color = TtOnTertiaryContainer,
    val simulationBorder: Color = TtTertiary,
)

val LocalTtColors = staticCompositionLocalOf { TtExtendedColors() }

// Nunito (OFL, android/app/NUNITO_OFL.txt) bundled as one variable font; weights via the wght axis.
@OptIn(ExperimentalTextApi::class)
private fun nunito(weight: FontWeight) = Font(
    R.font.nunito_variable, weight, FontStyle.Normal,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val Nunito = FontFamily(
    nunito(FontWeight.Normal), nunito(FontWeight.SemiBold), nunito(FontWeight.Bold), nunito(FontWeight.ExtraBold),
)

private fun style(size: Int, lineHeight: Int, weight: FontWeight) =
    TextStyle(fontFamily = Nunito, fontWeight = weight, fontSize = size.sp, lineHeight = lineHeight.sp)

val TtTypography = Typography(
    displayLarge = style(57, 64, FontWeight.Bold),
    displayMedium = style(45, 52, FontWeight.Bold),
    displaySmall = style(36, 44, FontWeight.Bold),
    headlineLarge = style(32, 40, FontWeight.Bold),
    headlineMedium = style(28, 36, FontWeight.Bold),
    headlineSmall = style(24, 32, FontWeight.Bold),
    titleLarge = style(22, 28, FontWeight.SemiBold),
    titleMedium = style(16, 24, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 16, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.SemiBold),
    labelMedium = style(12, 16, FontWeight.SemiBold),
    labelSmall = style(11, 16, FontWeight.SemiBold),
)

/** Learning-screen styles (not part of Material Typography). */
object TtLearningType {
    val glyph = style(120, 132, FontWeight.ExtraBold)   // numerals / letters
    val word = style(40, 48, FontWeight.Bold)           // vocabulary, object names
    val picture = style(40, 52, FontWeight.Normal)      // emoji pictures (taller line for glyph bounds)
    val choice = style(28, 36, FontWeight.Bold)         // answer choice inside a 72dp button
}

val TtShapes = Shapes(
    extraSmall = RoundedCornerShape(TtRadius.xs),   // tags, focus
    small = RoundedCornerShape(TtRadius.sm),        // menus, tooltips
    medium = RoundedCornerShape(TtRadius.md),       // buttons, inputs
    large = RoundedCornerShape(TtRadius.lg),        // cards
    extraLarge = RoundedCornerShape(TtRadius.xl),   // dialogs, sheets, learning tiles
)
val TtPillShape = RoundedCornerShape(percent = 50) // chips, badges

@Composable
fun TemanTumbuhTheme(content: @Composable () -> Unit) {
    // Light theme only; no dynamic colour (keeps the brand palette and verified contrast).
    CompositionLocalProvider(LocalTtColors provides TtExtendedColors()) {
        MaterialTheme(colorScheme = TtColorScheme, typography = TtTypography, shapes = TtShapes, content = content)
    }
}

object TtTheme {
    val colors: TtExtendedColors
        @Composable get() = LocalTtColors.current
}
