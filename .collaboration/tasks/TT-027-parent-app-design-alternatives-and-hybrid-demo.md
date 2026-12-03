# TT-027: Parent app design alternatives (A Minimalist, B Playful) and hybrid demo-data app

- **Status:** IN_REVIEW (phase 2 implemented; static review done; waiting for the human's manual QA)
- **Assigned:** main session (design) / `tt-android` (implementation after selection)
- **Created:** 2026-11-29

## Objective
Present two complete Warm Nature design alternatives for the Android Parent app (A Minimalist, B Playful) covering the same 16 screens and flows. After the human selects one, implement it across the app with a hybrid data layer: demo API reads where supported, a local mock repository for the rest, and persistent local simulated state for every mutation.

## Scope
- **Phase 1 (now):**
  - design canvas with both alternatives;
  - comparison;
  - hybrid architecture and data mapping;
  - implementation plan.
- **Phase 1 excludes:** code changes.
- **Phase 2 (after selection and the approvals under Escalation):** implementation in `android/` only.
- **Out of scope:**
  - backend, migrations, schema, seeds, web;
  - the primary database;
  - mutating API requests;
  - stopping or restarting services;
  - automated QA, regression or screenshot phases (the human does manual QA).

## Files allowed to modify
- **Phase 1:** this task file and its board row. The design lives in a private claude.ai artifact (<https://claude.ai/artifact/AigRDu3r9QfujhknaGJdQF>).
- **Phase 2:** to be listed when phase 2 starts, likely:
  - `android/app/src/main/java/id/temantumbuh/app/{ui,data,domain}/**`;
  - `AppContainer.kt`;
  - `android/app/src/main/res/**`.

## Files NOT allowed to modify
- `backend/`, `web/`, `docs/api/`, `docs/database/`.
- `docs/design/tokens.md` (protected) unless approved.
- Migrations and seeds.
- `.env` files and production configuration.

## Dependencies
- Demo API on `127.0.0.1:8081` (TT-026; PID 4756 at the time of writing).
- Android connection to the demo API: TT-026 risk 2, option (a) or (b), needs approval.

## Existing architecture (inspected 2026-11-29)
- **Structure:**
  - MVVM `ui/` → `domain/` → `data/`, with manual DI in `AppContainer`;
  - Retrofit interfaces in `data/api/Apis.kt`;
  - Room `AppDatabase` v1 holding only the public learning cache;
  - DataStore preferences;
  - `KeystoreTokenStore` for tokens.
- **Navigation:**
  - 5 tabs: Beranda, Belajar, Toko, Konsultasi, Akun;
  - detail routes for learning, summary, history, material, library, orders, order, checkout, subscription, teacher, booking, bookings, notifications and account settings.
- **API reads usable as-is:**
  - `me`;
  - learning categories, contents and sessions (page only);
  - simulation config;
  - catalog: categories, materials (q, category, sort, featured, teacher, price filters), material detail;
  - teachers (q, expertise), teacher detail, reviews and slots (7 days);
  - plans;
  - my orders (status, type), library, subscription(s);
  - my bookings (scope, status), booking detail;
  - notifications, unread count and preferences.
- **Mutations (POST/PATCH/PUT/DELETE, need approval, so local simulation in phase 2):**
  - orders, cancel, refund and refresh-status;
  - bookings, cancel, reschedule and review;
  - learning session start, events and complete;
  - simulation gesture and object;
  - profile and password;
  - notification read/read-all and preferences;
  - device registration.
- **Not in the API:**
  - child profile (TT-007, target state);
  - date-range and sort parameters for learning sessions, orders and bookings;
  - learning-content detail endpoint (contents come per category).

## Expected output
- **Phase 1:**
  - canvas with Design A and Design B (16 screens each, with their states);
  - comparison and recommendation (in the reply);
  - data mapping;
  - plan.
- **Phase 2:** the selected design implemented, interconnected demo data, flows working end to end with local simulated state, and a build that runs (`assembleDebug`).

## Acceptance criteria
- **Phase 1:**
  - [x] Both alternatives cover the same 16 screens, features and flows, with the same data and rules.
  - [x] Navigation unchanged (5 tabs). Schedule and transaction history are reached from their existing parents.
  - [x] Required states are shown: empty, populated, selected and detail.
  - [x] Simulation and demo labels are honest.
- **Phase 2:** to be written with the selection.

## Test requirements
- **Phase 1:** none (design).
- **Phase 2:** `assembleDebug` only, so a runnable APK exists. The human does manual QA.

## Review required
- **Phase 1:** the human reviews the design.
- **Phase 2:** `tt-reviewer` is mandatory under protocol §3, because of UI changes (accessibility, design consistency) and the local payment/entitlement simulation. The human asked for no separate automated QA phase, so the scope of that review is to be agreed (Escalation 6).

## Known risks
1. Local simulated purchases and bookings could be mistaken for real ones. Mitigation: a permanent "Mode Demo" label, separate local storage, nothing sent to the backend.
2. Mixing demo-API data and local data could show inconsistent states, for example a local "owned" material against a server "not owned". Mitigation: an overlay merge rule (Escalation 2).
3. The demo API's JWT secret changes on every restart, so sessions do not survive one (TT-026 risk 6).
4. The demo cover URLs use `http://localhost:8081`; on a phone they need `adb reverse tcp:8081`.

## Work log
- 2026-11-29, main session: inspected the Android architecture (`AppNavHost.kt`, `Apis.kt`, `AppContainer.kt`, `AppDatabase.kt`, screen list), `docs/design/tokens.md`, `docs/design/screens.md`, TT-024 decisions K1–K9 and C1–C9, and the demo seed source (titles, teachers, services, availability; read only). Created the design canvas. No code, data or service changed.
- 2026-11-29, main session: published both alternatives on the canvas (two pages, 16 interactive screens each, 32 in total).
  - **Content:** links between screens; state Tweaks for empty, populated, selected and detail states; demo data from the TT-025 seed source.
  - **Approximated values:** Rina's 6 owned materials, session dates and booking times. Phase 2 reads the real values from the API.
  - **Clean-up:** removed the editor's empty default artboard.
  - **Not checked:** no visual check of the rendered canvas was made.
  - **Next:** waiting for the human's selection and the Escalation decisions.
- 2026-11-29, main session: on the human's request, replaced the letter marks in the Benda (simulated Object Detection) category with cartoon SVG drawings (apel, bola, kucing, mobil, gajah, buku) in A-02, B-02 and the A Beranda category tile; the list now shows all 6 objects. The "Simulasi AI · Mode Demo" label and the disclaimer stay. Phase 2 note: the drawings become vector drawables or Compose Canvas art in `android/` (no emoji). No visual check of the render.
- 2026-11-29, `tt-android` S1 (demo data layer), integrated by main session.
  - **Created:**
    - `data/demo/{DemoMode,DemoModels,DemoRules,DemoMerge,DemoFilters,DemoServices}.kt` (main);
    - `src/debug/.../data/demo/{DemoDatabase,RoomDemoStore,DemoModeFactory}.kt`;
    - `src/release/.../data/demo/DemoModeFactory.kt` (no-op);
    - 4 tests in `src/test/.../data/demo/`.
  - **Modified:** `AppContainer.kt` (`demoMode`; write guard as the first `baseClient` interceptor; `demo` services).
  - **Verified by the subagent:** `testDebugUnitTest --tests data.demo.*` 23/23; `assembleDebug assembleRelease` BUILD SUCCESSFUL. The subagent ran Gradle directly with low-memory flags, because `gw.ps1` failed (cmd did not find `gradlew.bat`).
  - **Checked by main session:** the release factory returns `DemoMode.Disabled`; the guard allow-list is GET plus `auth/login|refresh|logout`.
  - **`gw.ps1` fix (main session):** `.\gradlew.bat`, plus low-memory flags.
  - **Decisions on the open issues (main session, within ADR 0017):**
    1. The Object Detection simulation uses a local simulated recognizer in demo mode, so it sends no POST.
    2. Demo mode in debug becomes switchable with the `temantumbuh.demoMode` property (default `true`), so real write flows can still be tested in debug.
- 2026-11-29, `tt-android` S2 (theme, components, learning screens), integrated by main session.
  - **Content:**
    - Design A components in `ui/components/DesignA.kt`; `TtTypeA`, plus `TtIllustration` built from existing tokens only;
    - Beranda (A-01), Belajar with the B path, learning detail (A-03), learning history (filters, date range, sort);
    - Benda: 6 cartoon `ImageVector`s (`ui/home/ObjectArt.kt`), no emoji;
    - `LocalSimulatedObjectRecognizer` for demo mode; `temantumbuh.demoMode` mapped to `BuildConfig.DEMO_MODE`;
    - in demo mode, learning goes to local progress and no session POST is sent.
  - **Verified by the subagent:** `assembleDebug testDebugUnitTest` BUILD SUCCESSFUL, 173/173.
  - **Checked by main session:** no `Color(0x` in `ui/` outside the theme; no ML dependencies; demo branches in `LearningViewModel`.
  - **Open:**
    - no parent gate yet (TT-012), and the copy does not claim one;
    - simulated booking detail goes to S4;
    - child management goes to S5;
    - "Pilih tanggal" is a Material dialog;
    - nothing seen rendered.
- 2026-11-29, `tt-android` S3 (Toko), integrated by main session.
  - **Content:**
    - A-06 to A-10 and the subscription screen restyled;
    - demo checkout: MATERIAL/SUBSCRIPTION go to `simulatePurchase` / `simulateSubscription`, with SIM- code and banner;
    - local detail for SIM- orders;
    - in demo mode, server orders are read with GET only;
    - transaction history: filters, date range and sort; Materi Saya: tabs, type filter, sort;
    - monthly plans only (C1);
    - added `DemoCommerce.accessFor(list)`.
  - **Verified by the subagent:** `assembleDebug testDebugUnitTest` BUILD SUCCESSFUL, 186/186 (`StoreTT027Test` 13 new).
  - **Checked by main session:** `CheckoutScreen` branches on `demo.enabled`; the server path (`ServerCheckoutScreen`) is separate.
  - **Open:**
    1. CONSULTATION checkout must not be used for simulated bookings (S4);
    2. a simulated subscription does not fill the "Langganan" tab in Materi Saya;
    3. the search label is "Cari materi" (the API does not say whether `q` matches teacher names);
    4. nothing seen rendered.
- 2026-11-30, `tt-android` S4 (Konsultasi), integrated by main session.
  - **Content:**
    - A-11 to A-16 plus booking detail and a new reschedule route;
    - in demo mode, booking, cancel and reschedule are simulated locally, and nothing reaches `CheckoutScreen`;
    - non-demo keeps `createBooking` followed by CONSULTATION checkout;
    - calendar with markers and TalkBack labels; list with tabs, filters, date range and sort.
  - **Verified by the subagent:** `assembleDebug testDebugUnitTest` BUILD SUCCESSFUL, 212/212 (`ConsultationTT027Test` 26 new).
  - **Checked by main session:** `BookingFlowViewModel.submit` branches on `port.demoEnabled` and calls `simulateBooking`.
  - **Open:**
    1. discovery makes two extra GETs per teacher;
    2. the expertise filter is client-side;
    3. Beranda's appointment card still links to `BOOKINGS` (fixed in S5);
    4. nothing seen rendered.
- 2026-11-30, `tt-android` S5 (Akun and child profile), integrated by main session.
  - **Content:**
    - Akun A-05;
    - local child profiles: add, edit, delete and select, under the ADR 0007 rules (no photo, no date of birth, new profiles 0–7, 8+ notice), on new routes `account/children/new` and `account/children/{id}/edit`;
    - "Reset data demo" with confirm;
    - honest demo notes on profile, password and notification-preference screens;
    - fix 3a: Beranda opens booking detail;
    - fix 3b: Materi Saya "Langganan" tab shows the simulated subscription;
    - fix 3c: `CatalogRepository.teachers(expertise)` (not yet wired into discovery).
  - **Verified by the subagent:** `assembleDebug assembleRelease testDebugUnitTest` BUILD SUCCESSFUL, 231/231 (`AccountTT027Test` 19 new).
  - **Open:**
    - no counts on the Akun activity rows;
    - single "tandai dibaca" fails silently in demo mode;
    - the 8+ notice copy needs checking;
    - nothing seen rendered.
- 2026-11-30, `tt-reviewer` static review: `docs/reviews/2026-11-30-TT-027.md`, APPROVE WITH NITS (no Critical or High).
  - **Main session:** ADR 0017 reworded (L-1, L-4), plus the owner-scope and debug-switch rules.
- 2026-11-30, `tt-android` review fixes, integrated by main session.
  - **Fixes:**
    - M-1: demo data scoped to the signed-in Parent (`DemoAccountScope`, owner stored in `demo_meta`); cleared on logout, session expiry and a user switch;
    - L-2: `DEMO_MODE` hard-coded `false` in release;
    - L-3: the write guard allows only POST to the exact `/api/v1/auth/{login,refresh,logout}` on the API host;
    - L-5: the gesture entry is hidden in demo mode.
  - **Verified by the subagent:** `assembleDebug assembleRelease testDebugUnitTest` BUILD SUCCESSFUL, 238/238.
  - **Checked by main session:** `DEMO_MODE` per build type in `build.gradle.kts`; APK present.
  - **Open, accepted:** L-6 (overlays on real server bookings stay local; safe against the demo API).
  - **Waiting for:** the human's manual QA on a device.

## Phase 2 decisions (human, 2026-11-29)
1. **Design:** A Minimalist as the base for every screen. B's cartoon illustrations and learning "path" are used on the Belajar screens only: category art, plus Benda/Hewan drawn as cartoons, never emoji.
2. **Demo mode:** debug build only, recorded as ADR 0017 (`docs/adr/0017-android-debug-demo-mode.md`).
3. **Child profile:** local, under the ADR 0007 data rules (covered by decision 2).
4. **Demo API connection:** `temantumbuh.apiBaseUrl=http://127.0.0.1:8081` in `android/local.properties`. On a phone or emulator this needs `adb reverse tcp:8081 tcp:8081`.
5. **C1:** only the monthly plan is shown (default from the recommendation; ADR 0010).
6. **Review:** a short static review by `tt-reviewer`. No automated QA phase.

## Phase 2 plan (sequential `tt-android` slices; never two at once, because of the shared `AppNavHost.kt`)
- **S1 Demo data layer:**
  - `DemoMode` interface in main, debug implementation, release no-op;
  - `temantumbuh_demo.db`;
  - write-guard interceptor;
  - hybrid wrappers;
  - child profile store;
  - seed and reset;
  - `AppContainer` wiring.
- **S2 Theme, components and the learning screens:** Beranda, Belajar and categories, learning detail, learning history (filters, date range, sort). Includes the cartoon art.
- **S3 Toko:** Marketplace, material detail, the simulated purchase flow, Materi Saya, transaction history (filters, date range, sort).
- **S4 Konsultasi:** teacher discovery and search, teacher profile and service detail, date and time selection, confirmation, schedule calendar view, schedule list view.
- **S5 Akun and child profile.** Then `assembleDebug`, and the `tt-reviewer` static review.

## Phase 2 files allowed to modify
- `android/app/src/main/java/id/temantumbuh/app/**`.
- `android/app/src/debug/**` and `android/app/src/release/**` (new).
- `android/app/src/main/res/**`.
- `android/app/build.gradle.kts`, only if a source-set entry is needed (no new dependencies).
- `android/local.properties` (`apiBaseUrl`).
- `android/app/src/test/**`, only to keep existing tests compiling.

**Not allowed:**
- backend, web, `docs/api`, `docs/database`, `tokens.md`;
- contract fixtures;
- new dependencies, and any ML dependency.

## Phase 2 acceptance criteria
- [x] The selected design is applied consistently on all 16 screens, with empty, populated, selected and detail states. Navigation keeps the 5 tabs.
- [x] Reads come from the demo API. Date range and sort are client-side. Unsupported features come from the local mock.
- [x] Simulated purchases, bookings, learning progress and child profiles persist locally across app restarts, are labelled "Simulasi" and can be reset.
- [x] In demo mode, no non-GET request leaves the app except `auth/login`, `auth/refresh` and `auth/logout` (write guard).
- [x] The release source set has no simulation path (no-op `DemoMode`).
- [x] The Benda simulation uses cartoon drawings, not emoji, and keeps "Simulasi AI · Mode Demo" plus its disclaimer.
- [x] `assembleDebug` succeeds.
- [x] The `tt-reviewer` static review is done.

## Escalation
Decisions for the human before phase 2:
1. **Selection:** Design A or Design B.
2. **Hybrid data and payment invariant.** CLAUDE.md says an entitlement is granted only after verified payment, and a client redirect never proves payment. A local simulated purchase or booking must therefore:
   - never be sent to the backend;
   - be labelled "Mode Demo · tanpa pembayaran sungguhan";
   - live in its own local store that can be reset;
   - be shown as "Simulasi" in Materi Saya and the transaction history.

   This changes the app's payment flow behaviour for the demo build (a protected contract, §7). Approval is needed, possibly with an ADR "Demo mode with local simulated state". Recommended: a build flavor or a debug-only switch, so a release build can never simulate payment.
3. **Child profile (ADR 0007, TT-007 not implemented).** A local mock profile following ADR 0007:
   - nickname, birth year and learning needs only, no photo;
   - estimated age 0–7, refused at 8 or older.

   Data stays on the device. Approval is needed because the profile is a target-state feature.
4. **Android → demo API:** option (a) set `apiBaseUrl` to 8081 and rebuild, or (b) `adb reverse` only.
5. **C1 (TT-024):** the annual plan is still listed by the API. Recommended: show the monthly plan only in the new design.
6. **Review:** the protocol makes `tt-reviewer` mandatory for this kind of change, while the human asked for no separate QA phase. Options: a short static review only, or a recorded waiver from the human.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-29 | main session | Created; phase 1 (design alternatives) started |
| 2026-11-29 | main session | Phase 2 started (selection A + B learning art, ADR 0017) |
| 2026-11-30 | main session | IN_REVIEW: S1–S5 and review fixes integrated; waiting for the human's manual QA |
