# TT-004: Concept revision audit and revision plan

- **Task:** `.collaboration/tasks/TT-004-concept-revision-audit.md`
- **Date:** 2026-11-16
- **Author:** main session. The module audits were done read-only by `tt-backend`, `tt-android` and `tt-web`; the main session re-checked every key claim against the code (section 17).
- **Nature:** read-only audit plus plan. No code, config, document (other than this file and the TT-004 task records), database or service was changed or started.
- **Target concept:** the human's brief of 2026-11-16:
  - three roles only;
  - parents of children aged 3–6 are the users;
  - a child learning profile sits under the Parent account;
  - Object Detection is the only AI feature;
  - a parent PIN or fingerprint gate comes before the camera;
  - two purchase options: one-time purchase and monthly subscription.

Status legend: **MATCH**, **PARTIAL**, **MISMATCH**, **MISSING**, **NOT VERIFIED**. Paths are relative to the repo root. Backend app files are under `backend/internal/app/`. Android paths `ui/…`, `domain/…`, `data/…` are under `android/app/src/main/java/id/temantumbuh/app/`. Web paths are under `web/src/`.

---

## 1. Executive summary

The project is a working three-role platform. Its roles, authorization, marketplace, moderation, one-time purchases and subscription mechanics already fit the new concept well. The concept changes five things:

1. **Child learning profile (MISSING, and currently forbidden).** No child data exists anywhere. That absence is a deliberate rule: `CLAUDE.md` ("A child is never an account, login or profile"), ADR 0002, `backend/migrations/0001_init.up.sql:2` and `docs/database/erd.md:3`. The new concept keeps "no child login and no child role", but it adds a child *profile*. That needs a superseding ADR and a `CLAUDE.md` change.
2. **AI (MISMATCH).** There are two simulated features: gesture (finger count) and object recognition. Both are **parent-picks-the-label simulations**:
   - There is no model, dataset, ML dependency or frame analysis anywhere.
   - "Object recognition" is not even classification. The parent chooses the label from chips, and the result has no bounding box, confidence or category (`backend/internal/simulation/simulation.go:27-32`).
   - Gesture must be removed. Object must become detection, honestly labelled as simulated until a real model is approved (`CLAUDE.md`: real on-device AI needs approval and a new ADR).
3. **Parent gate before the camera (MISSING).** There is no BiometricPrompt, no PIN and no `androidx.biometric` dependency. The camera opens as soon as permission is granted, and it prefers the front camera (`ui/simulation/SimulationScreens.kt:219`).
4. **Parent-guided learning (PARTIAL).** The learning player is designed for the child to tap: a quiz with 72dp answer buttons, "Sudah bisa!" and "Hebat! ⭐". There are no teaching instructions or suggested activities, either for materials or for learning content.
5. **Business model (PARTIAL).**
   - Already in place: one-time purchase with a permanent entitlement, and subscription access to `subscription_eligible` materials.
   - The seed creates an annual plan "Tahunan" (365 days), and the plan model allows any duration from 1 to 730 days.
   - Renewal is manual re-purchase; Midtrans is used only for one-off Snap payments.

It is also missing age groups, and material fields for learning objectives, parent instructions and activities.

**Nothing needs rebuilding.** Revision fits into about 11 small tasks:
- 5 backend (contract first);
- 1 web;
- 3 Android;
- 1 docs;
- 1 QA.

A real on-device model is a separate, approval-gated task.

**Active-task conflicts:**
- TT-003 (held at Gate A by the human) excludes changes to the AI rules. It does not block this plan, but its preview scenarios describe the old concept.
- TT-002 is IN_REVIEW and unaffected.

---

## 2. Current project architecture (verified)

| Layer | Implementation | Status vs concept |
|---|---|---|
| Parent app | Android, Kotlin, Compose, CameraX (Preview only), Room cache, DataStore, Retrofit, TTS, FCM; manual DI in `AppContainer.kt` | MATCH (stack). Biometric, ML and child profile are MISSING |
| Teacher and Admin web | Next.js 16 App Router, BFF with httpOnly cookies (ADR 0006), role route groups `app/teacher`, `app/admin` | MATCH |
| Backend | Go + Gin, flat `backend/internal/app` (ADR 0001), REST `/api/v1`, JWT plus refresh rotation, role and status reload per request (`backend/internal/auth/auth.go:144-177`) | MATCH |
| PostgreSQL | Source of truth; one migration `0001_init` | MATCH; new migrations needed |
| MongoDB | `learning_sessions` and `learning_events`, keyed by `parent_id` (`backend/internal/learning/store.go:18-56`) | PARTIAL (no `child_id`) |
| Redis | Cache-aside for public data | MATCH |
| Payments | Midtrans Snap one-off plus Core status/cancel (`backend/internal/payment/midtrans.go:93-160`), ADR 0003 | PARTIAL (no recurring) |

Doc drift, already known from TT-001: `docs/architecture/architecture.md` §3 describes `modules/<name>` layering, but the code is the flat layout (ADR 0001).

