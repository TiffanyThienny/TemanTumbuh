# TemanTumbuh Screen Guidance

Uses tokens and components from `design-system.md`. Every data screen implements loading (skeleton), empty, and error (with "Coba Lagi") states unless noted. Data and endpoints come from `docs/api/`; this file does not define fields beyond what the UI needs to show. The child never has an account: all learning screens run inside the Parent account and are operated by the parent.

> **Concept revision (2026-11-16, TT-005).** Target state, implementation pending:
> - learning screens are parent-guided (D4);
> - a child learning profile under the Parent ([ADR 0007](../adr/0007-child-learning-profile.md));
> - Object Detection is the only AI feature, and gesture is deprecated ([ADR 0008](../adr/0008-object-detection-only-ai.md));
> - a parent gate before the camera ([ADR 0009](../adr/0009-parent-camera-gate.md));
> - monthly subscription only ([ADR 0010](../adr/0010-monthly-subscription-only.md)).
>
> Screen designs for the child profile, the parent gate and the detection result are not defined yet. They will be added with their implementation tasks. The sections below still describe the current screens, with deprecated parts marked.

## Android (Parent)

Navigation: bottom nav with 5 items (Beranda, Belajar, Toko, Konsultasi, Akun), 48dp+ targets, labels always shown (they truncate at font scale ≥1.3; follow-up recorded in TT-023). On Beranda the notification bell is in the fixed Home header (TT-023); other tab screens keep it in the top app bar. Learning screens (Number, Letter, Vocabulary, Object; Gesture while it is being phased out) hide the bottom nav and use the learning-screen rules in `design-system.md` §6.

### Login / Register
- Centered single column, logo + headlineMedium "Selamat datang", cream background, surface card form.
- Login: email, password (show/hide), primary "Masuk", ghost "Lupa kata sandi?", secondary "Daftar akun baru".
- Register: name, email, password + rule hint, confirm password, terms checkbox; primary "Daftar". Copy states it is a parent account ("Akun untuk orang tua").
- States: inline field errors, submit loading button, error banner for server errors (e.g. "Email atau kata sandi salah").

### Home (Beranda) (TT-023)
- **Fixed header** (not part of the scrolling list): Indonesian date line, time-of-day greeting with the first name as the screen heading, and the bell in a round surface aligned to the content edge. A hairline appears once the list scrolls. Above font scale 1.3 the date is hidden and the greeting uses `titleLarge`. There is no separate "Beranda" app bar.
- **Lanjutkan belajar** (surface panel with a sage circle decoration): the newest session from the four learning categories, showing only real data: "Terakhir …", duration, "x dari y aktivitas tuntas" with a progress bar (only when attempted > 0), the category's parent tip, and one full-width CTA. The art sits beside the text while the text column keeps ≥128dp × font scale; otherwise it is stacked. Other states:
  - first time: sprout illustration and "Mulai dari Angka";
  - history failed to load: honest copy, no first-session claim.
- **Kegiatan belajar**: four drawn illustrations (Canvas, theme colours only, no emoji) on white tiles with a hairline border: Angka abacus + 5, Huruf A/a blocks, Kosakata apel/apple bubbles, Benda ball/block/cup. The grid has 2 columns on phones, 4 on wide screens, and 1 column of horizontal tiles at large font scales; never 3.
- **Compact row groups** (one bordered surface each, not stacked cards):
  - upcoming consultations;
  - "Sesi sebelumnya" (excludes the hero session);
  - "Materi dan langganan": Materi Saya, Toko, and Langganan as an account status ("Belum berlangganan. Kegiatan belajar di aplikasi tetap gratis." or a status badge).
- "Rekomendasi dari guru": a horizontal list, shown only when featured materials exist.
- States: page-shaped skeleton, partial-failure banner, offline banner, full error view.

### Learning hub (Belajar)
- Grid of category tiles (Angka, Huruf, Kosakata, Benda Simulasi; "Gerakan Simulasi" is deprecated, ADR 0008), radius 24, min 120dp tall.
- Locked/paid content shows a lock icon + "Perlu langganan" text; tapping opens a parent-gated sheet, never a direct purchase.
- The Object tile shows the "Simulasi AI · Mode Demo" badge, and so does the Gesture tile while it exists (deprecated).

### Number learning
- Big numeral (learningGlyph) centered, count of objects illustrated below, audio replay (64dp) top-right of the glyph.
- 3–4 answer choices as 64dp+ tiles, prev/next 64dp at bottom, progress dots ("3 dari 10" as text too).
- Feedback per §6 (success flash + "Hebat!", gentle "Coba lagi, ya"). Exit top-left.

### Letter learning
- Same frame as Number: upper + lower case letter, example word + picture ("A untuk Apel"), replay sound.
- Optional trace area (large canvas, thick stroke) with "Ulangi" button; no scoring penalty.

### Vocabulary
- Picture card (radius 24) with learningWord below, replay audio, choices as picture tiles with text labels.
- Swipe or 64dp next/prev; content descriptions name the object.

