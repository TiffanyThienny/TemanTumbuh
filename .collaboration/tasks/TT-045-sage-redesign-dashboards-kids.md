# TT-045: Soft sage redesign, image-4 dashboards, child-friendly learning screens

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-web and tt-android rules)
- **Created:** 2026-12-09

## Objective
Human request 2026-12-09 with four reference images: images 1–2 inspire the children's learning screens (Android), image 3 the colours of the Teacher/Admin web, image 4 the Teacher/Admin dashboard layout; everything else follows the theme. Icons neither too large nor too small.

## Scope
- Palette (both platforms, token values only): soft sage revision, ADR 0016 amendment, `docs/design/tokens.md`, `docs/design/design-system.md` §1 (contrast recomputed), CLAUDE.md design rule.
- Web: sidebar (filled sage active pill, leaf note), cards, StatCard (icon + label, number, chip, highlight card, corner curve), HeroBanner with drawn learning-corner illustration, SVG charts (`components/ui/charts.tsx`: bar, area, donut, each with a text equivalent), MaterialTile, DataTable `plain`. Admin dashboard: 4 KPIs, orders-by-status bar chart, bookings donut, review queue, latest materials, recent orders, audit activity. Teacher dashboard: 4 KPIs, 6-month net earnings (one `/teacher/earnings/summary?from&to` per month), balance donut, best-selling materials, upcoming consultations, activity. All figures from the API; nothing estimated.
- Android: `ui/components/KidArt.kt` (bear, bunny, bird mascots, sky banner, arrow circle, week tracker, mascot cheer; theme colours only). Beranda: friendly subtitle, sky hero with mascots and "Mulai belajar", arrow tiles, week tracker from real history (`weekLearningDays`). Belajar: bird beside the title, arrow tiles, tinted icon tiles. Learning feedback: mascot cheer.
- Out of scope: API, backend, schema, contract fixtures.

## Files changed
web: `src/app/globals.css`, `src/components/ui/{layout,nav-item,table,charts}.tsx`, `src/components/shell/app-shell.tsx`, `src/components/dashboard/material-tile.tsx`, `src/app/{admin,teacher}/dashboard/page.tsx`, `src/app/admin/admin-pages.test.tsx`, `src/app/teacher/teacher-pages.test.tsx`.
android: `ui/theme/Color.kt`, `res/values/themes.xml`, `ui/components/KidArt.kt`, `ui/home/{HomeScreen,HomeFormat}.kt`, `ui/learning/LearningScreens.kt`, `res/values{,-en}/strings.xml`, test `ui/KidsHomeTT045Test.kt`.
docs: ADR 0016 amendment, `docs/design/tokens.md`, `docs/design/design-system.md`, `CLAUDE.md`.

## Acceptance criteria
- [x] Web palette from image 3, every text pair ≥ 4.5:1 (one documented forbidden pair, as before).
- [x] Dashboards follow image 4 with real API data only; missing values still say "Data tidak tersedia".
- [x] Icons 16–20 px on web, 16–24 dp on Android.
- [x] Android child-friendly Home/Belajar/feedback per images 1–2, decorative art hidden from TalkBack.
- [ ] Android checked on the phone (phone not connected on 2026-12-09).
- [ ] tt-reviewer review (UI change: mandatory).