## 3. Current role structure

| Finding | Location | Status |
|---|---|---|
| `users.role CHECK (role IN ('PARENT','TEACHER','ADMIN'))` | `backend/migrations/0001_init.up.sql:13` | MATCH |
| Role constants, `RequireRole`, per-request reload | `backend/internal/auth/auth.go:24-28,144-220` | MATCH |
| Route groups per role | `server.go:123` (Parent), `:148` (Teacher), `:186` (Admin) | MATCH |
| Registration is Parent and Teacher only; Admin only via `cmd/seed admin` | `server.go:81-82`, `backend/internal/seed/seed.go:143-160`, test `auth_test.go:42` | MATCH |
| Web role type and guards; Parent refused on the web | `lib/api/types.ts:4`, `lib/auth/route-access.ts:30-54`, `app/api/auth/login/route.ts:49-57` | MATCH |
| No child login or role | everywhere | MATCH |
| No child **profile** (rule forbids it) | `CLAUDE.md`; `docs/adr/0002-roles-as-column.md:7`; `0001_init.up.sql:2`; `domain/model/Models.kt:10`; web copy `app/admin/users/page.tsx:33` | MISSING (needs an ADR) |

## 4. Current AI implementation

| Finding | Location | Current | Expected | Status |
|---|---|---|---|---|
| Two simulated features: gesture and object | `backend/internal/simulation/simulation.go:12-61`; `domain/simulation/Recognizers.kt:25-57` | `GestureRecognizer` (0–5 fingers) and `ObjectRecognizer` | Object Detection only | MISMATCH |
| Input is a parent-selected label; no frames analysed | `simulation.go:22-25` (`Input.Image` unused); `Recognizers.kt:10-14` | Label picker | Detector over camera frames | MISMATCH |
| Result shape `{mode, kind, label, finger_count}` | `simulation.go:27-32`; contract `docs/api/api.md:95-96` | No bbox, confidence or category | `detections[]{label, category, confidence, bbox}` | MISMATCH |
| Honest labelling `mode: "SIMULATED"` plus disclaimer and badge | `simulation.go:13-14`; `domain/model/Models.kt:362-363`; `components/ui/badge.tsx:23-36` | Present | Keep while simulated | MATCH |
| Client rejects any mode except `SIMULATED` | `domain/simulation/Recognizers.kt:63` | Hard-coded | Must allow a future real mode | PARTIAL |
| Dataset, trained model, ML dependency | grep across `android/`, `backend/`, `web/` for tflite/mediapipe/mlkit/tensorflow and model files: none | None | Real model eventually | MISSING (consistent with current rules) |
| On-device inference | CameraX binds `Preview` only (`ui/simulation/SimulationScreens.kt:218-221`) | No `ImageAnalysis` | Real inference later | MISSING |
| Labels table | `0001_init.up.sql:103-111` `simulation_labels.kind CHECK IN ('GESTURE','OBJECT')`, one `learning_content_id` | No object category, no teaching link | OBJECT only, with category and teaching content | PARTIAL |
| Seeds: 6 GESTURE labels, 6 OBJECT labels (apple, car, ball, cat, elephant, book) | `backend/internal/seed/seed.go:114-127` | Both kinds | OBJECT only | MISMATCH |
| Settings flags | `0001_init.up.sql:459-463`; `catalog.go:580,611-652`; `learning.go:115-122` | `gesture_simulation_enabled`, `object_simulation_enabled` | Object flag only | MISMATCH |
| AI flow requires parent auth | `ui/AppNavHost.kt:153-155` | Direct route, no gate | Gate first | MISSING |

Deterministic mapping from label to content (`simulation_labels` → `learning_contents`) is ordinary business logic, as the brief allows.

## 5. Current Android implementation

