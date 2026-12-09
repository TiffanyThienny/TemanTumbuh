# TemanTumbuh Design System: Warm Nature

Owner: main session (UI/UX direction, `.collaboration/AGENT_MATRIX.md`). Applies to Android (Parent) and Web (Teacher, Admin). Platform code mappings: `tokens.md`. Per-screen guidance: `screens.md`. Decision record: [ADR 0016](../adr/0016-warm-nature-visual-identity.md).

**Identity: Warm Nature, "Playful learning, professional experience".** Warm, natural, friendly, modern, trustworthy and educational; playful without looking childish. Forest Green is the brand colour, Warm Cream the page background. Parent screens (Android) may be playful; Teacher and Admin dashboards (Web) stay calm and professional with the same tokens.

Scope of this version: light theme only. A dark theme is not defined yet. Do not invent one per platform.

## 1. Color tokens

Brand palette (ADR 0016, soft sage revision TT-045 on 2026-12-09 at the human's request: calmer sage greens and a neutral cream, from the reference designs):

| Name | Hex | Role |
|---|---|---|
| Soft Forest Sage | #4A704E | `primary`: main buttons, links, active navigation |
| Soft Cream | #F7F4EC | `background`: page/app background |
| Sage Green | #DCE7D3 | `secondaryContainer`: secondary cards and panels |
| Soft Terracotta | #E99A78 | `accentDecor`: illustrations and decoration only (never text, never the only cue) |
| Soft Mustard | #F2CC78 | `tertiaryContainer`: highlights, statistic accents, "Simulasi AI" label |
| Deep Sage Ink | #2F3B30 | `onSurface`: main text |

Pastel and brand fills are containers. Darker shades carry text, icons and solid buttons so that WCAG AA holds on cream. Red is reserved for errors and destructive actions. No decorative gradients on text or controls.

| Token | Hex | Use |
|---|---|---|
| background | #F7F4EC | App/page background (Warm Cream) |
| surface | #FFFEFA | Cards, sheets, inputs, table body |
| surfaceVariant | #F0ECE1 | Table header, sections, idle chips |
| neutralContainer | #E9E4D7 | Neutral badges (DRAFT, CANCELLED…) |
| onBackground / onSurface | #2F3B30 | Main text (Warm Cocoa) |
| onSurfaceVariant | #56604F | Text on surfaceVariant |
| mutedText | #5E6356 | Secondary text, helper text, captions |
| border | #E5E0D2 | Decorative dividers only |
| borderStrong | #858373 | Input outlines, meaningful boundaries (≥3:1) |
| primary | #4A704E | Primary buttons, links, active nav (Forest Green) |
| primaryHover / pressed | #3F6143 | Hover/pressed for primary |
| onPrimary | #FFFFFF | Text on primary |
| primaryContainer | #E1EAD9 | Selected chips, active nav pill, highlight cards |
| onPrimaryContainer | #24402A | Text on primaryContainer |
| secondary | #527553 | Secondary solid accents (sage, dark) |
| onSecondary | #FFFFFF | |
| secondaryContainer | #DCE7D3 | Secondary cards and panels (Sage Green) |
| onSecondaryContainer | #24402A | Text on secondaryContainer |
| tertiary | #7A5A00 | Mustard-family text/icons, simulation border |
| onTertiary | #FFFFFF | |
| tertiaryContainer | #F2CC78 | Highlights, statistic accents, "Simulasi AI" label (Soft Mustard) |
| onTertiaryContainer | #4A3600 | |
| accent | #A5492A | Terracotta text/icons, promotional emphasis |
| onAccent | #FFFFFF | |
| accentContainer | #F8DCCD | Learning tiles, warm highlights |
| onAccentContainer | #5A2410 | |
| accentDecor | #E99A78 | Illustrations, decorative shapes only (Soft Terracotta) |
| error | #B3261E | Destructive buttons, error text, unread badge |
| onError | #FFFFFF | |
| errorContainer | #F9DEDC | Error banners, REJECTED/FAILED badges |
| onErrorContainer | #601410 | |
| success | #1F7A44 | Success icons/text |
| onSuccess | #FFFFFF | |
| successContainer | #D3EEDC | APPROVED/PAID badges, success toast |
| onSuccessContainer | #0E3B20 | |
| warning | #8A5A00 | Warning icons/text |
| onWarning | #FFFFFF | |
| warningContainer | #FCE8B8 | PENDING badges, warning banner |
| onWarningContainer | #4A3000 | |
| info | #2F6A8E | Info icons/text |
| onInfo | #FFFFFF | |
| infoContainer | #D9E8F2 | REFUNDED/COMPLETED badges, info banner |
| onInfoContainer | #0F3354 | |
| disabledContainer | #E9E4D7 | Disabled button/input fill |
| disabledText | #858373 | Disabled labels |
| focusRing | #2F6A8E | 2px focus outline, 2px offset |
| inverseSurface | #33433A | Snackbar/toast, tooltips |
| inverseOnSurface | #FFFFFF | |
| inversePrimary | #C9DCBF | Action text on inverseSurface |
| scrim | #2F3B30 @ 40% | Dialog/bottom-sheet backdrop |

### Computed contrast ratios (WCAG 2.x relative luminance, recomputed with Python for the soft sage revision, TT-045, 2026-12-09)

Thresholds: body text ≥ 4.5:1; large text (≥18pt / ≥14pt bold) and icons/UI boundaries ≥ 3:1.

| Foreground | Background | Ratio | Result |
|---|---|---|---|
| onSurface #2F3B30 | background #F7F4EC | 10.68 | AA body |
| onSurface #2F3B30 | surface #FFFEFA | 11.63 | AA body |
| onSurface #2F3B30 | surfaceVariant #F0ECE1 | 9.94 | AA body |
| onSurface #2F3B30 | neutralContainer #E9E4D7 | 9.25 | AA body |
| onSurface #2F3B30 | secondaryContainer #DCE7D3 | 9.17 | AA body |
| onSurface #2F3B30 | tertiaryContainer #F2CC78 | 7.65 | AA body |
| onSurface #2F3B30 | accentDecor #E99A78 | 5.23 | AA body |
| onSurfaceVariant #56604F | surfaceVariant | 5.59 | AA body |
| mutedText #5E6356 | background | 5.63 | AA body |
| mutedText #5E6356 | surface | 6.13 | AA body |
| mutedText #5E6356 | surfaceVariant | 5.24 | AA body |
| mutedText #5E6356 | neutralContainer | 4.87 | AA body |
| mutedText #5E6356 | secondaryContainer | 4.83 | AA body |
| mutedText #5E6356 | #FFFFFF | 6.19 | AA body |
| borderStrong #858373 | surface | 3.79 | ≥3:1 UI boundary |
| borderStrong #858373 | background | 3.48 | ≥3:1 UI boundary |
| borderStrong #858373 | surfaceVariant | 3.24 | ≥3:1 UI boundary |
| border #E5E0D2 | surface | 1.31 | Decorative only |
| onPrimary #FFFFFF | primary #4A704E | 5.65 | AA body |
| onPrimary #FFFFFF | primaryHover #3F6143 | 6.99 | AA body |
| primary #4A704E (text) | background | 5.14 | AA body |
| primary #4A704E (text) | surface | 5.60 | AA body |
| primary #4A704E (text) | surfaceVariant | 4.78 | AA body |
| primary #4A704E (text) | primaryContainer #E1EAD9 | 4.56 | AA body |
| primary #4A704E (text) | secondaryContainer #DCE7D3 | 4.41 | FAIL body: use the on-container colour |
| onPrimaryContainer #24402A | primaryContainer | 9.22 | AA body |
| onSecondaryContainer #24402A | secondaryContainer | 8.91 | AA body |
| onSecondary #FFFFFF | secondary #527553 | 5.21 | AA body |
| secondary #527553 (text) | background | 4.74 | AA body |
| onTertiary #FFFFFF | tertiary #7A5A00 | 6.38 | AA body |
| tertiary #7A5A00 (text) | background | 5.81 | AA body |
| tertiary #7A5A00 (border) | tertiaryContainer #F2CC78 | 4.16 | ≥3:1 UI boundary |
| onTertiaryContainer #4A3600 | tertiaryContainer | 7.52 | AA body |
| onAccent #FFFFFF | accent #A5492A | 5.86 | AA body |
| accent #A5492A (text) | background | 5.33 | AA body |
| accent #A5492A (text) | surface | 5.80 | AA body |
| onAccentContainer #5A2410 | accentContainer #F8DCCD | 9.51 | AA body |
| onAccentContainer #5A2410 | accentDecor #E99A78 | 5.52 | AA body |
| accentDecor #E99A78 | background | 2.04 | Decorative only, never a boundary or text |
| tertiaryContainer #F2CC78 | background | 1.40 | Fill only |
| onError #FFFFFF | error #B3261E | 6.54 | AA body |
| error #B3261E (text) | background | 5.95 | AA body |
| error #B3261E (text) | surface | 6.48 | AA body |
| error #B3261E (text) | errorContainer #F9DEDC | 5.14 | AA body |
| onErrorContainer #601410 | errorContainer | 10.29 | AA body |
| onSuccess #FFFFFF | success #1F7A44 | 5.35 | AA body |
| success #1F7A44 (text) | background | 4.87 | AA body |
| onSuccessContainer #0E3B20 | successContainer #D3EEDC | 10.23 | AA body |
| onWarning #FFFFFF | warning #8A5A00 | 5.93 | AA body |
| warning #8A5A00 (text) | background | 5.39 | AA body |
| onWarningContainer #4A3000 | warningContainer #FCE8B8 | 10.14 | AA body |
| onInfo #FFFFFF | info #2F6A8E | 5.88 | AA body |
| info #2F6A8E (text) | background | 5.35 | AA body |
| info #2F6A8E (text) | infoContainer #D9E8F2 | 4.69 | AA body |
| onInfoContainer #0F3354 | infoContainer | 10.34 | AA body |
| disabledText #858373 | disabledContainer #E9E4D7 | 3.01 | Disabled (WCAG-exempt), still ≥3:1 |
| focusRing #2F6A8E | background | 5.35 | ≥3:1 UI boundary |
| focusRing #2F6A8E | surface | 5.82 | ≥3:1 UI boundary |
| inverseOnSurface #FFFFFF | inverseSurface #2F3B30 | 11.74 | AA body |
| inversePrimary #E1EAD9 | inverseSurface #2F3B30 | 9.49 | AA body |

Rules:
- Text on a container always uses its `onXContainer` token. Never put `primary` text on `primaryContainer` (4.12) or on Sage `secondaryContainer` (4.35).
- Fills (#E1EAD9, #DCE7D3, #F2CC78, #F8DCCD, #E99A78) have little contrast against cream, so a container card on the background needs elevation 1 or a `border` stroke for shape, plus text that carries meaning.
- `border` is decorative. Inputs, checkboxes, toggles and anything users must perceive use `borderStrong`.
- Status is never shown by colour alone: badges carry a text label, state changes carry an icon or text.
- Use a colour for one function only: one primary button style, one destructive style, one link style across both platforms.

## 2. Typography

| Context | Family | Fallback |
|---|---|---|
| Android Parent app (all screens) | Nunito (OFL, Google Fonts; bundle in `res/font`) | Default sans-serif (Roboto) |
| Web Teacher/Admin dashboards | Inter (OFL; `next/font/google`) | system-ui, -apple-system, "Segoe UI", Roboto, sans-serif |
| Web marketing/learning previews (if any) | Nunito | same as above |
| Numbers in tables (web) | Inter with `font-variant-numeric: tabular-nums` | |

Weights used: 400 Regular, 600 SemiBold, 700 Bold, 800 ExtraBold (learning glyphs only).

Scale (size / line height; sp on Android, px on web; web uses rem = px/16):

| Role | Size / LH | Weight | Use |
|---|---|---|---|
| learningGlyph | 120 / 132 | 800 | Big numeral or letter on learning screens |
| learningWord | 40 / 48 | 700 | Vocabulary word, object name |
| displaySmall | 36 / 44 | 700 | Hero numbers (dashboard KPIs) |
| headlineLarge | 32 / 40 | 700 | Rare; onboarding headline |
| headlineMedium | 28 / 36 | 700 | Screen title (Android) |
| headlineSmall | 24 / 32 | 700 | Page title (web), section hero |
| titleLarge | 22 / 28 | 600 | Card title large, dialog title |
| titleMedium | 16 / 24 | 600 | Card title, list item title |
| titleSmall | 14 / 20 | 600 | Table header, sub-section |
| bodyLarge | 16 / 24 | 400 | Default body on Android; long text on web |
| bodyMedium | 14 / 20 | 400 | Default body on web dashboards |
| bodySmall | 12 / 16 | 400 | Captions, helper text (never for essential info on child screens) |
| labelLarge | 14 / 20 | 600 | Buttons, tabs |
| labelMedium | 12 / 16 | 600 | Badges, chips |
| labelSmall | 11 / 16 | 600 | Counter badge, overline |

Role names used in briefs map onto this scale: Display = displaySmall; H1 = headlineMedium (Android screen title) / headlineSmall (web page title); H2 = headlineSmall (Android) / titleLarge (web); H3 = titleLarge (Android) / titleMedium (web); H4 = titleMedium (Android) / titleSmall (web); Body large / medium / small = bodyLarge / bodyMedium / bodySmall; Caption = bodySmall; Label = labelMedium; Button = labelLarge. Fonts stay Nunito (Android, bundled) and Inter + Nunito for headings (web, `next/font`); no new font dependency (ADR 0016).

Rules: Android minimum body 16sp; dashboards 14px minimum body, 12px only for captions. Support user font scaling up to 200% on Android (no fixed-height text containers). Max line length on web ~72ch.

## 3. Spacing, radius, elevation

Spacing (4-pt): `space-0` 0, `1` 4, `2` 8, `3` 12, `4` 16, `5` 20, `6` 24, `8` 32, `10` 40, `12` 48, `16` 64.
- Android screen padding 16 (20 on learning screens); web content padding 24 (32 ≥1280px).
- Card internal padding 16; gap between cards 12 (Android) / 16 (web).
- Form field vertical gap 16; label-to-field 4–8.

Radius: `xs` 4 (table row focus, small tags), `sm` 8 (tooltips, menus), `md` 12 (buttons, inputs, selects), `lg` 16 (cards), `xl` 24 (dialogs, bottom sheets, learning tiles), `full` 9999 (chips, badges, avatars, FAB).

Elevation (shadow color Warm Cocoa #2F3B30; soft and sparse: one level per surface, no stacked shadows):
| Level | Web box-shadow | Compose `shadowElevation` | Use |
|---|---|---|---|
| 0 | none | 0.dp | Flat sections, table |
| 1 | 0 1px 2px rgba(73,58,50,.08), 0 1px 3px rgba(73,58,50,.06) | 1.dp | Cards |
| 2 | 0 2px 6px rgba(73,58,50,.10) | 3.dp | Hovered card, sticky header, menus |
| 3 | 0 8px 24px rgba(73,58,50,.16) | 6.dp | Dialogs, bottom sheets, toasts |

Compose: disable tonal elevation tinting (`tonalElevation = 0.dp`) so cards stay `surface`.

Border width: `hairline` 1 (cards, dividers, inputs), `strong` 2 (focus ring, selected card, active filter chip).

Icon size: `sm` 16 (inline with caption text), `md` 20 (buttons, inputs, table actions on web), `lg` 24 (navigation, app bars, Android list items), `xl` 32 (empty/error states, statistic cards), `illustration` 96–160 (empty states, onboarding).

Component height (minimum; text may grow with font scaling, never clip):
| Component | Android | Web |
|---|---|---|
| Button (primary, secondary, text) | 48dp | 40px (44px below 768px or on a coarse pointer) |
| Icon button / tap target | 48dp | 36px visual, 44px hit area on touch (`.tt-hit`: invisible centred hit area ≥ 44×44px for small visual controls such as chip remove, switch, toast close) |
| Text input, select, search | 56dp (Material outlined) | 40px (44px below 768px or on a coarse pointer) |
| Chip / filter chip | 40dp | 32px |
| List item | 56–72dp | 48px table row |
| Bottom navigation | 80dp | n/a |
| Top app bar / header | 64dp | 64px |

Motion: `fast` 120ms (pressed, hover, focus), `base` 200ms (expand/collapse, dropdown, toast in), `slow` 300ms (bottom sheet, dialog, page-level). Easing: standard (ease-out on enter, ease-in on exit). No animation longer than 300ms on a user action; respect reduced motion (web `prefers-reduced-motion`, Android "Remove animations"): replace movement with an instant change or a fade.

Layout breakpoints (web): `sm` 640, `md` 768, `lg` 1024, `xl` 1280, `2xl` 1440. Sidebar is a drawer below `lg`; content max width 1280 for dashboards, ~72ch for reading text. Android: design for 320dp width up; no fixed widths, no fixed heights around text.

## 4. Components

### Buttons
| Variant | Fill | Text | Border | Use |
|---|---|---|---|---|
| Primary | primary #4A704E (hover/pressed #3F6143) | onPrimary | none | One main action per view |
| Secondary | surface | primary #4A704E | 1px borderStrong | Alternative action |
| Tonal (Android optional) | primaryContainer | onPrimaryContainer | none | Chip-like soft actions |
| Destructive | error #B3261E (hover/pressed onErrorContainer #601410, white text 13.08:1) | onError | none | Delete, reject, cancel booking |
| Ghost / Text | transparent | primary #4A704E (the one link style on both platforms) | none | Low-emphasis, table row actions |

- Height: 48 (Android min touch 48dp), web 40 (36 compact in tables). Learning controls: 64+ (see §6).
- Padding horizontal 20; radius `md` 12; label `labelLarge`; optional 20px leading icon, gap 8.
- Disabled: disabledContainer fill, disabledText, no shadow; keep it focusable on web only if a tooltip explains why (`aria-disabled="true"`).
- Loading: keep width, replace label with 20px spinner + visually hidden "Memproses…"; set `aria-busy="true"` / Compose `semantics { stateDescription = "Memproses" }`; block repeat taps (important for checkout/payment).
- Destructive actions always go through a confirmation dialog.

### Cards
surface fill, radius 16, elevation 1, padding 16. Clickable cards: whole card is one target with a single accessible label; hover elevation 2 (web), ripple (Android). Material/product cards: 16:9 or 1:1 thumbnail with radius 12 top, title (titleMedium, 2 lines max), meta (bodySmall mutedText), price (titleMedium onSurface), status badge top-right.

### Inputs and validation
- Outlined field: surface fill, 1px borderStrong, radius 12, height 48 (web 40), padding 12/16.
- Label always visible above field (no placeholder-only labels). Required marker "*" plus "(wajib)" in the accessible label.
- Focus: 2px focusRing border (Android) / 2px outline offset 2 (web).
- Error: 2px error border, error icon + message below in error color (bodySmall, minimum 12) starting with the problem and fix, e.g. "Email belum valid. Contoh: nama@email.com". Link the message via `aria-describedby`; set `aria-invalid="true"`; Compose `isError` + `supportingText` + `semantics { error(message) }`.
- Validate on blur and on submit; on submit failure move focus to the first invalid field and show a summary at form top for forms with more than 4 fields.
- Helper text: bodySmall mutedText.
- Password: show/hide toggle with label "Tampilkan kata sandi".

### Selects
Same frame as inputs with trailing chevron. Web: native `<select>` or an accessible combobox (listbox, arrow keys, type-ahead, Esc closes). Android: `ExposedDropdownMenuBox`. Option rows 48 high. Multi-select uses checkboxes inside the menu and shows chips in the field.

### Tables (dashboard)
- Header: surfaceVariant fill, titleSmall onSurfaceVariant, sticky on scroll.
- Rows: surface, height 52 (compact 44), 1px border dividers, hover surfaceVariant at 50%.
- Numbers right-aligned, tabular-nums; currency "Rp 150.000" (id-ID locale).
- Row actions: ghost buttons or a kebab menu labeled "Aksi untuk {nama}".
- Toolbar above: search, filters (selects/chips), primary action on the right.
- Sortable headers are buttons with `aria-sort`. Selection uses checkboxes, bulk bar appears above table.
- Under 768px: switch to stacked cards; never require horizontal scroll for primary info.

### Status badges
Pill (`full` radius), height 24, padding 0 10, `labelMedium`, leading 12px icon or dot, text always present (never color only). Text is the Indonesian label; the API enum is shown only in admin debug views.

| Domain | Enum | Label (id) | Container / Text | Icon |
|---|---|---|---|---|
| Material review | DRAFT | Draf | neutralContainer / onSurface | edit |
| | PENDING | Menunggu Review | warningContainer / onWarningContainer | schedule |
| | APPROVED | Disetujui | successContainer / onSuccessContainer | check_circle |
| | REJECTED | Ditolak | errorContainer / onErrorContainer | cancel |
| | UNPUBLISHED | Tidak Tayang | neutralContainer / onSurface, 1px borderStrong outline | visibility_off |
| Payment | PENDING | Menunggu Pembayaran | warningContainer / onWarningContainer | schedule |
| | PAID | Lunas | successContainer / onSuccessContainer | check_circle |
| | FAILED | Gagal | errorContainer / onErrorContainer | error |
| | EXPIRED | Kedaluwarsa | neutralContainer / onSurface | timer_off |
| | CANCELLED | Dibatalkan | neutralContainer / onSurface | block |
| | REFUNDED | Dikembalikan | infoContainer / onInfoContainer | undo |
| Booking | PENDING_PAYMENT | Menunggu Pembayaran | warningContainer / onWarningContainer | schedule |
| | CONFIRMED | Terkonfirmasi | successContainer / onSuccessContainer | event_available |
| | COMPLETED | Selesai | infoContainer / onInfoContainer | task_alt |
| | CANCELLED | Dibatalkan | neutralContainer / onSurface | block |
| | EXPIRED | Kedaluwarsa | neutralContainer / onSurface | timer_off |
| | NO_SHOW | Tidak Hadir | errorContainer / onErrorContainer | person_off |
| Subscription | ACTIVE / EXPIRED / CANCELLED | Aktif / Berakhir / Dibatalkan | success / neutral / neutral | |

Booking and subscription enum names are provisional: the final list comes from `docs/api/` (temantumbuh-backend). Map any new enum to the closest semantic row and tell UI/UX.

### Toasts / snackbars
- Bottom center (Android, above bottom nav) / bottom-right (web), max width 420, radius 12, elevation 3.
- Variants: neutral (inverseSurface / inverseOnSurface, action in inversePrimary), success, error, warning, info (container + onContainer + icon).
- Auto-dismiss 4s (6s with action); errors with a required action stay until dismissed. Pause on hover/focus.
- Announce via `role="status"` (error: `role="alert"`) / Compose `SnackbarHost` (TalkBack reads automatically).
- Never use a toast as the only place for payment results; payment status gets a full screen.

### Confirmation dialogs
- Width 400 (web) / full minus 32 (Android), radius 24, elevation 3, scrim 40%.
- Title states the action ("Hapus materi ini?"), body states the consequence and whether it can be undone, buttons: right/primary = action verb ("Hapus"), left = "Batal". Destructive uses the Destructive variant.
- Focus moves to the dialog (web: focus trap, Esc = cancel, focus returns to trigger). Default focus on "Batal" for destructive dialogs.
- Rejection/refund dialogs include a required reason textarea.

### Empty, loading, error states
- Loading: skeletons matching layout (surfaceVariant blocks, 1.2s shimmer; respect reduce-motion → static). Spinner only for small inline areas. `aria-busy` on the region.
- Empty: 96px friendly illustration/icon, titleMedium headline ("Belum ada materi"), one-line bodyMedium explanation, one primary action if relevant ("Jelajahi Marketplace").
- Error: icon in error color, title "Gagal memuat data", plain cause if known ("Periksa koneksi internet kamu."), primary "Coba Lagi" button that re-runs the request; keep any cached content visible with an error banner instead of replacing it.
- Offline (Android): info banner "Kamu sedang offline. Menampilkan data tersimpan." when Room cache is shown.

### Notification bell + unread badge
- 24px bell icon in a 48×48 target, top app bar (Android) / header (web).
- Unread badge: error fill, onError text, labelSmall, min 16×16 circle, shows count 1–99, "99+" above. Hidden at 0.
- Accessible label includes count: "Notifikasi, 3 belum dibaca".
- Notification list item: unread items have a 4px primary left bar + bold title + "Belum dibaca" for screen readers; tap marks read and deep-links. "Tandai semua dibaca" ghost action at top.

### Pagination
- Web tables: "Menampilkan 1–20 dari 134" (bodySmall mutedText) left; page-size select (10/20/50) and prev / page numbers / next right. Current page `aria-current="page"`, buttons 36×36 min, ellipsis for long ranges.
- Android lists: infinite scroll with a bottom loading row and inline "Coba Lagi" on page failure; no numbered pagination.

## 5. "Simulasi AI · Mode Demo" label

All AI results in this phase are simulated. Every simulated result must carry this label. Object Detection is the only AI feature ([ADR 0008](../adr/0008-object-detection-only-ai.md)). Gesture simulation is deprecated and is being phased out; while it still exists in the app, it keeps this label. A result may drop the label only when it comes from a real model whose TT-014 scope the human explicitly approved. TT-014 is a future task, not an authorization.

- Badge copy (exact): **Simulasi AI · Mode Demo**
- Explanation copy (exact, shown under or next to the result on first view and in the info sheet): "Hasil ini adalah simulasi, bukan prediksi AI sungguhan."
- Accessible label: "Simulasi AI, mode demo. Hasil ini adalah simulasi, bukan prediksi AI sungguhan."
- Style: tertiaryContainer #F2CC78 fill, onTertiaryContainer #4A3600 text (7.52:1), 1.5px dashed tertiary #7A5A00 border (4.16:1), `full` radius, labelMedium (Android learning screens: labelLarge), leading "science" (flask) icon. Info icon opens a sheet/popover with the explanation.
- Placement rules:
  1. Always visible in the same card/container as the simulated result, directly above or beside the result value, never only in a footer, menu, or tooltip.
  2. Never hidden by scroll: if the result is visible, the label is visible.
  3. Persistent on the camera screen (top of the preview; this includes the deprecated gesture screen while it exists) and on any summary, history, or report row that shows a simulated result (row-level badge or column "Sumber: Simulasi").
  4. Results are not worded as AI certainty: avoid "AI mendeteksi…"; use "Hasil simulasi: Apel". Confidence numbers, if shown, are labeled "skor simulasi".
  5. Admin simulation config pages show the badge in the page header.

## 6. Parent-guided learning screens vs professional dashboards

### Learning screens (Android, operated by the parent with the child)
**Target state (decision D4 in TT-005); implementation pending.** The parent holds the phone and guides the activity, and the child takes part without operating the app. Screens address the parent: what to show, what to say, how to respond. They keep the child-friendly visuals below so the parent can show them to the child. Today the Android learning player is still worded and laid out for the child to tap (for example the answer buttons and "Sudah bisa!").
- Learning controls (answer choices, replay, next/prev, mic/camera trigger) min 64×64dp, 16dp apart; other controls min 48dp.
- One task per screen. Big glyph (`learningGlyph` 120sp) or picture centered, ≤ 3–4 choices.
- Audio replay button ("Putar ulang suara", 64dp, speaker icon) always present when audio exists; audio never autoplays more than once.
- Feedback: correct = successContainer flash + check icon + sound + short text ("Hebat!"); try again = gentle accentContainer + "Coba lagi, ya" (no red X, no penalty sounds). Feedback is never color-only.
- Animations ≤ 400ms, no flashing > 3 per second, honor reduced motion.
- No ads, no in-lesson purchases, no countdown pressure, no streak guilt, no fake urgency, no auto-advance into paid content. Paywalls, purchases, and settings are parent-gated (hold-to-open 2s or a simple parent check) and appear outside the lesson flow.
- Exit is always visible (top-left "Keluar", 48dp) with confirmation only if progress would be lost.
- Use playful accent containers (orange, yellow, green, blue) per category, but text stays on the verified `onXContainer` colors.

### Professional dashboards (Web Teacher/Admin)
- Calm: background cream, white-ish surface cards, accents only for status and primary actions. No playful illustrations except in empty states.
- Dense: bodyMedium 14px, tables, 8–16 spacing, left sidebar navigation (240px, collapsible to 72px icons with tooltips), top header with search, bell, and account menu.
- Responsive (TT-020): ≥1024 sidebar (240px, user can collapse it); <1024 drawer navigation with focus trap; tables are stacked cards <768 and a horizontal scroll region from 768; content max width 1280.
- Page titles (TT-021, WCAG 2.4.2): every page sets its own document title through a segment layout, "<Page> · Dasbor Guru · TemanTumbuh" or "<Page> · Panel Admin · TemanTumbuh".
- Tabs (TT-021): a `Tabs` list always has an `id` and each tab content is wrapped in `TabPanel` (`role="tabpanel"`, linked by `aria-controls` / `aria-labelledby`).
- Forms in dialogs (TT-021): after a failed submit, focus moves to the first invalid field; a sub-form that opens inside a dialog receives focus, and closing it returns focus to its opener.
- Destructive or financial actions (reject, refund, payout, deactivate user) always confirm and show the actor's audit outcome.

## 7. Accessibility checklist

- [ ] Text contrast ≥ 4.5:1 (body) and ≥ 3:1 (large text, icons, input borders, focus rings) using only the token pairs in §1.
- [ ] Status is never color-only: badge text + icon; form errors have text + icon.
- [ ] Touch targets ≥ 48dp (Android) / 24×24px minimum and 40px preferred (web); learning controls ≥ 64dp.
- [ ] Android: every icon button and image has a `contentDescription` (decorative = `null`); TalkBack labels in Indonesian; merge card semantics (`Modifier.semantics(mergeDescendants = true)`); headings marked with `semantics { heading() }`; supports font scale 200% and display size changes.
- [ ] Web: semantic HTML (`button`, `a`, `nav`, `main`, `table`), one `h1` per page, form labels with `for`, `aria-describedby` for helper/error text.
- [ ] Web keyboard: everything reachable via Tab in visual order; visible focus ring (2px #2F6A8E, offset 2) on all interactive elements; Esc closes dialogs/menus; focus trapped in dialogs and returned on close; "Lewati ke konten utama" skip link.
- [ ] Live regions for toasts, async form results, and payment status updates.
- [ ] Images of learning objects have meaningful alt text ("Gambar apel merah"); audio has on-screen text equivalents.
- [ ] Respect reduced motion (`prefers-reduced-motion`, Android animator scale); no auto-playing loops.
- [ ] Language set to Indonesian (`<html lang="id">`; Android locale strings) so screen readers pronounce correctly.
- [ ] Simulated AI results carry the §5 label in both visual and accessible text.
- [ ] Manual verification with TalkBack and a keyboard/screen reader (NVDA or VoiceOver) is required before release; automated contrast checks alone are not sufficient for WCAG compliance.