## Work log
- 2026-12-09 main session: implemented. `npx tsc --noEmit` OK; `npm run lint` 0 errors (1 old warning); `npx vitest run` 228 passed (3 dashboard tests rewritten for the new cards). Android `testDebugUnitTest assembleDebug` exit 0, 446 tests, 0 failures (3 new). Screenshots 1440×900 and 390×844 of admin/teacher dashboards and lists: no console errors, no overlap. Note: vitest must be run from a `c:\` path (PowerShell); from Git Bash's `/c/` path every suite fails with "failed to find the current suite" (drive-letter case).

### 2026-12-09 revision 2 (human feedback: "card terlalu besar", create page "jelek")
- Compact components: `StatCard` (horizontal icon + label + number, p-4, 2xl number), `HeroBanner` (single row, 2xl title, small illustration), `Card` (rounded-xl, p-5, base title), `SectionTitle`.
- Teacher dashboard rebuilt for teacher tasks: KPI row, upcoming consultations, "Perlu tindakan" (counts from status-filtered list totals: WAITING_CONFIRMATION bookings, REJECTED and DRAFT materials, pending reviews), light 6-month earnings chart, saldo bar, ranked top-material list, activity.
- Charts: `AreaChart` light and short; `BarChart` now a horizontal bar list (light card); donut smaller. Admin "Pesanan per status" moved off the deep card; material tiles shorter.
- `CONTROL` in `field.tsx`: `read-only:` fill replaced by `[&[readonly]]:` (selects matched `:read-only` and showed grey).
- Create material: breadcrumb, numbered sections, drag-and-drop upload boxes, checkbox component for auto-submit, right "Kelengkapan" checklist with the save button (lg+), tips card.
- Verified: tsc 0, lint 0 problems, vitest 228/228; screenshots 1536x864 of teacher dashboard, create material, admin dashboard; 0 console errors.
- APK (TT-043 + TT-045) installed on RRGYB07QK0A, `adb reverse tcp:8081`, app launched.

### 2026-12-09 revision 3 (human feedback on four phone screens)
- Tracing: a level opens only when every earlier level is finished (all drawings done at least once); the "Buka semua level" parent switch is removed and its stored flag cleared. `TraceLevel.isUnlocked(number, levelDone)`, `TracingProgress.levelDone`; locked rows say which level to finish and its progress.
- Gerak & Joget: 5 songs (new "Robot Lucu" EASY, "Pelangi Riang" MEDIUM); menu redesigned: Tumbu card, 3 numbered "Cara main" steps, radio-style song rows with level badge, the chosen song's moves as a strip, sound switches, start button, one privacy line.
- Child profile form: plain fields, birth year as `TtDropdownField` (year + estimated age), learning needs as `TtMultiSelectField` with "Lainnya…"; numbered cards, year grid and chip group removed.
- Benda Kesayanganku: `MAX_OBJECTS` 20 → 100 (ADR 0021 limits line updated); `MyObject.createdAt`; `newestFirst()`; main page shows the 4 newest as minimal square tiles, "Lihat semua (N)" opens a full grid gallery (with an add tile).
- Verified: `testDebugUnitTest assembleDebug` exit 0, 449 tests, 0 failures (new MyObjectOrderTest, updated unlock and song tests). Not verified on the phone: the device disconnected before install.

### 2026-12-09 revision 4 (schedule, earnings, notifications, icon)
- Schedule: compact `SlotList` (one header row, hidden per-row labels, icon delete) for date and weekly editors; quick-add hours as pills (filled = already added); channel select for new hours; "Ulangi jam ini setiap hari …" row; round calendar days.
- Earnings: quick periods (Semua waktu, Bulan ini, 3 bulan, Tahun ini) + date fields; one summary card (Saldo tersedia large, total/tertunda/dicairkan beside it).
- `Tabs`: no scrollbar arrows (inset bottom line, hidden scrollbar, no -mb-px overflow).
- `next.config.ts` `devIndicators: false`; `src/app/icon.svg` (brand leaf) replaces the default Next `favicon.ico`.
- Verified: tsc 0, lint clean, vitest 228/228; screenshots of schedule, earnings, notifications at 1536x864, 0 console errors; `/icon.svg` served and linked.

### 2026-12-09 revision 5 (landing before login)
- Landing pages already existed (web `/`, Android `Routes.LANDING` as the signed-out start). A deliberate logout now returns there: web `logout()` → `/`; Android Account logout → `toLanding`. Session expiry and password change still open the login form.
- Web landing hero illustration in a rounded card (no hard edge).
- Verified: tsc 0, lint clean, vitest 228/228; Android 449 tests, 0 failures, assembleDebug OK; web landing screenshots 1440 and 390 wide, 0 console errors; APK installed on RRGYB07QK0A. The Android landing itself was not viewed (the phone is signed in).

### 2026-12-09 revision 6 (landing redesign after the human's phone and laptop mockups)
- Web `/` rebuilt (`web/src/app/page.tsx`, new `web/src/components/landing/illustrations.tsx`): header with nav and mobile menu, headline "Temani Setiap Langkah Kecil, Tumbuhkan Potensi Besarnya." with accent phrase and swoosh, family illustration, 5 tinted feature cards, app preview with checklist, plans (from `/plans`), "Janji Kami", teacher card, FAQ, closing banner, footer.
- "Unduh Aplikasi" uses the optional `ANDROID_APP_URL` (https only, `web/src/lib/env.ts`, `.env.example`); without it the button scrolls to a "Segera tersedia" banner. No store URL is invented.
- Not copied from the mockup: testimonials (none exist; replaced by "Janji Kami"), psychologist claims, "+80%" figures, "hingga sekolah dasar".
- Android `LandingScreen.kt` redesigned in the same style (top bar with Masuk, accent headline, Canvas family scene, 2×2 feature cards, "Belajar Jadi Lebih Menyenangkan" panel, trial card, "Mulai Sekarang" / "Saya sudah punya akun"). New ID/EN strings; unused landing strings removed.
- Verified: web tsc 0, lint clean, vitest 228/228; screenshots 1440 and 390 wide, 0 console errors. Android 449 tests, 0 failures, assembleDebug OK; APK installed on RRGYB07QK0A. The Android landing was not viewed (the phone was in use; it shows only when signed out).

### 2026-12-09 revision 7 (human feedback: "logo jelek, tampilan kurang oke")
- New sprout logo (sage leaf + Soft Mustard leaf on one stem), no dark circle: web `BrandMark`/`SproutMark` (`web/src/components/ui/brand.tsx`, used by landing, auth layout and app shell), favicon `web/src/app/icon.svg`, Android `drawable/ic_tt_logo.xml` (landing top bar) and `ic_launcher_foreground.xml` (launcher icon); colour `tt_logo_mustard` added in `values/themes.xml`.
- Web landing polish: redrawn family scene (hair, eyes, open book, house, bushes, soft bottom edge), nav with "Beranda" active, feature cards with gradient and icon circle, leaf sprigs, light sage closing banner with white pill button, hills under the footer.
- Verified: web tsc 0, lint clean, vitest 228/228; screenshots 1440 and 390 wide, 0 console errors. Android 449 tests, 0 failures, assembleDebug OK; APK installed on RRGYB07QK0A (not viewed on the device).

### 2026-12-10 revision 8 (human mockup: puzzle landing for the phone)
- Android `ui/landing/LandingScreen.kt` rewritten to the human's poster: corner blobs, two smiling puzzle-piece mascots (long-press still opens `ServerAddressDialog`, TT-046), "TemanTumbuh" title, tagline with rays and mustard underline, mother-and-child tablet scene (blocks, toy car, plants, stars), 2×2 interlocking puzzle cards (camera, learning guide, teacher consultation, progress) and the dark-sage motto pill; bottom bar "Mulai Sekarang" / "Saya sudah punya akun" unchanged. Theme/`TtIllustration` colours only.
- Strings: added `landing_tagline`, `landing_puzzle_*` (4), `landing_motto` (ID/EN); removed 27 landing strings no longer used.
- Verified: Android 459 tests, 0 failures, assembleDebug OK. Not installed: no device was connected over adb. Web landing unchanged.

### 2026-12-10 revision 9 (human: "ubah semua logonya pake ini", puzzle mascots logo)
- Source logo from the human saved as `docs/design/brand/temantumbuh-logo.png`; derived assets: mark (mascots only, letters removed by connected-component crop) and full logo (mascots + wordmark).
- Android: `drawable-nodpi/tt_logo_full.png` (landing title image, long-press still opens the server dialog), `tt_logo_mark.png` (auth header), `ic_launcher_foreground.png` (adaptive launcher, mascots inside the 66dp safe zone, background now `tt_background` cream). Removed `drawable/ic_launcher_foreground.xml`, `drawable/ic_tt_logo.xml`, colour `tt_logo_mustard`, and the drawn `PuzzleMascots` canvas.
- Web: `BrandMark` now uses `PuzzleMark` (`/brand/tt-logo-mark.png`, next/image) in landing, auth layout and app shell; favicon `src/app/icon.png` + `apple-icon.png` replace `icon.svg`; `public/brand/tt-logo-full.png` available.
- Verified: web tsc 0, lint clean, vitest 228/228; /login header screenshot at 1× and 4× clean, /icon.png 200, 0 console errors. Android 459 tests, 0 failures, assembleDebug OK. Not installed on the phone (no adb device).
