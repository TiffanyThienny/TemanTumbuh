# UI redesign report: TemanTumbuh "Warm Nature" (TT-020)

- **Date:** 2026-11-22, updated 2026-11-23 (finish batch)
- **Task:** `.collaboration/tasks/TT-020-ui-ux-warm-nature-redesign.md`
- **Decision record:** `docs/adr/0016-warm-nature-visual-identity.md`
- **Audit before the work:** `docs/ui-ux/UI_AUDIT.md`
- **Independent checks:**
  - First round: QA `docs/qa/2026-11-22-TT-020.md` (all commands pass; `lintDebug` not run); review `docs/reviews/2026-11-22-TT-020.md` (APPROVED WITH NOTES, W-1..W-6, A-1..A-4).
  - Finish batch: QA `docs/qa/2026-11-23-TT-020.md` (PASS; `lintDebug --offline` cannot start: 5 instrumented-test libraries are not cached); review `docs/reviews/2026-11-23-TT-020.md` (APPROVED WITH NOTES: all ten earlier findings resolved; new low notes N-1..N-3, fixed afterwards and re-checked by the main session).
- **Testing:** done by developer agents and automated checks only. **No user testing with real users took place.**

## A. Executive summary

**Before.** Both apps worked, but they used an older palette and had no shared spacing or motion tokens. The shared component set was thin. The audit found five blocking (P0) problems:

| Platform | P0 problem |
|---|---|
| Web | Every form dialog moved focus back to its first field on each keystroke. |
| Android | The status-bar inset was applied twice. |
| Android | The keyboard could cover the login button. |
| Android | The registration form kept stale errors and had a small checkbox. |

The audit also found many layout and accessibility gaps (P1/P2) on both platforms.

**After.** Both apps now share one documented design system (Warm Nature, ADR 0016). Its token names are unchanged and it meets WCAG AA on cream. Every listed screen has been redesigned in code:

- **Web:** all Teacher and Admin pages, and the shell with a drawer below 1024px.
- **Android:** every Parent screen.

Both platforms use new shared components with all interaction states. The forms validate at the right moments, guard against double submits and survive rotation. Loading, empty, error and success states are consistent. All five P0 problems are fixed.

**Overall status: implemented and verified by build, lint (web), typecheck, unit tests and public-page screenshots. Visual verification is limited:**

- Only `/login` and `/register` were checked in a browser.
- Authenticated web pages and all Android screens were **not verified visually**. This was the human's decision: static verification, no login against the local stack, no device or emulator.
- Android `lintDebug` was **not run**, because it would need a download.

**Final status (2026-11-23): DONE.** Every testable acceptance criterion is met (see G and the task file). The limits above were set by the human as the verification method for this task (static verification). They are recorded as remaining work in I and J, not hidden.

## B. Page coverage

"Completed" means redesigned in code and covered by build and tests. Unless stated otherwise, it does **not** mean visually verified (see E).

| Platform | Page / screen | Status | Notes |
|---|---|---|---|
| Web | Shell: sidebar ≥1024 px, drawer <1024 px with focus trap, grouped nav, skip link, account menu, notification bell (portal) | Completed | |
| Web | `/login` | Completed, visually verified | 9 viewports |
| Web | `/register` (teacher, 4 sections) | Completed, visually verified | 9 viewports |
| Web | Forgot password | Blocked by API | No endpoint; "Hubungi admin" text kept |
| Web | Admin dashboard | Completed | Real API figures only; missing figures show "Data tidak tersedia" with a reason |
| Web | Admin users, teachers, materials, categories, content, subscriptions, settings, transactions (orders/refunds/payouts, order detail), consultations, reports, audit logs | Completed | |
| Web | Admin notifications | Completed (unchanged) | Already consistent |
| Web | Teacher dashboard, materials (list/create/edit), consultations + services, schedule, earnings, profile | Completed | |
| Web | Teacher reviews / rating aggregate | Blocked (not used by the web client) | `/teacher/reviews` exists in the API; showing it needs a separate decision |
| Web | Parent pages | Not applicable | Parent logins on the web are revoked |
| Android | Theme, launcher colours, insets / app shell, bottom navigation | Completed | |
| Android | Login, Parent registration | Completed | |
| Android | Home | Completed | |
| Android | Marketplace list, filter sheet, material detail, library | Completed | Placeholder covers (decision); no teacher picker |
| Android | Checkout, order status, order history, subscription | Completed | Payment logic unchanged |
| Android | Learning hub, player, summary, history | Completed | |
| Android | Object / gesture simulation | Completed | Labels and disclaimer kept; Preview only |
| Android | Consultation (search, teacher, booking, detail, review) | Completed | |
| Android | Notifications, account, profile, password, preferences, help | Completed | |
| Android | Chapters, bundles, Free Trial, cart, ratings in the marketplace | Blocked by API | ADR 0014 target (TT-018); not in the API |
| Android / web | Teacher on Android, Admin on Android | Not applicable | Out of product scope |

