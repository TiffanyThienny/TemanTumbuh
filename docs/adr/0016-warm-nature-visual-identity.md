# ADR 0016: Warm Nature visual identity and design tokens

Status: accepted (2026-11-21, human request "Complete UI/UX redesign, design system, user comfort & responsive overhaul", TT-020). Supersedes the colour values of the previous design system (cream #FAF0E6, green #2A7449, pastel blue secondary). Token names, typography families and the component rules stay.

## Context
- Android (Parent) and Web (Teacher, Admin) already share one token set (`docs/design/design-system.md`, `tokens.md`), implemented in `android/.../ui/theme/` and `web/src/app/globals.css`. Shared design tokens are a protected contract (`.collaboration/HANDOFF_PROTOCOL.md` §7).
- The human asked for a stronger, warmer and more professional identity, "Warm Nature: playful learning, professional experience", with a fixed brand palette.

## Decision
- **Brand palette:** Forest Green #2F7653 (primary), Warm Cream #FFF5E9 (background), Sage Green #DCE9D8 (secondary panels), Soft Terracotta #E99A78 (decoration only), Soft Mustard #F2CC78 (highlights), Warm Cocoa #493A32 (main text).
- The full token table, derived shades and computed WCAG ratios are in `design-system.md` §1. Every text/background pair used for text meets AA (≥4.5:1). Pairs that fail (Forest Green text on Sage or on the green container) are forbidden and named in the rules.
- Token **names** are unchanged, so both platforms change values only. New token: `accentDecor` (#E99A78), decoration only.
- `secondary` changes from pastel blue to dark sage (#3E6B55); `info` and `focusRing` keep a distinct blue (#2F6A8E) so information and focus stay recognisable.
- Red stays reserved for errors and destructive actions. No decorative gradients on text or controls.
- Fonts: unchanged (Nunito bundled on Android; Inter + Nunito via `next/font` on web). No new font dependency.
- Added token groups: border width, icon size, component heights, motion durations with reduced-motion handling, web breakpoints (`design-system.md` §3).
- Role characters: Parent (Android) warm and playful; Teacher productive; Admin structured. Same tokens, different density and illustration use (`design-system.md` §6, `screens.md`).

## Consequences
- `android/app/src/main/java/id/temantumbuh/app/ui/theme/` and `web/src/app/globals.css` must be updated together with this ADR (TT-020), and every hard-coded colour outside them replaced by tokens.
- Contract fixtures, API, backend and business rules are unaffected.
- Screens that rely on the old blue as "secondary" (e.g. Teacher accents) now use sage; information banners and focus rings stay blue.
