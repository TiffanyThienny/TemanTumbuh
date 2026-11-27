# UI/UX quality assurance and final polish (TT-021)

- **Date:** 2026-11-23
- **Task:** `.collaboration/tasks/TT-021-ui-ux-qa-final-polish.md`
- **Baseline:** TT-020 (DONE), `docs/ui-ux/UI_REDESIGN_REPORT.md`
- **Independent checks:**
  - QA `docs/qa/2026-11-23-TT-021.md`: PASS (web 161/161, Android 123 tests, 0 failures; `lintDebug` NOT RUN offline).
  - Review `docs/reviews/2026-11-23-TT-021.md`: APPROVED WITH NOTES (M-1, M-2, L-1..L-5).
  - Fixes for the review notes are recorded under "Review follow-up".
- **Method:**
  - The developer agents (`tt-web`, `tt-android`) read the code of every page, screen and shared component. Before changing any code, they compared it with `docs/design/design-system.md`, `tokens.md`, `screens.md` and ADR 0016.
  - Only problems proven from code, a computed value or a unit test are listed. Preferences are not.
  - Character-width figures for Android at a large font scale are estimates from sp sizes, not measurements.
- **Visual verification:**
  - Only the public web pages `/login` and `/register` were checked, at 11 viewports from 320 to 1440 px including 375 and 414 (`docs/ui-ux/screenshots/tt-021/web/`): 0 overflow, 0 console errors, 0 failed requests.
  - Authenticated web pages and Android screens were **not** checked visually (human decision, static verification).
  - No user testing took place.

Severity: Critical = blocks use; High = significantly disturbs interaction; Medium = noticeable inconsistency or usability problem; Low = polish.

## Summary

| Platform | Findings | Critical | High | Medium | Low | Fixed | Recorded |
|---|---|---|---|---|---|---|---|
| Web (Teacher, Admin, auth, shell, components) | 28 | 0 | 0 | 9 | 19 | 19 (incl. TW-16 after review) | 9 |
| Android (Parent) | 20 | 0 | 3 | 9 | 8 | 13 (TA-13 partly) | 7 |

## Web findings

| ID | Page / component | Finding | Severity | Evidence | Recommendation | Status |
|---|---|---|---|---|---|---|
| TW-01 | All Teacher/Admin pages | Every authenticated page had the same document title "TemanTumbuh" (WCAG 2.4.2) | Medium | Only `app/layout.tsx` had metadata; pages are client components | Area title template plus a segment layout per page | Fixed. Nested titles were corrected after review M-1 |
| TW-02 | Teacher schedule | `button role="gridcell"` inside a `td` gridcell (invalid nesting) | Medium | `teacher/schedule/page.tsx` | Plain button in the cell | Fixed |
| TW-03 | Teacher schedule | Clicking a covered cell added an overlapping rule that always failed on save | Medium | `onCell` → `add()`; overlap rule in `availabilitySchema` | Refuse with a message; rule unchanged | Fixed. Message wording corrected after review L-1 |
| TW-04 | `Tabs` (10 pages) | No `aria-controls` and no `role="tabpanel"` | Medium | `components/ui/layout.tsx` | New `TabPanel`; `Tabs` takes an `id` | Fixed |
| TW-05 | `FormDialog`, `ServiceDialog` | Focus stayed on the footer after failed validation | Medium | `form-dialog.tsx`, `services-panel.tsx` | `focusFirstInvalid` | Fixed |
| TW-06 | Booking dialog | Sub-forms opened off-screen without focus; "Batal" dropped focus | Medium | `booking-drawer.tsx` | Focus the first field; return focus to the opener | Fixed |
| TW-07 | Admin teacher, material and order detail | Grid without `minmax(0,1fr)`, so long values overflow at ≥1280 px | Medium | three `[id]/page.tsx` | `minmax(0,1fr)` and `min-w-0` | Fixed |
| TW-08 | Admin user detail | Summary labels were raw English API keys | Medium | `users/[id]/page.tsx` | Pesanan / Konsultasi / Materi | Fixed |
| TW-09 | Admin orders filter | A "from" date after the "to" date gave no message and was sent anyway | Medium | `admin/transactions/page.tsx` | Field error, range not sent | Fixed. Chips hidden while invalid after review L-2 |
| TW-10 | Toasts | Live role on the `ul` removed the list semantics | Low | `toast.tsx` | Role on a wrapper | Fixed |
| TW-11 | Sidebar collapse | `aria-pressed` plus a changing label gave a contradictory state | Low | `app-shell.tsx` | Remove `aria-pressed` | Fixed |
| TW-12 | Earnings payouts and other Section+Card wrappers | Stacked shadows (design-system §3) | Low | earnings tab and 5 other places | Earnings fixed; the rest is a systemic Section pattern | Partly fixed; rest recorded |
| TW-13 | 5 links with `target="_blank"` | New tab not announced | Low | material and teacher detail pages, booking dialog | `NewTabHint` | Fixed |
| TW-14 | Admin material detail | Truncated file names with no full text | Low | `materials/[id]` | `title` attribute | Fixed |
| TW-15 | Admin notifications | `h2` nested in `h2` | Low | `notification-center.tsx` | `headingLevel` | Fixed |
| TW-16 | Toasts | Error toasts disappear after 4 s | Low | `toast.tsx` | Errors stay until dismissed | Fixed after review L-4 |
| TW-17 | Detail pages, error state | No "Kembali" link when a detail page fails to load | Low | `AsyncView` wrappers | Error state with a back link | Recorded |
| TW-18 | Material form | Unsaved-changes guard covers only reload and tab close | Low | `material-form.tsx` | Router-level guard | Recorded |
| TW-19 | Notification center vs bell | Bell count updates only on the next 30 s poll | Low | `notification-center.tsx` | Shared unread state | Recorded |
| TW-20 | Register terms checkbox | Missing "*" marker; no terms/privacy page to link | Low | `register-form.tsx` | Marker added; documents needed | Fixed (marker); link is a product/legal Need |
| TW-21 | Checkbox/Radio | Comment claimed a 44 px hit area; the clickable label already meets the target size | Low | `field.tsx` | Correct the comment | Not reproduced (comment fixed) |
| TW-22 | Admin user detail | `suspended_reason` is returned but not in the contract or types | Low | backend `admin.go` | Contract and types first | Recorded (backend Need) |
| TW-23 | Admin vs Teacher | "Payout" vs "Pencairan" for the same thing | Low | `transactions/page.tsx`, `earnings/page.tsx` | Terminology decision | Recorded (decision) |
| TW-24 | Service dialog, booking sub-forms | Not `<form>`, so Enter does not submit | Low | as cited | Wrap them in forms | Recorded |
| TW-25 | Schedule rule list | `key={i}` in a sorted list | Low | `schedule/page.tsx` | Stable ids | Recorded |
| TW-26 | `SearchableSelect` clear button | 36×44 px on touch (meets AA, below the 44 px design target) | Low | `searchable-select.tsx` | `w-11` | Recorded |
| TW-27 | Several empty states | Title only, no explanation | Low | admin payouts, services, labels, users, teachers, refunds | One-line descriptions | Fixed |
| TW-28 | Teacher dashboard banner | Missing full stop | Low | `teacher/dashboard/page.tsx` | Add it | Fixed |

