# Review: TT-016 reference seed corrections

- **Date:** 2026-11-18
- **Reviewer:** `tt-reviewer` (independent; read the actual code)
- **Task:** `.collaboration/tasks/TT-016-reference-seed-corrections.md`
- **Files reviewed:** `backend/internal/seed/seed.go`, `backend/internal/app/seed_reference_test.go` (new), `docs/database/erd.md` (line 99)
- **Context read:** `backend/internal/app/catalog.go` (learning contents and plans DTOs and queries), `backend/internal/app/learning.go` (simulation config), `backend/internal/app/harness_test.go` (TestMain, shared DB), `backend/internal/app/materials_test.go`, `backend/internal/app/commerce_test.go`, `backend/internal/app/notify_sim_test.go`, `backend/migrations/` (grep), `docs/api/api.md`, ADR 0008, ADR 0010, `android/app/src/test/java/id/temantumbuh/app/data/api/ApiContractTest.kt`, Android contract fixtures (grep).

## Commands actually run

From `backend/` with `GOPROXY=off`:

| Command | Result |
|---|---|
| `gofmt -l ./internal/seed/ ./internal/app/` | no output, exit 0 |
| `go vet ./internal/seed/ ./internal/app/` | exit 0 (also compiles the new test file) |
| `go build ./...` | exit 0 |

Additional read-only checks (Git Bash):
- `iconv -f UTF-8 -t UTF-8` on both Go files: valid UTF-8, no BOM, no CR characters.
- The letter table in `seed.go:48-60` and the one in `seed_reference_test.go:58-70` are textually identical; I compared both by eye with the task table (task file line 46), and they match it field by field.
- `find ... -newermt 2026-11-18` over `backend/`, `docs/`, `android/app/src/test/resources/`, `web/src/`, `e2e/`: only the three files listed above have been modified today. No migration was touched.

`go test` was not run, as instructed (a QA agent was using port 55432).

## Acceptance criteria check

| Criterion | Result | Evidence |
|---|---|---|
| Only `Bulanan` (49000, 30 days) | Met | `seed.go:142-146`: one VALUES row, `'Bulanan'`, 49000, 30, description and two benefits. I could not compare the description or benefits with the old text (there is no Git history); they read as a normal monthly-plan text |
| NUMBER 0 first, 0..10, other sort orders unchanged | Met | `seed.go:83` puts zero at index 0, and 1..10 follow (`:84-88`). `sort_order` = slice index (`:116,120`), so 0..10, letters 11..36, vocabulary 37..44, objects 45..50, the same as before for non-number categories (previously 1..10 = 0..9 and zero = 10) |
| 26 letters per table and pattern | Met | `seed.go:47-61`, `:89-92` give `"C untuk ceri"`, `"C is for cherry"`, `"C. C untuk ceri."`, `"C. C is for cherry."`. Q keeps its capital through the explicit `sid`/`sen` fields |
| Objects pattern; keys, display, words, emoji unchanged | Met | `seed.go:75-79`, `:96-99`: `"Ini apel"`, `"This is an apple"`, the same text with `!` for audio; articles are an/a/a/a/an/a. `display` = `o.id` (Apel, Mobil, ...), the same as before |
| "makan" per decision D | Met | `seed.go:64` and `:94`: `"Aku makan nasi."`, `"I eat rice."`, audio ID `"Makan. Aku makan nasi."`, audio EN `"Eat. I eat rice."` |
| Categories and 12 simulation labels unchanged | Met | `seed.go:17-26` (8 categories); `:124-137` (GESTURE 0..5 linked to NUMBER keys, OBJECT 6 linked to OBJECT keys) |
| Mechanism unchanged | Met | A single `db.Tx` (`:105`); every insert uses `ON CONFLICT ... DO NOTHING`; plans are inserted only when `count(*)=0` (`:138-147`) |
| Expected totals 8 + 51 + 12 + 1 = 72 | Met by reading | 11 numbers + 26 letters + 8 vocabulary + 6 objects = 51 |
| `Admin()` / `Demo()` unchanged in behaviour | Met by reading | `seed.go:152-214`: the Admin upsert is restricted to `role='ADMIN'`; Demo needs an existing admin, uses `ON CONFLICT` and creates the service and availability only when none exist. Neither touches plans or learning content |
| erd.md note accurate | Met | `erd.md:99` matches ADR 0010 ("disabled, not deleted", TT-006) and ADR 0008 §2 (gradual phase-out starting in TT-006) |

## Product rules

- Monthly only (ADR 0010): new databases get only `Bulanan`. Existing databases are not changed; that remains TT-006's job, as the task scopes it.
- Gesture (ADR 0008 §2): GESTURE labels are kept for compatibility only. No new gesture work and no change to the simulation interface.
- AI honesty: `simulation` is untouched; `mode`/disclaimer come from `simulation.Mode`/`simulation.Disclaimer` (`learning.go:79`).
- No child accounts or child data; the seed has no personal data.
- Security surface: none added. No new route, no auth change, no secrets, no logging.

## Contract impact

No response shape changes: same columns and DTOs (`catalog.go:225-241`, `:442-450`). The JSON names the test uses (`key`, `display`, `word_id`, `word_en`, `emoji`, `sentence_id`, `sentence_en`, `audio_text_id`, `audio_text_en`, `sort_order`, `name`, `price`, `duration_days`, `gesture_labels`, `object_labels`, `label`) all match the DTO tags. Only values change.

## Findings

