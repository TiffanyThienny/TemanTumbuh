# TemanTumbuh Design Tokens: Platform Mappings

Source of truth: `design-system.md` (values and contrast ratios). If a value here differs from `design-system.md`, `design-system.md` wins; report the mismatch to the main session. Values: Warm Nature palette (ADR 0016, 2026-11-21).

These snippets are implementation guidance for `tt-android` and `tt-web`. They were not compiled by UI/UX; the owning agents verify them in their builds.

## (a) Android: Jetpack Compose Material 3

Fonts: Nunito (OFL) is bundled as one variable font, `android/app/src/main/res/font/nunito_variable.ttf` (the app uses it with weight variations; the four static files below are an equivalent alternative, not required). The `R` import assumes the app namespace is `id.temantumbuh.app`; adjust if the Android module uses another namespace.

### Color.kt
```kotlin
package id.temantumbuh.app.ui.theme

import androidx.compose.ui.graphics.Color

// Base
val TtBackground = Color(0xFFF7F4EC)          // soft cream (TT-045)
val TtSurface = Color(0xFFFFFEFA)
val TtSurfaceVariant = Color(0xFFF0ECE1)
val TtNeutralContainer = Color(0xFFE9E4D7)
val TtOnSurface = Color(0xFF2F3B30)
val TtOnSurfaceVariant = Color(0xFF56604F)
val TtMutedText = Color(0xFF5E6356)
val TtBorder = Color(0xFFE5E0D2)              // decorative only
val TtBorderStrong = Color(0xFF858373)

// Primary – Forest Green
val TtPrimary = Color(0xFF4A704E)             // white text 5.65:1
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

// Illustration-only teaching colour (TT-033, human approval 2026-12-02)
val TtArtRed = Color(0xFFD64541)             // True red for learning drawings that teach the colour "Merah/Red"; never UI, text or state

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
val TtScrim = Color(0xFF2F3B30)              // apply at 40% alpha
```

### Theme.kt
```kotlin
package id.temantumbuh.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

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
    surfaceTint = Color.Transparent,          // no tonal tint on cards
    inverseSurface = TtInverseSurface,
    inverseOnSurface = TtInverseOnSurface,
    error = TtError,
    onError = TtOnError,
    errorContainer = TtErrorContainer,
    onErrorContainer = TtOnErrorContainer,
    outline = TtBorderStrong,                 // meaningful boundaries (≥3:1)
    outlineVariant = TtBorder,                // decorative dividers
    scrim = TtScrim,
    surfaceBright = TtSurface,
    surfaceDim = TtSurfaceVariant,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = TtSurface,
    surfaceContainer = TtSurface,
    surfaceContainerHigh = TtSurfaceVariant,
    surfaceContainerHighest = TtNeutralContainer,
)

/** Tokens Material 3 has no slot for. */
@Immutable
data class TtExtendedColors(
    val mutedText: Color = TtMutedText,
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
    // "Simulasi AI · Mode Demo" badge
    val simulationContainer: Color = TtTertiaryContainer,
    val onSimulation: Color = TtOnTertiaryContainer,
    val simulationBorder: Color = TtTertiary,
)

val LocalTtColors = staticCompositionLocalOf { TtExtendedColors() }

@Composable
fun TemanTumbuhTheme(content: @Composable () -> Unit) {
    // Light theme only in this phase; no dynamic color (keeps brand palette and verified contrast).
    CompositionLocalProvider(LocalTtColors provides TtExtendedColors()) {
        MaterialTheme(
            colorScheme = TtColorScheme,
            typography = TtTypography,
            shapes = TtShapes,
            content = content,
        )
    }
}

object TtTheme {
    val colors: TtExtendedColors
        @Composable get() = LocalTtColors.current
}
```

### Type.kt
```kotlin
package id.temantumbuh.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import id.temantumbuh.app.R

val Nunito = FontFamily(
    Font(R.font.nunito_regular, FontWeight.Normal),
    Font(R.font.nunito_semibold, FontWeight.SemiBold),
    Font(R.font.nunito_bold, FontWeight.Bold),
    Font(R.font.nunito_extrabold, FontWeight.ExtraBold),
)

private fun style(size: Int, lineHeight: Int, weight: FontWeight) = TextStyle(
    fontFamily = Nunito,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
)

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
}
```

### Shape.kt and Dimens.kt
```kotlin
package id.temantumbuh.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val TtShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),   // tags, focus
    small = RoundedCornerShape(8.dp),        // menus, tooltips
    medium = RoundedCornerShape(12.dp),      // buttons, inputs
    large = RoundedCornerShape(16.dp),       // cards
    extraLarge = RoundedCornerShape(24.dp),  // dialogs, sheets, learning tiles
)
val TtPillShape = RoundedCornerShape(percent = 50) // chips, badges

object TtSpacing {
    val s0 = 0.dp; val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp
    val s5 = 20.dp; val s6 = 24.dp; val s8 = 32.dp; val s10 = 40.dp; val s12 = 48.dp; val s16 = 64.dp
}

object TtElevation {
    val level0 = 0.dp; val level1 = 1.dp; val level2 = 3.dp; val level3 = 6.dp // shadowElevation
}

object TtSize {
    val minTouch = 48.dp
    val learningControl = 64.dp
    val buttonHeight = 48.dp
}
```

