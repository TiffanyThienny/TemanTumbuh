# ADR 0012: Phone numbers in E.164, validated with libphonenumber-family libraries

Status: accepted (2026-11-20, human decisions 1 and 2 in TT-018). Implementation pending (TT-018 Phase 1).

## Context
- `users.phone` is free text (`backend/migrations/0001_init.up.sql:12`). Registration and `PATCH /me` only check `max=20` (`backend/internal/app/users.go:70,290`); the web teacher form uses a generic regex (`web/src/lib/validation/auth.ts:29`); Android does not validate at all.
- The human decided: country selector with Indonesia (+62) as default and any other country available; per-country validation on the client and the server; E.164 storage; phone **required for new registrations only**.
- None of the candidate libraries is in the local caches (Go module cache, Gradle cache, `web/node_modules`).

## Decision
- **Storage.** New and changed phone numbers are stored in E.164 (`+` country code + national number, at most 15 digits) in the existing `users.phone` column. No migration.
- **Libraries** (all derived from Google's libphonenumber metadata):
  - Go: `github.com/nyaruka/phonenumbers` (MIT), the server-side authority.
  - Android: `io.michaelrocks:libphonenumber-android` (Apache 2.0), an Android build of the official Java library that loads metadata lazily from assets (smaller memory footprint than `com.googlecode.libphonenumber`).
  - Web: `libphonenumber-js` (MIT) with its default metadata, plus `country-flag-icons` (MIT) for SVG flags, because Windows browsers do not render flag emoji.
  - Country names come from the platform (`Locale.getDisplayCountry` on Android, `Intl.DisplayNames` on the web) for the regions the library supports. No hand-written country list.
- **Validation rule (all platforms).** The user picks a region; the national-number field accepts digits only; the value is parsed with that region, must be "valid" (not only "possible") for it, and is formatted to E.164. A number typed with its own international prefix (`+62…`, `0062…`) or with the national trunk prefix (`08…`) is normalised once, so the country code is never doubled. The example number shown is the library's example for the selected region.
- **Server is authoritative.** The backend re-parses and re-validates every submitted phone and stores only its own E.164 output. Error: field `phone`, message in Indonesian.
- **Required only for new accounts.** `POST /auth/register/parent` and `/auth/register/teacher` require a valid phone. Login never checks the phone. `PATCH /me` validates the phone only when the submitted value differs from the stored one, so an existing account with a legacy or empty phone can save its profile unchanged; existing values are never rewritten automatically. Old accounts add or correct a phone through the profile screen.

### Addendum (2026-11-21, human decision K8 and rollout, TT-018 §11)
- **Accepted input.** `phone` may be sent as E.164, or as a national number with an optional `phone_country` (ISO 3166-1 alpha-2). A number without `+` and without `phone_country` is parsed as Indonesia (K8). The server always stores its own E.164 result.
- **Staged rollout.** Stage A: the phone is optional at registration and validated/normalised when sent; new web and Android clients always send it. Stage B, only after the new clients are verified: the phone is required; a missing phone returns `422 VALIDATION_ERROR` with `details.phone = "Nomor HP wajib diisi."`, an invalid one `details.phone = "Nomor HP tidak valid untuk negara yang dipilih."`.
- **Profile edits.** `NULL` and `''` mean "no phone"; an unchanged stored value (including legacy non-E.164 values) is accepted without validation; `""` with nothing stored is no change; erasing a valid stored phone with `""` is refused.

## Reason
- libphonenumber metadata is the de-facto standard and covers all regions with per-region lengths and number types.
- One metadata source across the three platforms keeps client and server verdicts consistent.
- Keeping the column and not backfilling avoids touching existing data (human constraint).

## Consequences
- Three new third-party dependencies; they must be downloaded once and their metadata updated with library upgrades. APK and web bundle grow (metadata).
- API contract change: registration without `phone` now fails (validation error). Clients and backend ship together; an old APK installed on a test phone must be replaced.
- Library versions on the three platforms can differ slightly in metadata age; the backend verdict wins.
- Existing non-E.164 values remain until their owner edits them; consumers (e.g. the Midtrans customer phone) must tolerate legacy values.
- No phone uniqueness is introduced (not requested).
