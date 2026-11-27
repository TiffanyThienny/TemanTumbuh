# TT-023: Android Parent Home (Beranda) redesign

- **Status:** DONE
- **Assigned:** main session (tt-android rules, `.claude/agents/tt-android.md`) / `tt-qa-runner`, `tt-reviewer`
- **Created:** 2026-11-25

## Objective
Redesign the Android Parent Home screen (Beranda) so it has a clear hierarchy and its own Warm Nature character, with the four learning categories (Angka, Huruf, Kosakata, Benda) redesigned from scratch. Every element shown must be backed by real data and a working action.

## Scope
- In: `HomeScreen` layout and components (header, "Lanjutkan belajar", learning categories, upcoming consultations, recent sessions, Materi Saya / Toko / Langganan, recommendations), its loading, empty, error and partial-failure states, and drawn category illustrations that replace the emoji glyphs on Home.
- Out:
  - backend, API contract, auth, payment, entitlement and business logic;
  - the Learning hub tiles (`LearningScreens.kt`), which still use the emoji glyphs (recorded as a follow-up);
  - design tokens: colours, type and spacing come only from the existing theme, and no token is added or changed.

## Files allowed to modify
- `android/app/src/main/java/id/temantumbuh/app/ui/home/HomeScreen.kt`
- `android/app/src/main/java/id/temantumbuh/app/ui/home/HomeArt.kt` (new: drawn category and sprout illustrations)
- `android/app/src/main/java/id/temantumbuh/app/ui/home/HomeFormat.kt` (new: pure presentation helpers)
- `android/app/src/test/java/id/temantumbuh/app/ui/HomeRedesignTT023Test.kt` (new)
- `android/app/src/test/java/id/temantumbuh/app/ui/PolishTT021Test.kt`, `PresentationLogicTest.kt` (only if a Home string they assert changes)
- `docs/design/screens.md` (Home section)
- this task file, `.collaboration/TASK_BOARD.md`

## Files NOT allowed to modify
`backend/`, `web/`, `docs/api/`, `ui/theme/*` (tokens), other Android screens, contract fixtures.

## Dependencies
- Visual verification needs the user's phone over USB plus the local stack (devstack + API on `temantumbuh_utf8`), started the same way as on 2026-11-25. No seed and no migration.

## Expected output
- A redesigned Home, unit tests for the new pure helpers, and screenshots (top and after scrolling) if the device is available.

