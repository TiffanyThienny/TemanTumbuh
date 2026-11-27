# TT-016: Reference seed corrections

- **Status:** DONE
- **Assigned:** main session / `tt-backend`
- **Created:** 2026-11-18

## Objective
Make the reference seed match the approved product concept for new databases: only the monthly plan, consistent bilingual learning content, numbers ordered 0–10. Keep gesture labels for compatibility.

## Scope
In:
- `seed.Reference` data in `backend/internal/seed/seed.go`: plans, number order, letters, letter sentence format, object sentences, the "makan" vocabulary sentence.
- One new backend test that checks the corrected seed values.
- `docs/database/erd.md` seed-deprecation note.

Out (explicitly):
- Running any seed (`reference`, `admin`, `demo`) against any database.
- Any change to existing data in any database, including disabling `Tahunan` in databases that already have it (TT-006).
- The rest of TT-006: admin plan form/API duration rules, Android `plans.json` fixture, gesture phase-out stages.
- Gesture endpoints, UI or the `gesture_simulation_enabled` switch.
- Migrations, `Admin()`, `Demo()` (including the known false comment at `seed.go:162`), backend config, running processes.

## Files allowed to modify
- `tt-backend`: `backend/internal/seed/seed.go` (the `Reference` data and `buildContents` only), new `backend/internal/app/seed_reference_test.go`, `docs/database/erd.md` (seed note only).
- Main session: this task file, the TT-016 board row.
- `tt-qa-runner`: one new file in `docs/qa/`. `tt-reviewer`: one new file in `docs/reviews/`.

## Files NOT allowed to modify
`backend/migrations/`, every other file under `backend/`, `android/`, `web/`, `e2e/`, `CLAUDE.md`, ADRs, `.kiro/`, `.tools/` (except the test PG cache being read).

## Dependencies
Human approval 2026-11-18 (decisions A–G below). TT-005 (IN_REVIEW) claimed `docs/database/*`; its claim ended when it left IN_PROGRESS.

## Decisions (human, 2026-11-18)
- A. Seed inserts only `Bulanan` (Rp49.000, 30 days). `Tahunan` is not seeded. Disabling it in running databases stays in TT-006 (ADR 0010, D8, D9).
- B. Letters use approach L2: Indonesian and English words name the same object, start with the same letter, and match the emoji. Q = Quran / Quran 📖. X = Xilofon / Xylophone 🎼.
- C. Objects: lower-case nouns mid-sentence, correct a/an; audio follows the corrected sentence.
- D. Vocabulary "makan": V1, `sentence_id` "Aku makan nasi.", `sentence_en` "I eat rice.", `audio_text_id` "Makan. Aku makan nasi.".
- E. Number 0 first; numbers ordered 0–10; other categories keep their order.
- F. Keep GESTURE 0–5 and OBJECT labels (12) for compatibility until TT-006 defines the gesture removal stage (ADR 0008 §2, D5, O3, O15). No gesture work.

## Expected output
Final reference seed on an empty database: `categories` 8, `learning_contents` 51, `simulation_labels` 12, `subscription_plans` 1 (total 72 rows).

Exact letter values (`word_id` / `word_en` / emoji / word used inside sentences ID / EN):
A Apel/Apple/🍎/apel/apple · B Bola/Ball/⚽/bola/ball · C Ceri/Cherry/🍒/ceri/cherry · D Dadu/Dice/🎲/dadu/dice · E Elang/Eagle/🦅/elang/eagle · F Flamingo/Flamingo/🦩/flamingo/flamingo · G Gitar/Guitar/🎸/gitar/guitar · H Helikopter/Helicopter/🚁/helikopter/helicopter · I Iguana/Iguana/🦎/iguana/iguana · J Jaket/Jacket/🧥/jaket/jacket · K Kanguru/Kangaroo/🦘/kanguru/kangaroo · L Lemon/Lemon/🍋/lemon/lemon · M Monyet/Monkey/🐒/monyet/monkey · N Not/Note/🎵/not/note · O Orang utan/Orangutan/🦧/orang utan/orangutan · P Pinguin/Penguin/🐧/pinguin/penguin · Q Quran/Quran/📖/Quran/Quran (proper noun, keeps capital) · R Robot/Robot/🤖/robot/robot · S Siput/Snail/🐌/siput/snail · T Tomat/Tomato/🍅/tomat/tomato · U Unikorn/Unicorn/🦄/unikorn/unicorn · V Vas/Vase/🏺/vas/vase · W Wafel/Waffle/🧇/wafel/waffle · X Xilofon/Xylophone/🎼/xilofon/xylophone · Y Yoyo/Yo-yo/🪀/yoyo/yo-yo · Z Zebra/Zebra/🦓/zebra/zebra.

Letter sentence pattern: `sentence_id` "C untuk ceri", `sentence_en` "C is for cherry", `audio_text_id` "C. C untuk ceri.", `audio_text_en` "C. C is for cherry.".

Object pattern: `sentence_id` "Ini apel", `sentence_en` "This is an apple", `audio_text_id` "Ini apel!", `audio_text_en` "This is an apple!" (a car, a ball, a cat, an elephant, a book).