### 1. Low: Android contract test pins the annual plan
- **Where:** `android/app/src/test/java/id/temantumbuh/app/data/api/ApiContractTest.kt:215` (`assertEquals(listOf(30, 365), ...)`), fixture `android/app/src/test/resources/contract/plans.json`. The LETTER, OBJECT, VOCABULARY and sim fixtures also still hold the old values (for example `Cicak`).
- **Issue:** These fixtures were captured from the old seed. Today's Android tests still pass because the fixture has not changed, but a recapture from a fresh backend will break line 215.
- **Impact:** The fixtures no longer reflect what a new database returns. There is no runtime impact: the shapes are unchanged.
- **Fix:** In TT-006 (already out of scope here): recapture `plans.json` and the learning/sim fixtures, and change the assertion to `listOf(30)`.
- **Owner:** `tt-android`.

### 2. Low: `docs/api/api.md` still says the annual plan is seeded
- **Where:** `docs/api/api.md:110` ("the seeded annual plan is still active"), and in the same sense `:178`.
- **Issue:** This is now true only for databases seeded before TT-016. New databases have no annual plan.
- **Impact:** Minor doc drift.
- **Fix:** Reword it to "databases seeded before TT-016 still contain the active annual plan (disabled in TT-006)". `docs/api/` was not in TT-016's allowed files, so do this in TT-006 or a small doc follow-up.
- **Owner:** `tt-backend`.

### 3. Low: Existing databases keep the old order and content
- **Where:** `seed.go:117-121` (`ON CONFLICT (category_id, key) DO NOTHING`).
- **Issue:** On an existing database a re-seed changes nothing. Numbers stay in the order 1..10 then 0 (zero has `sort_order` 10, and "10" has 9), and the mismatched letters, the "Ini Apel" object sentences and the "Adik" sentence remain. The task already records this as a known risk.
- **Impact:** Dev and staging databases created earlier show different learning content from fresh ones. That can confuse QA and screenshots.
- **Fix:** If parity is wanted, add a new data migration or an admin content edit in a separate task. A data migration is a protected change and needs human approval. Otherwise, document "re-create the dev DB" in setup notes.
- **Owner:** main session (decision); `tt-backend` if a migration is approved.

### 4. Low: Test leaves some regressions uncaught
- **Where:** `backend/internal/app/seed_reference_test.go`.
- **Issue:** The test covers the corrected values well: the letter table against an independent copy, all six objects, makan, the number order and the sort orders. It also stays robust against the shared package DB. The only cross-test write to seed data is the PATCH of `audio_text_id` on NUMBER key "1" (`materials_test.go:112`), and this test does not assert that field. No test creates plans, deactivates labels or runs in parallel, and simulation labels are returned whatever the gesture setting is (`learning.go:73-91`). Gaps:
  - Plans: it does not assert exactly one plan. A wrongly added third plan (neither 365 days nor named Tahunan) would pass. `e.count("SELECT count(*) FROM subscription_plans") == 1` would be safe, because no other test inserts plans.
  - It does not check that the number rows 1..10 and the other seven vocabulary rows are unchanged ("other vocabulary unchanged" is an acceptance criterion).
  - Objects: it does not assert `emoji`/`word_*`/`display` for the five objects other than apple.
  - Labels: it checks presence only, not exactly 12. It also does not check that gesture label "0" links to NUMBER key "0" (`content.key`), which is the reason zero exists (`seed.go:82`).
  - It does not assert the category count of 8.
- **Impact:** A future seed edit could change these values silently.
- **Fix:** Add the assertions above. They are cheap, and they stay robust because nothing else mutates them.
- **Owner:** `tt-backend`.

### 5. Low (content quality, no change required): Remarks on letter words for ages 3–6
These words follow the human-approved table (decision B), so nothing here blocks approval:
- **N Not / Note 🎵:** abstract for 3–6 year olds. In English, "note" also means a written note, and the Indonesian "not" is spelled like the English word "not". This is the weakest entry; consider a more concrete word in a later content pass.
- **P Pinguin:** suspicion, not verified against KBBI in this review. KBBI may list "penguin" as the standard (baku) form, with "pinguin" as non-standard. "Pinguin" is the common everyday spelling.
- **D Dice:** strictly plural (the singular is "die"), but "dice" is normal for a single die in children's English. Acceptable.
- **V 🏺:** this emoji is an amphora rather than a typical flower vase. Acceptable.
- **X Xilofon / Xylophone 🎼:** the emoji is a musical score (no xylophone emoji exists), and the English "X" in xylophone sounds like /z/. This was an explicit human decision.
- **Q Quran 📖:** a religious item in a general letter set, and the 📖 emoji is a generic open book. This was an explicit human decision.
- **Emoji rendering:** 🦩 🧇 🦧 🪀 (Unicode 12) may not render on Android 8–9 (minSdk 26). This is already a known risk in the task and was not verified on a device.
- **Passes:** all other letters name the same object in ID and EN, start with the letter, and match the emoji. Grammar is correct ("is for", lower-case nouns, a/an on objects).
- **Owner:** main session (content decision).

## Verdict

**Approve with follow-ups.**

The implementation meets every TT-016 acceptance criterion I could check by reading the code and running vet and build. There are no security, authorization, contract-shape, migration or AI-honesty issues, and nothing needs escalation. Follow-ups 1–2 belong in TT-006; 3 and 5 are main-session decisions; 4 is a small test hardening for `tt-backend`. Final DONE still depends on the `tt-qa-runner` result for `go test ./... -count=1`, which I did not run.
