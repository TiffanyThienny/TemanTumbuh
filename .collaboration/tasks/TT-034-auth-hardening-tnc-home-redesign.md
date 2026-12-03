# TT-034: Email verification, stronger passwords, phone format, T&C/Privacy draft, Login/Home/schedule redesign, demo names

- **Status:** IN_PROGRESS
- **Assigned:** main session / `tt-backend`, `tt-web`, `tt-android`, `tt-reviewer`
- **Created:** 2026-12-02

## Objective
Act on the human's manual QA (2026-12-02, round 3 screenshots):
- registration verifies the email for real;
- passwords are stronger;
- the phone format is validated;
- Terms and Privacy exist and must be opened before agreeing;
- Login and Home look better;
- the consultation schedule card is clear;
- no "(Demo)" in names.

## Decisions (human, 2026-12-02)
- **Email verification now; phone OTP later.**
  - Email is verified with a 6-digit code sent through a configurable **SMTP** provider (Gmail app password, Resend SMTP, SendGrid SMTP, …). No provider is hard-coded, and the credentials come from environment variables only.
  - The phone gets format validation only for now: Indonesian mobile `08…`/`+628…`/`628…`, normalised to `+628…`, 10–13 national digits.
- **Stronger password** (the human asked for it): approved contract change.
- **Terms & Conditions and Privacy Policy:**
  - the main session writes a **draft** in id and en, to be reviewed by the human (not legal advice);
  - it is shown in the app;
  - the checkbox is enabled only after the user has opened it;
  - this unblocks the T&C part of TT-022 as a draft.
- **AI label:** remove the "Simulasi AI · Mode Demo" badge from **Beranda** only. The label and disclaimer stay on the Tebak Benda screen (CLAUDE.md rule unchanged).
- **Demo data:** remove "(Demo)" / "[DEMO]" from teacher names and material titles in `temantumbuh_demo` only.
  - The main session prepares a script; it is run after a backup.
  - No row is deleted.

## Contract (`tt-backend` implements; `docs/api/api.md` is the source after B)
- **Migration `0004_email_verification`:**
  - `users.email_verified_at timestamptz NULL`;
  - every existing user is backfilled with `now()`, so existing accounts keep working;
  - table `email_verifications (user_id PK/FK, code_hash, expires_at, attempts, last_sent_at, send_count_window_start, send_count)`.
  - The code is never stored in plain text and never logged.
- **Config:** `SMTP_HOST`, `SMTP_PORT` (587 STARTTLS or 465 TLS), `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_FROM` (an address with an optional display name). These go in `.env.example` without values.
  - Without `SMTP_HOST`, email is not configured: `/health/ready` and `/admin/integrations` report `email: not_configured`.
- **Password policy** (`register/parent`, `register/teacher`, password change; not login):
  - 10–72 bytes;
  - at least one lowercase letter, one uppercase letter, one digit and one symbol;
  - must not contain the email local part (case-insensitive, when it is at least 3 characters);
  - 422 `VALIDATION_ERROR` with field `password` and a clear message.
  - Existing passwords stay valid for login.
- **Phone:** register and `PATCH /me` validate and normalise `phone` as above. An empty value is allowed (it stays optional); an invalid one gives 422 field `phone`.
- **`POST /auth/register/parent`:**
  - With email configured: create the user unverified, send the code, and return **201 `{user, verification_required: true}` without tokens**.
  - Without email configured: **503 `EMAIL_NOT_CONFIGURED`**, and nothing is created.
- **`POST /auth/verify-email {email, code}`:**
  - success → 200 `{user, tokens}` (marks the user verified, deletes the verification row);
  - wrong code → 422 `INVALID_CODE` with `details.attempts_left`;
  - after 5 wrong attempts or expiry (15 min) → 410 `CODE_EXPIRED` (a resend is needed);
  - unknown email or an already verified one → 422 `INVALID_CODE` (no account enumeration);
  - rate-limited like login.
- **`POST /auth/verify-email/resend {email}`:**
  - always 202, so it does not reveal whether the account exists;
  - sends a new code only to an unverified account;
  - cooldown 60 s and at most 5 sends per hour;
  - when the limit applies, still 202 with `details.retry_after_seconds` only if the account exists and is unverified (or keep it uniform; choose one and document it).
- **Login of an unverified PARENT** with the correct password → 403 `EMAIL_NOT_VERIFIED`, and no tokens.
- **Teachers:**
  - `register/teacher` keeps its current flow (no verification in this task).
  - The password policy applies to Teachers too.
  - The web forms are updated.
