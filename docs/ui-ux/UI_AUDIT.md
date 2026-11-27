# UI audit: TemanTumbuh before the Warm Nature redesign (TT-020)

- **Date:** 2026-11-21
- **Sources:** code audit by `tt-web` (web) and `tt-android` (Android), run before any code change in TT-020; API audit from `docs/api/api.md`, `web/src/lib/api/*`, `android/.../data/api/Apis.kt` and `domain/model/Models.kt` (read-only). Main-session checks: headless Edge with CDP viewport emulation on `/login` and `/register` (`docs/ui-ux/screenshots/before/web/`).
- **Scope:** Parent = Android app only. Teacher and Admin = web only. There is no Teacher feature on Android and no Parent web UI (Parent logins on the web are revoked). Marketplace browsing and purchase exist only in the Parent app; the web has Admin moderation and Teacher material management.
- **Priorities:** P0 = usability or layout problem that blocks use; P1 = main visual/responsive problem; P2 = polish.
- **Status column:** state after TT-020 (details in `UI_REDESIGN_REPORT.md`). "Planned" items were all taken into TT-020. Every "See report" row was completed in Android phase 2 (2026-11-22) and swept again in the finish batch (2026-11-23); review findings W-1..W-6, A-1..A-4 and N-1..N-3 are fixed (report section I).
- **Visual verification:** only `/login` and `/register` (web) were seen in a browser. Every other row comes from reading the code (human decision: static verification only, no login against the local stack, no Android device or emulator).

## Pages and screens

| Platform | Page / screen | Current state (before) | Problems | Priority | Status |
|---|---|---|---|---|---|
| Web | All dialogs (`Dialog`, `ConfirmDialog`, `FormDialog`) | Focus trap, Esc, focus return | While typing in the second or later field, focus jumped back to the first field (focus effect re-ran on every parent render) — affected admin categories, content, settings, subscriptions, transactions/refunds and teacher forms; no close button; long forms not scrollable with a fixed footer | **P0** | Fixed (TT-020 phase 1) |
| Web | Shell (sidebar, drawer, header) | Sidebar from 768px, drawer below | Drawer without focus trap or motion; account menu without arrow keys, could clip; page title `aria-hidden`; flat menu | P1 | Redesigned (drawer < 1024px) |
| Web | `/login` | Split layout, card form | Old palette; no brand on mobile; errors on blur even when untouched; double submit only blocked by the button; raw server text possible | P1 | Redesigned |
| Web | `/register` (teacher) | One long single-step form | Nine ungrouped fields; error summary on blur; timing; double submit | P1 | Redesigned (4 sections) |
| Web | `/admin/dashboard` | KPI cards, review queue, status bars, recent audit | "Pendapatan" without a definition; no period data in the API | P1 | Redesigned (real data only) |
| Web | `/admin/users`, `/admin/users/[id]` | Search, role/status filter, table, suspend/activate confirm | Plain search; no reset; actions as ghost links | P2 | Redesigned |
| Web | `/admin/teachers`, `/admin/teachers/[id]` | Verification queue and detail | Toolbar and link style | P2 | Redesigned |
| Web | `/admin/materials`, `/admin/materials/[id]` | Moderation list and detail | Toolbar, filters | P2 | Redesigned |
| Web | `/admin/categories`, `/content`, `/subscriptions`, `/settings` | CRUD tables with form dialogs | Dialog focus bug (P0 above); copy said "aplikasi anak" | P0 / P2 | Redesigned |
| Web | `/admin/transactions`, `/transactions/orders/[id]` | Orders / refunds / payouts tabs, five filters, reconcile | Dense toolbar on mobile; dialog focus bug | P0 / P1 | Redesigned |
| Web | `/admin/consultations`, `/reports`, `/audit-logs`, `/notifications` | Tables, filters, KPIs | Responsive polish | P2 | Redesigned (notifications unchanged, already consistent) |
| Web | `/teacher/dashboard` | KPI cards, bookings, activity | No period earnings in the API | P1 | Redesigned |
| Web | `/teacher/materials`, `/create`, `/[id]` | Table/cards, search, status filter; two-card form | Plain search; rows overflowed at 768–1023px | P1 | Redesigned (sectioned form) |
| Web | `/teacher/consultations` + services panel | Tabs, table, booking dialog | Tabs could overflow on mobile; dialog focus bug | P0 / P1 | Redesigned |
| Web | `/teacher/schedule` | Weekly grid `min-w-[720px]` | Horizontal scroll needed on mobile; 11px text in cells; small cells | P1 | Redesigned |
| Web | `/teacher/earnings` | Date filters, KPIs, tabs, CSV export | Dense toolbar | P2 | Redesigned |
| Web | `/teacher/profile` | Profile form, photo, verification upload | Not sectioned | P1 | Redesigned |
| Web | Notification bell / center | Popover absolutely positioned | Could clip at narrow widths | P1 | Redesigned (portal) |
| Web | Shared UI (`components/ui/*`) | Badge, button, dialog, field, table, toast, states, pagination | Missing icon button, search, searchable dropdown, menu, radio, stat "unavailable" state, success/pressed/selected states; old tokens | P1 | Done |
| Android | Theme (`ui/theme`, `themes.xml`, launcher) | Old palette, no spacing/motion tokens | dp magic numbers everywhere | P1 | Done |
| Android | App shell / insets (`AppNavHost`) | Edge-to-edge + Scaffold | Status-bar inset applied twice under TopAppBar; IME padding would count the nav bar twice | **P0** | Fixed (phase 1) |
| Android | Bottom navigation | M3 defaults, 5 items | Not tokenised | P1 | See report |
| Android | Shared components | Card, badge, banners only | No button/field/sheet/dialog/skeleton system; colour + text badges without icon | P1 | Done |
| Android | Login | Card form | Keyboard could cover the button; no IME actions; errors only on submit; text-button password toggle | **P0** | Redesigned |
| Android | Parent registration | Single-step form | Password not toggleable; stale errors after edits; EMAIL_TAKEN banner only; small checkbox target | **P0** | Redesigned |
| Android | Home | Mixed cards | Fixed 240dp featured width; cramped failed-sections row | P1 | See report |
| Android | Marketplace list | Placeholder-only search label, chip rows (category, sort), text-only cards | No filter sheet; no cover; label missing | P1 | See report |
| Android | Material detail | Title, price, description, sticky CTA from `access` | Type shown as a raw enum (`PDF`) | P1 | See report |
| Android | Library (Materi Saya) | Tabs, download/open | Empty view rendered above the list | P1 | See report |
| Android | Checkout / order status / history / subscription | Server prices, Custom Tab, refresh on return | Spinner-only "Bayar" loading; dense plan cards | P1 | See report |
| Android | Learning hub / player / summary / history | Grid tiles, TTS controls | Child-tap wording (parent-guided target); small mute/slow chips | P1 | See report |
| Android | Object / gesture simulation | Badge, permission states, Preview-only CameraX | Badge info sheet missing | P1 | See report |
| Android | Consultation screens and dialogs | Works | Unicode ★ buttons; dialogs off-token | P2 | See report |
| Android | Notifications | Grouped today / older | Unread shown by colour only | P1 | See report |
| Android | Account / profile / password / preferences / help | Card list, logout dialog | Password fields without toggle or IME; switch rows not full-row | P1 | See report |

