# UI/UX audit, visual direction and backlog (TT-024, revision 3)

Date: 2026-11-25. Author: main session. Status: **audit and plan only**. No code, schema, API or data was changed. Task: [TT-024](../../.collaboration/tasks/TT-024-product-repositioning-audit-and-plan.md).

## 0. Evidence and limits

| Source | Covers |
|---|---|
| Code reading (Compose screens in `android/.../ui/**`, Next pages in `web/src/app/{teacher,admin}/**`, shared components) | All pages below |
| Device screenshot, Samsung SM-A566B, 2026-11-25 | Android **Belajar** hub only |
| `docs/ui-ux/screenshots/{after,tt-021}/web` | Web **login and register** only |
| `UI_AUDIT.md`, `UI_QA_TT-021.md`, `UI_REDESIGN_REPORT.md` | Earlier findings (TT-020/021) |

**Not visually inspected:** every authenticated web page (Teacher and Admin), and every Android screen except Belajar. TT-023 (Beranda) is built and unit-tested but not yet seen on a device. So the findings below are code-based unless marked 📷. Backlog item **UX-X01** (visual baseline) must confirm them before each implementation task is finalised.

**How to read each row:**
- Problem types:
  - **V** (visual): looks, hierarchy, consistency;
  - **U** (usability): unclear, slow or error-prone;
  - **F** (feature limitation): the feature does not exist yet. That is not a UI defect, so it is designed in its roadmap phase rather than "fixed".
- Priorities:
  - **P0** blocks use or hides the main function;
  - **P1** improves usability and consistency;
  - **P2** is polish.

---

## 1. Parent Android app

