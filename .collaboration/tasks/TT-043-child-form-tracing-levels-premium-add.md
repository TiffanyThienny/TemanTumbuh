# TT-043: Child form redesign, tracing levels (≥10 drawings, "done" state), Premium on "+ Tambah"

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-android rules)
- **Created:** 2026-12-08

## Objective
The human's 4-screenshot request of 2026-12-08:
1. Redesign the "Tambah profil anak" form.
2. Tracing level page: show "done" at the end instead of restarting from the first drawing, give every level at least 10 drawings, and make the page more minimal.
3. Redesign the Menggambar Ajaib level map.
4. "+ Tambah" (add child) must be clearly Premium.

## Scope
Android only. No backend, API or schema change: ADR 0018 already allows one free profile, and the server refuses a further profile without an ACTIVE subscription (`childLimitNoSub = 1`, 402 `CHILD_LIMIT_REACHED`).

## Files allowed to modify
- `android/app/src/main/java/id/temantumbuh/app/`:
  - `domain/tracing/Figures.kt`
  - `ui/tracing/TracingScreens.kt`
  - `ui/account/ChildProfileScreens.kt`
  - `ui/account/ChildProfiles.kt`
  - `ui/AppNavHost.kt`
- `android/app/src/main/res/values*/strings.xml`
- `android/app/src/test/.../TracingTest.kt`
- `android/app/src/test/.../ChildPremiumTT030Test.kt`
- this task file and the board row

## Decisions
- **Level done.** A level is "Selesai" when every drawing has been traced at least once (≥1 star). The level page then shows a done card with "Ke Level N+1" (or "Kembali ke daftar level" on level 5). It never restarts from the first drawing. On the play screen, the last drawing shows "Selesai", which goes back to the level page, instead of "Lanjut: <first drawing>".
- **New drawings** (original vector strokes, ADR 0023 scoring unchanged):
  - Lines: +4 (rising slant, stairs, hills, lightning).
  - Shapes: +5 (rectangle, oval, diamond, semicircle, pentagon).
  - Pictures: +4 (tree, balloon, ice cream, kite).
  - Levels now have 10 / 10 / 10 / 26 / 10 drawings.
- **Premium on "+ Tambah".** In server mode, without an ACTIVE subscription and with at least one profile, "+ Tambah" shows a lock and a "Premium" chip plus a one-line note, and opens the offer (existing TT-033 flow). With an ACTIVE subscription, a "Premium aktif" chip is shown. This is display only; the server decides.
- **Finding.** The demo parent "Bunda Rina" has an ACTIVE "Pustaka Ceria" subscription until 2027-01-01, so adding a profile for her was correct. The old screen just did not show that she is Premium.

## Acceptance criteria
- [x] Every tracing level has at least 10 drawings. Each new drawing traced exactly scores 100 at every level (`TracingTest`).
- [x] No restart after the last drawing; the level shows a done state.
- [x] Level map:
  - compact header with the star total;
  - a "Lanjutkan" card for the current level;
  - calm level rows with progress and a "Selesai" badge.
- [x] Level page:
  - progress line;
  - "Gambar berikutnya" card;
  - a uniform grid where untried drawings are greyed.
- [x] Child form:
  - live avatar header;
  - 3 numbered steps;
  - 4-column year grid with no sideways scroll;
  - the save button fixed at the bottom.
- [x] "+ Tambah" shows Premium when needed (unit test `TT-043 add button shows Premium ...`).
- [ ] Phone QA by the human.
- [ ] tt-reviewer UI review.

## Test requirements
`android/`: `.\gradlew.bat testDebugUnitTest assembleDebug --offline --console=plain`

## Review required
Yes (UI).

## Known risks
- Tracing progress already stored on the device stays. A level that was "all 3 stars" with fewer drawings now shows new, untried drawings, and is "Selesai" again once those are traced.

## Work log
- 2026-12-08 main session:
  - Implemented the changes above.
  - `testDebugUnitTest`: 443 tests, 0 failures. `assembleDebug`: exit 0.
  - Phone install was waiting for the device, which was disconnected.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-08 | main session | Created, implemented, IN_REVIEW |
