# App server over Wi-Fi (Windows and macOS)

A clean TemanTumbuh server on your laptop that the Android app reaches over Wi-Fi, without a USB cable (TT-046).
It uses its own new database, separate from the demo and primary set-ups.

## 1. One-time preparation
- Go installed (https://go.dev/dl/; macOS: `brew install go`).
- MongoDB on 127.0.0.1:27017 for learning progress (optional). macOS: `brew tap mongodb/brew && brew install mongodb-community && brew services start mongodb-community`.
- Email for the verification codes: a free Brevo account (default). In Brevo open **SMTP & API → SMTP**: note the
  SMTP login (`...@smtp-brevo.com`) and create an SMTP key. The sender must be a verified sender in Brevo (the
  email you signed up with is). Alternative: a Gmail App Password with `-EmailProvider gmail` / `--gmail`.
- Windows only, in an administrator PowerShell, once:
  `New-NetFirewallRule -DisplayName 'TemanTumbuh app server' -Direction Inbound -Protocol TCP -LocalPort 8090 -Action Allow -Profile Private`
  and set the Wi-Fi network to **Private** (Settings → Network & internet → Wi-Fi → network properties).

## 2. Start the server (from the repository root)
- Windows: `powershell -ExecutionPolicy Bypass -File docs\setup\scripts\app-server.ps1`
- macOS: `bash docs/setup/scripts/app-server.sh` (allow incoming connections for `tt-api` when macOS asks)

Type the Brevo SMTP login, the sender email and the SMTP key when asked (the key is hidden). The window prints the address
for the phone, e.g. `192.168.1.10:8090`. Keep the window open; Ctrl+C stops the server and its database.

## 3. Connect the phone
Install the app once (APK). On the first screen, long-press the TemanTumbuh logo, enter the printed address and tap
"Simpan dan buka ulang". Phone and laptop must use the same Wi-Fi. Campus and office Wi-Fi often block devices from
reaching each other; a home Wi-Fi or the phone's own hotspot (laptop connected to it) works.

## Notes
- Data lives in `.tools/app-server/` (not in Git). Delete that folder to start over with an empty database.
- Payments are not configured (checkout answers 503). Push notifications are off.
