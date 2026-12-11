# TT-046: Clean app server over Wi-Fi (Windows and macOS)

**Status:** IN_REVIEW · **Owner:** main session (tt-android rules for `android/`) · **Updated:** 2026-12-09

## Objective
Human request 2026-12-09: record a login/register video with an app that is not the demo set-up and works
without a USB cable, from a Windows or a Mac laptop. Decisions by the human (same day): local Wi-Fi server,
a new clean database, Gmail App Password for the verification email.

## Files changed
- `docs/setup/scripts/app-server.ps1` (Windows), `docs/setup/scripts/app-server.sh` (macOS/Linux), `docs/setup/app-server-wifi.md`.
- `android/app/src/main/java/id/temantumbuh/app/data/prefs/ServerAddress.kt` (new), `AppContainer.kt` (address read at start),
  `ui/landing/ServerAddressDialog.kt` (new), `ui/landing/LandingScreen.kt` (long-press logo), strings ID/EN `server_address_*`,
  `src/debug/res/xml/network_security_config.xml` (debug: cleartext allowed for LAN IPs; release unchanged, HTTPS only),
  test `ServerAddressTest.kt`.

## Design
- Separate embedded PostgreSQL 16 cluster (devstack) on 127.0.0.1:5434 with data in `.tools/app-server/pg`, database
  `temantumbuh_dev_utf8` of that cluster; Redis in-process on 6380; Mongo DB `temantumbuh_app`; storage `.tools/app-server/storage`.
  `seed migrate` + `seed reference` on every start (idempotent). API on 0.0.0.0:8090, `APP_ENV=development`, workers on.
- Untouched: primary DB/API (temantumbuh_utf8, 8080), demo API (8081, temantumbuh_demo), devstack 5432/6379.
- Gmail App Password: hidden prompt or `TT_APP_SMTP_PASSWORD`; never printed or written. JWT secret generated once into
  `.tools/app-server/jwt.secret` (gitignored). No Midtrans, no FCM.
- Phone: long-press the logo on the landing screen, enter `IP:8090`, the app restarts with that address.

## Verified
- Windows: `app-server.ps1 -NoEmail` ran end to end: build, new cluster, 7 migrations applied, reference data, API listening
  on 0.0.0.0:8090; `/health/ready` postgres/redis/mongo up, `/subscription-plans` returns the plans. Stopped with pg_ctl.
- Android: 453 tests, 0 failures (4 new `ServerAddressTest`), assembleDebug OK, APK installed on RRGYB07QK0A.
- `app-server.sh`: `bash -n` only. Not run on a Mac.

## Not verified / limitations
- Real Gmail sending (needs the human's App Password), phone-to-laptop over Wi-Fi (the laptop was on a Public campus
  network, which Windows firewall blocks; client isolation is common on campus Wi-Fi), macOS run.

## 2026-12-09 revision 2 (human: "run semua termasuk midtrans", over Wi-Fi)
- `app-server.ps1 -MidtransSandbox` / `app-server.sh --midtrans-sandbox`: Sandbox keys only (SB-Mid-server-/SB-Mid-client-
  prefixes checked, `MIDTRANS_IS_PRODUCTION=false`), typed hidden or from `TT_APP_MIDTRANS_*`, never printed or written.
- Windows script asks (y/N) whether to mark a Public network Private and to add the firewall rule for port 8090
  (Private profile only), then runs those through a UAC prompt the human approves.
- Started in a visible window for the human, who types the Gmail App Password and Midtrans Sandbox keys there.
  Verified: PowerShell parser and `bash -n` only for this revision.

## 2026-12-10 revision 3 (Gmail App Passwords unavailable on the human's account)
- Gmail rejected the send (`send_count=0` for the first account; SMTP port reachable, so an auth failure), and
  Google offered no App Password for the account. Human chose Brevo.
- Both scripts: Brevo SMTP is the default (`smtp-relay.brevo.com:587`, SMTP login + verified sender + SMTP key,
  key hidden); Gmail stays available (`-EmailProvider gmail` / `--gmail`). Verified: parser / `bash -n`;
  smtp-relay.brevo.com:587 reachable. Real Brevo delivery not yet verified.
- Brevo phone verification failed for the human; added Resend (`-EmailProvider resend` / `--resend`): smtp.resend.com:587,
  user `resend`, API key hidden, sender onboarding@resend.dev (Resend then only delivers to the Resend account email).