Web measured before the redesign (CDP, `/login` and `/register`, 320–1440px): no horizontal overflow. The console errors seen at first were Next dev HMR being blocked for the `127.0.0.1` origin, not UI code; via `localhost` there were none.

## API and integration blockers (never faked)

| # | Platform | Needed by | Missing | UI without a backend change |
|---|---|---|---|---|
| 1 | Web | Admin and Teacher dashboards | Time series / period figures (trends, "earnings this month") | StatCard "Data tidak tersedia" with a reason; no charts |
| 2 | Web | Admin dashboard | Total materials count, total orders/transactions count with a definition | "Data tidak tersedia" |
| 3 | Web | Admin/Teacher lists | `sort` parameter (only public `/materials` has it) | No sortable column headers |
| 4 | Web | Header | Global search endpoint | Per-page search only |
| 5 | Web | Admin lists | Bulk endpoints | No bulk selection |
| 6 | Web | Login | Forgot / reset password endpoint | "Hubungi admin" text kept |
| 7 | Web | Teacher dashboard | Review list and rating aggregate (`/teacher/reviews` exists but is not used by the web client) | Not shown |
| 8 | Web | Filters | Status-count facets | Chips without counts |
| 9 | Web | Teacher material form | Age-range field for materials | Section states the 3–6 target only |
| 15 | Web | Admin payouts / refunds, Teacher payouts | Pagination: the backend returns plain arrays (`finance.go`), `docs/api/api.md` is inconsistent (lines 27 vs 56) | Full list with "Menampilkan semua N"; no pager |
| 10 | Android | Marketplace filter sheet | `teacher_id`, `subscription_eligible`, `min_price`, `max_price` exist in the API but were not exposed in `CatalogApi` | **Approved 2026-11-21:** exposed in the data layer (no contract change) |
| 11 | Android | Product card / detail | Image-loading library for `cover_url` | **Decided 2026-11-21:** placeholder cover (category colour + initial); Coil not added |
| 12 | Android | Marketplace | Chapters, bundles, Free Trial (ADR 0014 target, TT-018) | Not offered |
| 13 | Android | Marketplace | Ratings / popularity counts | Not shown; only the server's `sort=popular` |
| 14 | Both | Cart / checkout of several items | No cart in the API | Not built; the existing single-item purchase flow is kept |