### Gesture simulation (deprecated)
**Deprecated ([ADR 0008](../adr/0008-object-detection-only-ai.md)):** being phased out. It is still in the app, so keep the rules below while it exists, but design nothing new for it.
- Camera preview (CameraX) full-width radius 24, "Simulasi AI · Mode Demo" badge pinned top of preview.
- Instruction text above ("Tunjukkan 3 jari"), large capture/start button 72dp, permission rationale screen before camera request; denied state with "Buka Pengaturan".
- Result card: "Hasil simulasi: 3 jari" + badge + explanation copy; actions "Coba Lagi" / "Lanjut". Never say "AI mendeteksi".

### Object simulation
**Target state ([ADR 0008](../adr/0008-object-detection-only-ai.md), [ADR 0009](../adr/0009-parent-camera-gate.md)):** the parent gate comes first, then the back camera. The result shows the detected object with its name, bounding box, confidence ("skor simulasi" while simulated) and category, then the linked learning content, teaching instructions and activities. Implementation is pending, and the screen design will be added with the task. Current screen:
- Same as gesture: preview or pick-image option, badge on preview and on result card.
- Result: object picture + learningWord + "Hasil simulasi" wording + replay audio of the word.
- Error state if camera unavailable; fallback "Pilih dari galeri".

### Session summary
- Celebration header (tertiaryContainer, stars icon), "Sesi selesai!" + duration + items practiced.
- List of items with correct/try-again icons + text; simulated items carry the badge.
- Actions: primary "Belajar lagi", secondary "Kembali ke Beranda". No shaming, no streak-loss messages.

### Marketplace list
- Search field + category chips (horizontal scroll), material cards (thumbnail, title, teacher name, price "Rp 25.000" or "Termasuk langganan", owned badge).
- Infinite scroll; empty search: "Materi tidak ditemukan" + "Hapus filter".

### Marketplace detail
- Hero image, title (headlineSmall), teacher row (avatar, name → teacher profile), price, description, content list (lessons count), sample preview.
- Sticky bottom bar: price + primary "Beli" (or "Buka" if owned, "Termasuk langganan" if entitled). Price shown is the server price.

### Library (Materi Saya)
- Tabs: Dibeli / Langganan. List cards with progress bar + "Lanjutkan".
- Offline: show cached items with offline banner. Empty: "Belum ada materi" + "Jelajahi Marketplace".

### Checkout / payment status
- Checkout: order summary card (item, price, total from server), payment method handled by Midtrans; primary "Bayar" with loading lock against double tap.
- After return from Midtrans: full-screen status screen driven by server status only. PENDING: "Menunggu konfirmasi pembayaran" + spinner + "Periksa Status"; PAID: success + "Buka Materi"; FAILED/EXPIRED/CANCELLED: reason + "Coba Bayar Lagi". Copy never claims success from the redirect alone.
- Status announced via live region; order ID shown small for support.

### Subscription
- **Target state ([ADR 0010](../adr/0010-monthly-subscription-only.md)):** monthly plan only, priced per month, renewed by buying again. The annual plan stays visible in the parent's own history but can no longer be bought. Implementation is pending (TT-006); the annual plan is still listed today. Current layout:
- Plan cards side by side (vertically on narrow): name, price/period, benefits list with check icons, recommended plan uses primaryContainer + "Rekomendasi" badge.
- Active plan card: status badge, valid-until date, "Kelola"/renewal info. Cancel flow uses confirmation dialog explaining access until end date.

### Consultation list
- Teacher cards: avatar, name, specialty chips, rating (text + icon), price per session, next available slot; filter chips by topic.
- My bookings tab with booking status badges.

### Consultation teacher profile
- Header (avatar 72, name, specialty, rating), about, certifications, price; reviews list.
- Primary "Pilih Jadwal".

### Consultation booking
- Date strip (7 days, 48dp+ chips), time slots as chips (disabled slots greyed + "Penuh" text), summary card, primary "Lanjut ke Pembayaran" → checkout.
- Slot conflict error: "Jadwal ini baru saja terisi. Pilih jadwal lain." with refreshed slots.

### Notifications
- List grouped by Hari ini / Sebelumnya, unread bar + bold title, icon per type (payment, booking, material, system), relative time.
- "Tandai semua dibaca" in top bar; tap deep-links. Empty: "Belum ada notifikasi".

### Account (Akun)
- Profile header (name, email, edit), sections: Langganan, Riwayat Transaksi, Pengaturan Notifikasi, Bahasa, Bantuan, Kebijakan Privasi, Keluar (destructive text + confirm).
- Transaction history rows with payment status badges.

## Web (Teacher, Admin)

Shell: left sidebar (240px, collapsible), header with page title, search (where relevant), bell, account menu. Content max width 1440, padding 24/32. Tables follow the table + pagination components. Role decides sidebar items; frontend role checks are UX only.

