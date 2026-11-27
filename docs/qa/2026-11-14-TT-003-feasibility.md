# TT-003 Phase A: feasibility of running TemanTumbuh locally

- **Task:** `.collaboration/tasks/TT-003-application-preview-manual-testing.md`
- **Phase:** A (read-only). Nothing was started, installed, downloaded, built, tested, seeded or edited.
- **Written by:** main session. Findings come from read-only investigations by `tt-backend`, `tt-web` and `tt-android`, plus status checks by the main session. Every key claim was checked against the code (see section 10).
- **Dates:** investigated 2026-11-14 and 2026-11-16. The file name keeps the date the human asked for.
- **Builds on:** `docs/qa/2026-11-14-TT-002-baseline-testing.md`.

## 1. Readiness

| Component | Status | Reason |
|---|---|---|
| Go toolchain | NEEDS ACTION | Go on PATH is 1.25.7; `backend/go.mod` needs 1.26.0. A Go 1.26.10 toolchain is already cached at `C:\Users\Thienny\go\pkg\mod\golang.org\toolchain@v0.0.1-go1.26.10.windows-amd64\bin\go.exe`. Call it by full path (as TT-002 did); no download. |
| PostgreSQL | READY (after approval to start) | No Docker. `backend/cmd/devstack` starts an embedded PostgreSQL 16.9.0 on port 5432 (free). Its binary archive is cached (`.tools\pgcache\`, `.tools\devdata\pgcache\`), so no download. |
| Redis | READY (after approval to start) | No Redis installed. devstack runs an in-process Redis (miniredis) on 6379 (free). Optional anyway: without it the backend only warns and skips caching. |
| MongoDB | BLOCKED | Not installed, no Docker. Backend starts with a warning; learning-session endpoints return 503. Installing MongoDB would be a download. |
| Backend API | READY (after approval to start) | `go run ./cmd/api` on `:8080` (free). Needs only `DATABASE_URL` and `JWT_SECRET` (≥ 32 chars in development). Migrations run at startup. |
| Seed data | NEEDS ACTION | `seed reference`, `seed admin`, `seed demo` exist. The human chooses the passwords. The demo seed creates **no material**, so the marketplace starts empty. |
| Midtrans (payments) | BLOCKED | No keys. Every purchase returns 503 `PAYMENT_NOT_CONFIGURED`. Intended and safe. |
| FCM (push) | BLOCKED | No credentials and no `google-services.json`. In-app notifications still work; push rows are marked `SKIPPED`. |
| Email | BLOCKED (not implemented) | No email provider exists in the code. |
| Web (Next.js dev) | READY (after approval to start) | Node v24.19.0, npm 11.17.0, `web/node_modules` present (no install). `npm run dev` on port 3000 (free). `API_BASE_URL` can be set in the shell; no `.env.local` needed. |
| Web fonts | NEEDS ACTION | `next/font/google` (`web/src/app/layout.tsx:2`). In dev a failed fetch is not fatal: warning plus Arial-based fallback. With internet, starting dev downloads the fonts (needs approval). |
| Web production build | BLOCKED | Same font fetch is fatal in `next build` (TT-002). Not needed for a preview. |
| Android APK | READY | `android\app\build\outputs\apk\debug\app-debug.apk` (14,954,809 bytes, built 2026-11-14 by TT-002). Base URL baked in: `http://10.0.2.2:8080` (`android/app/build/generated/source/buildConfig/debug/id/temantumbuh/app/BuildConfig.java:13`). Install and launch not yet confirmed. |
| Android emulator | BLOCKED | `.tools\android-sdk` has no `emulator` and no `system-images`; no AVD exists. Needs downloads plus enabling Windows Hypervisor Platform (admin, reboot). |
| Real Android phone | NEEDS ACTION | The existing APK installs but cannot reach the PC (10.0.2.2 is not the PC on a phone). A rebuild with `127.0.0.1` plus `adb reverse` over USB works with no file edits. |
| Claude UI interaction | BLOCKED | No browser, screenshot or emulator-viewing tool in this session (section 6). UI testing must be human-assisted. |

## 2. Shortest realistic path to seeing the app

Each step marked **[APPROVAL]** needs the human's go-ahead (Phase B). All commands are PowerShell. Paths assume the repo at `c:\1.PROJECT\MobileApp`. Passwords are placeholders: pick your own (8-72 chars, at least one letter and one digit).

**Step 1. Database and cache [APPROVAL: start services; choose data folder].** Terminal 1, keep it open:
```powershell
cd c:\1.PROJECT\MobileApp\backend
$go = "C:\Users\Thienny\go\pkg\mod\golang.org\toolchain@v0.0.1-go1.26.10.windows-amd64\bin\go.exe"
$env:GOTOOLCHAIN="local"; $env:GOPROXY="off"
& $go run ./cmd/devstack -data ..\.tools\devdata-tt003
```
Expected output: `devstack ready` and two lines, `DATABASE_URL=postgres://postgres:postgres@localhost:5432/temantumbuh?sslmode=disable` and `REDIS_URL=redis://127.0.0.1:6379/0`. These are dev-only values hard-coded in `backend/cmd/devstack/main.go:31,43`.
- `devdata-tt003` is a new, clean folder. To avoid a 23 MB download, first copy the cached archive into it **[APPROVAL: file copy outside the repo source]**:
  `New-Item -ItemType Directory -Force ..\.tools\devdata-tt003\pgcache; Copy-Item ..\.tools\pgcache\embedded-postgres-binaries-windows-amd64-16.9.0.txz ..\.tools\devdata-tt003\pgcache\`
- Alternative: `-data ..\.tools\devdata` reuses data from an earlier session (2026-10-23, contents unknown, possibly old accounts).
- Stop: Ctrl+C in this terminal (stops PostgreSQL cleanly). Closing the window hard may leave `postgres.exe` running on 5432.

**Step 2. Schema and seed data [APPROVAL: migrations and seeds on the local dev DB].** Terminal 2:
```powershell
cd c:\1.PROJECT\MobileApp\backend
$go = "C:\Users\Thienny\go\pkg\mod\golang.org\toolchain@v0.0.1-go1.26.10.windows-amd64\bin\go.exe"
$env:GOTOOLCHAIN="local"; $env:GOPROXY="off"
$env:DATABASE_URL="postgres://postgres:postgres@localhost:5432/temantumbuh?sslmode=disable"
& $go run ./cmd/seed reference
& $go run ./cmd/seed admin -email admin@temantumbuh.local -password <ADMIN_PASSWORD>
& $go run ./cmd/seed demo -password <DEMO_PASSWORD>
```
This creates: reference data (categories, numbers 0-10, letters A-Z, vocabulary, objects, simulation labels, plans "Bulanan" Rp49.000 and "Tahunan" Rp399.000), an admin, demo teacher `guru.demo@temantumbuh.local` (verified) and demo parent `ortu.demo@temantumbuh.local`, plus one consultation service with Mon-Fri 09:00-12:00 availability (`backend/internal/seed/seed.go:94-141,162-199`). Order matters: `demo` needs the admin first.

**Step 3. Backend API [APPROVAL: start server].** Same terminal 2:
```powershell
$env:JWT_SECRET="<any random string of at least 32 characters>"
$env:REDIS_URL="redis://127.0.0.1:6379/0"
$env:STORAGE_DIR="..\.tools\devstorage-tt003"
& $go run ./cmd/api
```
- Expected: warnings that MongoDB, Midtrans and FCM are not configured, then the server listens on `:8080`.
- `STORAGE_DIR` keeps uploads outside the source tree. The default would be `backend\storage` (git-ignored).
- Check, in a third terminal: `curl.exe http://localhost:8080/api/v1/health` should return `{"status":"ok"}`. `curl.exe http://localhost:8080/api/v1/health/ready` should show postgres up, redis up, mongo down, midtrans and fcm not_configured (`backend/internal/app/server.go:76-77,420-442`).

**Step 4. Web [APPROVAL: start dev server; font download or offline fallback; possible generated-file writes].** Terminal 3:
```powershell
cd c:\1.PROJECT\MobileApp\web
$env:API_BASE_URL="http://localhost:8080"; $env:NEXT_TELEMETRY_DISABLED="1"
npm run dev
```
Open **http://localhost:3000** in Edge or Chrome on this computer. Expected: redirect to `/login` with "Selamat datang", email and password fields, a "Masuk" button and a "Daftar sebagai guru" link.
- Log in as the admin and you land on `/admin/dashboard`. Log in as `guru.demo@temantumbuh.local` and you land on `/teacher/dashboard`.
- The demo parent is refused on the web ("Akun orang tua menggunakan aplikasi Android."). That is by design.
- Use `localhost`, not `127.0.0.1`: Next's dev cross-site check only always allows localhost.
- `next dev` may rewrite `web/next-env.d.ts` (git-ignored) and may touch `web/tsconfig.json` and `web/AGENTS.md` if Next decides its defaults are out of date. tt-web found that both already match, so a write is unlikely but not ruled out.
- Stop: Ctrl+C.

**Step 5. Android.** Choose an option in section 5. The quickest one with no downloads is the real phone over USB (option b), which needs one Gradle rebuild **[APPROVAL]**.

## 3. What will not work here, and what the UI shows

| Area | Why | What the user sees |
|---|---|---|
| Buying a material, subscription or consultation | No Midtrans keys: `POST /orders` returns 503 `PAYMENT_NOT_CONFIGURED` (`backend/internal/app/commerce.go:239-240`) | Android checkout shows the server price summary, then an error banner after "Bayar"; no payment page opens. Consultation bookings stay `PENDING_PAYMENT` and can be cancelled. Library, entitlements, teacher earnings, refunds and payouts stay empty. |
| Learning progress and history (Parent) | No MongoDB: session endpoints return 503 `SERVICE_UNAVAILABLE` (`backend/internal/app/learning.go:307-313`) | Learning content still plays (served from PostgreSQL, `backend/internal/app/catalog.go:269-276`). The player shows "Progres sesi tidak tersimpan saat ini."; Beranda shows "Sebagian data belum termuat."; Riwayat Belajar shows an error with "Coba Lagi"; no session summary. |
| Admin simulation statistics | No MongoDB (`learning.go:292-300`) | `/admin/settings` "Statistik simulasi" shows "Gagal memuat data" with retry. Simulation results themselves still work and keep the "Simulasi AI · Mode Demo" label. |
| Push notifications | No FCM | In-app notification list and bell work; nothing is pushed to a phone. |
| Email | Not implemented | Notification preferences show email as unavailable. |
| Marketplace content | The demo seed inserts no material (the comment at `backend/internal/seed/seed.go:162` says it does; the code does not) | Empty marketplace until a teacher uploads a material on the web and an admin approves it. Scenario W-11/W-12/W-19 does exactly that. |
| Web production build | Google Fonts fetch is fatal in `next build` | Not needed: dev mode is used. |

## 4. Localhost and other devices

- `http://localhost:3000` (web) and `http://localhost:8080` (API) work in a browser on **this same computer**. Nothing is exposed to the network by these steps beyond what Windows Firewall already allows.
- The backend binds `:8080` (all interfaces). The web dev server is reached through localhost.
- Opening the web from another device would need the PC's LAN IP, a Windows Firewall inbound rule, and Next's `allowedDevOrigins`. A tunnel would expose the app publicly. Both are out of scope and not set up.

## 5. Android options

| Option | What it takes | Downloads / changes | Works with backend? | Recommendation |
|---|---|---|---|---|
| (a) Emulator | Download `emulator` (~300-400 MB) and `system-images;android-35;google_apis;x86_64` (~1.5-2 GB; lighter: API 30 ~1-1.3 GB). Enable Windows "Windows Hypervisor Platform" (admin, reboot; `HypervisorPresent=False` now, but VT-x is enabled in firmware). Create an AVD, install the existing APK. Disk 8-15 GB (170 GB free). Sizes are estimates. | Downloads + Windows feature + reboot | Yes, unchanged: the APK already points to 10.0.2.2, the emulator's alias for the PC | Viable but heavy. The PC has 7.8 GB RAM: a 2 GB AVD next to the backend, web dev server and browser will be tight. |
| (b) Real phone via USB | Android 8.0+ phone, USB debugging on. Rebuild the APK with `.\gradlew.bat assembleDebug --offline -Ptemantumbuh.apiBaseUrl=http://127.0.0.1:8080` (no file edit; `android/app/build.gradle.kts:16-23`). Then `adb install -r ...app-debug.apk` and `adb reverse tcp:8080 tcp:8080`. Cleartext to 127.0.0.1 is already allowed in debug (`android/app/src/debug/res/xml/network_security_config.xml:5-9`). | One Gradle build (offline, as in TT-002); starts the adb daemon | Yes, while the USB cable is connected | **Recommended:** no downloads, real camera and TTS, light on the PC. |
| (b2) Real phone over Wi-Fi with LAN IP | Same as (b) plus a code change to the debug network security config (owned by `tt-android`), a firewall rule and the LAN IP | Code change + firewall | Yes | Not recommended now. |
| (b3) Existing APK as is on a phone | Copy and install | None | **No:** every call fails ("Tidak ada koneksi internet"); only the login and register forms show | Only useful to see the login screen. |
| (c) No Android preview yet | Web only first | None | n/a | Fine as a first step; add (b) afterwards. |

Commands for (a), for later only (each needs approval): `sdkmanager --sdk_root=<sdk> "emulator" "system-images;android-35;google_apis;x86_64"`, `avdmanager create avd -n tt35 -k "system-images;android-35;google_apis;x86_64"`, `emulator -avd tt35 -memory 2048`, `adb install -r android\app\build\outputs\apk\debug\app-debug.apk`, with `JAVA_HOME=.tools\jdk17` and `ANDROID_HOME=.tools\android-sdk` set per command.

## 6. Claude's real UI abilities in this session

| Ability | Status | Detail |
|---|---|---|
| Open a browser, click, type, scroll | Not available | No browser or Playwright MCP tool is loaded. Playwright is not installed (`web/node_modules` has none; no `%LOCALAPPDATA%\ms-playwright`). |
| Take screenshots of web pages | Not available | Same reason. Available after setup: installing Playwright and a browser build (download, needs approval and is a dev-dependency change in `web/`, owned by `tt-web`), or a browser MCP connected by the human. |
| See or control an emulator / phone screen | Not available | Partially available after setup: once adb is running, `adb exec-out screencap -p` can capture the device screen and `adb shell input` can tap and type, which makes limited hands-on Android testing possible. |
| Call the HTTP API | Available | `curl` exists. API-level checks (health, login, role checks, 503 behaviour) can be automated once the backend runs. These are labelled `Automated`, not manual. |
| Read server logs | Available | From the terminals or background runs started in Phase B. |

Conclusion: web UI testing is **human-assisted** (the human clicks, Claude prepares steps and records results). API checks can be **automated**. Android can become partly hands-on through adb screenshots if option (b) or (a) is approved.

## 7. Draft test scenarios (features confirmed in code)

Method: `Automated` = curl against the API by Claude; `Human-assisted` = the human performs the UI steps and reports; `Hands-on (Claude)` = Claude performs it itself (only via adb, if approved).

| ID | Module | Scenario | Steps | Expected | Method |
|---|---|---|---|---|---|
| API-01 | Backend | Health and readiness | GET `/api/v1/health`, `/api/v1/health/ready` | `ok`; postgres/redis up, mongo down, midtrans/fcm not_configured | Automated |
| API-02 | Backend | Role enforcement | Log in as teacher, call an `/admin/*` endpoint | 403 with the standard error envelope | Automated |
| API-03 | Backend | Payment honesty | As parent, `POST /orders` for a plan | 503 `PAYMENT_NOT_CONFIGURED` | Automated |
| API-04 | Backend | Mongo-down honesty | As parent, `POST /learning/sessions` | 503 `SERVICE_UNAVAILABLE` | Automated |
| W-01 | Web auth | Root redirect | Open `http://localhost:3000` logged out | Lands on `/login` | Human-assisted |
| W-03 | Web auth | Wrong password | Log in with a wrong password | "Email atau kata sandi salah." | Human-assisted |
| W-04 | Web auth | Teacher login | Log in as demo teacher | `/teacher/dashboard`, teacher menu only | Human-assisted |
| W-05 | Web auth | Admin login | Log in as admin | `/admin/dashboard`, admin menu | Human-assisted |
| W-06 | Web auth | Parent refused | Log in as demo parent | "Akun orang tua menggunakan aplikasi Android.", no session | Human-assisted |
| W-07 | Web auth | Role guard | As teacher open `/admin/users` | Redirected to `/teacher/dashboard` | Human-assisted |
| W-09 | Web auth | Logout | Log out from the menu, press Back | `/login`; protected data not shown | Human-assisted |
| W-10 | Web auth | Teacher registration | `/register` with a new email | "Akun menunggu verifikasi admin" | Human-assisted |
| W-11 | Teacher | Create a material | `/teacher/materials` → create → save draft | Draft listed | Human-assisted |
| W-12 | Teacher | Upload and submit | Open draft, upload a small PDF, submit for review | Status changes to review | Human-assisted |
| W-13 | Teacher | Schedule and services | `/teacher/schedule`: add availability | Saved; validation errors shown for bad input | Human-assisted |
| W-18 | Admin | Approve a teacher | `/admin/teachers/[id]` for the W-10 teacher → approve | Status VERIFIED; teacher gets an in-app notification | Human-assisted |
| W-19 | Admin | Approve a material | `/admin/materials/[id]` for the W-12 material → approve | Published; visible in the Android marketplace | Human-assisted |
| W-20 | Admin | Suspend a user | `/admin/users` → suspend, then the user's next request | User sent to `/login?reason=suspended` | Human-assisted |
| W-26 | Admin | Integrations and simulation | `/admin/settings` | "Simulasi AI · Mode Demo" badge and disclaimer; Midtrans/FCM/Mongo not configured; simulation stats error | Human-assisted |
| W-17 | Shared | Notifications | Bell, mark one read, mark all | Unread count updates | Human-assisted |
| AND-01 | Android auth | Register a parent | "Daftar akun baru", valid data | Lands on Beranda "Halo, <name>" | Human-assisted (or Hands-on via adb) |
| AND-05 | Android auth | Demo parent login | `ortu.demo@temantumbuh.local` + demo password | Beranda; on Android 13+ a notification prompt | Human-assisted |
| AND-07 | Android home | Partial data without Mongo | Open Beranda | "Sebagian data belum termuat. / Coba Lagi" | Human-assisted |
| AND-08 | Android learning | Number quiz | Belajar → Angka; wrong then right answer | "Coba lagi, ya", then "Hebat! ⭐"; "Progres sesi tidak tersimpan saat ini." | Human-assisted |
| AND-10 | Android TTS | Audio controls | Play, mute, "Pelan" | Speech, or a text-only notice if no voice | Human-assisted (needs ears) |
| AND-12 | Android simulation | Gesture result | Gerakan Simulasi, allow camera, choose "3 jari", show result | Camera preview with badge; result "3 jari" with the exact disclaimer | Human-assisted |
| AND-14 | Android camera | Permission denied | Deny camera twice | "Izinkan Kamera", then "Buka Pengaturan" | Human-assisted |
| AND-15 | Android marketplace | Browse after W-19 | Marketplace, search, category | Approved material listed | Human-assisted |
| AND-17 | Android checkout | Payment not configured | Material → "Beli" → "Bayar" | Price summary, then PAYMENT_NOT_CONFIGURED banner; no payment page | Human-assisted |
| AND-20 | Android consultation | Booking hold and cancel | Konsultasi → demo teacher → slot → continue; then cancel | Booking PENDING_PAYMENT, then cancelled | Human-assisted |
| AND-23 | Android account | Change password | Ubah Kata Sandi | Logged out; new password works | Human-assisted |
| AND-25 | Android offline | Backend stopped | Stop the API, reopen Belajar | Offline banner with cached categories | Human-assisted |

More candidates are recorded by the module agents (W-02, W-08, W-14 to W-16, W-21 to W-25, W-27, W-28, AND-02 to AND-04, AND-06, AND-09, AND-11, AND-13, AND-16, AND-18, AND-19, AND-21, AND-22, AND-24, AND-26, AND-27); they can be added in Gate D.

## 8. Decisions for the human

| # | Decision | Options | Recommendation |
|---|---|---|---|
| 1 | Go binary | Cached 1.26.10 by full path / install Go 1.26 | Cached 1.26.10 by full path: no install, proven in TT-002 |
| 2 | Database data folder | New `.tools\devdata-tt003` with the archive copied in / reuse `.tools\devdata` | New folder with copied archive: clean data, no download |
| 3 | Seeds | Run `reference`, `admin`, `demo` / only `reference` and register users by hand | Run all three; you choose the two passwords |
| 4 | MongoDB | Stay without / install MongoDB Community (download) | Stay without for now; learning content still works, only progress and history fail |
| 5 | Payments and push | Stay unconfigured / add Midtrans Sandbox keys / FCM | Stay unconfigured; the 503 behaviour is itself a test |
| 6 | Web fonts | Allow the Google Fonts download at dev start / run with fallback fonts | Allow the download (small, only font files, design looks as intended) |
| 7 | Generated files from `next dev` | Allow possible writes to `web/next-env.d.ts`, `web/tsconfig.json`, `web/AGENTS.md`, `web/.next/` | Allow and record any change; nothing else is touched |
| 8 | Android | (a) emulator / (b) phone over USB / (c) later | (b) if you have an Android 8.0+ phone and a USB cable; else (c) first, and (a) later |
| 9 | Claude's UI abilities | Human-assisted only / install Playwright later (download, `tt-web` dev dependency) / connect a browser MCP | Human-assisted now; decide on tooling after the first preview |
| 10 | Marketplace data | Create a material through the UI (W-11, W-12, W-19) / approve a seed change for `tt-backend` | Through the UI: it tests the real flow and needs no code change |

## 9. Problems recorded (not fixed)

| ID | Problem | Location | Owner |
|---|---|---|---|
| F-01 | Demo seed comment promises an approved material; the code inserts none | `backend/internal/seed/seed.go:162` | `tt-backend` |
| F-02 | `seed demo` does not validate the password, so a weak demo password is accepted | `backend/internal/seed/seed.go:163-167` | `tt-backend` |
| F-03 | `android/local.properties` `sdk.dir` uses `c:\1. PROJECT` (with a space); the real folder is `c:\1.PROJECT` (explains TT-002 P-04) | `android/local.properties` | machine-local, `tt-android` |
| F-04 | Debug cleartext allow-list blocks a phone on Wi-Fi (LAN IP) | `android/app/src/debug/res/xml/network_security_config.xml:5-9` | `tt-android` (only if Wi-Fi testing is wanted) |
| F-05 | Nothing loads `backend/.env`; every terminal needs the env vars set by hand | `backend/cmd/api`, `backend/cmd/seed` | documented in CLAUDE.md; run guide in Gate C |
| F-06 | An old Android Studio (Arctic Fox 2020.3.1) is installed and is too old for this project | `C:\Program Files\Android\Android Studio` | environment; do not use |

## 10. Evidence and verification

Main-session status checks (read-only):
- **Windows services:** only `postgresql-x64-18` (Running, port 5433, unrelated, not touched).
- **Ports:** 3000, 5432, 6379, 8080, 27017 and 55432 free.
- **Not on PATH:** docker, mongod, redis, psql, java, adb, emulator.
- **Versions:** Go 1.25.7 on PATH, with cached toolchains 1.26.0, 1.26.3, 1.26.8, 1.26.10 and 1.27.3. Node v24.19.0, npm 11.17.0, adb 37.0.1.
- **Browsers:** Edge and Chrome installed.
- **Env files:** `backend\.env` and `web\.env.local` do not exist. `android\app\google-services.json` does not exist.
- **Hardware:** RAM 7.8 GB, i5-1135G7 (4 cores / 8 threads), VT-x enabled in firmware, `HypervisorPresent=False`, 170 GB free.
- **Embedded PostgreSQL data:** `.tools\devdata\pgdata\PG_VERSION` = 16.

Agent claims checked against code by the main session:
- devstack flags, ports and printed URLs: `backend/cmd/devstack/main.go:23-43`.
- Health routes: `backend/internal/app/server.go:76-77`.
- Required config: `backend/internal/config/config.go:105-110`.
- The demo seed inserts no material: `backend/internal/seed/seed.go`, `func Demo`. The only INSERTs are users, teacher_profiles, consultation_services and teacher_availability.
  - This resolves a disagreement: `tt-android` repeated the comment at line 162; `tt-backend` read the code.
- Learning categories and contents come from PostgreSQL through the cache: `backend/internal/app/catalog.go:61,269-276`.
- Android base URL default: `android/gradle.properties:8`. `local.properties` has only `sdk.dir`.

Not verified (inference):
- That `next dev` falls back to fonts without failing under Turbopack. This comes from the webpack loader source and strings in the SWC binary.
- That the existing APK installs and launches.
- Whether the Windows Hypervisor Platform feature is installed (checking needs admin).
- Emulator download sizes (estimates).
- Whether the old data in `.tools\devdata` contains accounts.