| Page | Current state | Problem (type) | User impact | Recommendation | P | Dependency |
|---|---|---|---|---|---|---|
| **Beranda** | Redesigned in TT-023: fixed personal header, "Lanjutkan belajar" from the real last session (time, duration, x of y done), drawn category art (no emoji), compact rows for sessions, consultations and Materi/Toko/Langganan | Not yet seen on a device (V); no child selector or journey summary (F) | Unknown real rendering; the parent cannot pick a child yet | Finish TT-023: device screenshots, responsive and large-font checks, QA, review. The child and journey summary come in Phases C/D | **P0** | None (TT-023) |
| **Belajar hub** 📷 | Top bar "Belajar" plus a second headline "Mau belajar apa hari ini?"; 2×2 full-colour pastel boxes; glyphs "123", "Aa" and emoji 🗣️ 🧸; camera section with emoji 🔍 ✋ tiles | Two headings for one screen (V). Emoji as the main imagery (V). In the screenshot, "Benda Sehari-hari" wraps, so the tiles in a row have different heights (V). Simulation tiles look like learning tiles apart from the badge (U) | Feels generic and inconsistent with the new Home; the demo camera tools can be mistaken for regular lessons | Reuse the TT-023 drawn art (`CategoryArt`) and the tile component; one heading; equal row heights; give the camera simulation its own visual treatment (outlined, with the badge first) | **P1** | None now. Journey content goes into this tab in Phase D |
| **Aktivitas interaktif** (learning player, summary) | Big glyph or picture, TTS controls, 64dp choices, prev/next, progress | `design-system.md` §6 already records that the player is still worded and laid out for the child to tap, against D4 (parent-guided) (U). Pictures are emoji from the reference seed (28 lines in `seed.go`) (V) | The core learning screen contradicts the parent-guided positioning | Re-word and re-lay out for the parent ("Tunjukkan…", "Ajak si kecil…"), keeping the large controls. Replace emoji pictures with illustrated assets **supplied by the editorial team** (K7), not invented | **P1** (copy and layout), **P2** (pictures) | Copy: none. Pictures: editorial assets |
| **Simulasi kamera** (Object, Gesture) | Honest "Simulasi AI · Mode Demo" badge and sheet; preview-only CameraX | Gesture is deprecated, but its entry is as prominent as Object (U) | Draws attention to a feature being phased out | Lower the visual weight of Gesture while it exists (ADR 0008); no new gesture work | **P2** | None |
| **Toko** (Marketplace list) | The top-bar title is "Marketplace" while the tab is "Toko" (TT-022 kept the screen title); search, filter sheet, product grid with cover placeholders | Title and tab mismatch (V/U). Every product looks the same, with no offer type (F, Phase E) | Mixed vocabulary; later, packages and individual materials would be indistinguishable | Align the screen title with the glossary decision (Phase B). Prepare an offer-type label slot on the product card, shown only when the backend sends the type | **P1** | Glossary (B); offer types (E) |
| **Detail materi** | Cover, title, price, teacher, description, buy/download CTA by `access` | No age, objectives or guidance (F, Phase C) | The parent cannot judge fit for the child | After TT-008: a "Cocok untuk usia", "Tujuan belajar" and "Cara mendampingi" block, plus a clear included-contents list | **P1** | TT-008 (C) |
| **Koleksi Guru / Paket TemanTumbuh** | Do not exist | — (F) | — | Designed in Phase E: a collection page (chapters for individual purchase plus the package price), and a package page with a distinct "Paket TemanTumbuh" identity | P1 (Phase E) | ADR 0014 Phase 2; R2 for curated |
| **Konsultasi** (list, teacher profile, booking, my bookings, detail) | Complete flow; 11 card usages in `ConsultationScreens.kt` | Card stacking for lists that could be row groups (V); price, duration and conditions are spread across screens (U, to confirm visually) | Heavy screens; harder comparison between teachers | Row-group lists, and a consistent "harga · durasi · ketentuan" summary on the service and the booking | **P2** | None (credits UI later, Phase G) |
| **Profil anak** | Does not exist | — (F) | — | Phase C: profiles under Akun (nickname, birth year, needs), a child switcher on Beranda and Belajar, and the age-8 notice (ADR 0007) | P0 within Phase C | TT-007 |
| **Progres dan riwayat** (history, session summary) | Card per session; summary of attempted/completed items and duration | Not grouped by date; per account (V/F) | Hard to see a learning rhythm | Phase F: per child, grouped by day, calendar, notes. Now: optional grouping by day using the existing data | **P2** (now), P1 in F | TT-007; progress ADR (F) |
| **Akun** | List groups: Pembelian, Belajar & konsultasi, Pengaturan | Consistent (no issue); later it needs child profiles | — | Add "Profil anak" in Phase C | P2 | TT-007 |
| **Langganan** | Current-plan card (primaryContainer) plus plan list from the API, **including the annual plan** while it is sellable | Shows a plan that contradicts ADR 0010 (C1) (U); benefits copy is not tied to the K4 lists | Parents may buy a plan whose benefits will change | After the C1 decision: show only sellable plans and the real benefits; no promises of credits or discounts before Phase G | **P1** | C1 decision; Premium ADR |
| **Checkout / status pesanan / riwayat transaksi** | TT-022 safe launch, honest 503 without Midtrans | Card-per-order list (V) | Minor | Row group for history | P2 | None |
| **Login / Daftar** | Warm Nature form, brand mark | The brand mark uses the emoji 🌱 (`AuthScreens.kt:248`) (V) | First impression relies on an emoji | Reuse the drawn sprout (`SproutArt`) as the brand mark | P2 | None |
| **Notifikasi** | Unread indicator, deep links | — | — | Keep | — | — |

**Cross-cutting (Android):**
- emoji in the hub, the auth screens and the learning content;
- a top-bar title followed by a second headline on several first-level screens;
- card stacking in commerce and consultation;
- only Belajar and the TT-023 code checked visually so far.

---

## 2. Teacher web dashboard