Not started: none of the listed pages.

## C. Design system

The sources are `docs/design/design-system.md` (Warm Nature) and `docs/design/tokens.md`. ADR 0016 records the decision. Token **names** are unchanged; only their values changed. One new token was added: `accentDecor`.

### Colour tokens

**Brand colours**

| Name | Hex |
|---|---|
| Forest Green | `#2F7653` |
| Warm Cream | `#FFF5E9` |
| Sage | `#DCE9D8` |
| Soft Terracotta | `#E99A78` (decoration only) |
| Soft Mustard | `#F2CC78` (highlights) |
| Warm Cocoa | `#493A32` (text) |

**Text-safe derived roles**

| Role | Hex |
|---|---|
| primary hover | `#255F42` |
| secondary | `#3E6B55` |
| tertiary | `#7A5A00` |
| accent | `#A5492A` |
| focus / info | `#2F6A8E` |
| borderStrong | `#8A7767` |

**Contrast** (computed)

| Pair | Ratio |
|---|---|
| Cocoa on cream | 10.07:1 |
| Green on cream | 5.08:1 |
| White on green | 5.47:1 |

Green text on Sage (4.35:1) and green text on primaryContainer (4.12:1) are documented as forbidden. The review confirmed they are not used.

### Typography and spacing

- **Fonts:** unchanged (Android: Nunito; web: Inter and Nunito). The role scale runs Display / H1–H4 / Body / Caption / Label / Button.
- **Spacing and shape:**

| Group | Values |
|---|---|
| Spacing | 4-point scale |
| Radius | Tokenised |
| Border width | 1 / 2 (indicator 4dp on Android) |
| Icon sizes | 16 / 20 / 24 / 32 |
| Motion | 120 / 200 / 300 ms; reduced motion respected |
| Breakpoints | sm 640, md 768, lg 1024, xl 1280, 2xl 1440 |
| Content width | max 1280 |

### Components and states

Every component covers default, hover (web), focus, pressed, selected, disabled, loading, error and success where they apply.

**Web** (`web/src/components/ui/*`):

- Button variants and IconButton.
- Fields: Text, Password, Search, Radio group, Switch.
- Dialog (focus fix and close button), Popover, Searchable select, Menu, Nav item, Brand.
- Drawer and filter toolbar with removable chips and reset.
- StatCard with an "unavailable" state, table scroll region, badges and toasts.

**Android** (`ui/components/*`):

- `Buttons.kt`, `Fields.kt`, `Selection.kt` (tab row, choice and removable chips).
- `Cards.kt` (product card, cover placeholder, skeleton, read-only stars, star input).
- `Overlays.kt` (confirm dialog, sheets), `Components.kt` (banners, list rows, simulation badge and info sheet).
- Adaptive columns in `ui/common/Layout.kt`.

### Themes

- **Android:** `ui/theme/Color.kt`, `Theme.kt`, `Dimens.kt` and launcher colours. Only `Color.kt` contains colour literals (grep: 51 hits, all in that file).
- **Web:** CSS variables `--tt-*` and Tailwind v4 `@theme` in `globals.css`. TS/TSX files contain no hex, `rgb()`, `hsl()` or `oklch()` values. The values are identical to `tokens.md` (the review diffed them).

## D. User comfort improvements

- **Navigation**
  - Web: a drawer with focus trap and focus return below 1024 px, grouped menus that show only supported features, a visible page title, a skip link, and menus rendered in a portal so they don't clip.
  - Android: bottom-nav icons now match their meaning (school, store, forum). Tapping the current tab does nothing. Back goes to Beranda, then exits.
- **Form usability**
  - Validation timing on both platforms:
    1. When a field loses focus.
    2. On every change once the field has been touched.
    3. On submit.
    4. When the server returns an error, mapped to the field or shown as a friendly message instead of raw server text.
  - Password visibility toggles and loading buttons, with protection against double submit.
  - Registration has 4 sections on the web. The teacher material and profile forms are split into sections.
  - Android: IME actions and keyboard types, and validation state that survives rotation (`FormFeedback.Saver`).
