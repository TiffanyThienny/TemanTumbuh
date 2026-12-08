# TT-041: Tracing start numbers, tracing level screen without help mode, clearer My Objects photo flow, Tebak Benda start screen with the object list

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-android rules)
- **Created:** 2026-12-08

## Objective
Human request (2026-12-08, four phone screenshots):
1. Tracing (letter E, level 4): the guide must start at number 1, not 2.
2. Tracing level screen: nicer and less boring; help mode is useless, so remove or replace it.
3. Benda Kesayanganku "Ubah benda": a clearer flow, where the parent taps "Simpan foto" and knows the photo is saved.
4. Tebak Benda start screen: a nicer look, and show which objects can be detected so parents are not misled.

## Changes
1. **Start numbers.** `ui/tracing/TracingScreens.kt` (`TraceCanvas`): strokes that start at the same point (E, F, …) now show only the lowest pending number. Before, stroke 2 was drawn on top of stroke 1. The next number appears once that stroke is done.
2. **Help mode removed, level screen redesigned.**
   - Removed:
     - `TraceLevel.helped()` and `HELP_TOLERANCE` (`domain/tracing/Tracing.kt`);
     - `helpOn`/`setHelp` (`TracingProgress.kt`);
     - the switch, the "Bantuan" pill and the auto-on banner;
     - strings `tracing_help*`.
   - `LevelAdvice.TURN_ON_HELP` was replaced by `SUGGEST_PREVIOUS`: after 2 tries below 50, at level 2 and up, a banner offers the easier previous level.
   - The new level screen has:
     - a hero card with the suggested drawing and sparkles;
     - "Ayo gambar: X";
     - a star progress bar and the count of drawings with 3 stars;
     - one big "Mulai X" button;
     - colourful tiles (5 theme colours), a "Coba ini" tag on the suggested tile and a tick on tiles with 3 stars.
   - ADR 0023 amended.
3. **My Objects edit screen** (`ui/simulation/MyObjectsScreens.kt`):
   - a step tracker: Nama → Foto → Siap;
   - three step cards;
   - "Ambil foto ke-N" freezes the frame as a preview marked "Belum disimpan", with "Ulangi" and "Simpan foto" buttons. Gallery picks use the same preview;
   - after saving, the banner "Foto ke-N tersimpan ✓" appears and the new photo is highlighted in a 10-slot grid (5 required slots are green);
   - step 3 shows "siap ditebak" and a "Selesai" button.

   Storage and embedding logic are unchanged.
4. **Tebak Benda start screen** (`ui/simulation/ObjectDetectionScreen.kt`):
   - a hero card with 3 steps and the privacy line;
   - the card "80 benda yang bisa dikenali", with an honest limit notice and a pointer to Benda Kesayanganku;
   - 8 expandable groups (new `domain/detection/ObjectGroups.kt`, covering all 80 COCO labels of the bundled model);
   - the sound switch and the start button in one card.

   Detection itself is unchanged (ADR 0020).

## Files changed
- `android/app/src/main/java/id/temantumbuh/app/domain/tracing/Tracing.kt`
- `android/app/src/main/java/id/temantumbuh/app/ui/tracing/TracingScreens.kt`
- `android/app/src/main/java/id/temantumbuh/app/ui/tracing/TracingProgress.kt`
- `android/app/src/main/java/id/temantumbuh/app/ui/simulation/MyObjectsScreens.kt`
- `android/app/src/main/java/id/temantumbuh/app/ui/simulation/ObjectDetectionScreen.kt`
- `android/app/src/main/java/id/temantumbuh/app/domain/detection/ObjectSpeech.kt` (`CocoLabels.all`)
- `android/app/src/main/java/id/temantumbuh/app/domain/detection/ObjectGroups.kt` (new)
- `android/app/src/main/res/values/strings.xml`, `values-en/strings.xml`
- `android/app/src/test/java/id/temantumbuh/app/domain/tracing/TracingTest.kt`
- `android/app/src/test/java/id/temantumbuh/app/domain/detection/ObjectGroupsTest.kt` (new)
- `docs/adr/0023-tracing-practice.md` (amendment)

## Verified (2026-12-08, main session)
- `gradlew testDebugUnitTest assembleDebug --offline`: exit 0. 441 tests, 0 failures, 0 errors (including the new ObjectGroupsTest and the updated TracingTest).
- Installed on phone RRGYB07QK0A (`adb install -r`: Success), with `adb reverse tcp:8081 tcp:8081`, then the app was launched.

## Not verified
- The new screens on the phone (human phone QA).
- The shared-start rule has no unit test: it is UI drawing code.
- tt-reviewer not run yet (UI change: review is mandatory before DONE).

## Change log
- 2026-12-08: created, implemented, built, installed → IN_REVIEW.