The following were audited with no proven findings beyond the table: login and the auth layout, Button, IconButton, LinkButton, Badge and SimulationBadge (exact copy intact), Brand, Dialog and ConfirmDialog, Drawer, Menu, Popover, Pagination and ListPager, DataTable, StatCard, FilterToolbar, FileUpload, Banner, the bell, and these pages: admin dashboard, audit logs, categories, content, subscriptions, reports, settings, teacher profile, teacher materials list.

## Android findings

| ID | Screen / component | Finding | Severity | Evidence | Recommendation | Status |
|---|---|---|---|---|---|---|
| TA-01 | `TtTopBar` | A two-line title is cut off in the fixed 64 dp bar at large font | Medium | `Components.kt` | One line with ellipsis; full heading for TalkBack | Fixed |
| TA-02 | Title + status badge rows (Home, bookings, orders, subscription, learning history) | At font 2.0 on 320–360 dp, the badge squeezes the title to about 0–20 dp | High | e.g. `CommerceScreens.kt`, `ConsultationScreens.kt` | `TtTitleRow` (FlowRow: badge wraps below) | Fixed |
| TA-03 | Notifications summary, Home section headers | Same squeeze by an action button | Medium | `NotificationsScreen.kt`, `HomeScreen.kt` | `TtTitleRow` | Fixed |
| TA-04 | Learning player and simulation glyph | At font 2.0, "10" breaks into "1" / "0" | High | `LearningScreens.kt`, `SimulationScreens.kt` | `LearningGlyph`: one line, scales to 1.3× then fits the width (tested) | Fixed |
| TA-05 | Learning `AudioControls` | Third control clipped from about font 1.3 at 320 dp | High | `LearningScreens.kt` | Weights plus `widthIn(min = 64dp)` | Fixed |
| TA-06 | Home subscription and continue-learning cards | A failed request was shown as "Belum berlangganan" / "Ayo mulai belajar pertama" (untrue) | Medium | `HomeViewModel.load` | Per-section failure flags, neutral copy (tested) | Fixed |
| TA-07 | Learning player empty state | Not scrollable; the button is unreachable in landscape at large font | Medium | `LearningScreens.kt` | `verticalScroll` | Fixed |
| TA-08 | Simulation camera box | No max width, so it is very tall on tablets and in landscape | Medium | `SimulationScreens.kt` | Width capped at 50% of screen height, clamped to 200–480 dp; layout only, camera binding untouched | Fixed |
| TA-09 | Simulation "Selesai" | A double tap completed twice and pushed two summary screens | Medium | `SimulationViewModel.finish` | One-shot `finishing` flag (tested) | Fixed |
| TA-10 | Notification preferences | Overlapping saves could roll back over a newer state | Medium | `NotificationPrefsViewModel.toggle` | One save at a time, switches disabled while saving (2 tests) | Fixed |
| TA-11 | Consultation dialogs | An earlier error showed inside a newly opened dialog | Medium | `BookingDetailScreen` | `clearMessage()` on open (2 tests) | Fixed |
| TA-12 | Meeting link, "Lihat contoh", "Buka Pengaturan" | Crash when no app can open the link | Low | `ConsultationScreens.kt`, `MarketplaceScreens.kt`, `SimulationScreens.kt` | `startActivitySafely` with an Indonesian message | Fixed |
| TA-13 | Bottom navigation labels | "Marketplace" (about 72 dp) clipped in a 64 dp item at 320 dp | Medium | `Overlays.kt` | Ellipsis now; a shorter label is a product decision | Partly fixed (decision pending) |
| TA-14 | `openSnap` fallback | Unguarded `startActivity` crashes without a browser | Low | `CommerceScreens.kt:57` | One-line guard; it is in the checkout flow, so it needs approval | Recorded (decision pending) |
| TA-15 | `TtBanner` with an action | Message squeezed at font 2.0 on 320 dp (still visible) | Low | `Components.kt` | Wrapping row | Recorded |
| TA-16 | Booking slot selection | The selected slot is lost on rotation | Low | `ConsultationScreens.kt` | Save `startAt` | Recorded |
| TA-17 | `TtSearchablePickerSheet` | Duplicate labels as keys would crash; no callers today | Low | `Fields.kt` | Key by index or value | Recorded |
| TA-18 | `LoaderViewModel.reload` | Overlapping reloads are not cancelled; no visible effect | Low | `UiState.kt` | Cancel the previous job | Recorded |
| TA-19 | Long single learning words | Can break mid-word at font 2.0 (still readable) | Low | `LearningScreens.kt` | Cap scaling like the glyph | Recorded |
| TA-20 | Marketplace header in landscape at large font | Header is not collapsible (nothing clipped) | Low | `MarketplaceScreens.kt` | Collapse on scroll | Recorded |