- The `BFF_SHARED_SECRET` / rate-limit rules apply to the new routes as to the auth routes. The web BFF blocks `auth/*` on the proxy; the parent flow is Android-only.

## Slices
- **B `tt-backend`:** migration 0004, SMTP sender (`internal/notify` or `platform`, with STARTTLS and TLS, a timeout and no logging of bodies or credentials), the endpoints, password and phone validation, health/integrations, `.env.example`, `api.md`, `erd.md`, `data-placement.md`, tests (with a fake sender).
- **W `tt-web`:** Teacher registration and password-change forms follow the new password policy (client hints plus server errors); also the Teacher reschedule `BOOKING_TOO_FAR` max date (TT-032 L-6) if trivial.
- **A `tt-android`:**
  - **Register:**
    - a password checklist;
    - phone format;
    - a T&C/Privacy viewer;
    - the checkbox is enabled after opening;
    - verify-email screen (6 boxes, resend with countdown) → tokens;
    - login → `EMAIL_NOT_VERIFIED` → verify screen;
    - `EMAIL_NOT_CONFIGURED` message.
  - **Login:** redesign.
  - **Home:**
    - remove the child-profile row and the AI badge;
    - compact "Lanjutkan belajar";
    - attractive learning-activity tiles;
    - a clear consultation schedule card (date block, title, teacher, time, status pill, no truncation mess).
- **M main session:**
  - `docs/legal/terms-and-privacy-draft.md` (id + en), used as the source for the Android text;
  - `demo-api.ps1` with an optional `-Smtp` (credentials from `TT_DEMO_SMTP_*` or a hidden prompt for the password);
  - the demo-names script;
  - after approval: migrate 0004 on the demo database and restart.
- **R `tt-reviewer`:** mandatory (auth, schema, contract, UI).

## Files allowed to modify
- **B:**
  - `backend/migrations/0004_email_verification.*`;
  - `backend/internal/app/users.go`, `auth_verify.go` (new) and tests;
  - `backend/internal/notify/**` or `backend/internal/platform/**` (mailer);
  - `backend/internal/config/**`;
  - `backend/internal/app/server.go` (routes, health);
  - `backend/internal/app/admin*.go` (integrations report only);
  - `backend/.env.example`;
  - `docs/api/api.md`, `docs/database/*`.
- **W:** `web/src/**` Teacher registration and password-change forms, validation, tests.
- **A:** `android/app/src/{main,test}/**`.
- **M:** `docs/legal/**` (new), `docs/setup/scripts/demo-api.ps1`, `docs/setup/local-development.md`, this file, the board.

## Files NOT allowed to modify
Seeds (unless B reports that the seed password validation must change; report, do not change), migrations 0001–0003, payment code, `.claude/`, `.kiro/`.

## Acceptance criteria
- [ ] Contract implemented with tests: unverified login is blocked, code hashing, attempts, expiry, resend limits, no enumeration, 503 without SMTP, the password policy, phone normalisation, existing users still log in.
- [ ] Android: full register → verify → home flow; login redirects unverified users; the T&C viewer must be opened before agreeing; Login and Home redesigned; the AI badge removed from Home only; the schedule card is clear.
- [ ] Web: the Teacher password forms follow the policy.
- [ ] Demo names cleaned in `temantumbuh_demo` only (after a backup).
- [ ] `go vet`/tests, web typecheck/lint/tests and Android `assembleDebug`/tests pass.