## Acceptance criteria
(from the user's request, section 10)
- [x] Beranda has a better visual hierarchy.
- [x] The four learning categories are redesigned (no plain coloured boxes) with drawn illustrations.
- [x] No Unicode emoji as the main illustration on Home.
- [x] Distinct TemanTumbuh identity (Warm Nature), not generic.
- [x] "Lanjutkan belajar" has a better composition and shows only real activity data; an empty state when there is none.
- [x] Materi Saya, Toko and Langganan are integrated naturally; Langganan reads as an account status, not a promotion.
- [x] Recent sessions are compact and informative, without repeating the hero.
- [x] Every interaction works (categories, continue, Materi Saya, Toko, Langganan, sessions, bell, bottom nav).
- [x] No dummy data and no fake interactions.
- [x] Responsive layout (small, standard and large screens, large font scale) without clipping.
- [x] Bottom navigation works and does not cover content.
- [x] Build and relevant tests pass.
- [x] Visual result verified on a device, or the limitation is reported clearly.
- [x] No business-logic change outside scope.

## Test requirements
```powershell
# android/, with JAVA_HOME / ANDROID_HOME set for the command only
.\gradlew.bat testDebugUnitTest --console=plain --offline
.\gradlew.bat assembleDebug --console=plain --offline
.\gradlew.bat lintDebug --console=plain --offline   # may be unavailable offline
```

## Review required
Yes (UI change: accessibility and design consistency).

## Known risks
- Drawn illustrations are geometry code: they must scale at every width and font scale.
- The two screenshots mentioned in the request were not attached to the message, so the screenshot diagnosis (request section 6) is based on the code plus screenshots taken from the device.

## Screenshot diagnosis (request section 6)
From the code (`HomeScreen.kt` before TT-023), the Home content legitimately differs between two moments:
1. It scrolls: `LazyColumn` under a fixed `TtTopBar`. A screenshot taken after scrolling starts mid-list.
2. Sections are conditional on account data:
   - "Konsultasi mendatang" appears only with upcoming bookings;
   - "Sesi terakhir" only with sessions;
   - "Rekomendasi materi" only with featured materials;
   - the hero copy depends on whether sessions exist;
   - the partial-failure banner and the offline banner appear only on failure.
3. Insets: `AppNavHost` applies the Scaffold padding (status bar plus the bottom bar) and `consumeWindowInsets`, so the top bar does not cover content and the bottom nav does not overlap the last item. There is no nested vertical scrolling: the only nested scroll is a horizontal `LazyRow`.

## Work log
| Date | Who | Scope | Result |
|---|---|---|---|
| 2026-11-25 | main session | Implementation, pass 1: `HomeScreen.kt` rewritten; new `HomeArt.kt` and `HomeFormat.kt`; new `HomeRedesignTT023Test.kt`; one assertion in `PolishTT021Test.kt` changed ("Lanjutkan belajar") | `assembleDebug testDebugUnitTest --offline`: BUILD SUCCESSFUL; 20 suites, 143 tests, 0 failures, 0 errors (new suite: 10 tests). Visual check pending (device not connected) |

| 2026-11-25 | main session | Visual verification, attempt 1 | Blocked: `adb devices -l` lists no device, still none after `kill-server`/`start-server` and about 40 s of `wait-for-any-device`. Windows `Get-PnpDevice -PresentOnly` shows no Android, ADB or MTP device, so the phone is not visible to the PC at the USB level. The stack was not started and nothing was installed |

| 2026-11-25 | main session | Visual verification, attempt 2 (SM-A566B, 1080x2340, density 450; local stack on `temantumbuh_utf8`, no seed or migration) | Screenshots of Beranda: top, 3 scroll positions down to the end, at font scale 1.0 / 1.3 / 2.0 and at density 540 (≈320dp, small phone) and 240 (≈720dp, large screen, 4-column grid). No clipping; bottom nav does not cover the last section; real session data only. Problems found: (1) the bell surface overran the right content edge (header end padding `s2` instead of `screen`); (2) at 320dp and font scale 1.0 the hero stacked the art above the text although the text fits beside it (threshold 150dp too strict); (3) at font scale 2.0 the fixed header (2-line `headlineSmall` greeting) took about 16% of the screen. Outside TT-023 scope, recorded only: the bottom nav labels truncate at font scale ≥1.3 ("Konsul…", at 2.0 "Ber…", "Bel…") in `AppNavHost` |
| 2026-11-25 | main session | Fix pass 2 (`HomeScreen.kt` only): header end padding `screen`; hero side-by-side threshold 128dp × font scale; greeting `titleLarge` when the date is hidden (font scale > 1.3) | `assembleDebug testDebugUnitTest --offline`: BUILD SUCCESSFUL, 143 tests, 0 failures, 0 errors. After screenshots on the device: 320dp shows the hero side by side and the bell aligned; 720dp shows the bell aligned. The after screenshots for font scale 2.0 and the default size were not usable (the phone was being used during capture) and are still to be retaken. Display settings were restored (density 450, font scale 1.0) |

| 2026-11-25 | `tt-qa-runner` | Independent run, report `docs/qa/2026-11-25-TT-023.md`, screenshots `docs/qa/screenshots/2026-11-25-TT-023/` (21 files) | `testDebugUnitTest --rerun`: 20 suites, 143 tests, 0 failures (HomeRedesignTT023Test 10/10). `assembleDebug` up-to-date, success. Lint not run: the lint tool and androidTest dependencies are not in the offline cache. Low: BUG-TT-023-01, bottom nav labels truncate (out of scope, `AppNavHost`); BUG-TT-023-02, the header is still about 17% of the screen at font scale 2.0; wording "tuntas" vs "selesai". Interactions and error states not verified |

| 2026-11-25 | `tt-reviewer` | Review `docs/reviews/2026-11-25-TT-023.md` | Approve with follow-ups. No Critical or High. M1 (Medium): the hero label in `primary` sat on the sage decoration (4.35:1, below AA). L1–L7 are Low |
| 2026-11-25 | main session | Fix pass 3: M1, L4, L6 | M1: the sage circle moved to the top-left corner behind the illustration (radius `heroArtHeight`), so no text sits on it in either layout. L4: the progress track uses `outlineVariant`. L6: `screens.md` navigation line corrected. `assembleDebug testDebugUnitTest --offline`: BUILD SUCCESSFUL, 143 tests, 0 failures. Device: `main-m1_default`, `main-m1_small` show all hero text on white. Interactions tapped on the device (uiautomator, by text), each reaching the expected screen: bell → Notifikasi, "Lanjutkan Huruf" → Huruf lesson, Angka and Benda tiles → lessons, "Semua" → Riwayat Belajar, Materi Saya, Langganan, Toko (bottom nav). Screenshots `docs/qa/screenshots/2026-11-25-TT-023/main-*.png` (main-session addendum). Side effect: opening three lessons created three learning sessions (Huruf, Angka, Benda, 16:41–16:42) for the logged-in account in the local MongoDB `temantumbuh`, through normal app use; nothing was deleted |

### Follow-ups (not in TT-023)
- Bottom nav labels truncate at font scale ≥1.3 (`AppNavHost.kt`, QA BUG-TT-023-01, review L7): new Android task.
- At font scale 2.0 the fixed header is still about 17% of the screen (QA BUG-TT-023-02). Accepted for now: the bell stays reachable; revisit together with the nav-label task.
- Review L1: Home categories are a fixed list, not read from active `categories`. L2: dp literals and magic numbers in `HomeArt`/`HomeScreen`. L3: the header is not capped at `contentMaxWidth` above 720dp (unchecked). L5: `now` is captured once per load.
- Wording: hero "aktivitas tuntas" vs rows "aktivitas selesai".
- Not verified: lint (offline cache lacks the lint tool); loading, error, offline and partial-failure states, upcoming consultations and recommendations on a device (no such data in `temantumbuh_utf8`; TT-025 demo data will allow it); TalkBack.

### Design concept (pass 1)
- **Header.** It stays at the top and is not part of the scrolling list, so the bell is always reachable. It shows today's date, a time-of-day greeting with the first name, and the bell in a round surface. A hairline appears once the content scrolls. The redundant "Beranda" app bar is removed, because the selected nav tab already names the screen; the greeting is the screen heading.
- **Lanjutkan belajar.** The newest session from the four learning categories, with only real numbers: "Terakhir Hari ini, 19.20", the duration, and "x dari y aktivitas tuntas" with a progress bar (completed / attempted, only when attempted > 0). It also shows the category's parent tip (`parentHint`) and one full-width CTA. It is a surface panel with a sage "sun" decoration, not a green box. There are two other states:
  - first time: the sprout-in-a-pot brand illustration;
  - history failed to load: honest copy, no "first session" claim.
- **Kegiatan belajar.** Four illustrated tiles, drawn with Canvas from theme colours only, no emoji:
  - Angka: an abacus with 3 + 2 beads and the numeral 5;
  - Huruf: letter blocks "A" and "a";
  - Kosakata: bubbles "apel" / "apple" with a sound mark;
  - Benda: a ball, a block and a cup.

  Each has its own background silhouette (arch, tilted mat, speech bubble, pebble) on a white tile with a hairline border, a pressed scale of 0.97 (off with reduced motion) and a ripple. The grid uses 2 columns on phones, 4 on wide screens, and 1 column of horizontal tiles at large font scales (never 3).
- **Rows.** Upcoming consultations, "Sesi sebelumnya" (excluding the hero session; category mark, relative time, completed activities, duration) and "Materi dan langganan" (Materi Saya, Toko, and Langganan as an account-status row with a badge, or "Belum berlangganan. Kegiatan belajar di aplikasi tetap gratis.") are compact rows in one bordered surface each, not separate cards.
- **States.** The loading skeleton has the page shape; the partial-failure banner, the offline banner and the full error view are kept.

## Escalation

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-25 | main session | Created, IN_PROGRESS |
| 2026-11-25 | main session | Device check and fix pass 2 done, `docs/design/screens.md` Home section updated; IN_REVIEW (QA + review requested) |
| 2026-11-25 | main session | Review M1 fixed and device-verified; all acceptance criteria checked (lint not available offline, recorded); DONE |