| Area | Finding | Location | Status |
|---|---|---|---|
| Navigation | Bottom bar: Beranda, Belajar, Marketplace, Konsultasi, Akun | `ui/AppNavHost.kt:48-54` | PARTIAL (no child entry) |
| Gesture | Route, tile and screen | `AppNavHost.kt:150-152`, `domain/navigation/DeepLinks.kt:40`, `ui/learning/LearningScreens.kt:65-67`, `ui/simulation/SimulationViewModel.kt:19,53` | MISMATCH (remove) |
| Object flow | Chip picker "Tunjukkan benda, lalu pilih namanya:"; result shows word, emoji and disclaimer, with no instructions or activities | `ui/simulation/SimulationScreens.kt:84-134` | MISMATCH |
| Camera gate | Only the admin `enabled` flag is checked before the camera | `SimulationScreens.kt:69-77` | MISSING |
| Camera choice | Prefers `DEFAULT_FRONT_CAMERA` | `SimulationScreens.kt:219` | MISMATCH (detection needs the back camera) |
| Camera release | `onDispose { unbindAll() }`; possible bind after dispose if the provider future completes late (inferred, not tested) | `SimulationScreens.kt:212-227` | PARTIAL |
| Permission states | Unknown, granted, denied, permanently denied, no camera | `SimulationScreens.kt:149-191` | MATCH |
| Biometric / PIN | No `androidx.biometric`; `MainActivity` is `ComponentActivity` (BiometricPrompt needs `FragmentActivity`, from knowledge) | `android/gradle/libs.versions.toml`, `app/build.gradle.kts`, `MainActivity.kt:13` | MISSING |
| Child-operated learning | Quiz with large answer buttons, "Sudah bisa!", "Hebat! ⭐" | `ui/learning/LearningScreens.kt:128-138,172-185` | MISMATCH (should be parent-guided) |
| Teaching guidance | `LearningContent` has no instruction or activity field | `domain/model/Models.kt:74-91` | MISSING |
| Child profile | None (models, Room, DataStore, screens) | `Models.kt:10`; `data/local/AppDatabase.kt:16-41`; `data/prefs/PreferencesRepository.kt:15-33` | MISSING |
| Progress, history, reports | Per-parent session summary and history; no per-child data or aggregates | `LearningScreens.kt:187-248`; `ui/home/HomeScreen.kt:129-142` | PARTIAL |
| Purchases | Server-decided access, checkout via Custom Tab, library tabs Dibeli and Langganan, subscription status | `ui/marketplace/MarketplaceScreens.kt:173-234`; `ui/commerce/CommerceScreens.kt:59-278` | MATCH |
| Plans | Lists whatever the server returns; fixture asserts 30 and 365 days | `CommerceScreens.kt:250-265`; `android/app/src/test/java/id/temantumbuh/app/data/api/ApiContractTest.kt:215`; `android/app/src/test/resources/contract/plans.json` | PARTIAL / MISMATCH (fixture) |
| UI tests | No `src/androidTest` | — | MISSING |

## 6. Current Teacher dashboard

| Finding | Location | Status |
|---|---|---|
| Separate area, 7 nav items | `app/teacher/layout.tsx`; `components/shell/nav.ts:7-15` | MATCH |
| Material CRUD: title, description, marketplace category, language, type, price (0 = subscription-only), `subscription_eligible` | `components/teacher/material-form.tsx:16-26,112-160`; `lib/validation/material.ts:7-19`; backend `materials.go:345-378` | MATCH for these fields |
| Age group, learning objectives, parent instructions, practical activities | not in the form, types, contract or DB | MISSING |
| Files: MAIN (required), PREVIEW, COVER, one each; pdf/mp4/mp3/jpg/png | `app/teacher/materials/[id]/page.tsx:22-96`; `lib/validation/material.ts:25-31` | PARTIAL (no multiple supporting resources) |
| Submit for review only when VERIFIED and a MAIN file exists; withdraw, unpublish | `lib/material-actions.ts:4-13`; backend `materials.go:716-760` | MATCH |
| Consultations, schedule, earnings, profile | `app/teacher/*` | MATCH (kept as allowed by the brief) |

## 7. Current Admin dashboard

| Finding | Location | Status |
|---|---|---|
| Separate area, 13 nav items | `components/shell/nav.ts:17-31` | MATCH |
| Users: list, filter, suspend, activate, last-admin guard | `app/admin/users/*`; backend `admin.go:208-210` | MATCH |
| Teacher verification approve and reject | `app/admin/teachers/[id]/page.tsx:48-79` | MATCH |
| Material approve, reject, unpublish (reason), republish, feature | `app/admin/materials/[id]/page.tsx:61-162`; backend `materials.go:857-976` | MATCH. There is no separate "suspend" status; admin unpublish does that job (PARTIAL) |
| Categories (MARKETPLACE and LEARNING) | `app/admin/categories/page.tsx` | MATCH |
| Age groups | none | MISSING |
| Plans: free `duration_days` input ("Durasi (hari)") | `app/admin/subscriptions/page.tsx:150`; backend `catalog.go:497` | MISMATCH (annual possible) |
| Transactions, refunds, payouts (simulated, labelled) | `app/admin/transactions/*` | MATCH |
| Settings, simulation section with a gesture toggle "Anak menunjukkan jumlah jari…" and object "Anak memotret benda…" | `app/admin/settings/page.tsx:20-22,157-185,202-211,301-308,345` | MISMATCH (gesture; child operating the camera) |
| Copy "aplikasi anak" | `app/admin/categories/page.tsx:82`; `app/admin/content/page.tsx:127` | PARTIAL |
| Reports and audit logs | `app/admin/reports`, `app/admin/audit-logs` | MATCH |

## 8. Backend and database findings