## Review required
Yes.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-02 | `tt-web` W review fixes | Changes:<ul><li>L-1: `password.ts` classes `\p{Ll}`/`\p{Lu}`/`\p{Nd}`; the symbol excludes letters, Nd digits and the explicit Go `unicode.IsSpace` set; `emailLocalPart` uses `lastIndexOf("@")`; documented difference in `ToLower` for `İ`.</li><li>L-6: `field.tsx` `PasswordField` appends `aria-describedby`; the register form links `password-rules`.</li><li>Labels without a–z, A–Z or 0–9.</li><li>New tests.</li></ul>Reported: typecheck 0, lint 0, vitest 27 files / 228 PASS (from PowerShell; in Git Bash the lowercase `c:` drive breaks vitest) | The original validation tests had already been restored by the main session earlier (the subagent's note is outdated). Phone digit counting is confirmed by the backend handoff (10–13 in the `08…` form) |
| 2026-12-02 | `tt-reviewer` B+W | `docs/reviews/2026-12-02-TT-034-B-W.md`: approve with follow-ups. Findings:<ul><li>M-1: unverified accounts never expire, so an email can be squatted and a pre-account hijacked through verify-by-code.</li><li>L-1: web symbol/digit definition differs from the backend.</li><li>L-2: background mail is not awaited on shutdown.</li><li>L-3: `DEFAULT now()` risk.</li><li>L-4: the seed admin password policy.</li><li>L-5: verify reveals pending accounts.</li><li>L-6: the checklist lacks `aria-describedby`.</li><li>Info: the 20 s sync send; the `api.md` order wording.</li></ul>Reported: vet 0; targeted tests and web tests pass | **M-1, main-session decision:** register overwrites an unverified PARENT account, and `verify-email` requires `{email, code, password}` (a wrong password counts as a wrong code). This closes the squatting and hijack without changing the human-approved rules. Sent: M-1, L-2, L-3 and the doc wording to `tt-backend`; L-1 and L-6 to `tt-web`; the verify contract change and the 30 s register timeout to `tt-android`. L-4 and L-5 are follow-ups (seeds are outside the claim; L-5 is low risk) |
| 2026-12-02 | `tt-backend` B | Changes:<ul><li>Migration 0004: `users.email_verified_at DEFAULT now()` backfills existing users; the API writes NULL for new parents; `email_verifications`.</li><li>`internal/mail` (net/smtp, TLS required).</li><li>Config SMTP_*.</li><li>`auth_verify.go`: `passwordPolicy`, phone, HMAC-SHA256 code hash keyed from `JWT_SECRET`, verify and resend handlers.</li><li>`users.go`: register, login, `updateMe`, `changePassword`.</li><li>`server.go` (mailer init, routes, health `email`); `catalog.go` integrations.</li><li>Tests; `.env.example`; docs.</li></ul>Decisions:<ul><li>Seeds keep the old `auth.ValidatePassword`.</li><li>Register adds `email_sent`.</li><li>Resend always 202 with an identical body.</li></ul>Reported: vet 0; full suite `-timeout 30m` exit 0 (app 648 s); `mail` and `config` ok | Contract forwarded to `tt-android`. Follow-up candidate: seeds should write `email_verified_at` explicitly and the column default be dropped (the risk is a future insert path creating verified users). Review launched |
| 2026-12-02 | `tt-web` W | New files:<ul><li>`lib/validation/password.ts` (policy: UTF-8 bytes, `\p{Ll}`/`\p{Lu}`/`\p{Nd}`, symbol = not a letter, digit or whitespace, email local part);</li><li>`phone.ts` (`+628…` normalisation);</li><li>`components/ui/password-checklist.tsx`.</li></ul>Changed: `auth.ts` (`newPassword`, phone), the register form, `format.ts` `bookingMaxDate` plus the booking-drawer max date and `BOOKING_TOO_FAR` (TT-032 L-6); tests. The subagent accidentally deleted the original `materialFormSchema` and availability blocks in `validation.test.ts` and rewrote them. There is no password-change form in the web, so only Teacher registration is covered. Reported: typecheck 0, lint 0, vitest 27 files / 221 PASS | Main session restored the original blocks from `git show HEAD` (lines 91–171) and kept the extra `validateFile` block. `npx vitest run src/lib/validation`: 2 files, 24 PASS; `npm run typecheck` OK. The symbol and phone definitions were forwarded to `tt-backend` so client and server match |
| 2026-12-02 | main session (M) | Main-session work:<ul><li>`docs/legal/terms-and-privacy-draft.md`: DRAFT T&C and Privacy in id and en, with `[…]` placeholders, based on the implemented features.</li><li>`demo-api.ps1`: new `-Smtp` (`TT_DEMO_SMTP_*` or prompts, password hidden); SMTP_* added to the must-be-unset list; the port check moved before any key prompt, with a hint how to stop the holder.</li><li>Script `scratchpad\tt034\demo-names-cleanup.ps1` (backup, preview, Y-confirm, one transaction over `users.name`, `materials.title`, `order_items.title`, `commissions.title`, `notifications.body`).</li></ul>Read-only count: 8 / 16 / 13 / 10 / 77 rows | The `demo-api.ps1` parse has 0 errors; `-Check` correctly refused because the human's restarted demo API holds 8081 (PID 29476, 17:18, `midtrans: configured`). The cleanup script parse has 0 errors and the regex was previewed read-only (`Pak Bayu (Demo)` → `Pak Bayu`, `[DEMO] Lagu Mengenal Huruf` → `Lagu Mengenal Huruf`). The script has not been run (it is for the human to run) |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-02 | main session | Created from the human's round-3 screenshots and decisions; IN_PROGRESS |