- **Reading comfort:** cocoa text on cream at 10:1, a consistent type scale, the 11 px text in the web schedule removed, and the "n dari m" progress text in the learning player.
- **Interaction**
  - Web: search with reset, removable filter chips, confirmation dialogs for destructive actions.
  - Android: the marketplace filter sheet keeps a draft and sends one request on "Terapkan (n)". Search is debounced at 400 ms.
- **Error recovery**
  - Retry everywhere.
  - Android Home: a full error view when every section fails, and a banner with "Coba Lagi" when only some fail.
  - Pagination errors appear inline. Errors inside dialogs show in the dialog (consultation cancel and review, review fix A-1).
- **Mobile comfort**
  - Android: insets fixed, `imePadding` plus scroll so the keyboard never covers the main button, 48 dp targets, and adaptive grids (1 column at 320 dp, 2 at 360–411 dp, up to 4).
  - Web: 44 px controls below 768 px, and tables become stacked cards below 768 px.
- **User journey results:** the main journeys were checked in code and unit tests, not walked by users:
  - Parent: login → marketplace → filter → detail → buy → order status.
  - Teacher: login → create material → submit.
  - Admin: verify a teacher, moderate a material.

## E. Responsive testing

### Web

Tool: headless Edge with CDP exact viewport emulation (`docs/ui-ux/tools/cdp-shots.mjs`). The dev server's `API_BASE_URL` pointed at a dead port.

| Viewport | `/login` | `/register` | Authenticated pages |
|---|---|---|---|
| 320×640 | Tested, passed | Tested, passed | Not tested |
| 360×800 | Tested, passed | Tested, passed | Not tested |
| 390×844 | Tested, passed | Tested, passed | Not tested |
| 412×915 | Tested, passed | Tested, passed | Not tested |
| 480×900 | Tested, passed | Tested, passed | Not tested |
| 768×1024 | Tested, passed | Tested, passed | Not tested |
| 1024×768 | Tested, passed | Tested, passed | Not tested |
| 1280×800 | Tested, passed | Tested, passed | Not tested |
| 1440×900 | Tested, passed | Tested, passed | Not tested |

- **Passed** means: no horizontal overflow, no console errors, no failed requests and no HTTP errors. The main session ran this once and QA ran it again independently.
- **Failed:** none.

### Android

| Width | Status |
|---|---|
| 320, 360, 393/411, 432 dp; font scale; landscape | **Not tested** (no device or emulator) |

The adaptive-column logic is covered by unit tests (`PresentationLogicTest`).

## F. Visual evidence

- `docs/ui-ux/screenshots/before/web/` holds `/login` and `/register` at 9 viewports, plus `report.json`.
- `docs/ui-ux/screenshots/after/web/` holds the same pages and viewports after the redesign, plus `report.json`. Retaken on 2026-11-23 after the finish batch (18 PNGs, 0 overflow, 0 console errors, 0 failed requests; QA checked the report and timestamps).
- The "N" badge in the corner is the Next.js dev indicator; it does not appear in production builds.
- `docs/ui-ux/screenshots/{before,after}/android/` are **empty on purpose** (see `docs/ui-ux/screenshots/README.md`).
- No screenshot was edited or produced in any other way.

## G. Quality assurance

QA ran on 2026-11-22. The main session re-ran the checks after the review fixes.

| Check | Web | Android |
|---|---|---|
| Build | `npm run build` passed (dead-port API) | `assembleDebug --offline` passed |
| Lint | `npm run lint`: 0 problems | `lintDebug --offline`: **NOT RUN**. Tried once by QA (2026-11-23): it fails before lint starts, at `:app:generateDebugAndroidTestLintModel`, because 5 instrumented-test libraries are not in the Gradle cache (e.g. `androidx.test.ext:junit:1.2.1`). Human decision: no download |
| Typecheck | `npm run typecheck`: 0 errors | Covered by Kotlin compile |
| Unit tests | 18 files, **138/138** passed (QA counted 130/130 before the N-1..N-3 fixes; the main session re-ran 138/138 after them) | 17 suites, **113 tests, 0 failures** (`ApiContractTest` 18/18; QA 2026-11-23) |
| Instrumentation tests | — | **Not run** (no device) |
| Browser tests | CDP screenshots, 18 combinations, passed | — |
| Console errors | 0 (via `localhost`) | — |
| Network errors | 0 failed requests, 0 HTTP errors | — |