## (b) Web: CSS custom properties + Tailwind v4

Fonts: load Inter (dashboards) and Nunito via `next/font/google` and expose them as `--font-inter` / `--font-nunito` variables on `<html>`; the tokens below reference those variables with system fallbacks.

### `web/src/app/globals.css` (suggested)
```css
@import "tailwindcss";

:root {
  /* Base */
  --tt-color-background: #f7f4ec;
  --tt-color-surface: #fffefa;
  --tt-color-surface-variant: #f0ece1;
  --tt-color-neutral-container: #e9e4d7;
  --tt-color-on-surface: #2f3b30;
  --tt-color-on-surface-variant: #56604f;
  --tt-color-muted: #5e6356;
  --tt-color-border: #e5e0d2;          /* decorative only */
  --tt-color-border-strong: #858373;   /* inputs, meaningful boundaries */

  /* Primary – Forest Green */
  --tt-color-primary: #4a704e;
  --tt-color-primary-hover: #3f6143;
  --tt-color-on-primary: #ffffff;
  --tt-color-primary-container: #e1ead9;
  --tt-color-on-primary-container: #24402a;

  /* Secondary – sage (Sage Green panels) */
  --tt-color-secondary: #527553;
  --tt-color-on-secondary: #ffffff;
  --tt-color-secondary-container: #dce7d3;
  --tt-color-on-secondary-container: #24402a;

  /* Tertiary – Soft Mustard */
  --tt-color-tertiary: #7a5a00;
  --tt-color-on-tertiary: #ffffff;
  --tt-color-tertiary-container: #f2cc78;
  --tt-color-on-tertiary-container: #4a3600;

  /* Accent – Soft Terracotta */
  --tt-color-accent: #a5492a;
  --tt-color-on-accent: #ffffff;
  --tt-color-accent-container: #f8dccd;
  --tt-color-on-accent-container: #5a2410;
  --tt-color-accent-decor: #e99a78; /* Soft Terracotta: illustrations/decoration only, never text */

  /* Semantic */
  --tt-color-error: #b3261e;
  --tt-color-on-error: #ffffff;
  --tt-color-error-container: #f9dedc;
  --tt-color-on-error-container: #601410;
  --tt-color-success: #1f7a44;
  --tt-color-on-success: #ffffff;
  --tt-color-success-container: #d3eedc;
  --tt-color-on-success-container: #0e3b20;
  --tt-color-warning: #8a5a00;
  --tt-color-on-warning: #ffffff;
  --tt-color-warning-container: #fce8b8;
  --tt-color-on-warning-container: #4a3000;
  --tt-color-info: #2f6a8e;
  --tt-color-on-info: #ffffff;
  --tt-color-info-container: #d9e8f2;
  --tt-color-on-info-container: #0f3354;

  /* States */
  --tt-color-disabled-container: #e9e4d7;
  --tt-color-disabled-text: #858373;
  --tt-color-focus-ring: #2f6a8e;
  --tt-color-inverse-surface: #33433a;
  --tt-color-inverse-on-surface: #ffffff;
  --tt-color-inverse-primary: #c9dcbf;
  --tt-color-scrim: rgb(73 58 50 / 0.4);

  /* Simulation label */
  --tt-color-simulation-container: var(--tt-color-tertiary-container);
  --tt-color-on-simulation: var(--tt-color-on-tertiary-container);
  --tt-color-simulation-border: var(--tt-color-tertiary);

  /* Typography */
  --tt-font-sans: var(--font-inter), system-ui, -apple-system, "Segoe UI", Roboto, sans-serif;
  --tt-font-friendly: var(--font-nunito), system-ui, -apple-system, "Segoe UI", Roboto, sans-serif;

  /* Radius */
  --tt-radius-xs: 4px;
  --tt-radius-sm: 8px;
  --tt-radius-md: 12px;
  --tt-radius-lg: 16px;
  --tt-radius-xl: 24px;
  --tt-radius-full: 9999px;

  /* Elevation */
  --tt-shadow-1: 0 1px 2px rgb(73 58 50 / 0.08), 0 1px 3px rgb(73 58 50 / 0.06);
  --tt-shadow-2: 0 2px 6px rgb(73 58 50 / 0.10);
  --tt-shadow-3: 0 8px 24px rgb(73 58 50 / 0.16);

  /* Spacing (4-pt) */
  --tt-space-1: 4px;  --tt-space-2: 8px;  --tt-space-3: 12px; --tt-space-4: 16px;
  --tt-space-5: 20px; --tt-space-6: 24px; --tt-space-8: 32px; --tt-space-10: 40px;
  --tt-space-12: 48px; --tt-space-16: 64px;
}

/* Tailwind v4: map tokens to utilities (bg-primary, text-on-primary, rounded-lg, shadow-1 …). */
@theme inline {
  --color-background: var(--tt-color-background);
  --color-surface: var(--tt-color-surface);
  --color-surface-variant: var(--tt-color-surface-variant);
  --color-neutral-container: var(--tt-color-neutral-container);
  --color-on-surface: var(--tt-color-on-surface);
  --color-on-surface-variant: var(--tt-color-on-surface-variant);
  --color-muted: var(--tt-color-muted);
  --color-border: var(--tt-color-border);
  --color-border-strong: var(--tt-color-border-strong);

  --color-primary: var(--tt-color-primary);
  --color-primary-hover: var(--tt-color-primary-hover);
  --color-on-primary: var(--tt-color-on-primary);
  --color-primary-container: var(--tt-color-primary-container);
  --color-on-primary-container: var(--tt-color-on-primary-container);
  --color-secondary: var(--tt-color-secondary);
  --color-on-secondary: var(--tt-color-on-secondary);
  --color-secondary-container: var(--tt-color-secondary-container);
  --color-on-secondary-container: var(--tt-color-on-secondary-container);
  --color-tertiary: var(--tt-color-tertiary);
  --color-on-tertiary: var(--tt-color-on-tertiary);
  --color-tertiary-container: var(--tt-color-tertiary-container);
  --color-on-tertiary-container: var(--tt-color-on-tertiary-container);
  --color-accent: var(--tt-color-accent);
  --color-on-accent: var(--tt-color-on-accent);
  --color-accent-container: var(--tt-color-accent-container);
  --color-on-accent-container: var(--tt-color-on-accent-container);
  --color-accent-decor: var(--tt-color-accent-decor);

  --color-error: var(--tt-color-error);
  --color-on-error: var(--tt-color-on-error);
  --color-error-container: var(--tt-color-error-container);
  --color-on-error-container: var(--tt-color-on-error-container);
  --color-success: var(--tt-color-success);
  --color-on-success: var(--tt-color-on-success);
  --color-success-container: var(--tt-color-success-container);
  --color-on-success-container: var(--tt-color-on-success-container);
  --color-warning: var(--tt-color-warning);
  --color-on-warning: var(--tt-color-on-warning);
  --color-warning-container: var(--tt-color-warning-container);
  --color-on-warning-container: var(--tt-color-on-warning-container);
  --color-info: var(--tt-color-info);
  --color-on-info: var(--tt-color-on-info);
  --color-info-container: var(--tt-color-info-container);
  --color-on-info-container: var(--tt-color-on-info-container);

  --color-disabled-container: var(--tt-color-disabled-container);
  --color-disabled-text: var(--tt-color-disabled-text);
  --color-focus-ring: var(--tt-color-focus-ring);
  --color-inverse-surface: var(--tt-color-inverse-surface);
  --color-inverse-on-surface: var(--tt-color-inverse-on-surface);
  --color-inverse-primary: var(--tt-color-inverse-primary);
  --color-simulation-container: var(--tt-color-simulation-container);
  --color-on-simulation: var(--tt-color-on-simulation);
  --color-simulation-border: var(--tt-color-simulation-border);

  --font-sans: var(--tt-font-sans);
  --font-friendly: var(--tt-font-friendly);

  --radius-xs: var(--tt-radius-xs);
  --radius-sm: var(--tt-radius-sm);
  --radius-md: var(--tt-radius-md);
  --radius-lg: var(--tt-radius-lg);
  --radius-xl: var(--tt-radius-xl);

  --shadow-1: var(--tt-shadow-1);
  --shadow-2: var(--tt-shadow-2);
  --shadow-3: var(--tt-shadow-3);

  /* Tailwind's default --spacing (0.25rem = 4px) already matches the 4-pt scale: p-4 = 16px. */
}

html { background: var(--tt-color-background); color: var(--tt-color-on-surface); font-family: var(--tt-font-sans); }

:focus-visible {
  outline: 2px solid var(--tt-color-focus-ring);
  outline-offset: 2px;
}

@media (prefers-reduced-motion: reduce) {
  *, *::before, *::after { animation-duration: 0.01ms !important; transition-duration: 0.01ms !important; }
}
```

Usage examples: primary button `bg-primary text-on-primary hover:bg-primary-hover rounded-md h-10 px-5`; card `bg-surface rounded-lg shadow-1 p-4`; input `bg-surface border border-border-strong rounded-md h-10 px-3 aria-[invalid=true]:border-2 aria-[invalid=true]:border-error`; simulation badge `bg-simulation-container text-on-simulation border-[1.5px] border-dashed border-simulation-border rounded-full`.