| Page | Current state | Problem (type) | User impact | Recommendation | P | Dependency |
|---|---|---|---|---|---|---|
| **Dashboard** | A verification banner; 2 grids of 3 `StatCard`s; cards "Konsultasi mendatang" and "Aktivitas terbaru" | One tile is permanently empty ("Pendapatan bulan ini", `value={null}` with an unavailable reason) (V/U). A generic stat-grid template with no "what to do next" (U) | The teacher sees numbers but not the actions (drafts to submit, rejected materials to fix, unverified profile) | A task-first layout: "Perlu tindakan" (rejected or draft materials, verification, upcoming sessions), then one compact KPI row of 3–4 real numbers. Remove or replace the empty tile with a link to Pendapatan | **P1** | None (the monthly figure needs the backend; until then, no tile) |
| **Manajemen materi** (list) | Table with status badges, empty state | No status counts or quick filters (U); no thumbnails (V) | Slower to find what needs attention | Status filter tabs with counts (from the existing list), a small cover thumbnail | P2 | Counts may need the backend; otherwise client-side per page |
| **Form buat/ubah materi** | 4 stacked numbered sections: Informasi dasar, Konten dan berkas, Harga dan akses, Kategori dan usia | "Kategori dan usia" comes last and has no age field (copy says 3–6) (U/F). "Harga akhir dan komisi dihitung oleh server" with no breakdown (U, C7) | The teacher prices without seeing their estimated earnings; category is chosen after price | Reorder: Informasi dasar → Kategori, usia dan tujuan → Konten dan berkas → Harga dan akses. Show the price breakdown "Harga jual · potongan platform · estimasi pendapatan" (K2) once the backend exposes it. Age, objectives and parent guidance fields come from TT-008 | **P1** | Reorder: none. Fields: TT-008. Breakdown: C7 (contract) |
| **Koleksi dan paket guru** | Does not exist | — (F) | — | Phase E: collection list, create or edit (pick own approved materials, order, description, age, objectives, proposed bundle price), submission status, versions (ADR 0014 §4a) | P1 (Phase E) | TT-018 Phase 2 |
| **Pendapatan dan pencairan** | StatCards, tabs, paginated tables (TT-022) | The commission per sale is not explained in plain words (U) | Teachers question their net amount | A one-line explanation, plus per-row gross · commission · net in the same terms as the form (K2) | P1 | None for copy; the rate display may need C7 |
| **Jadwal dan konsultasi** | Schedule with cards, a table and tabs; consultation table | Not visually verified; tabs and cards mixed (V, to confirm) | — | Confirm in UX-X01, then align with the shared table and toolbar | P2 | None |
| **Profil guru** | Long single form | The vision mentions competencies; the current fields need checking against that (F/U) | Parents see little about expertise | Group the fields (identity, expertise, documents); competencies only if the backend has them (otherwise backend design first) | P2 | Possibly the backend |

---

## 3. Admin web panel