The following were audited with no findings: tokens (0 colour literals outside the theme), IME padding on every input, content descriptions on icon buttons, 48 dp targets in the shared components, status badges that are not colour-only, reduced motion, and confirmation for destructive actions.

## Review follow-up (2026-11-23)

| Review item | Fix | Verified |
|---|---|---|
| M-1 nested page titles lost the area suffix (a plain string title in a parent layout resets the template in Next 16) | The 5 parent list layouts set `{ default, template }`. `page-titles.test.ts` now resolves the title through the layout chain using Next's rule, and checks every page plus the 6 nested pages exactly | Unit test (no rendered-HTML check: the pages need a login) |
| M-2 audit tables not stored in the repo | This document | — |
| L-1 schedule said a partly covered hour was available | "Sebagian" cell state with its own label, legend entry and message; the add rule is unchanged | Unit tests |
| L-2 date chips shown for an invalid range | Chips hidden while the range is invalid (admin orders, teacher earnings) | Unit test |
| L-4 error toasts disappeared after 4 s | Error toasts stay until dismissed; other toasts still close after 4 s; at most 4 at once | Unit test |
| L-3 (TA-14), L-5 (TA-13) | Not changed: decisions for the human | — |

After these fixes, the main session re-ran `npm run lint` (0 problems), `npm run typecheck` (0 errors) and `npm test` (22 files, 165/165). The agent also ran `npm run build` with a dead `API_BASE_URL` and it passed. The protected web paths were unchanged. These four fixes were not part of the independent QA run.

## Decisions and Needs

| Item | Recommendation (reviewer) | Owner | Status (2026-11-24) |
|---|---|---|---|
| TA-13: bottom-nav label "Marketplace" too wide at 320 dp | A short label (e.g. "Toko"), keeping the ellipsis as a fallback | Human (content) | Approved; done in TT-022 (label "Toko", ellipsis kept) |
| TA-14: guard the `openSnap` fallback | One-line `startActivitySafely` in a small, separately approved task; it changes only crash behaviour, not the payment flow | Human (checkout flow) | Approved; done in TT-022 (`launchCheckout`, `NO_APP_FOR_CHECKOUT` notice) |
| TW-20: terms and privacy link on registration | Real legal documents first; no placeholder link | Human (product/legal) | BLOCKED in TT-022: needs product/legal input (no official documents in the repo) |
| TW-23: "Payout" vs "Pencairan" (and "Refund" vs "Pengembalian Dana") | Use the Indonesian terms in both apps | Human (content) | Approved; done in TT-022 (web UI and backend messages) |
| TW-22: `suspended_reason` on Admin user detail | Contract first (`docs/api/api.md`), then web types | `tt-backend`, then `tt-web` | Done in TT-022 (contract, backend test, web type and banner) |
| Payout and refund pagination (open since TT-020) | Backend pagination with `meta` | `tt-backend` | Done in TT-022 (contract + code + tests); live only after the API binary is rebuilt (needs approval) |
| Visual verification of authenticated pages and Android screens | Emulator or device; a test login on a separate, throwaway database | Human approval | Still NOT VERIFIED after TT-022: no emulator/device, no confirmed throwaway database or test account |
