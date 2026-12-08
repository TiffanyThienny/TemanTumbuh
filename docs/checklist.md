# TemanTumbuh implementation checklist

Owner: temantumbuh-architect. Status: ✅ done and verified · 🟡 implemented, partially verified · ⛔ not implemented. Evidence: `docs/qa/test-report.md`.

| # | Module | Owner | Status | Notes |
|---|---|---|---|---|
| 1 | Authentication & authorization | backend, web, android | ✅ | JWT + rotating refresh, server-side roles/ownership, BFF cookies, Keystore tokens, rate limits |
| 2 | Parent dashboard | android | 🟡 | Built + compiled; not run on a device |
| 3 | Interactive learning (numbers, letters, vocabulary, objects) | backend, android | 🟡 | API + content verified; Android UI not run on a device. Target: parent-guided screens (D4), still pending |
| 4 | Simulated gesture recognition | backend, android | ✅/🟡 **Deprecated** | API verified; CameraX preview not run on a device. Being phased out (ADR 0008); still in the code |
| 5 | Simulated object recognition | backend, android | ✅/🟡 | Same as above. Label picker today; target is simulated Object Detection with bounding box, confidence and category (ADR 0008) |
| 6 | Learning session summaries | backend, android | 🟡 | Logic tested with in-memory store; real MongoDB not run |
| 7 | Marketplace | backend, android | ✅/🟡 | API verified live; Android UI compiled + contract-tested |
| 8 | One-time purchases | backend | 🟡 | Full state machine tested; real Midtrans Sandbox not run |
| 9 | Subscription plans | backend, web, android | 🟡 | TT-040 (ADR 0024): three monthly plans with `access` MATERIALS/AI/ALL (Pustaka Ceria, Main Ajaib, Tumbuh Lengkap), `GET /me/access`, one 3-day AI trial; backend tests pass. Not yet applied to the demo DB; real Sandbox and phone QA not run. Annual plan target (ADR 0010) unchanged |
| 10 | Teacher consultation bookings | backend, web, android | ✅ | Concurrency + late-payment tested |
| 11 | Teacher dashboard | web | ✅ | Built, rendered via live BFF |
| 12 | Admin dashboard | web | ✅ | Built, rendered via live BFF |
| 13 | Midtrans integration | backend | 🟡 | Snap/Status/Cancel client, signature, webhook, reconcile tested with httptest/mock; needs Sandbox keys |
| 14 | Persistent notifications | backend, web, android | ✅ | Outbox, dedupe, read state verified |
| 15 | Android push (FCM) | backend, android | 🟡 | Sender + token lifecycle implemented; no Firebase credentials to verify delivery |
| 16 | Redis caching | backend | ✅ | Hit/miss/TTL/invalidation/outage verified |
| 17 | Material moderation | backend, web | ✅ | |
| 18 | Teacher verification | backend, web | ✅ | |
| 19 | Transactions & entitlements | backend, web | ✅ | Refunds via Midtrans dashboard; payouts simulated |
| 20 | Reports, logging, security, testing | all | ✅ | Security review: all 10 findings fixed and regression-tested |
| 21 | Child learning profile under the Parent | backend, android | ⛔ | Target (ADR 0007), TT-007 |
| 22 | Simulated Object Detection (bounding box, confidence, category, teaching link) | backend, android | ⛔ | Target (ADR 0008), TT-009 and TT-013 |
| 23 | Parent camera gate (BiometricPrompt primary, app PIN fallback, lockout, recovery) | android | ⛔ | Target (ADR 0009), TT-012 |
| 24 | Real on-device Object Detection model | android | ⛔ | Not approved. Future task TT-014; it needs the human's explicit approval of its scope before any model, dataset, dependency or real inference work |

## Known limitations / follow-ups

- Real Midtrans Sandbox run, FCM delivery, MongoDB server run, Android device/emulator testing, browser E2E.
- Email channel not implemented (preferences store the flag; `email_available: false`).
- Rate-limit state is per API replica (in-memory).
- Admin permissions are all-or-nothing (no finance/moderation split).
- Google Play Billing compliance decision pending (ADR 0006).
- Teacher payouts are simulated; no money movement.
- Built-in video calls are not provided; consultations use teacher-provided https meeting links.