| Page | Current state | Problem (type) | User impact | Recommendation | P | Dependency |
|---|---|---|---|---|---|---|
| **Dashboard** | 2 StatCard grids (7 tiles) including a permanently empty "Total materi"; cards "Perlu ditinjau" and "Aktivitas admin terbaru" | Empty tile (V/U); numbers before the work queue (U) | The operational queue is not the first thing seen | Queue first ("Perlu ditinjau": teachers, materials, refunds, reports, each with a count and a link), then real KPIs; no empty tiles | **P1** | None |
| **Pengguna dan guru** (lists, details) | Tables, detail cards, suspended banner (TT-022), teacher verification | Fine; detail pages use 3 stacked cards (V, minor) | — | Keep; align the detail layout (summary header plus sections) | P2 | None |
| **Moderasi materi** (list, detail) | Table plus a detail with a reject reason | A preview of files beside the decision is unclear (U, to confirm) | Slower, riskier moderation | Two-pane detail: preview / metadata on the left, decision panel (approve / reject with reason, consequence text) on the right | P1 | None (confirm in UX-X01) |
| **Manajemen Learning Journey** | Does not exist | — (F) | — | Phase D: journey list, editor (themes → steps: objective, parent guidance, optional materials, reflection prompt, next step), draft → review → publish with the audit log, preview as the parent | P0 within Phase D | Learning Journey ADR |
| **Manajemen Paket TemanTumbuh** | Does not exist | — (F) | — | Phase E after ADR 0014 R2: curated bundle editor with cross-teacher material picker, version and price, allocation preview | P1 (Phase E) | R2, C4 |
| **Kategori dan tujuan pembelajaran** | Categories page with tabs (learning / marketplace) | No age groups or objectives (F) | — | Phase C: age-group management (ADR 0011) next to categories | P1 (Phase C) | TT-008 |
| **Konten belajar** (`/admin/content`) | Learning content list with tabs | Pictures are emoji strings (V, content) | Inconsistent with the illustration direction | Asset field and upload when editorial assets exist | P2 | Editorial assets; possibly the backend |
| **Transaksi dan komisi** | 447-line page with 4 tabs (orders, refunds, payouts, …), paginated | Very long page; actions and consequences per tab need visual confirmation (U) | Risk of mistakes in financial actions | Confirm in UX-X01; consider sub-routes per tab; keep confirmations with consequence text | P2 | None |
| **Langganan** | Plans and subscriptions tables | The annual plan is still managed and sold (C1) (U) | Inconsistent with ADR 0010 | After C1: mark the annual plan as inactive in the UI per the decision | P1 | C1 |
| **Konsultasi dan laporan** | Tables, report stat cards | Fine (to confirm visually) | — | Align with the shared table and toolbar | P2 | None |

---

## 4. Visual direction (keeps Warm Nature, ADR 0016; no token change proposed)

**One identity.** All three platforms share:
- the same palette, Nunito, radius and spacing scale, icon set, and illustration language;
- the same terms (glossary, Phase B).

### 4.1 Illustration and icons
- **One illustration system:** shapes drawn in theme colours with soft silhouettes, as established in TT-023 (`HomeArt.kt`: abacus, letter blocks, word bubbles, everyday objects, sprout).
- New art follows the same rules:
  - theme colours only;
  - flat with at most one highlight;
  - no outlines thicker than 2dp;
  - decorative and without semantics.
- **No emoji** in navigation, tiles, headers or brand marks. Emoji in learning content are replaced only by editorial assets.
- **Icons:** Material icons plus the existing `ic_tt_*` vectors, one style (filled), sizes from `TtIconSize` and the web `icon.tsx`. No mixing in other icon sets.

### 4.2 Hierarchy and composition
- **One heading per screen:**
  - Android: a first-level screen uses either the top bar title or a page heading, not both;
  - web: one `h1` per page (`PageHeader`).
- **Cards only for objects you can act on** (a material, a learning tile, a hero). Lists of records use row groups (a hairline-bordered surface with dividers), and grouped settings use list groups.
- **No decorative numbers:**
  - a KPI appears only if it is real, current and actionable;
  - no permanently empty tiles;
  - a value that is not available yet is a link or a note, not a card.
- **Depth:**
  - hairline borders before shadows;
  - shadow level 1 at most for raised surfaces, level 3 for dialogs;
  - no gradients on surfaces, text or controls.
- **Colour with purpose:**
  - a pastel container marks a category or a status;
  - large areas stay cream or surface;
  - Terracotta decor stays decoration-only.

### 4.3 Platform character (same identity, different density)

| | Parent app | Teacher dashboard | Admin panel |
|---|---|---|---|
| Tone | Warm, encouraging, playful **only** in learning areas | Professional workspace, supportive | Calm, operational |
| Layout | One hero per screen, generous touch targets, illustrated learning tiles | Task-first: "Perlu tindakan", then KPIs; progressive forms | Queue-first; table-first lists; two-pane details for decisions |
| Density | Low–medium | Medium | High (`bodyMedium` 14px) |
| Illustration | Yes (learning, empty states) | Empty states only | Empty states only |