The Android unit-test count grew from 77 to 113 (the last 4 are the A-3 pagination race tests). The web count grew from 103 to 138 (dialog focus and stack, accessibility helpers, booking dialog footer, honest pager). The new tests cover the marketplace filters and ViewModel (debounce, draft, one request, pagination, retry), formatting and presentation logic, and the catalog query parameters.

## H. Business logic safety

The QA scope check compared file times against the before-manifest (`.tools/audit/TT-020/20261121T035958Z/`). The reviewer checked the code.

| Item | Status | Evidence |
|---|---|---|
| Backend unchanged | Confirmed | No file in `backend/` is newer than the baseline |
| API contract unchanged | Confirmed | `docs/api/**`, `web/src/lib/api/**` and contract fixtures unchanged. Android exposes four query parameters that `GET /materials` already documents (`docs/api/api.md`), approved by the human. They are optional and not sent when unset |
| Database, migrations, seeds unchanged | Confirmed | `docs/database/**` and `backend/migrations` unchanged; no migration or seed run |
| Authentication unchanged | Confirmed | Web `app/api/**`, `lib/bff/**`, `lib/auth/**` and `proxy.ts` unchanged. The zod change in `lib/validation/auth.ts` only changes **when** the confirmation check runs; the rule and the BFF validation are the same |
| Payment flow unchanged | Confirmed | Android checkout still opens the backend Snap URL and calls refresh-status on return; prices come from the server |
| Entitlements and pricing | Confirmed | The detail-page button comes only from the server's `access` and price. Price 0 now shows "Khusus langganan" or "Belum dijual" instead of "Gratis", because the backend refuses orders at price 0 (`NOT_FOR_SALE`, `commerce.go:164`). This fixes misleading copy; it is not a rule change |
| Dependencies, SDK, Gradle, manifest, `package.json` | Confirmed unchanged | No new library (Coil not added); the icons are vector XML |
| AI honesty | Confirmed | "Simulasi AI · Mode Demo" and the exact disclaimer appear with every result; CameraX binds Preview only |
| Fake data | None | Stat cards show only API fields or "Data tidak tersedia"; ratings come from API fields |
| Local services not restarted | Confirmed | No API, devstack, PostgreSQL, Redis or MongoDB process was stopped, started or restarted in TT-020; the API binary was not replaced; migration 0002 was not run. Only temporary Next dev servers were started and then stopped: port 3117 (stopped with the human's approval), and port 3100 three times (main session twice, QA once), each stopped by whoever started it |

## I. Remaining issues

### Fixed after the review (2026-11-22, main session)

- **W-1:** the teacher material price hint no longer says "0 untuk gratis". It now explains that price 0 means the material is not sold individually.
- **W-3:** the Admin settings copy no longer says "memotret". It now says the camera shows a preview only.
- **A-1:** the consultation cancel reason must be 3–1000 characters, matching the backend's `reasonReq`. A counter is shown, and errors from cancel or review now appear inside the dialog.

Web lint, typecheck and tests (122/122), and Android tests (109, 0 failures) with `assembleDebug`, all passed after these fixes. They were not part of the independent QA run.

### Fixed in the finish batch (2026-11-23)

| Finding | Fix | Checked by |
|---|---|---|
| W-4 dialog focus | Focus that leaves a dialog is pulled back to the last focused element inside it; Tab re-enters; a dialog stack, so Esc and focus belong only to the top dialog (before, Esc in the confirm inside the booking dialog closed both) | Tests; QA + review 2026-11-23; the N-2 refinement re-run by the main session |
| W-2 touch targets | `.tt-hit` invisible hit area of at least 44×44 px (chip remove, tag remove, switch, toast close); menu items and sidebar collapse 44 px; the 44 px control rule now applies below 768 px **or on a coarse pointer** (touch tablets) | Tests; QA + review |
| W-5 screen reader | `aria-live` wrappers around `role=alert/status` removed (no double announcement); error-summary entries are links that focus their field; `SrOnly` helper fixes glued accessible names ("UbahKategori A") at 31 places | Tests; QA + review |
| W-6 pressed contrast | Measured 4.40:1, now `active:text-primary-hover` at 6.04:1 | QA + review |
| A-2 live regions | `TtBanner(live = false)` by default; on only for action results and errors (12 callers) | QA + review |
| A-3 pagination race | Reproduced by 2 failing tests; fixed (separate search and page jobs, generation counter, stale responses dropped) | 4 race tests; QA + review |
| A-4 bar icons | Confirmed: the default edge-to-edge style followed the system dark mode (light icons on cream). Both bars forced to the light style (dark icons) in `MainActivity` (edge-to-edge only); `values-v27` `windowLightNavigationBar` | Review (code); **not visually verified** |
| Web sweep | Booking dialog footer at most 2 buttons (N-3), other actions in the body with their disabled reasons; schedule cells 44 px on touch tablets; Admin approve copy for price 0; broadcast recipient count only when the server returns it; payouts and refunds show "Menampilkan semua N" instead of a pager that did nothing (N-1: the backend returns plain arrays) | Tests (138/138, main session) |
| Android sweep | Back acts only for the screen that asks (a double tap no longer pops twice or empties the stack); `widthIn` before `fillMaxWidth` (auth frame, learning); `imePadding` before scroll (profile, password, booking); detail download error moved above the sticky bar; camera permission re-checked on resume (never opens the camera by itself) | QA + review |

### Open

| Type | Issue |
|---|---|
| Responsive | On API 26 the starting window may briefly show light navigation icons (no XML attribute exists on API 26) until `enableEdgeToEdge` runs. The simulation camera box has no max width (tall on tablets and in landscape). |
| Endpoint / contract | The backend does not paginate payout and refund lists (`finance.go`), while `docs/api/api.md:56` says lists accept `page`/`page_size` and line 27 says these return plain arrays. The web now shows the full list honestly. Needs a `tt-backend` task. |
| Usability (low) | Some lists have a fixed page size of 20 without a selector; Admin order date filters have no "from after to" message; Android notification-preference toggles tapped very fast can roll back to an older state if one request fails. |
| Usability | The web filter reset goes to "all", not to the default queue. The teacher filter list is capped at 100. Android has no teacher picker for `teacher_id`. A stale error from before a dialog was opened can show inside the consultation dialogs. |
| Usability | No country-code picker on Android phone fields. The annual plan is still listed without promotion (TT-006). |
| Not verified | Visual check of all authenticated web pages and all Android screens (incl. bar icon colour, IME, hit areas, booking footer at 320×568), screen-reader behaviour (NVDA, VoiceOver, TalkBack), Android `lintDebug`, instrumentation tests. |
| Endpoints not available | Time series and period figures; total materials and orders counts; `sort` on Admin/Teacher lists; global search; bulk actions; forgot/reset password; status-count facets; age-range field for materials; chapters, bundles and Free Trial; ratings in the marketplace; cart. See `UI_AUDIT.md`. |
| Performance | Not measured: no Lighthouse run, no Android profiling. |
| Tooling | `.tools\gw.ps1` fails to find `gradlew.bat` when launched from the Bash tool; it works from PowerShell. |

## J. Next steps

1. **Human acceptance** of the static-only verification, so TT-020 can be set to DONE. Otherwise, approve visual verification:
   - an emulator or device for Android at 320/360/411/432 dp with font scale and TalkBack;
   - a test-only login on a throwaway database for the authenticated web pages.
2. **Decisions:**
   - Is the price-0 copy ("Khusus langganan" / "Belum dijual") acceptable until TT-018?
   - Should a teacher filter UI be built?
3. The findings W-1..W-6, A-1..A-4 and N-1..N-3 are fixed (2026-11-23). The remaining low items in I can go into a later polish task.
4. **Android `lintDebug`** once a one-time download of the lint engine is approved.
5. **Backend needs, as separate tasks with an API contract change first:**
   - period figures and totals for dashboards;
   - list sort parameters;
   - forgot-password flow;
   - facets;
   - an age-range field;
   - the TT-018 access model (chapters, bundles, trial);
   - pagination with `meta` for `GET /admin/payouts`, `GET /teacher/payouts` and `GET /admin/refunds` (the web switches to the full pager on its own).
6. **Follow-up:** TT-021 (2026-11-23) audited and polished the result further: `docs/ui-ux/UI_QA_TT-021.md`.
7. **Follow-up:** TT-022 (2026-11-23/24) applied the approved product decisions:
   - Android bottom-nav label "Toko".
   - Safe Snap checkout launch.
   - "Pencairan" / "Pengembalian Dana" across the web and the backend messages.
   - Payout and refund pagination.
   - `suspended_reason` on Admin user detail.

   Terms & Privacy is BLOCKED pending official legal documents. Visual verification of authenticated pages and Android screens is still NOT VERIFIED. See `.collaboration/tasks/TT-022-product-decisions-implementation.md`, `docs/qa/2026-11-24-TT-022.md` and `docs/reviews/2026-11-24-TT-022.md`.
7. Unchanged and still blocked by approval (not part of TT-020): replacing the running API binary and running migration 0002 (TT-019).