| Finding | Location | Status |
|---|---|---|
| Server-side ownership on teacher materials, parent orders, bookings, learning sessions, library | `materials.go:333-341`; `commerce.go:109,212`; `consultations.go:504,645`; `learning/store.go:137-172` | MATCH |
| No child profile table; Mongo sessions and events keyed by `parent_id` only | `0001_init.up.sql:2`; `learning/store.go:18-56` | MISSING |
| Materials have no age group, objectives, instructions or activities | `0001_init.up.sql:113-130`; `materials.go:34-53` | MISSING |
| Material statuses: DRAFT, PENDING, APPROVED, REJECTED, UNPUBLISHED | `0001_init.up.sql:123` | PARTIAL (suspend = admin unpublish) |
| No age-group entity | grep | MISSING |
| Learning content has no teaching instructions or activities | `learning_contents` in `0001_init.up.sql` | MISSING |
| Session category `GESTURE` accepted | `learning.go:326,347` | MISMATCH |
| PIN or biometric on the backend | none | MATCH (on-device feature; see TT-012) |
| Only one migration; applied migrations are never edited | `backend/migrations/0001_init.*`; `backend/internal/platform/db.go:57-85` | Constraint for the plan |

## 9. Payment and subscription findings

| Finding | Location | Status |
|---|---|---|
| One-time purchase: `entitlements UNIQUE(parent_id, material_id)`, granted only on verified PAID, revoked on refund | `0001_init.up.sql:292-300`; `commerce.go:498-504,547-571,649-658` | MATCH |
| Subscription unlocks only `subscription_eligible` and APPROVED materials; access checked against `now()` in PG | `materials.go:99-103,131,256-305`; `commerce.go:963-976,1005-1007` | MATCH |
| Expiry worker and 3-day reminder | `workers.go:35,62-103` | MATCH |
| Status visible to the Parent | `GET /me/subscription(s)`; Android `CommerceScreens.kt:238-248` | MATCH |
| Plans: `duration_days CHECK 1..730`, no billing-period field | `0001_init.up.sql:164`; `catalog.go:497` | MISMATCH (not monthly-only) |
| Annual plan seeded: 'Tahunan' 365 days Rp399.000 | `backend/internal/seed/seed.go:133-136` | MISMATCH |
| Renewal is manual re-purchase; a new order stacks after the current end | `commerce.go:573-595` | PARTIAL (no auto-renew) |
| Midtrans recurring or subscription API | not used; Snap one-off only (`payment/midtrans.go:93-160`) | NOT VERIFIED (whether this account can use Midtrans recurring) |
| Teachers earn no commission from subscription access | `commerce.go:504-508`; `0001_init.up.sql:350` `source_type IN ('MATERIAL','CONSULTATION')` | NOT VERIFIED (the brief does not specify it) |
| Library returns at most 200 subscription materials | `commerce.go:964` | Existing limitation |

## 10. Documentation inconsistencies with the new concept

| Document | Location | Current text | Status |
|---|---|---|---|
| `CLAUDE.md` | Product rules | "A child is never an account, login or profile"; "AI is simulated only… Gesture and object recognition… CameraX binds Preview only" | MISMATCH (main session; needs approval) |
| `README.md` | line 3, line 11 | "numbers, letters, vocabulary, and everyday objects"; "AI features (gesture and object recognition) are simulations only" | MISMATCH |
| `docs/architecture/architecture.md` | §3, §9 | GestureSimulator and ObjectSimulator; `modules/<name>` layering (old drift) | MISMATCH |
| `docs/adr/0002-roles-as-column.md` | line 7 | "no child table, column, login, or profile" | MISMATCH (supersede the child part) |
| `docs/api/api.md` | lines 15, 79, 95-96, 127-129, 189, 275, 277-279 | GESTURE session; `duration_days`; `finger_count`; gesture endpoints and settings; no material fields | MISMATCH |
| `docs/database/erd.md` | lines 3, 74 | "no child entity by design"; seeds | MISMATCH |
| `docs/database/data-placement.md` | lines 9, 22-23, 26 | gesture events; no `child_id` | MISMATCH |
| `docs/database/cache.md` | lines 24, 26 | simulation config keys | PARTIAL |
| `docs/design/screens.md` | lines 3, 7, 22-24, 39-46, 172 | Gesture and Object tiles; child-facing learning screens; "no child account" | MISMATCH |
| `docs/design/design-system.md` | §5 (line 276), §6 (line 291) | "All gesture and object recognition results…"; "used by child together with parent" | PARTIAL |
| `docs/checklist.md` | rows 3-5, 9 | Simulated gesture row; interactive learning framing | MISMATCH |
| `android/README.md` | lines 24, 27 | "no child account, login, or profile"; gesture plus picker | MISMATCH (owned by `tt-android`) |
| `e2e/smoke.ps1` | lines 90-91 | Gesture simulation check | MISMATCH |

## 11. Existing features to preserve

These all keep working without change:
- three-role auth and authorization, with token rotation and per-request reload;
- BFF cookies;
- Keystore token storage;
- marketplace and material moderation;
- teacher verification;
- one-time purchases, entitlements and the Midtrans Snap flow with verified webhooks (ADR 0003);
- the subscription activation, expiry and reminder worker;
- refunds and simulated payouts;
- consultations with slot holds and the no-show window (ADRs 0004, 0005);
- notifications, outbox and FCM plumbing;
- the Redis cache;
- learning content (numbers, letters, vocabulary, objects), reframed as parent-guided;
- TTS;
- camera permission handling;
- the honest simulation labelling;
- every existing test that is not about gesture or annual plans.