### Login / Register
- Split layout ≥1024px (illustration panel left in primaryContainer, form right); single column below.
- Login: email, password, "Masuk"; role is determined by the server, not chosen by the user.
- Teacher register: name, email, password, phone, specialty; after submit show "Akun menunggu verifikasi admin" state. Admins are not self-registered.

### Teacher dashboard
- KPI cards row (displaySmall numbers): materials published, pending review, upcoming consultations, earnings this month.
- Upcoming consultations list (next 5), recent material review results, quick action "Buat Materi".

### Teacher profile
- Form sections: public profile (photo upload, name, bio, specialty chips), consultation price, payout info (masked, e.g. "•••• 1234").
- Preview card showing how parents see the profile. Verification status badge in header.

### Teacher materials
- Table: title, category, price, status badge (DRAFT/PENDING/APPROVED/REJECTED/UNPUBLISHED), sales, updated date, actions.
- Filters by status; REJECTED rows show reason via expandable row or tooltip-free detail link.

### Teacher create/edit material
- Two-column ≥1280 (form left, preview right), stepper sections: Info, Konten (file uploads with progress + validation), Harga, Review.
- Actions: secondary "Simpan Draf", primary "Ajukan Review". Unsaved changes guard dialog. Upload errors inline per file.

### Teacher consultations
- Tabs: Mendatang / Selesai / Dibatalkan; table with parent name, date/time, topic, booking status, action ("Mulai", "Tandai Selesai").
- Detail drawer with notes. No child personal data beyond what the parent provides in the topic note.

### Teacher schedule
- Weekly calendar grid (time rows × days), availability blocks in secondaryContainer, booked blocks in primaryContainer with label text.
- "Tambah Ketersediaan" dialog (day, start, end, repeat). Keyboard: arrow keys move between cells, Enter opens edit. List view alternative for screen readers/mobile.

### Teacher earnings
- KPI: total, available, pending, paid out. Table of earnings (date, source, gross, commission, net, status). Amounts from server.
- Date range filter, export CSV button.

### Teacher notifications
- Same pattern as Android list, full-width page with filters (Semua/Belum dibaca) and pagination.

### Admin dashboard
- KPIs: active parents, active teachers, revenue (period), pending reviews, pending teacher verifications.
- Charts: revenue trend line, transactions by status bar (each with data table toggle for accessibility). Work queues: "Perlu ditinjau" links.

### Admin users
- Table: name, email, role, status (Aktif/Nonaktif), created date, actions (view, deactivate/activate). Search + role filter.
- Deactivate uses destructive confirm with reason. No child entries exist.

### Admin teachers
- Tabs: Menunggu Verifikasi / Terverifikasi / Ditolak. Detail page with documents preview, approve (primary) / reject (destructive + required reason).

### Admin materials
- Review queue table (PENDING first), detail with content preview + checklist, actions: Setujui, Tolak (reason), Turunkan (UNPUBLISHED, reason). Status history timeline.

### Admin categories
- Simple table (name, slug, materials count, order, active toggle) + "Tambah Kategori" dialog; drag-or-buttons reorder with keyboard-accessible up/down buttons. Delete blocked with explanation if materials exist.

### Admin subscriptions
- Plans table (name, price, period, active, subscribers), plan editor dialog; subscribers table with status badges and filters.
- **Target state ([ADR 0010](../adr/0010-monthly-subscription-only.md)):** the plan editor offers the monthly period only, and the annual plan is shown as inactive. Implementation is pending (TT-006, TT-010); today the editor takes any number of days.
- Price changes show a confirm explaining effect on new vs existing subscribers.

### Admin transactions
- Table: order ID, parent, item, amount, payment status badge, provider (Midtrans), created, updated. Filters: status, date range, type.
- Detail drawer: status timeline from server/webhook events, refund action (destructive confirm + reason) only when allowed by backend.

### Admin consultations
- Table of bookings across teachers with booking status, payment status, schedule; filters; detail drawer with dispute/cancel actions (confirm + reason).

### Admin notifications
- Sent/system notifications log (type, recipient count, delivery channel, status). Compose broadcast form with audience select and preview; confirm before send.
- Delivery channels without configured credentials show "Belum dikonfigurasi" (neutral badge), not success.

### Admin reports
- Report cards (Pendapatan, Penjualan Materi, Konsultasi, Aktivitas Belajar) → report page with date range, summary KPIs, chart + table, export CSV. Simulated-learning metrics are labeled "Sumber: Simulasi".

### Admin settings (incl. simulation config)
- Sectioned page: General, Payment (Midtrans mode Sandbox/Production shown read-only from server; keys never displayed), Notifications (provider status), Commission rates (confirm on change), Simulation.
- Simulation section header carries the "Simulasi AI · Mode Demo" badge; controls: enable/disable object simulation (the gesture toggle is deprecated, ADR 0008, and is still shown until it is phased out), simulated result mode (e.g. random / fixed list), labels list editor, info text "Tidak ada model AI sungguhan yang digunakan pada fase ini."
- Save bar sticky at bottom with "Simpan Perubahan" + unsaved-changes guard; success toast + audit note.