### 4.4 Typography (existing scale)
- **Android:**
  - screen heading `headlineSmall` (once per screen);
  - section `titleLarge`;
  - card or tile title `titleMedium` (ExtraBold for learning tiles);
  - row title `titleSmall` with a `bodySmall` muted meta line;
  - body `bodyMedium`/`bodyLarge`.
- **Web:**
  - `PageHeader` h1;
  - section `text-base font-semibold`;
  - table text 14px;
  - hints `text-xs text-muted`.
- No other sizes outside the tokens.

### 4.5 Interaction states (every interactive component)

| State | Rule |
|---|---|
| Pressed / hover | Ripple (Android) or hover tone (web); optional scale 0.97 on large tiles, off with reduced motion |
| Focus | Web: 2px `focusRing`, visible on every control. Android: a TalkBack focus order that follows reading order |
| Disabled | `disabledContainer` / `disabledText`, plus the reason when it is not obvious ("Lengkapi file utama dulu") |
| Loading | A skeleton in the page's shape for first load; an inline spinner in the button for actions; never a blank screen |
| Empty | Illustration or icon, a one-line reason, one relevant action |
| Error | Plain cause plus "Coba Lagi"; cached content stays visible with a banner |
| Success | A short toast or snackbar, or an inline confirmation; financial and destructive actions show the outcome |
| Offline (Android) | Info banner plus cached data |

---

## 5. UI/UX backlog

Each item becomes its own task (one platform and one page group per task), with dependencies, acceptance criteria and the QA/review rules of `HANDOFF_PROTOCOL.md` §3. A UI change always gets a `tt-reviewer` review.

