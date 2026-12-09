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

## Amendment 2026-12-09: soft sage revision (TT-045)
Requested by the human with four reference designs: a calm sage-and-cream palette for the Teacher and Admin web, a card dashboard (hero with illustration, stat row with one highlighted card, charts, material cards, recent orders), and child-friendly learning screens on Android (mascots, sky banner, pastel tiles, week tracker). Token names are unchanged; only values changed, on both platforms at once.

| Token | Before | After |
|---|---|---|
| background | #FFF5E9 | #F7F4EC |
| surface | #FFFDF8 | #FFFEFA |
| surfaceVariant | #F6EBDD | #F0ECE1 |
| neutralContainer / disabledContainer | #EFE5D8 | #E9E4D7 |
| onSurface | #493A32 | #2F3B30 |
| onSurfaceVariant | #5A4A40 | #56604F |
| mutedText | #6B5A4E | #5E6356 |
| border | #E8D9C6 | #E5E0D2 |
| borderStrong | #8A7767 | #858373 |
| primary / primaryHover | #2F7653 / #255F42 | #4A704E / #3F6143 |
| primaryContainer / onPrimaryContainer | #CFE5D5 / #173D2A | #E1EAD9 / #24402A |
| secondary | #3E6B55 | #527553 |
| secondaryContainer / onSecondaryContainer | #DCE9D8 / #173D2A | #DCE7D3 / #24402A |
| disabledText | #8A7767 | #7D7B6C |
| inverseSurface / inversePrimary | #493A32 / #CFE5D5 | #33433A / #C9DCBF |

Mustard, terracotta, info, semantic colours and Art Red are unchanged. Every text pair was recomputed (`design-system.md` §1); the one failing pair (primary text on sage container) stays forbidden, as before. `inverseSurface` is now also used as the fill of dashboard chart cards (text in `inverseOnSurface`, 10.48:1).