## 12. Features to remove or deprecate

Deprecate safely; delete no legacy file just because it is legacy.

| Item | Where | Proposed handling |
|---|---|---|
| Gesture simulation | backend `simulation.go` (`KindGesture`, `SimulatedGesture`), `POST /simulation/gesture`, `gesture_*` config, `gesture_simulation_enabled` setting, GESTURE labels seed, `GESTURE` session category, gesture stats; Android route, tile, screen branch, `GestureRecognizer`, fixtures `sim_gesture.json`; web toggle, kind select, stats rows, types; `e2e/smoke.ps1:90-91` | Remove from the API contract and clients in one coordinated change. In the database, a new migration sets GESTURE `simulation_labels` rows `is_active=false` and removes the setting row. Narrowing the CHECK is optional and only after the data step. Old Mongo events age out (TTL 365 days). Tests rewritten. |
| Annual plan "Tahunan" | `backend/internal/seed/seed.go:133-136`; Android fixture `plans.json` | Data migration sets it `is_active=false` (it cannot be deleted if orders reference it); remove it from the seed; the admin API accepts only monthly plans |
| Label-picker object flow | Android `SimulationScreens.kt:84-115` | Replaced by a detection view (simulated detector first) |
| Child-operated learning wording | `ui/learning/LearningScreens.kt:128-138,172-185` | Reworded into parent-guided steps |

## 13. Missing features

| # | Feature | Owner(s) |
|---|---|---|
| M1 | Child learning profile under the Parent (CRUD, nickname, age 3–6, learning needs), selected child in the app | backend, android (+ ADR) |
| M2 | Per-child progress, history and reports (`child_id` on sessions and events; report endpoint and screen) | backend, android |
| M3 | Age groups (admin CRUD) and material fields: age group, learning objectives, parent instructions, practical activities | backend, web, android |
| M4 | Teaching instructions and suggested activities for learning content and object labels; object category | backend, web (admin content), android |
| M5 | Object detection contract `detections[]{label, category, confidence, bbox}` (simulated) and detection UI with a bbox overlay | backend, android |
| M6 | Parent gate before the camera: BiometricPrompt (BiometricManager check) plus app-PIN fallback; camera bound only after success; back camera | android (+ ADR) |
| M7 | Monthly-only plans (data, API, admin UI, Android copy "/ bulan") | backend, web, android |
| M8 | Real on-device object detection model (dataset, evaluation, export, `ImageAnalysis`) | android, backend contract (+ ADR, download approval) |
| M9 | Compose UI tests (`src/androidTest`) for the gate and detection flows | android |

## 14. Conflicts with active tasks and rules

| Conflict | Detail | Safe sequencing |
|---|---|---|
| `CLAUDE.md` product rules | "A child is never… profile" and "AI is simulated only… gesture and object recognition" contradict M1 and the single-AI scope | TT-005 rewrites these rules after the human approves the ADRs; no code task starts before that |
| ADR 0002 | Forbids a child profile | New ADR 0007 supersedes only its child clause; the three-role column decision stays |
| TT-003 (IN_PROGRESS, held at Gate A) | Its scope excludes AI-rule and agent-definition changes; its draft scenarios (AND-12 gesture, W-26 gesture toggle) test the old concept | No file overlap with this plan. Recommended: keep it held. After TT-005, either cancel it (superseded) or resume it after the revision as an acceptance preview (Gate B–E against the new concept). The human decides |
| TT-002 (IN_REVIEW) | Baseline measurement | No conflict; it stays as the pre-revision baseline |
| Agent definitions | `.claude/agents/tt-android.md` and `tt-backend.md` encode the simulation-only rule | Updating them is a main-session change needing explicit approval (requested in section 16, TT-005) |

## 15. Risks and dependencies

| Risk | Impact | Mitigation |
|---|---|---|
| Child profile adds personal data about minors | Privacy | Store only a nickname, an age band or birth year and learning needs; no photos; ownership checks; cascade delete with the parent account; no child data in Mongo beyond `child_id` |
| Real model needs downloads (model weights, ML libraries) and a dataset licence | Approval and licensing | Separate task TT-014 with its own ADR; start from a pre-trained, permissively licensed detector, then evaluate on the project's labels |
| Recurring payments with Midtrans not verified | A monthly "subscription" may stay manual renewal | Keep manual monthly re-purchase with reminders (works today); verify Midtrans recurring separately before any auto-renew design |
| BiometricPrompt API-level differences (minSdk 26) | Inconsistent behaviour | App PIN as the explicit fallback on every device; availability via `BiometricManager.canAuthenticate` |
| Contract changes break the Android fixtures and web types | Test failures | Contract first (backend), then fixtures captured from the live backend, then clients, as `HANDOFF_PROTOCOL.md` §8 says |
| New required material fields block older materials | Teachers cannot save old drafts | Fields optional on save, required on submit; existing APPROVED materials stay published |
| Removing gesture deletes reference data | Data loss of seed rows | Deactivate rows instead of deleting them; migration needs approval |
| 7.8 GB RAM, no emulator | Android verification is slow | Real phone over USB (TT-003 feasibility, option b) |