| ID | P | Platform · pages | Work | Phase | Depends on | Acceptance (summary) |
|---|---|---|---|---|---|---|
| **UX-A01** | P0 | Android · Beranda | Finish TT-023: device screenshots (top, categories, after scroll), fixes, small and large screens, font scale 1.3/2.0, QA, review | A | Device connected | All TT-023 criteria; screenshots in `docs/qa/` |
| **UX-X01** | P0 | All · visual baseline | Screenshot every authenticated screen: Android on the device; web with test accounts at 360 / 768 / 1280. Confirm or adjust this audit | A/H | Device. Web test accounts: an existing account with its password from the human, or a `seed demo` into `temantumbuh_demo` (**needs approval**) | A dated screenshot set; audit rows marked confirmed or changed |
| **UX-P01** | P1 | Android · Belajar hub, Login | Drawn art instead of emoji (reuse `CategoryArt`, `SproutArt`), one heading, equal tile heights, distinct simulation section | H | UX-A01 (reuses its components) | No emoji in UI chrome; screenshots; tests green |
| **UX-P02** | P1 | Android · learning player, summary | Parent-guided wording and layout (D4, `design-system.md` §6), keeping the 64dp controls and TTS | H | None (copy and layout only) | §6 rules met; no behaviour change to sessions or events |
| **UX-P03** | P1 | Android · Toko, detail | Title per glossary; product-card offer-type slot (hidden until the backend sends it) | B → H | Glossary (B) | Consistent naming; no fake labels |
| **UX-P04** | P1 | Android · Langganan | Show only sellable plans and real benefits | H | C1 decision | No plan or benefit shown that cannot be bought or delivered |
| **UX-P05** | P2 | Android · Konsultasi, riwayat transaksi, riwayat belajar | Row groups instead of card stacks; price, duration and conditions summary; history grouped by day | H | None | Screenshots; no flow change |
| **UX-P06** | P2 | Android · learning content pictures | Replace emoji pictures with editorial illustrations | H | Editorial assets; maybe a content-asset field | Assets from editorial only |
| **UX-T01** | P1 | Teacher · Dashboard | Task-first layout, max 3–4 real KPIs, no empty tile | H | None | No permanently empty tiles; "Perlu tindakan" uses existing endpoints only |
| **UX-T02** | P1 | Teacher · material form | Reorder sections; earnings explanation copy; breakdown placeholder hidden until the backend provides it | H (+C, +C7) | Reorder: none. Fields: TT-008. Breakdown: C7 | No client-side price or commission math |
| **UX-T03** | P1 | Teacher · Pendapatan | Plain explanation of gross · commission · net per row | H | None (rate display: C7) | Same terms as the form |
| **UX-T04** | P2 | Teacher · materials list, schedule, profile | Status tabs with counts, thumbnails, grouped profile form | H | Counts may need the backend | Confirmed in UX-X01 first |
| **UX-D01** | P1 | Admin · Dashboard | Queue-first, no empty tile | H | None | Every queue item links to its filtered list |
| **UX-D02** | P1 | Admin · material moderation detail | Two-pane review with a consequence-aware decision panel | H | None | Confirmations state the consequence |
| **UX-D03** | P1 | Admin · Langganan | Annual-plan state per C1 | H | C1 | Matches ADR 0010 / Premium ADR |
| **UX-D04** | P2 | Admin · transactions, users/teachers detail, reports | Sub-navigation for long pages; consistent detail header | H | UX-X01 | Confirmed visually first |
| **UX-S01** | P1 | All · states and components | Audit and fix loading, empty, error, success, disabled and offline per §4.5 on existing screens; shared components only | H | UX-X01 | State matrix filled per screen |
| **UX-S02** | P1 | All · accessibility | WCAG AA re-check after the changes: contrast, focus, TalkBack/keyboard order, font scale 2.0, 320px | H | After each UX item | Report in `docs/qa/` |
| **UX-C01** | P0 (in C) | Android · child profiles, switcher | Profiles in Akun, switcher on Beranda and Belajar | C | TT-007 | ADR 0007 rules visible (birth year only, age notice) |
| **UX-C02** | P1 (in C) | Teacher · form fields; Admin · age groups; Android · detail "Cocok untuk usia / Tujuan / Cara mendampingi" | Guidance UI | C | TT-008 | Fields only as the API defines them |
| **UX-J01** | P0 (in D) | Android · Belajar journey, Beranda today-step | Journey map (themes → steps), step screen (objective, how to guide, optional material, reflection), next step | D | Journey ADR, C | Every step doable without a purchase (C3); no invented content |
| **UX-J02** | P0 (in D) | Admin · journey authoring | Editor, review, publish, parent preview | D | Journey ADR | Audit log on publish |
| **UX-M01** | P1 (in E) | Android · Toko offer types, collection and package pages | Distinct presentation of Materi Satuan / Koleksi Guru / Paket TemanTumbuh | E | TT-018 Phase 2 (R2 for packages) | Prices only from the backend |
| **UX-M02** | P1 (in E) | Teacher · collections | Collection management | E | TT-018 Phase 2 | Own approved materials only |
| **UX-M03** | P1 (in E) | Admin · curated packages | Curated editor | E | R2, C4 | Allocation preview from the backend |
| **UX-F01** | P1 (in F) | Android · progress per child | Calendar, notes, reflections, next activity, basic vs Premium reports | F | Progress ADR, C, D | No figures without recorded data; no clinical claims |
| **UX-G01** | P1 (in G) | Android · Premium, credits | Plan comparison, credit balance and use | G | Premium and credits ADRs | Benefit shown only when available |

### Recommended order
1. **UX-A01** (TT-023), then **UX-X01** (visual baseline), so the remaining work rests on screenshots, not code reading.
2. **UX-T01 + UX-D01** (dashboards, no dependencies, high visibility for teachers and admins) and **UX-P01** (Belajar hub, reusing TT-023 art).
3. **UX-P02** (parent-guided player: the core positioning).
4. **UX-T02 + UX-T03** (pricing clarity under the commission model).
5. **UX-S01, UX-S02**, then the P2 items.
6. After decisions: **UX-P04 / UX-D03** (C1), **UX-P03** (glossary).
7. Feature UX (C01/C02, J01/J02, M01–M03, F01, G01) inside their phases.
