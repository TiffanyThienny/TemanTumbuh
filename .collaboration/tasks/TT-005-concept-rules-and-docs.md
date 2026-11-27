# TT-005: Product rules, ADRs and docs for the revised concept

- **Status:** IN_REVIEW
- **Assigned:** main session / `tt-backend` (docs only: `docs/api/`, `docs/database/`)
- **Created:** 2026-11-16

## Objective
Record the human-approved concept decisions D1–D12 in the project's rules, ADRs and docs. Docs describe the **target state** and mark old items deprecated. Code that still implements the old behaviour stays as it is, and the docs say so. Agent-definition changes are only proposed here and wait for a separate approval (D12).

## Approval source (human, 2026-11-16)
| ID | Decision |
|---|---|
| D1 | Keep exactly three roles: `PARENT`, `TEACHER`, `ADMIN` |
| D2 | A child learning profile lives under the Parent account. The child has no account, no login, no credentials |
| D3 | Keep consultations |
| D4 | Keep the learning materials (numbers, letters, vocabulary, objects). All learning is directed and guided by the parent |
| D5 | The only AI feature is Object Detection. Gesture Recognition is removed gradually (phase-out, not deleted in one step) |
| D6 | In the first stage Object Detection may be simulated, clearly and honestly labelled as simulation. A real model is decided in TT-014, after evaluating dataset, licence, training/fine-tuning and metrics |
| D7 | The camera is gated by an app PIN plus Android `BiometricPrompt`, with a secure recovery mechanism. *(Original wording, kept as history. Corrected by R2: they are alternative methods, biometrics first and the PIN as fallback, not two steps.)* |
| D8 | Subscriptions are monthly only. Renewal is manual repurchase for now (no auto-renew) |
| D9 | The annual plan is disabled, not deleted. Its transaction history is kept |
| D10 | "Suspend material" uses the existing admin unpublish mechanism (no new mechanism) |
| D11 | TT-003 stays on hold until a preview decision is made after the revision |
| D12 | Agent definitions may be updated to the new concept, but only after the exact changes are approved and recorded in this task |

### Follow-up decisions (human, 2026-11-16)
O1–O8 and O10–O15 are approved. **O9 is not approved.** A1–A6 are not approved yet.