## Acceptance criteria
- [x] `seed.Reference` inserts only `Bulanan` (49000, 30 days, same description and benefits as before).
- [x] NUMBER contents: key `0` has the lowest `sort_order`; order is 0,1,…,10; LETTER, VOCABULARY and OBJECT `sort_order` values are unchanged (11–50).
- [x] All 26 letters match the table above, with the sentence and audio pattern above.
- [x] Object sentences and audio match the pattern above; keys, display, words and emoji unchanged.
- [x] "makan" matches decision D; other vocabulary unchanged.
- [x] Categories and simulation labels unchanged (8 categories; GESTURE 0–5, OBJECT apple/car/ball/cat/elephant/book).
- [x] Insert mechanism unchanged: one transaction, `ON CONFLICT … DO NOTHING`, plans only when the table is empty.
- [x] New test covers the corrected values; existing tests still pass.
- [x] `docs/database/erd.md` seed note is accurate.
- [x] `go vet ./...` and `go test ./... -count=1` pass (run by `tt-qa-runner` on the isolated test PostgreSQL, port 55432).
- [x] `tt-reviewer` verdict is Approve or Approve with follow-ups.
- [x] No seed run, no change to any database or running service.

## Follow-ups (not in TT-016 scope)
From `docs/reviews/2026-11-18-TT-016-seed-corrections.md` (all Low), checked by the main session:
- `android/app/src/test/java/id/temantumbuh/app/data/api/ApiContractTest.kt:215` asserts plan durations `[30, 365]`; `plans.json` and the LETTER/OBJECT/VOCABULARY/sim fixtures hold old values. A recapture from a freshly seeded backend breaks line 215. Owner `tt-android`, TT-006.
- `docs/api/api.md:110` and `:178` say the seeded annual plan is still active/returned; true only for databases seeded before TT-016. Owner `tt-backend`, TT-006 or a small doc task.
- Existing databases keep old content values (seed never updates rows). Correcting them needs a data migration (protected; human decision).
- Test gaps: no exact plan/label/category counts, numbers 1–10 and other vocabulary not asserted, gesture "0" → NUMBER "0" link not asserted. Owner `tt-backend`.
- Content notes (human-approved values, no change required): "Not/Note" 🎵 is abstract for ages 3–6; "Pinguin" vs KBBI spelling "penguin" not verified; "Dice" is plural; 🏺 is an amphora; Unicode 12 emoji on Android 8–9 not verified.

## Test requirements
From `backend/`: `go vet ./...`, `go test ./... -count=1` with `TT_TEST_PG_CACHE` set to the absolute path of `.tools\pgcache` and `GOPROXY=off`. The test harness uses its own embedded PostgreSQL on port 55432 in a temp directory, miniredis and an in-memory learning store (`backend/internal/app/harness_test.go:50-91`); it never connects to ports 5432, 5433, 6379 or 27017.

## Review required
Yes: business rule (plans offered) and seed data.

## Known risks
- Newer emoji (🦩 🧇 🦧 🪀, Unicode 12) may not render on Android 8–9 (minSdk 26). Not verified on a device.
- Existing databases keep old content values: the seed never updates rows.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-11-18 | `tt-backend` | Changed `seed.go` (letters/objects data with explicit sentence words and articles, zero first in `buildContents`, plans INSERT only Bulanan), new `seed_reference_test.go` (`TestReferenceSeedValues`), `erd.md:99` seed note. Ran `gofmt -l` (clean), `go build ./...` (exit 0), `go vet ./internal/seed/ ./internal/app/` (exit 0). Did not run `go test`, seeds, API or any DB | Checksums of 282 files before/after: only these 3 files differ (one new). Read `seed.go:1-160`: values match the task table; categories, numberWords, insert SQL and mechanism unchanged. Read the new test in full and `erd.md:99`. Confirmed all test files are isolated (only `harness_test.go` opens PostgreSQL, embedded on 55432; `platform_test.go` uses miniredis; no test reads DATABASE_URL/MONGO_URI/REDIS_URL or real ports) |
| 2026-11-18 | `tt-qa-runner` | `go vet ./...` exit 0; `go test ./... -count=1` exit 0 (app 20, config 1, notify 1, payment 5, platform 3 passed; 0 failed, 0 skipped); targeted `-run` of 4 tests incl. `TestReferenceSeedValues` 4/4 passed. Env: DATABASE_URL/MONGO_URI/REDIS_URL removed, `GOPROXY=off`, `TT_TEST_PG_CACHE=.tools\pgcache`; port 55432 free before. Report `docs/qa/2026-11-18-TT-016-seed-corrections.md` | Read the report's results and overall PASS. Port 55432 free again afterwards |
| 2026-11-18 | `tt-reviewer` | Verdict **Approve with follow-ups**, findings all Low (see Follow-ups). `gofmt -l` clean, `go vet` and `go build` exit 0. Report `docs/reviews/2026-11-18-TT-016-seed-corrections.md` | Confirmed findings 1 and 2 by reading `ApiContractTest.kt:213-216` and `api.md:110,178` |
| 2026-11-18 | main session | Final checks | Changed files vs start: `seed.go`, `erd.md`, new `seed_reference_test.go`, new QA report, new review only. `temantumbuh_utf8`: categories/learning_contents/simulation_labels/subscription_plans/users all 0, platform_settings 4, schema_migrations `0001_init`. Old `temantumbuh` 0 tables. MongoDB `learning_*` 0 documents. `.tools\devdata` identical (3021 files), `backend\.devdata` absent, migrations unchanged. PG18 PID 6532 on 5433, devstack PID 26744 on 5432, backend PID 16020 on 8080, `/health/ready` all up |

## Escalation
None.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-18 | main session | Created; IN_PROGRESS |
| 2026-11-18 | main session | All acceptance criteria checked against files, QA and review; DONE. Seed not run (separate human approval needed) |
