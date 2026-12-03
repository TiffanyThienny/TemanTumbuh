# TT-029: Midtrans Sandbox in the demo app, Login/Register redesign, counting art, "Belajar lagi"

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-android rules)
- **Created:** 2026-11-30

## Objective
Fix four problems in the Android Parent app:
1. Purchases and consultation payments in the debug demo build go through the real backend Midtrans Sandbox flow instead of a local simulation.
2. Redesign Login and Register (Warm Nature).
3. Number cards 6–10 show drawn counting pictures.
4. "Belajar lagi" on the learning summary works.

## Decisions (human, 2026-11-30)
- Payments: real Midtrans **Sandbox** through the backend, never production. No hardcoded credentials. No schema or migration change.
- Payment writes to the demo API (port 8081, `temantumbuh_demo`) are approved. They extend ADR 0017's write guard with an allow-list of payment endpoints only. This amends ADR 0017 and the TT-026 rule that demo writes need separate approval, for these endpoints only.
- Number 6: follow the data ("Enam bintang" = six stars; bananas are number 10). Add local drawings for bintang, bunga, ikan, kupu-kupu and pisang. No data change.
- No QA, screenshot review or regression testing in this task; the human does manual QA. Build only to confirm it compiles.

## Audit findings (root causes)
1. **Payment.** The backend already implements the Midtrans Sandbox flow (`backend/internal/payment/midtrans.go`, `backend/internal/app/commerce.go`). Its webhook verification:
   - checks the SHA512 signature with a constant-time compare;
   - re-checks the status with the Get Status API;
   - matches the gross amount;
   - stores a deduplicated `payment_events` row;
   - only allows monotonic transitions.

   The `refresh-status` endpoint and the reconciliation worker re-check status the same way. Config rejects production keys outside `APP_ENV=production` and requires `SB-Mid-server-` keys in sandbox. In the Android debug build, demo mode (ADR 0017) blocks every write and routes material and subscription checkout, and new consultation bookings, to a local simulation (`DemoCheckoutScreen`, `simulateBooking`, `ReadOnlyOrderGateway`).
2. **Login/Register.** The function is fine: validation, the password toggle, navigation and IME insets already work. The weakness is visual: an emoji logo, a plain card and a loose hierarchy.
3. **Number 6.** `countingArtKey` maps the counted word to `objectArtKey`, which has only 6 drawings: apel, bola, kucing, mobil, gajah, buku. "bintang" has none, so the card falls back to neutral dots. The same happens for 7 bunga, 8 ikan, 9 kupu-kupu and 10 pisang.
4. **"Belajar lagi".** `onAgain = nav.navigateTop(Routes.LEARN)` uses `popUpTo(HOME){saveState=true}` with `restoreState=true`. It saves the stack that starts with the Belajar tab, summary included, then restores it immediately, so the summary comes back and the tap appears to do nothing.

## Files allowed to modify
- `android/app/src/main/java/id/temantumbuh/app/data/demo/DemoRules.kt` (write-guard allow-list)
- `android/app/src/main/java/id/temantumbuh/app/ui/commerce/CommerceScreens.kt`
- `android/app/src/main/java/id/temantumbuh/app/ui/consultation/ConsultationViewModels.kt`, `ConsultationScreens.kt` (new booking → server)
- `android/app/src/main/java/id/temantumbuh/app/ui/auth/AuthScreens.kt`
- `android/app/src/main/java/id/temantumbuh/app/ui/home/ObjectArt.kt`
- `android/app/src/main/java/id/temantumbuh/app/ui/learning/LearningScreens.kt`, `android/app/src/main/java/id/temantumbuh/app/ui/AppNavHost.kt`
- `android/app/src/test/java/id/temantumbuh/app/ui/DesignATT027Test.kt` and the write-guard unit test (only assertions that encode the old behaviour)
- `android/app/src/main/java/id/temantumbuh/app/data/demo/DemoModels.kt` (`SANDBOX_PAYMENT_BANNER`), `ui/commerce/CommerceViewModels.kt` (`checkoutErrorMessage`), `ui/marketplace/MarketplaceScreens.kt` (labels), `ui/learning/LearningFormat.kt` (`repeatCategory`)
- `docs/adr/0017-android-debug-demo-mode.md` (amendment), `docs/setup/local-development.md` (Midtrans Sandbox section), `docs/setup/midtrans-sandbox.md` (demo section), `docs/setup/scripts/demo-api.ps1` (opt-in `-MidtransSandbox`; the script removed every Midtrans variable, so the demo API could never use the Sandbox), this task file, board row

## Files NOT allowed to modify
`backend/`, `web/`, migrations, seeds, databases, `.claude/`, `.kiro/`, `android/local.properties`.

## Acceptance criteria
- [ ] The demo build creates real orders through `POST /orders`, opens the Snap `redirect_url` in a Custom Tab and reads the status only from the server (`refresh-status`). A redirect is never treated as payment.
- [ ] A new consultation booking goes through `POST /bookings`, then Midtrans checkout.
- [ ] The write guard allows only the payment endpoints added here; everything else stays refused.
- [ ] Login/Register redesigned. Logic, validation, password toggle and navigation are unchanged.
- [ ] Numbers 6–10 show drawn pictures matching their words.
- [ ] "Belajar lagi" opens the same learning category again; an unknown category shows a message and a way back to Belajar.
- [ ] `assembleDebug` compiles.

## Review required
Yes (payment flow, protected contract §7): `tt-reviewer`, after the human's manual QA.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-11-30 | main session (tt-android rules) | All four fixes, docs and script (see allowed files). Backend unchanged: its Midtrans flow already met every requirement. No migration or schema change. | `gradlew assembleDebug compileDebugUnitTestKotlin --offline`: BUILD SUCCESSFUL, exit 0, no warnings in changed files. `demo-api.ps1`: parsed with the PowerShell parser, 0 errors; not run (the demo API is running and was not restarted). Unit tests not run (human: no regression testing). Not device-tested. Not tested against Midtrans: no Sandbox keys exist |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-30 | main session | Created from the human's request; audit done; number-6 decision "follow the data"; IN_PROGRESS |
| 2026-11-30 | main session | Implemented, build compiles; IN_REVIEW. Open: the human's manual QA, Sandbox keys plus demo API restart with `-MidtransSandbox` (the human's action), `tt-reviewer` review (payment flow), unit-test run |
| 2026-12-01 | main session | The human re-sent the same request (titled "TT-028"; TT-028 is the full test run). Checked: every change is in the working tree and in the installed debug APK (built 11-30 14:23, after the changed files). The human confirmed number 6 = six stars (follow the data). No code change. The demo API was started today without `-MidtransSandbox` (no `TT_DEMO_MIDTRANS_*` keys in any scope), so checkout answers 503 `PAYMENT_NOT_CONFIGURED` until the human restarts it with keys. Status unchanged: IN_REVIEW |