| ID | Decision |
|---|---|
| O1 | PIN recovery means logging in again with the account password |
| O2 | The PIN is 4–6 digits. At most 5 attempts, then a temporary lockout. One successful unlock is valid for one camera session |
| O3 | Gesture Recognition is phased out gradually |
| O4 | Active annual subscribers keep access until their current period ends (consistent with D9) |
| O5 | The current material-access behaviour on unpublish is kept. Docs state the difference between single-purchase buyers and subscribers correctly |
| O6 | TT-003 is cancelled. The new preview happens in TT-015 |
| O7 | Child profile fields: nickname, age or birth year (range 3–6 years), learning needs. No photo. **Partially superseded by Q1** (its 3–6 profile range is replaced by Q1's 0–7 creation range) and **refined by R4** ("age or birth year" became birth year only). Still in force: nickname, learning needs, no photo |
| O8 | A learning session may optionally be linked to a child profile. The link must validate that the child belongs to the authenticated Parent |
| O10 | The detection contract (API and data shape) is defined in TT-009 |
| O11 | In the simulation, the parent picks the label and the app shows a simulated bounding box. No analysis of real camera frames before TT-014 |
| O12 | Teacher revenue share from subscriptions is out of scope |
| O13 | The doc-conflict check results are accepted. The "implementation pending" notes stay |
| O14 | Child profiles are stored in PostgreSQL |
| O15 | The gesture phase-out starts in TT-006 |

### Round-3 decisions (human, 2026-11-16)
R1 and R3–R6 are approved. R2 is the approved authentication rule. The agent diffs A1–A6 that implement it stay pending until the human approves their final text.

| ID | Refines | Decision |
|---|---|---|
| R1 | O9 (resolved through R1) | Option A. Admin manages an `age_groups` table. Materials ↔ age groups is many-to-many through `material_age_groups`. Initial groups are 3–4, 4–5 and 5–6 years. Child profiles store no age-group link; the group is computed from the child's age. Approved fields: `learning_objectives`, `parent_instructions`, `material_activities`, `learning_focus`. Approved sub-proposal: `teaching_instructions` and `activity_suggestion` on `learning_contents`, implemented in the relevant later task |
| R2 | D7, O2 | PIN and BiometricPrompt are alternatives, not two steps. BiometricPrompt is the primary method when supported and enrolled. A 4–6 digit PIN is the fallback when biometrics are unavailable or cannot be used. The app never stores biometric data and only uses the system BiometricPrompt result. The gate is separate from account authentication: it does not replace login and login does not replace it |
| R3 | O2, O1 | After 5 wrong PIN attempts: a 30-second lockout. Each following lockout is longer, up to 15 minutes. Recovery: log in again with the account password |
| R4 | O7 | Store the birth year only; never a full birth date or other unneeded personal data. Age = current year − birth year, treated as an estimate |
| R5 | D2, ADR 0007 | Parent suspended: child profiles are kept but cannot be accessed. Parent deleted: child profiles are deleted too. Deleting profiles must not delete transactions or other records that must be kept |
| R6 | O7 | A child older than 6: keep the profile, show a notice that the age is outside TemanTumbuh's main range, and do not block access or delete the profile. **Partially superseded by Q1:** the notice threshold "older than 6" is replaced by "estimated age 8 or older". Still in force: keep the profile, show a notice, and do not block or delete it because of age |

### Final decisions Q1–Q6 (human, 2026-11-16)
| ID | Refines / supersedes | Decision |
|---|---|---|
| Q1 | O7, R6 (partially superseded), R4 | Profile creation range and older profiles: <ul><li>A Parent may create a child profile when the estimated age is 0–7 inclusive. A new profile is refused at estimated age 8 or older.</li><li>Birth year only, never a full date of birth. Estimated age = current calendar year − birth year, and it is an estimate, not an exact age.</li><li>An existing profile that reaches 8 or older is kept with an appropriate notice. It is not automatically blocked, suspended or deleted because of age.</li><li>The initial age groups stay 3–4, 4–5 and 5–6. Profiles for ages 0–2 and 7 are allowed, and no extra groups are invented. If no configured group matches, there may be no age-group-specific materials until an Admin configures a suitable group. No materials for ages 0–2 or 7 are claimed to exist.</li></ul> |
| Q2 | R1 | Show all configured age groups that match the child's estimated age (from the birth year), never only one. The initial groups 3–4, 4–5 and 5–6 are kept. Example: age 4 matches 3–4 and 4–5, and both are shown |
| Q3 | R5, O8 | Option C. Learning-session records and learning events that can still identify or be linked to a deleted child profile or Parent are deleted or irreversibly anonymised. Identifiable session history is never kept as orphaned records. Only genuinely anonymous aggregate learning statistics may be retained. If none exist, the docs only say they may be retained; no aggregation pipeline is designed. The operation respects the PostgreSQL/MongoDB data placement and references. It does not authorise deleting financial transaction records, and no other retention policy is added |
| Q4 | R2, O2 | BiometricPrompt is the primary gate when biometrics are supported and enrolled. If biometrics are unavailable or unusable, or an attempt fails or is cancelled, the Parent may switch to the PIN immediately. A biometric failure or cancellation is not a wrong PIN attempt; only incorrect PIN submissions count. The two methods are not sequential mandatory steps. No biometric data is stored, and the gate stays separate from account authentication. Camera initialisation is prohibited until the gate succeeds; camera permission and initialisation follow the successful gate |
| Q5 | R3, O2 | Lockout after 5 consecutive incorrect PIN attempts: 30 s, then 1 min, then 5 min, then 15 min for all later lockouts (never more than 15 min). After a lockout expires, the next lockout needs 5 more consecutive incorrect PIN attempts. The wrong-attempt counter and the lockout stage reset only after a successful camera-gate authentication or a successful account re-login. Lockout expiry does not reset them. Biometric failures and cancellations do not count. Recovery through account password login followed by a new PIN is kept, and so are one unlock per camera session and no biometric data |
| Q6 | R5 | Option B, anonymise the Parent account. On a Parent's deletion request:<ul><li>the Parent can no longer log in, and the child profiles are deleted;</li><li>the Parent's personal information is removed or irreversibly anonymised, as far as the necessary transaction records allow;</li><li>transaction records needed for financial history, auditability and database integrity are kept and are not hard-deleted because the account is deleted;</li><li>a user row that must remain for foreign keys is anonymised and unusable for authentication.</li></ul>Q6 is kept distinct from Q3 (learning data versus financial records) |

### G1 and agent-diff corrections (human, 2026-11-16)
| ID | Refines | Decision |
|---|---|---|
| G1 | R1, Q1, Q2 (resolves the round-4 open question) | An Admin may create age groups with `min_age` and `max_age` as whole years, each within 0–7 inclusive, with `min_age ≤ max_age`. Overlapping groups are allowed (consistent with Q2). The initial seed stays only 3–4, 4–5 and 5–6; no groups are created automatically for ages 0–2 or 7. If no age group matches a child's estimated age, the app may show that age-specific materials are not available yet for that age |

The A2, A4 and A6 corrections are also approved (A4: two separate deletion scenarios; A2 and A6: the explicit list of six actions forbidden before the TT-014 approval). This does not approve applying A1–A6.

TT-014 clarification (2026-11-16): TT-014 is a future task, not an automatic authorization. Real on-device Object Detection must not begin until the human explicitly approves its implementation scope. That scope covers model selection or creation, dataset selection, collection or download, training or fine-tuning, MediaPipe/ML Kit/TFLite or other dependencies, model downloads and integration, and real camera-frame inference.

Anything not listed above is not approved. This includes the TT-004 audit recommendations on child-profile fields, age groups, new material fields, per-child progress, the exact detection contract, PIN recovery, the phase-out order and teacher subscription revenue. Those are listed under "Decisions still needed".

## Scope
- **In:**
  - `CLAUDE.md` product and engineering rules;
  - `README.md`;
  - `.collaboration/HANDOFF_PROTOCOL.md` §10 (rule pointer wording);
  - new ADRs 0007–0010, plus status notes on superseded ADRs;
  - `docs/architecture/architecture.md`, `docs/checklist.md`, `docs/design/design-system.md`, `docs/design/screens.md`;
  - `docs/api/api.md` and `docs/database/*` (through `tt-backend`, docs only);
  - proposed (not applied) diffs for `.claude/agents/*.md`.
- **Out:**
  - application code, database, migrations, seeds, dependencies, models;
  - `docs/design/tokens.md` (protected; unchanged, its simulation tokens stay valid);
  - `android/README.md` (inside `android/`; left for TT-011);
  - `e2e/smoke.ps1` (script; left for TT-015);
  - history files (`docs/qa/*`, `docs/reviews/*`, earlier task files, the TT-004 audit report);
  - `.kiro/`;
  - TT-003 (on hold), TT-006 and later tasks.

## Files allowed to modify
- **Main session:**
  - this task file, the TT-005 board row, the TT-004 task file (closure only);
  - `CLAUDE.md`, `README.md`, `.collaboration/HANDOFF_PROTOCOL.md`;
  - `docs/adr/0002-roles-as-column.md` (status note only);
  - new `docs/adr/0007-child-learning-profile.md`, `docs/adr/0008-object-detection-only-ai.md`, `docs/adr/0009-parent-camera-gate.md`, `docs/adr/0010-monthly-subscription-only.md`, and (round 3, R1) new `docs/adr/0011-age-groups-and-material-guidance.md`;
  - round 4 (Q1–Q6): ADRs 0007, 0008, 0009, 0011, `CLAUDE.md`, `docs/architecture/architecture.md`, `docs/checklist.md`, `docs/design/design-system.md`, plus, under the `tt-backend` claim below, `docs/api/api.md`, `docs/database/data-placement.md`, `docs/database/erd.md`;
  - `docs/architecture/architecture.md`, `docs/checklist.md`, `docs/design/design-system.md`, `docs/design/screens.md`.
- **`tt-backend`:** `docs/api/api.md`, `docs/database/erd.md`, `docs/database/data-placement.md`, `docs/database/cache.md`. In the O1–O15 follow-up, the main session made two small edits in `docs/api/api.md` and one in `docs/database/data-placement.md` itself. In round 3 it edited `docs/api/api.md` (R2 gate wording), `docs/database/data-placement.md` (R1, R4–R6) and `docs/database/erd.md` (R1, R4, R5) itself. All of these were under this claim (`AGENT_MATRIX.md`: the main session may edit a subagent's path under a task claim).
- **Main session, follow-up (O6):** `.collaboration/tasks/TT-003-application-preview-manual-testing.md` (status and change log only) and the TT-003 board row.

## Files NOT allowed to modify
`backend/`, `web/`, `android/`, `e2e/`, `.claude/` (proposals only), `.kiro/`, `docs/design/tokens.md`, `docs/qa/`, `docs/reviews/`, other ADRs (0001, 0003–0006), TT-002 and TT-003 files and rows.

## Dependencies
TT-004 DONE. Human approval D1–D12.

## Expected output
Updated rules, ADRs and docs; proposed agent diffs; a list of decisions still needed; verification results.

## Acceptance criteria
- [x] D1–D10 are reflected in `CLAUDE.md` and in ADRs, each with a written reason. D11 is recorded here and on the board; D12 is covered by the proposals below.
- [x] Superseded ADR parts are marked with a link, and nothing is erased. ADR 0002 has a status note; ADR 0003 is not superseded (ADR 0010 says so).
- [x] Docs describe the target state and mark gesture and annual-plan items as deprecated. Where code still differs, they say "target state; implementation pending".
- [x] No doc claims something is implemented that is not.
- [x] Every path and link in the edited files exists.
- [x] No application code, DB, dependency or model file changed (snapshot comparison).
- [x] Agent-definition diffs are recorded here and not applied.
- [x] Open decisions are listed, each with a recommendation.
- [x] Follow-up decisions O1–O8 and O10–O15 are recorded, and the affected ADRs and docs are refined. TT-003 is cancelled (O6).
- [x] O9 was written as a proposal only. In round 3 the human decided it as R1, and it is now recorded in ADR 0011 and the database docs as a target state.
- [x] R1 and R3–R6 are recorded and reflected in ADRs 0007, 0009 and 0011, `CLAUDE.md` and the database docs, with "implementation pending" wording.
- [x] R2 is applied in every active camera-gate mention: `CLAUDE.md`, `README.md`, ADR 0009, `docs/architecture/architecture.md`, `docs/checklist.md`, `docs/api/api.md`.
- [x] Agent diffs A1–A6 revision 3 are written with complete before/after lines and conflict checks, and are not applied.
- [x] Q1–Q6 are recorded as approved decisions. ADRs 0007, 0008, 0009 and 0011, `CLAUDE.md`, `docs/architecture/architecture.md`, `docs/checklist.md`, `docs/api/api.md`, `docs/database/data-placement.md` and `docs/database/erd.md` reflect them as target state, implementation pending.
- [x] O7 and R6 are marked partially superseded by Q1 here and in ADR 0007, and their history is kept.
- [x] O9 is recorded as resolved through R1. ADR 0011 and this file list the same Option A requirements.
- [x] The TT-014 explicit-approval gate is stated in ADR 0008, `CLAUDE.md`, `docs/architecture/architecture.md`, `docs/checklist.md`, `docs/api/api.md` and A2/A6.
- [x] Agent diffs A1–A6 revision 4 are written with complete before/after lines and conflict checks, and are not applied.
- [x] G1 is recorded as approved (2026-11-16) in this file, ADR 0011, `docs/database/erd.md` and `docs/database/data-placement.md`, as target state, implementation pending. No document treats it as open.
- [x] The approved A2, A4 and A6 corrections are written as revision 5, and are not applied.
- [ ] **Open:** the human approves the final A1–A6 diffs (revision 5), and they are applied.

## Test requirements
No tests. Verification by grep, link check and filesystem snapshot (path, size, mtime, SHA-256) of `backend/`, `web/`, `android/` and `e2e/`, excluding build output. Before-snapshot: 286 files, taken 2026-11-16 in the session scratchpad.

## Review required
No for docs alone. Implementation tasks will need `tt-reviewer`.

## Known risks
- Docs now describe a target that the code does not match yet. Every such place must be marked, so nobody reads the target as implemented.

## Proposed agent-definition diffs, revision 5 (NOT applied; awaiting the human's explicit final approval under D12)
Revision 5 (2026-11-16) applies only the human-approved corrections to A2, A4 and A6. A1, A3 and A5 are unchanged from revision 4. Re-checked against ADRs 0001–0011 and every D, O, R, Q and G decision. Each diff shows the complete line before and after, with no shortening. Only lines that contradict the approved decisions change. `tt-web.md` and `.collaboration/AGENT_MATRIX.md` need no change: ownership is unaffected, and `tt-web.md` has no conflicting rule.

**A1. `.claude/agents/tt-android.md`, line 3 (frontmatter `description`)**
```diff
-description: TemanTumbuh Android engineer for the Kotlin/Jetpack Compose Parent app. Use for any change under android/ (screens, ViewModels, repositories, API integration, CameraX, simulated recognition UI, TTS, Room/DataStore, FCM, Midtrans checkout flow) and for refreshing contract fixtures after a backend response-shape change. Give it the task file path, allowed files, acceptance criteria and test commands.
+description: TemanTumbuh Android engineer for the Kotlin/Jetpack Compose Parent app. Use for any change under android/ (screens, ViewModels, repositories, API integration, CameraX initialised only after the parent camera gate succeeds, simulated Object Detection UI, parent camera gate with BiometricPrompt as the primary method and an app PIN as the fallback, TTS, Room/DataStore, FCM, Midtrans checkout flow) and for refreshing contract fixtures after a backend response-shape change. Give it the task file path, allowed files, acceptance criteria and test commands.
```
- Changed since revision 3: adds "CameraX initialised only after the parent camera gate succeeds" (Q4), and words the gate as "BiometricPrompt as the primary method and an app PIN as the fallback".
- Conflict check: none with ADRs 0001–0011 or with any D, O, R or Q decision.

**A2. `.claude/agents/tt-android.md`, line 27 (one line replaced by two)**
```diff
-- Keep gesture and object recognition behind the existing interfaces in `domain/simulation/`; do not add MediaPipe, ML Kit, TensorFlow Lite or model files.
+- Object Detection is the only AI feature (ADR 0008). Keep it behind the interfaces in `domain/simulation/`, simulated and labelled `SIMULATED`: the parent picks the label and the UI may show a simulated bounding box. TT-014 is a future task, not an automatic authorization: until the human explicitly approves the TT-014 scope, none of the following is allowed: selecting or creating a model; collecting or downloading a dataset; training or fine-tuning; adding or downloading ML dependencies (MediaPipe, ML Kit, TensorFlow Lite or others); integrating a model; running real camera-frame inference. Gesture is deprecated: start no new gesture-recognition work; its gradual phase-out starts in TT-006, and you remove gesture code only in the task that specifies that stage.
+- The camera gate (ADR 0009) comes before any camera initialisation: never initialise the camera until the gate succeeds, then run the camera permission flow and initialise. `BiometricPrompt` is the primary method when the device supports it and a biometric is enrolled; an app PIN of 4–6 digits is the fallback, and the parent may switch to it immediately when biometrics are unavailable or unusable, or when a biometric attempt fails or is cancelled. The two methods are alternatives, never two mandatory steps. Only incorrect PIN submissions count toward the lockout; biometric failures and cancellations do not. After 5 consecutive incorrect PINs the PIN locks for 30 seconds, then 1 minute, then 5 minutes, then 15 minutes for every later lockout (never more than 15 minutes); after a lockout expires, the next lockout needs 5 more consecutive incorrect PINs; the wrong-attempt counter and the lockout stage reset only after a successful gate authentication or a successful account re-login, never when a lockout expires. Recovery is logging in again with the account password, then setting a new PIN. One successful gate is valid for one camera session. Never store biometric data (use only the system `BiometricPrompt` result), and keep the gate separate from account authentication: it does not replace login and login does not replace it.
```
- **Changed in revision 5:** the first line now lists the six actions forbidden before the explicit TT-014 approval, exactly as approved (select or create a model, collect or download a dataset, train or fine-tune, add or download ML dependencies, integrate a model, run real camera-frame inference), and says "not an automatic authorization". The second line is unchanged.
- Changed in revision 4:
  - the first line stated the TT-014 explicit-approval gate;
  - the second line added Q4 (camera only after the gate, immediate PIN switch on biometric failure or cancel, biometric failures not counted) and Q5 (exact lockout stages, 5 more attempts after expiry, reset only on gate success or account re-login).
- Conflict check: none with ADR 0008 (TT-014 gate, O10, O11, O15), ADR 0009 (O1, O2, R2, R3, Q4, Q5), or the `CLAUDE.md` rule "CameraX binds Preview only".

**A3. `.claude/agents/tt-backend.md`, line 30 (complete line)**
```diff
-- Feature areas you own: materials and moderation, marketplace, purchases and entitlements, transactions, subscriptions and expiration, consultations and booking-conflict prevention, learning sessions, Teacher earnings, Admin management, notifications, Redis cache.
+- Feature areas you own: materials and moderation, marketplace, purchases and entitlements, transactions, subscriptions and expiration, consultations and booking-conflict prevention, learning sessions, Teacher earnings, Admin management, notifications, Redis cache. Also, as target states not yet implemented: child learning profiles under the Parent, stored in PostgreSQL with the birth year only and never a full date of birth (ADR 0007, O14, R4), creatable only for an estimated age (current year − birth year) of 0–7 and refused at 8 or older, with existing profiles at 8 or older kept and flagged for a notice (Q1); no stored age-group link, and all configured age groups matching the estimated age returned (R1, Q2); an optional learning-session link validated against the owning Parent (O8); on deletion of a child profile or Parent account, identifiable learning-session records and events deleted or irreversibly anonymised, with only genuinely anonymous aggregate statistics allowed to remain (Q3); a suspended Parent's profiles kept but inaccessible (R5); Parent account deletion that deletes the child profiles, anonymises the Parent account so it can no longer log in, and preserves the required transaction records (Q6); admin-managed age groups and the material and learning-content guidance fields (ADR 0011, R1); the simulated Object Detection contract (ADR 0008, defined in TT-009); the gradual gesture phase-out starting in TT-006 (O15); and monthly-only subscription plans with the annual plan disabled, not deleted, and running annual subscriptions honoured until they expire (ADR 0010, O4).
```
- Changed since revision 3: adds "as target states not yet implemented", the 0–7 creation range and the notice at 8 or older (Q1), all matching groups (Q2), the deletion or anonymisation of identifiable learning data (Q3), and Parent anonymisation with transaction retention (Q6). It drops the old "deleted with the Parent" wording in favour of Q6.
- Conflict check: none with ADR 0002 (as partly superseded), 0003, 0007, 0008, 0010 or 0011.

**A4. `.claude/agents/tt-qa-runner.md`, line 22 (complete line)**
```diff
-Role permissions (Parent, Teacher, Admin denied other roles' routes and other users' resources, tested with real IDs), persistence consistency between API, PostgreSQL and MongoDB, error/empty/loading states, material moderation, purchase entitlements, subscription expiration, payment outcomes, booking conflicts and double-booking, AI simulation labels in API and UI, and no child accounts or profiles anywhere.
+Role permissions (Parent, Teacher, Admin denied other roles' routes and other users' resources, tested with real IDs), persistence consistency between API, PostgreSQL and MongoDB, error/empty/loading states, material moderation and the unpublish access rule (single-purchase buyers keep access, subscribers lose it), purchase entitlements, subscription expiration (monthly plans; the annual plan cannot be bought, and running annual subscriptions keep access until they expire), payment outcomes, booking conflicts and double-booking, honest AI simulation labels in API and UI (Object Detection only; gesture deprecated), no child accounts or logins anywhere, and once each is implemented: the parent camera gate (BiometricPrompt as the primary method and a 4–6 digit app PIN as the fallback, the camera never initialised before the gate succeeds, biometric failures not counted as PIN attempts, the 30 s → 1 min → 5 min → 15 min lockout after 5 consecutive wrong PINs, 5 more wrong PINs needed after each expiry, a reset only on gate success or account re-login, one gate per camera session); child profile creation at the age boundaries (estimated age 7 accepted, 8 refused), birth-year-only storage, an existing profile at 8 or older kept with a notice, all matching age groups returned, child profiles reachable only by the owning Parent and not while the Parent is suspended (tested with real IDs); and two separate deletion scenarios: (1) child profile deletion: identifiable learning sessions and events linked to that profile are deleted or irreversibly anonymised; (2) Parent account deletion: identifiable learning sessions and events linked to that Parent and to their children are deleted or irreversibly anonymised, the Parent account is anonymised and cannot log in, and the required transaction records remain; in both scenarios only genuinely anonymous aggregate statistics may remain and no identifiable orphaned sessions may remain.
```
- **Changed in revision 5:** the single "on Parent account deletion" check is split into the two approved scenarios: (1) child profile deletion, (2) Parent account deletion (sessions of the Parent and their children, account anonymised and unable to log in, transactions remain). The shared rule (anonymous aggregates only, no identifiable orphaned sessions) is stated for both.
- Changed in revision 4: added the annual-plan purchase block, camera initialisation only after the gate, the exact lockout progression and reset (Q4, Q5), the age boundaries 7 and 8 (Q1), all matching age groups (Q2), and the deletion checks (Q3, Q6).
- Conflict check: none with ADRs 0003 and 0007–0011, or with O4, O5, Q1–Q6.

**A5. `.claude/agents/tt-reviewer.md`, line 20 (complete line)**
```diff
-5. Privacy: minimal personal data, no secrets or personal data in logs, no child accounts or child profiles.
+5. Privacy: minimal personal data, no secrets or personal data in logs, no child accounts or child logins; child learning profiles (ADR 0007) are reachable only by the owning Parent and store only the approved fields (nickname, birth year, learning needs), never a full date of birth or a child photo; new profiles only for an estimated age of 0–7, and existing profiles at 8 or older kept with a notice; a suspended Parent's profiles are inaccessible; Parent account deletion deletes the child profiles and removes or irreversibly anonymises the Parent's personal information; identifiable learning-session data is deleted or irreversibly anonymised, and only genuinely anonymous aggregate statistics may remain; the required transaction records are preserved.
```
- Changed since revision 3: adds the 0–7 creation range and the notice at 8 or older (Q1), Parent anonymisation (Q6), learning-data deletion or anonymisation with anonymous aggregates only (Q3), and transaction preservation.
- Conflict check: none with ADR 0007 or with O7 (as superseded), O8, O14, R4, R5, R6 (as superseded), Q1, Q3 or Q6.

**A6. `.claude/agents/tt-reviewer.md`, line 22 (complete line)**
```diff
-7. AI honesty: simulated results are labelled `SIMULATED` and isolated behind the `simulation` interface; no real inference added.
+7. AI honesty: Object Detection is the only AI feature (ADR 0008); simulated results are labelled `SIMULATED` and isolated behind the `simulation` interface; the simulated bounding box comes from the parent-picked label; TT-014 is a future task, not an automatic authorization, and until the human explicitly approves its scope none of the following is allowed: selecting or creating a model, collecting or downloading a dataset, training or fine-tuning, adding or downloading ML dependencies (MediaPipe, ML Kit, TensorFlow Lite or others), integrating a model, running real camera-frame inference; no new gesture-recognition work outside the phase-out tasks starting in TT-006; the camera is never initialised before the parent gate succeeds (ADR 0009), where BiometricPrompt is the primary method when supported and enrolled and a 4–6 digit app PIN is the fallback when biometrics are unavailable or unusable or an attempt fails or is cancelled; biometric failures and cancellations do not count as wrong PIN attempts; the PIN locks after 5 consecutive wrong attempts for 30 s, then 1 min, then 5 min, then at most 15 min, needs 5 more wrong attempts after each expiry, and resets its counter and stage only after a successful gate or account re-login, never on lockout expiry; one successful gate per camera session; no biometric data stored; the gate kept separate from account authentication.
```
- **Changed in revision 5:** the TT-014 clause now lists the six forbidden actions exactly as approved and says "not an automatic authorization".
- Changed in revision 4: added the TT-014 explicit-approval gate, camera initialisation prohibited before the gate (Q4), the PIN fallback on failure or cancel and biometric failures not counted (Q4), and the exact Q5 progression and reset.
- Conflict check: none with ADRs 0008 and 0009 or with O2, O11, O15, R2, R3, Q4 or Q5.

## Consistency audit (round 4, after Q1–Q6)
| # | Check | Result |
|---|---|---|
| 1–4 | Q1: creation range 0–7, refusal at 8 or older, existing profiles at 8 or older kept with a notice, birth year only | Stated in ADR 0007, `CLAUDE.md`, `docs/api/api.md`, `docs/database/data-placement.md`, `docs/database/erd.md`, A3–A5. A grep for "above 6", "older than 6", "outside 3–6", "within 3–6" and "range of 3–6" in active docs finds only ADR 0007's supersession table, which quotes R6 as history |
| 5–6 | Q2: all matching groups; ages 0–2 and 7 allowed without initial groups | ADR 0007, ADR 0011, `docs/database/erd.md`, `docs/database/data-placement.md`, A3, A4. No doc claims materials for 0–2 or 7 exist |
| 7–8 | Q3: identifiable sessions deleted or irreversibly anonymised; anonymous aggregates only; no orphaned identifiable sessions | ADR 0007, `docs/database/data-placement.md`, `docs/api/api.md`, A3–A5. The docs say no aggregates exist and no pipeline is designed |
| 9–10 | Q4: biometrics primary, PIN fallback (also on failure or cancel), biometric failures not counted; no camera initialisation before the gate | ADR 0009, `CLAUDE.md`, `docs/architecture/architecture.md`, ADR 0008 (consequences), A1, A2, A4, A6 |
| 11–14 | Q5: 30 s → 1 min → 5 min → 15 min max; 5 more attempts after expiry; reset only on gate success or account re-login; expiry never resets | ADR 0009, `CLAUDE.md`, A2, A4, A6. A grep for the older vague wording ("each following lockout", "longer, up to", "temporary lockout") finds no active doc |
| 15–17 | Q6: Parent anonymised, not hard-deleted; profiles deleted; transactions kept | ADR 0007, `CLAUDE.md`, `docs/api/api.md`, `docs/database/data-placement.md`, `docs/database/erd.md`, A3–A5. Fact: no account-deletion endpoint exists today, and `orders.parent_id` has no cascade (`backend/migrations/0001_init.up.sql:200`) |
| 18 | Q3 and Q6 not conflated | Each doc keeps learning data (delete or anonymise) and financial records (keep) in separate statements |
| 19–20 | O9 and R1; ADR 0011 vs this file | O9 is marked "resolved through R1". A term-by-term check found all Option A terms in both ADR 0011 and this file: `age_groups`, `material_age_groups`, 3–4/4–5/5–6, `learning_objectives` 1–10, `parent_instructions`, `material_activities` 0–20, `learning_focus`, `teaching_instructions`, `activity_suggestion` |
| 21 | O7 and R6 marked partially superseded; no active doc states 3–6 as the creation limit or "above 6" as the notice threshold | Marked in the approval tables here and in ADR 0007's supersession table. Grep result as in rows 1–4. The product's learning focus of 3–6 (`CLAUDE.md`, `README.md`, ADR 0011 context) describes the content audience, not the profile limit |
| 22 | A1–A6 complete and unapplied | Revision 4 has full before/after lines. The 5 agent files and `AGENT_MATRIX.md` are byte-identical to the before-snapshot |
| 23 | TT-014 needs explicit approval | ADR 0008, `CLAUDE.md` (product and engineering rules), `docs/architecture/architecture.md`, `docs/checklist.md`, `docs/api/api.md`, `docs/design/design-system.md`, A2, A6 |
| 24 | No target described as implemented | A grep for "is/are/now/already implemented" finds only ADR 0011's "implemented in their relevant later task, not now" and `api.md`'s "None of the target states below is implemented" |
| 25–26 | No unrelated decision changed; D1–D12 and R1–R6 consistent, with supersession documented | Only O7, R6 (by Q1), D7 (by R2) and O9 (by R1) are marked superseded or resolved, each with its history kept |
| — | Genuine conflict found in round 4 | G1: the age-group bound range (proposal CHECK 3–6) versus Q1 profiles for 0–7 and Admin configuring suitable groups. **Resolved by the human's decision G1 (2026-11-16):** bounds 0–7 with `min_age ≤ max_age` |
| — | Pre-existing issue, not changed | `docs/api/api.md:18` uses the abbreviated path `android/app/src/test/.../ApiContractTest.kt` (written before TT-005). It is not a resolvable path, but it is not a TT-005 change |

## Consistency check (round 3, history)
| Pair checked | Finding | Resolution |
|---|---|---|
| R2 vs every camera-gate mention | `CLAUDE.md`, `README.md`, ADR 0009, `docs/architecture/architecture.md`, `docs/checklist.md` and `docs/api/api.md` described the gate as "app PIN plus/+ BiometricPrompt", which reads as two steps. ADR 0009 also allowed the PIN fallback when a biometric was "rejected", and R2 does not settle that | All corrected to R2. "Rejected" was removed and listed as open question Q4. `docs/design/screens.md` says only "parent gate" (no change needed). D7's original wording stays in the approval table as history, with R2 noted as its correction. The TT-004 audit report is history and is not edited |
| R4 (birth year only) vs O7 ("age or birth year") | R4 explicitly refines O7 | ADR 0007, `docs/database/data-placement.md`, `docs/database/erd.md` and A3–A5 now say "birth year only; age is an estimate" |
| R6 (older than 6 allowed) vs O7 (range 3–6) | R6 covers keeping a profile once the estimated age passes 6. It does not say whether creation may be outside 3–6 | Recorded as "main range 3–6; above 6 is kept with a notice". The creation rule is open question Q1 |
| R5 (delete child profiles) vs O8 (sessions linked to a child) | R5 does not say what happens to linked sessions in MongoDB | Open question Q3 |
| R5 (delete Parent) vs transaction retention | No way to delete a Parent account exists today, and `orders.parent_id` references `users` without cascade (`backend/migrations/0001_init.up.sql:200`), so a hard delete of a Parent with orders would be rejected by the database | Recorded as a fact in ADR 0007. How deletion keeps transactions is open question Q6 |
| R1 overlapping groups vs R4 age estimate | A 4-year-old matches 3–4 and 4–5, and the estimate can be off by a year | Open question Q2 (noted in ADR 0011) |
| ADR numbering | ADR 0011 is now age groups (R1). The TT-004 plan had pencilled "0011" for the real model (TT-014) | TT-014 will use the next free number. The TT-004 report is history and stays unchanged |
| ADRs 0007–0011 vs 0001–0006 | No contradiction. 0002 is partly superseded (child clause); 0003 is unchanged; 0006 login stays separate from the 0009 gate | — |

## Open questions (round 3, history: all decided as Q1–Q6 on 2026-11-16; the approved text is in the Q table above and differs from some recommendations below)
| # | Question | Recommendation and trade-off |
|---|---|---|
| Q1 | R6/O7: on creation, may a parent enter an age above 6 or below 3? | Accept birth years giving an estimated age of 2–7 (one year of tolerance on each side, because the birth-year estimate can be off by a year), and show the R6 notice outside 3–6. Trade-off: strict 3–6 is simpler but rejects real children because of the estimate error |
| Q2 | R1/R4: which age group(s) does the app show for a child? | Show all matching groups (both overlapping ones). Trade-off: this shows slightly more materials, but never hides a suitable one because of the estimate |
| Q3 | R5/O8: on Parent deletion, what happens to sessions linked to the child? | Delete the child's learning sessions and events together with the profile, since they are the deleted Parent's learning data and are not transactions. Trade-off: anonymising keeps aggregate statistics but stores data the parent asked to remove |
| Q4 | R2: after a failed or cancelled biometric attempt, can the parent switch to the PIN at once? Do biometric failures count toward the PIN lockout? | Yes, offer the PIN at once. No, biometric failures do not count toward the PIN lockout, because the system `BiometricPrompt` has its own lockout. Trade-off: this is more convenient, and the PIN still has its own R3 lockout |
| Q5 | R3: exact lockout steps and the counter reset | 30 s → 1 min → 5 min → 15 min (stays at 15 min). Reset the counter after a successful unlock or after an account re-login (O1). Trade-off: fewer steps are simpler; longer early steps would frustrate parents who mistype |
| Q6 | R5: how is a Parent "deleted" while transactions are kept? | Decide in the task that introduces account deletion: deactivate and anonymise the user row (name and email replaced) instead of a hard delete, and delete child profiles in the same transaction. Trade-off: anonymisation keeps foreign keys and financial history valid; a hard delete is impossible today with orders present |

## Proposal O9: age groups and new material fields (history: Option A approved as R1 on 2026-11-16)
This proposal was written before the decision. R1 approved Option A, the material fields and the learning-content sub-proposal, and they are now recorded in [ADR 0011](../../docs/adr/0011-age-groups-and-material-guidance.md). Options B and C were not chosen. The limits and types below are proposals that the implementation task (TT-008) confirms or adjusts.

### Why
- The concept says Teachers organise materials by age group and learning objectives, and give parents teaching instructions and practical activities.
- Admins manage age groups.
- Parents select materials based on the child's age (O7: 3–6 years).
- D4 needs parent guidance for numbers, letters, vocabulary and objects.

Today none of these fields exist. Materials have only title, description, a marketplace category, language, type, price and `subscription_eligible` (`backend/migrations/0001_init.up.sql:113-130`).

### Proposed age-group model

**Option A (recommended): an admin-managed `age_groups` table, many-to-many with materials.**

| Column | Type | Allowed values / constraint | Required |
|---|---|---|---|
| `id` | uuid PK | `gen_random_uuid()` | yes |
| `code` | text | UNIQUE, uppercase, e.g. `AGE_3_4` | yes |
| `name` | text | 2–60 chars, e.g. "3–4 tahun" | yes |
| `min_age` | smallint | CHECK `3 ≤ min_age ≤ 6` (whole years) | yes |
| `max_age` | smallint | CHECK `min_age ≤ max_age ≤ 6` | yes |
| `sort_order` | integer | default 0 | yes |
| `is_active` | boolean | default true; deactivate instead of delete when it is in use | yes |
| `created_at`, `updated_at` | timestamptz | default now() | yes |

- Link table `material_age_groups(material_id FK materials ON DELETE CASCADE, age_group_id FK age_groups ON DELETE RESTRICT, PRIMARY KEY(material_id, age_group_id))`.
  - A material can suit more than one group, for example 3–5 years.
- Proposed seed groups: "3–4 tahun" (3–4), "4–5 tahun" (4–5), "5–6 tahun" (5–6).
  - Neighbouring groups overlap at the boundary year. That is acceptable because a material lists every group it suits. An alternative is non-overlapping single years: "3 tahun", "4 tahun", "5 tahun", "6 tahun".
- **Child profile ↔ age group: no stored relation.** The child's current age comes from its age or birth year (O7). The matching groups are computed when needed (`min_age ≤ child_age ≤ max_age`). This avoids stale data as the child grows.

**Option B: `min_age` and `max_age` columns on `materials`, with no table.**
- Simpler: one migration, no admin CRUD, direct filtering by the child's age.
- Trade-off: the concept says the Admin "manages age groups". Option B leaves nothing for the admin to manage, and every teacher picks their own ranges, so the labels are not consistent.

**Option C: one fixed enum column (`age_group` CHECK IN (...)).**
- Simplest.
- Trade-off: only one group per material, and changing the groups needs a migration. Not recommended.

### Proposed material fields

| Field | Type | Allowed values / constraint | Required | Why |
|---|---|---|---|---|
| age groups | via `material_age_groups` | at least 1 active group | optional on save, **required on submit** | concept: organise by age; parents filter by the child's age |
| `learning_objectives` | text[] | 1–10 items, each 3–200 chars | optional on save, required on submit | concept: organise by learning objectives |
| `parent_instructions` | text | 20–5000 chars | optional on save, required on submit | concept and D4: parents teach directly, so they need "how to teach this" |
| activities | table `material_activities` | see below | optional (0–20 per material) | concept: practical parent–child activities |
| `learning_focus` | text[] of LEARNING category codes | values from `categories.code` where `type='LEARNING'` (`NUMBER`, `LETTER`, `VOCABULARY`, `OBJECT`) | optional | D4: link marketplace materials to the four learning areas, for filtering and suggestions |

`material_activities` table:

| Column | Type | Allowed values / constraint |
|---|---|---|
| `id` | uuid PK | |
| `material_id` | FK materials | ON DELETE CASCADE |
| `title` | text | 3–150 chars |
| `instructions` | text | 10–2000 chars |
| `duration_minutes` | smallint | optional, 1–120 |
| `household_items` | text[] | optional, 0–10 items, each ≤ 60 chars (e.g. "gelas plastik") |
| `sort_order` | integer | |

Alternative to the activity table: a `jsonb` array column on `materials`. That means fewer tables, but no database-level validation and harder editing of single activities. The table is recommended.

Existing materials: no backfill is needed. APPROVED materials stay published. The new fields become mandatory the next time a material is submitted for review. The teacher form already blocks submit, not save (`backend/internal/app/materials.go:716-728`).

### Related sub-proposal for D4 (admin learning content; approved as part of R1)
Add optional `teaching_instructions` (text ≤ 2000) and `activity_suggestion` (text ≤ 1000) to `learning_contents`. These give the numbers, letters, vocabulary and object contents parent guidance too. The object contents are what Object Detection links to (ADR 0008), so this also feeds the detection result screen. The exact link to detection stays with TT-009.

### Impact (now approved through R1; implementation pending)

| Layer | Impact |
|---|---|
| Backend (`tt-backend`) | One new migration (age_groups, material_age_groups, material_activities, new material columns; optional learning_contents columns), a seed for the three groups, admin CRUD `/admin/age-groups`, public list of active groups (cached, key `tt:v1:age-groups:active`, invalidated on write), material create/update/submit validation, a catalog filter by age group and by child age, `api.md` and `docs/database/*` updates, and tests (validation, submit rules, filters, cache invalidation). Fits after TT-006 as TT-008 |
| Web (`tt-web`) | Teacher material form sections (age groups, objectives list, parent instructions, activities editor), admin material detail shows them, admin age-group page plus nav item, list filters by age group, types and zod schemas, tests (`validation.test.ts` fixture update) |
| Android (`tt-android`) | Material models and contract fixtures, marketplace filter by the selected child's age (from the child profile, O7), material detail shows objectives, instructions and activities. The child profile itself stores no age group (computed) |

### Fit with the approved decisions
- O7, as written at proposal time: groups restricted to 3–6 by CHECK constraints. Superseded by G1 (2026-11-16): group bounds are whole years within 0–7, with `min_age ≤ max_age`.
- D4: `learning_focus` and the learning-content sub-proposal tie materials and content to numbers, letters, vocabulary and objects, with parent instructions.
- O14: all of this lives in PostgreSQL.
- No conflict with ADRs 0001–0010.

## Decisions still needed
R1–R6, Q1–Q6 and G1 are decided (see the tables above). The only remaining item is the final approval of A1–A6 revision 5 and their application.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-11-16 | main session | Edited `CLAUDE.md` (project line, product rules, two engineering rules), `README.md`, `.collaboration/HANDOFF_PROTOCOL.md` §10, `docs/adr/0002` (status note), the new ADRs 0007–0010, `docs/architecture/architecture.md` (revision note, §3 line, §4 row, §9), `docs/checklist.md` (rows 3, 4, 5, 9 and new rows 21–24), `docs/design/design-system.md` (§5, §6), `docs/design/screens.md` (revision note, nav line, hub tiles, gesture and object sections, subscription, admin plans and settings) | Self-checked by the verification below |
| 2026-11-16 | `tt-backend` (docs only) | Annotated `docs/api/api.md`, `docs/database/erd.md`, `docs/database/data-placement.md`, `docs/database/cache.md` with target-state and deprecation notes. It deleted nothing and documented no invented fields. It also added `mode` to the `/admin/simulation/stats` response docs to match the code (`learning.go:302`) | Every remaining gesture or annual mention in these 4 files sits next to a deprecation or target note (grep); all 11 ADR links resolve. Its open issues became O14 and O15 |
| 2026-11-16 | main session | Verification | All relative links in the 17 edited files resolve. All backticked repo paths in `CLAUDE.md`, ADRs 0007–0010 and this file exist. App snapshot: 286 files before and after, identical on path, size, mtime and SHA-256. A grep for gesture/annual text without a deprecation marker found only lines inside sections explicitly marked as current implementation. ADRs 0007–0010 checked against 0001–0006: no contradiction (0002 partly superseded; 0003 unchanged) |
| 2026-11-16 | main session | O1–O15 follow-up. Refined `docs/adr/0007` (O7, O8, O14), `0008` (O3, O10, O11, O15), `0009` (O1, O2), `0010` (O4). Updated `CLAUDE.md` (PIN rules; O5 unpublish access rule). Updated `docs/api/api.md`: the session-link note (O8), and the download row now states that subscription access needs `APPROVED` (O5; a doc inaccuracy fixed against `backend/internal/app/materials.go:256-305`). Updated `docs/database/data-placement.md` (O7, O8, O14). Cancelled TT-003 (O6). Wrote the O9 proposal, A1–A6 revision 2 and R1–R6 | All relative links resolve. All backticked repo paths in `CLAUDE.md` and ADRs 0007–0010 exist (`materialDownload` is at `materials.go:256`). No "open decision" wording is left for items O1–O15 decided. App snapshot: 286 files before and after, identical on path, size, mtime and SHA-256. `.claude/agents/` unchanged |
| 2026-11-16 | main session | Round 3 (R1–R6). Rewrote `docs/adr/0009` for R2 and R3 (alternatives, biometrics primary, PIN fallback, lockout, separate from login). Refined `docs/adr/0007` (R1, R4, R5, R6; fact: no Parent deletion exists and `orders.parent_id` has no cascade). New `docs/adr/0011` (R1). R2 wording in `CLAUDE.md`, `README.md`, `docs/architecture/architecture.md`, `docs/checklist.md`, `docs/api/api.md`. R1, R4–R6 in `docs/database/data-placement.md` and `docs/database/erd.md`. A1–A6 revision 3, consistency check and Q1–Q6 written here | See the verification entry below |
| 2026-11-16 | main session | Round-3 verification | All relative links in the 12 files edited in round 3 resolve, and all backticked repo paths in `CLAUDE.md` and ADRs 0007, 0009 and 0011 exist. A grep for sequential gate wording ("PIN plus", "PIN +", "plus BiometricPrompt") finds only ADR 0009's own history note quoting D7. A grep for "age or birth year" finds only ADR 0007's note quoting O7. A grep for implementation claims finds none. Snapshot of 292 files (286 app files, the 5 `.claude/agents/*.md`, `.collaboration/AGENT_MATRIX.md`) taken before round 3 and compared after: identical on path, size, mtime and SHA-256 |
| 2026-11-16 | main session | Round 4 (Q1–Q6). Rewrote ADR 0007 (Q1, Q2, Q3, Q6; O7 and R6 supersession table) and ADR 0009 (Q4, Q5). Rewrote ADR 0011 (O9 resolved through R1; full Option A; Q1, Q2; open G1). ADR 0008: TT-014 explicit-approval gate. `CLAUDE.md`: child rule (Q1, Q3, Q6), gate rule (Q4, Q5), TT-014 in the product and engineering rules. `docs/architecture/architecture.md` §9, `docs/checklist.md` row 24, `docs/design/design-system.md` §5 (TT-014). `docs/api/api.md` (child rules, Q3 session note, TT-014 note), `docs/database/data-placement.md` (Q1, Q2, Q3, Q6), `docs/database/erd.md` (Q1, Q2, Q6; groups for 0–2 and 7). Here: Q table, supersession marks, A1–A6 revision 4, round-4 audit, G1 | Ran the round-4 audit greps above. All relative links in the 16 checked files resolve. Every backticked repo path in the active docs exists, except the pre-existing `api.md:18` abbreviation. Snapshot of 292 files (286 app files, the 5 agent files, `AGENT_MATRIX.md`) before and after round 4: identical on path, size, mtime and SHA-256 |
| 2026-11-16 | main session | Round 5 (G1, A2/A4/A6). ADR 0011: G1 bounds 0–7, `min_age ≤ max_age`, overlaps allowed, seed only 3–4/4–5/5–6, "not available yet" message; the open item was removed. `docs/database/erd.md` and `docs/database/data-placement.md`: G1. ADR 0008 and `CLAUDE.md`: the TT-014 forbidden-action list aligned with the six approved actions. Here: the G1 table, the open question removed, A1–A6 revision 5 (A2, A4, A6 changed), acceptance criteria | Round-5 checks: relative links and backticked paths in the edited files resolve; the 292-file snapshot (286 app files, the 5 agent files, `AGENT_MATRIX.md`) is identical before and after on path, size, mtime and SHA-256 |

## Escalation
None.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-16 | main session | Created from the human's approval of D1–D12; app-file snapshot taken (286 files); set IN_PROGRESS |
| 2026-11-16 | main session | Rules, ADRs and docs updated and verified. Agent-definition diffs A1–A6 proposed, not applied. Set IN_REVIEW: waiting for the human's approval of A1–A6 (D12) and the open decisions O1–O15 |
| 2026-11-16 | main session | Human approved O1–O8 and O10–O15 (O9 not approved; A1–A6 not approved). Decisions recorded, docs refined, TT-003 cancelled, O9 proposal and A1–A6 revision 2 written. Stays IN_REVIEW |
| 2026-11-16 | main session | Human approved R1, R3–R6 and R2 (authentication rule). Recorded; ADRs and docs refined; ADR 0011 added; A1–A6 revision 3 written, not applied. Stays IN_REVIEW until the human approves the final A1–A6 |
| 2026-11-16 | main session | Human approved Q1–Q6 (with the O7/R6 supersession, the Q3/Q4/Q5 clarifications and the TT-014 explicit-approval gate). Recorded; docs reconciled; O9 marked resolved through R1; A1–A6 revision 4 written, not applied. Stays IN_REVIEW: A1–A6 revision 4 and G1 are pending |
| 2026-11-16 | main session | Human approved G1 and the A2, A4 and A6 corrections (not the application of A1–A6). G1 recorded in ADR 0011, the database docs and here; A1–A6 revision 5 written, not applied. The TT-014 action list was aligned in ADR 0008 and `CLAUDE.md`. Stays IN_REVIEW: only the final approval of A1–A6 is pending |