## 16. Proposed revision plan (Phase B, not started)

Each task needs the human's approval before it starts. Each one touching roles, auth, payments, entitlements, schema, contract or UI needs `tt-reviewer` (`HANDOFF_PROTOCOL.md` §3), and `tt-qa-runner` runs the tests. Change types: **Doc**, **Code**, **Migration**, **Config**, **AI asset**.

### TT-005: Product rules, ADRs and design docs (Stage 1)
- **Owner:** main session.
- **Change type:** Doc. Agent-definition edits need explicit approval.
- **Files:**
  - new ADRs:
    - `docs/adr/0007-child-learning-profile.md` (supersedes the child clause of 0002);
    - `0008-object-detection-only.md` (gesture removed; simulated detection contract; real model path);
    - `0009-parent-camera-gate.md` (BiometricPrompt plus app PIN, on-device);
    - `0010-monthly-subscription-only.md` (annual deactivated; manual renewal unless Midtrans recurring is verified);
  - `CLAUDE.md` product rules;
  - `README.md`;
  - `docs/architecture/architecture.md` §9;
  - `docs/design/screens.md`, `docs/design/design-system.md` §5-6 (child-facing becomes parent-guided; gate and detection screens);
  - `docs/checklist.md`;
  - with approval, `.claude/agents/tt-android.md` and `tt-backend.md` simulation wording.
- **Dependencies:** human decisions D1–D10 below.
- **Risk:** low.
- **Acceptance criteria:**
  - every rule in section 10 is consistent with the concept;
  - ADRs approved;
  - `docs/design/tokens.md` unchanged unless approved.
- **Tests:** none; a doc consistency grep.

### TT-006: Backend: deprecate gesture, monthly-only plans (Stage 2–3)
- **Owner:** `tt-backend`.
- **Change type:** Code + Migration + Doc.
- **Files:**
  - `backend/migrations/0002_concept_revision.{up,down}.sql` (deactivate GESTURE labels and the Tahunan plan, drop the gesture setting row);
  - `backend/internal/simulation/simulation.go`;
  - `backend/internal/app/learning.go`, `catalog.go`;
  - `backend/internal/seed/seed.go`;
  - tests `notify_sim_test.go`, `commerce_test.go`;
  - `docs/api/api.md`;
  - `docs/database/*`.
- **Dependencies:** TT-005.
- **Risk:** medium (reference data change).
- **Acceptance criteria:**
  - no gesture endpoint, field or setting;
  - the admin API rejects non-monthly plans;
  - the annual plan is inactive and not seeded;
  - `go vet` and `go test ./...` pass.
- **Tests:** rewritten simulation test; plan validation tests.

### TT-007: Backend: child profiles and per-child progress (Stage 3)
- **Owner:** `tt-backend`.
- **Change type:** Code + Migration + Doc.
- **Files:**
  - `0003_child_profiles` migration;
  - new `backend/internal/app/children.go`;
  - `learning.go`, `backend/internal/learning/store.go` (`child_id`);
  - `server.go` routes;
  - `docs/api/api.md`, `docs/database/*`.
- **Dependencies:** TT-005 (ADR 0007), TT-006.
- **Risk:** medium-high (minors' data, ownership).
- **Acceptance criteria:**
  - Parent-only CRUD;
  - cross-parent access returns 404;
  - age 3–6 validated;
  - sessions accept an optional `child_id` owned by the caller;
  - progress and report endpoint per child;
  - cascade on parent deletion.
- **Tests:** ownership with real IDs, validation, report aggregation.

### TT-008: Backend: age groups and material and teaching fields (Stage 3)
- **Owner:** `tt-backend`.
- **Change type:** Code + Migration + Doc.
- **Files:**
  - `0004_age_groups_material_fields` migration (`age_groups`; `materials.age_group_id`, `learning_objectives`, `parent_instructions`, `activities`; teaching instructions and activities on `learning_contents`; `category` on object labels);
  - `materials.go`, `catalog.go`;
  - seed (3–4, 4–5, 5–6 groups; instructions for the existing object contents);
  - docs.
- **Dependencies:** TT-006.
- **Risk:** medium.
- **Acceptance criteria:**
  - admin age-group CRUD;
  - fields optional on save, required on submit;
  - public catalog filter by age group;
  - cache keys invalidated.
- **Tests:** moderation with new fields, filters, cache invalidation.

### TT-009: Backend: object detection contract, simulated (Stage 3)
- **Owner:** `tt-backend`.
- **Change type:** Code + Doc.
- **Files:** `simulation.go`, `learning.go`, `docs/api/api.md`.
- **Dependencies:** TT-006, TT-008.
- **Risk:** low.
- **Acceptance criteria:**
  - `POST /simulation/object` returns `mode:"SIMULATED"`, disclaimer and `detections[]{label, category, confidence, bbox}` (deterministic), plus linked content, teaching instructions and activities;
  - the contract defines the future `mode` value for a real model.
- **Tests:** contract test, label validation.

### TT-010: Web: Teacher and Admin alignment (Stage 4)
- **Owner:** `tt-web`.
- **Change type:** Code.
- **Files:**
  - `lib/api/types.ts`, `lib/api/teacher.ts`, `lib/api/admin.ts`, `lib/validation/*`;
  - `components/teacher/material-form.tsx`, `app/teacher/materials/*`;
  - `app/admin/settings/page.tsx`, `app/admin/subscriptions/page.tsx`, `app/admin/materials/[id]/page.tsx`;
  - new `app/admin/age-groups/*`;
  - `components/shell/nav.ts`;
  - copy in `app/admin/categories/page.tsx`, `app/admin/content/page.tsx`;
  - tests.
- **Dependencies:** TT-006, TT-008, TT-009.
- **Risk:** low-medium.
- **Acceptance criteria:**
  - no gesture UI;
  - plan form is monthly-only;
  - material form has the new fields;
  - age-group admin page;
  - parent-operated wording;
  - lint, typecheck and tests pass.
- **Tests:** schema tests, `material-actions` tests, plan form test.

### TT-011: Android: remove gesture, parent-guided learning, child profiles, monthly plans (Stage 5)
- **Owner:** `tt-android`.
- **Change type:** Code + fixtures.
- **Files:**
  - `ui/AppNavHost.kt`, `domain/navigation/DeepLinks.kt`, `ui/learning/*`;
  - new `ui/children/*`, `domain/model/Models.kt`, `data/api/Apis.kt`, `data/repository/*`, `data/prefs/PreferencesRepository.kt`;
  - `ui/commerce/CommerceScreens.kt`;
  - `ui/account/AccountScreens.kt` (help copy);
  - fixtures in `android/app/src/test/resources/contract/`;
  - tests;
  - `android/README.md`.
- **Dependencies:** TT-006, TT-007, TT-008.
- **Risk:** medium.
- **Acceptance criteria:**
  - no gesture route or tile;
  - learning screens address the parent ("Tunjukkan ke anak…", parent marks progress) and show teaching instructions;
  - child profile CRUD and selector;
  - sessions sent with `child_id`;
  - plans shown as monthly;
  - `testDebugUnitTest` and `assembleDebug` pass.
- **Tests:** ViewModel tests, updated `ApiContractTest`.

### TT-012: Android: parent camera gate (Stage 6)
- **Owner:** `tt-android`.
- **Change type:** Code + dependency (`androidx.biometric`, a download needing approval).
- **Files:**
  - `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts`;
  - `MainActivity.kt` (`FragmentActivity`);
  - new `domain/security/*` and `ui/security/*` (gate, PIN setup, PIN verifier: salted PBKDF2, attempt limit, separate Keystore key);
  - `ui/simulation/SimulationScreens.kt` (gate, then permission, then bind; back camera; dispose race fix).
- **Dependencies:** TT-005 (ADR 0009).
- **Risk:** medium (security).
- **Acceptance criteria:**
  - the camera is never bound before a successful gate;
  - failure or cancel keeps it closed;
  - PIN fallback when biometrics are unavailable or not enrolled;
  - no biometric data stored;
  - the gate is separate from account tokens;
  - the camera is released on exit.
- **Tests:** unit tests for the PIN verifier and gate state; first Compose UI tests in `src/androidTest` (run on a device later).

### TT-013: Android: simulated detection UI (Stage 7)
- **Owner:** `tt-android`.
- **Change type:** Code + fixtures.
- **Files:**
  - `domain/simulation/Recognizers.kt` (frame-ready `ObjectDetector` interface; simulated implementation; accept the future real mode);
  - `ui/simulation/*` (bbox overlay, name, confidence, category, teaching instructions, activities);
  - fixture `sim_object.json`;
  - tests.
- **Dependencies:** TT-009, TT-012.
- **Risk:** low.
- **Acceptance criteria:**
  - the detection screen shows all fields with the badge and disclaimer;
  - no gesture code paths remain.
- **Tests:** detector and ViewModel tests, contract test.

### TT-014: Real on-device object detection (Stage 7b, separate approval)
- **Owners:** main session (ADR), `tt-android` (integration), `tt-backend` (contract `mode`).
- **Change type:** AI asset + Code + Config + dependency.
- **Files:**
  - `android/app/src/main/assets/<model>.tflite`;
  - `libs.versions.toml`;
  - `domain/simulation/*` (real `ObjectDetector`);
  - `SimulationScreens.kt` (`ImageAnalysis`);
  - `docs/adr/0011-…`;
  - `docs/qa/` evaluation report.
- **Dependencies:** TT-013. Human approval of the model, licence and downloads.
- **Risk:** high (accuracy, licence, performance on low-end phones).
- **Acceptance criteria:**
  - dataset source, class labels, training or fine-tuning method, metrics (mAP and per-class precision and recall on a held-out set) and export are documented;
  - on-device inference measured on a real phone;
  - the UI labels the result as real only for model output.
- **Tests:** model evaluation, instrumented test on a device.

### TT-015: E2E and QA (Stage 9)
- **Owners:** main session (`e2e/smoke.ps1`), `tt-qa-runner`, `tt-reviewer`.
- **Change type:** Code (E2E script) + QA reports.
- **Dependencies:** all of the above.
- **Acceptance criteria:**
  - smoke covers the object detection (simulated) flow, monthly plan, child profile and the 503 honesty paths;
  - QA report and review exist;
  - TT-003-style preview against the new concept.

### Stage 8, one-time purchase and monthly subscription
This is mostly done already. It is covered by TT-006 (monthly-only data and API), TT-010 (admin form) and TT-011 (Android copy). A Midtrans recurring integration is **not** planned until the human verifies account support (decision D6).

### Recommended order
TT-005 → TT-006 → TT-008 → TT-007 → TT-009 → then in parallel, with disjoint files: TT-010 (web) and TT-011 (Android) → TT-012 → TT-013 → TT-015. TT-014 starts only after separate approval.

The backend tasks run one after another because they share `learning.go`, `catalog.go`, `seed.go` and `api.md`.

### Decisions needed from the human

| # | Decision | Recommendation |
|---|---|---|
| D1 | Child profile fields | Nickname, birth year or age band (3–6), learning needs (tags), optional notes; no photo, no full name required |
| D2 | Keep consultations? | Keep. It works, is tested and fits "Teacher… consultation services" |
| D3 | Keep admin learning content (numbers, letters, vocabulary, objects)? | Keep, reframed as parent-guided content with teaching instructions |
| D4 | Real model approach | Start with a pre-trained, permissively licensed detector (for example a COCO-trained EfficientDet-Lite or SSD for MediaPipe Tasks or TFLite), whose classes cover several current labels (apple, car, cat, elephant, book, "sports ball"); custom training later if needed. Not verified; decided in TT-014 |
| D5 | Gate design | App PIN set by the parent on the device plus BiometricPrompt; account login (password) as recovery for a forgotten PIN |
| D6 | Monthly renewal | Manual monthly re-purchase with reminders (exists). Verify Midtrans recurring before any auto-renew work |
| D7 | Annual plan | Deactivate via migration, remove from the seed, monthly-only validation |
| D8 | Material "suspend" | Use the existing admin unpublish (reason, audit), labelled "Tangguhkan" in the UI; no new status |
| D9 | Teacher revenue from subscription access | Out of scope for this revision; record it as an open business question |
| D10 | TT-003 | Keep it held; after TT-005 decide between cancelling it or resuming it as the post-revision preview |
| D11 | Agent definitions | Allow the main session to update the simulation-only wording in `.claude/agents/tt-android.md` and `tt-backend.md` within TT-005 |

## 17. Verification of this audit

**Verified facts:** re-checked by the main session in code on 2026-11-16.

| Claim | Location |
|---|---|
| Role CHECK constraint | `0001_init.up.sql:13` |
| "no child/kid/profile table by design" | `0001_init.up.sql:2` |
| Plan `duration_days` range 1–730 | `0001_init.up.sql:164` |
| Commission sources limited to MATERIAL and CONSULTATION | `0001_init.up.sql:350` |
| `simulation_labels.kind` allows GESTURE and OBJECT | `0001_init.up.sql:103-111` |
| Bulanan and Tahunan plan seed | `seed.go:133-136` |
| `Result` struct including `finger_count` | `simulation.go:27-32` |
| Label kind binding `oneof=GESTURE OBJECT` | `learning.go:189` |
| Front camera preferred | `SimulationScreens.kt:219` |
| `MainActivity : ComponentActivity` | `MainActivity.kt:13` |
| No biometric dependency | 0 matches in `android/gradle/libs.versions.toml` and `android/app/build.gradle.kts` |
| Contract test expects plan durations 30 and 365 | `ApiContractTest.kt:215` |
| Gesture check in the smoke test | `e2e/smoke.ps1:90-91` |
| "Durasi (hari)" plan input | `web/src/app/admin/subscriptions/page.tsx:150` |
| Gesture and object toggle copy | `web/src/app/admin/settings/page.tsx:173-185` |
| Only migration 0001 exists | `backend/migrations/` |

Doc statements came from the main session reading `architecture.md`, `checklist.md`, ADRs 0002, 0003 and 0006, `data-placement.md`, `erd.md`, `api.md`, `screens.md` and `design-system.md`.

**From module agents, not re-checked line by line:** the remaining file:line references in sections 5–9 (read by `tt-backend`, `tt-android`, `tt-web`; each reported "Changed: none").

**Assumptions:**
- BiometricPrompt API-level behaviour and its `FragmentActivity` requirement.
- The Midtrans recurring capabilities.
- The pre-trained model class coverage.
- The CameraX dispose race.

**Not verified:**
- Nothing was run (no build, test, device or service).
- Whether the local database has extra plans or GESTURE rows beyond the seed.
- Whether consultations stay is a product decision (D2).
