# TT-024: Product repositioning: audit and plan (Phase 1 and 2)

- **Status:** IN_REVIEW (revision 3 delivered 2026-11-25, UI/UX audit added; documentation and planning only; waiting for the human's instruction before any implementation)
- **Assigned:** main session
- **Created:** 2026-11-25

## Objective
Audit the repository against the new product vision ("parent-assisted early learning platform for children aged 3–6"; five pillars: Learning Journey, Learning Marketplace, Interactive Learning, Learning Progress, Teacher Consultation; Free / Premium Monthly / Premium Yearly), record the human's product decisions, list the conflicts with recorded decisions and with the code, and plan the roadmap with dependencies and acceptance criteria.

## Scope
- In: audit (§1–3), decisions (§4–5), affected ADRs (§6), open conflicts (§7), IA (§8), roadmap (§9), next tasks (§10), open questions for the human (§11).
- Out: **no change to source code, schema, API, migrations, seeds or data. No ADR is written or edited in this task.** ADRs are written later, one task each, after the human approves their content (protocol §7). Old decisions are never edited silently: every change below is recorded as a supersession to be written in a new ADR.

## Files allowed to modify
This task file, `.collaboration/TASK_BOARD.md` and `docs/ui-ux/UI_UX_AUDIT_TT-024.md` (new, revision 3).

## Non-negotiable principles (human, 2026-11-25)
1. TemanTumbuh is not just a PDF marketplace or a materials shop.
2. Learning Journey is the core product differentiator.
3. The Parent is the main user and guides the child's learning.
4. The child benefits from the learning; the child is not a user account.
5. Target age: 3–6 years.
6. Learning always has guidance, objectives, activities and progress.
7. Teachers provide materials and consultation services.
8. Admins run the platform and curate the Learning Journey.
9. Existing payment, entitlement, refund, payout, commission and consultation flows stay as they are until a change is decided.
10. No new feature is implemented on an assumption that was not approved.

---

## 1. Repository and current product (what exists today)

| Area | Stack | State |
|---|---|---|
| `backend/` | Go + Gin, PostgreSQL (31 tables, one migration `0001_init`), MongoDB (learning sessions/events), Redis cache, Midtrans Sandbox, FCM outbox | Working. The API binary is replaced only with approval; migrations run only through `seed migrate` (ADR 0015) |
| `android/` | Kotlin + Compose, MVVM, manual DI, Room, DataStore, CameraX (preview only), TTS | Parent app. Bottom nav (5): Beranda · Belajar · Toko · Konsultasi · Akun |
| `web/` | Next.js 16 BFF, Tailwind v4 | Teacher (dashboard, materials, create, earnings, schedule, consultations, profile, notifications); Admin (dashboard, users, teachers, materials, content, categories, transactions, subscriptions, consultations, reports, settings, audit logs, notifications) |
| Design system | Warm Nature (ADR 0016): `docs/design/design-system.md`, `tokens.md`, Nunito | Shared tokens on Android and web (TT-020/021) |

### Pillars vs code

| Pillar | What exists | Gap |
|---|---|---|
| **A. Learning Journey** (core) | Nothing. In-app learning is four flat categories (`learning_contents`: NUMBER, LETTER, VOCABULARY, OBJECT) played as sessions stored in MongoDB | The whole domain is missing: themes, objectives, ordered activities, parent guidance, linked materials, reflection, next step, journey progress. An age-based journey needs a child age (ADR 0007, not built) and age groups (ADR 0011, not built) |
| **B. Marketplace** | Individual materials (paid, or subscription-eligible), catalogue search and filters (category, type, language, price), detail, Midtrans purchase, library, monthly subscription. `materials` has no age, objectives or topic fields; the format is `material_type` (PDF, VIDEO, AUDIO, IMAGE, WORKSHEET) | Teacher collections, Admin bundles and trial are designed but not built (ADR 0014, TT-018 Phase 2a/2b). There is no "Paket TemanTumbuh" (curated across teachers) concept |
| **C. Interactive Learning** | Numbers, letters, vocabulary, objects with TTS; Object and Gesture camera **simulation**, honestly labelled (gesture deprecated, ADR 0008) | No colours or shapes content. Real Object Detection needs TT-014 approval |
| **D. Learning Progress** | Session history per Parent account (not per child), session summary (attempted/completed items, duration) | No child link, calendar, parent notes, reflections or "next activity" |
| **E. Consultation** | Teacher profiles, services, availability, slot hold (ADR 0004), Midtrans payment, history, no-show window (ADR 0005), reviews | Mostly complete; no consultation credits |
| **Business model** | Commission: the teacher sets `price` (what the parent pays); the platform keeps `commission_rate_bps` (default 2000 = 20 %) at fulfilment (`backend/internal/app/commerce.go:536`). Plans: monthly **and annual are still sellable in code** (TT-006 "disable annual" never done) | Premium Yearly benefits, consultation credits, Premium discounts and advanced reports do not exist |

### Features that must be preserved
Auth, registration hardening and token revocation (ADR 0015 R-01); Midtrans flow and monotonic payment states (ADR 0003); entitlements; refunds, payouts, commissions; consultation holds and no-show window (ADR 0004/0005); notifications and outbox; honest AI simulation labelling (ADR 0008); Warm Nature tokens (ADR 0016); TT-022 wording ("Toko", "Pencairan", "Pengembalian Dana").

## 2. UI/UX audit (revision 3): summary
The full audit is in **[`docs/ui-ux/UI_UX_AUDIT_TT-024.md`](../../docs/ui-ux/UI_UX_AUDIT_TT-024.md)**. It covers 3 platforms and, per page, the current state, the problem type, the user impact, a recommendation, a priority and the dependency. It also holds the visual direction and the backlog UX-A01 … UX-G01. It keeps visual (V), usability (U) and feature-limitation (F) problems apart: a page is not judged "bad" for lacking an unbuilt feature.

**Evidence limit:** the findings are code-based. Only the Android Belajar hub (device screenshot) and web login/register were seen visually. Backlog item **UX-X01** (visual baseline) confirms the audit before each implementation task is finalised. Web screenshots need test accounts: an existing account with its password from the human, or `seed demo` into `temantumbuh_demo` with approval.

Pages that need the most work (existing features, not missing ones):

| # | Page | Why | P |
|---|---|---|---|
| 1 | Android **Beranda** (TT-023) | Built but never seen on a device | P0 |
| 2 | Android **learning player** | Still worded and laid out for the child, against D4 (parent-guided); emoji pictures | P1 |
| 3 | Android **Belajar hub** 📷 | Emoji imagery, double heading, uneven tiles, simulation looks like lessons | P1 |
| 4 | Teacher **Dashboard** / Admin **Dashboard** | Generic stat grids with a permanently empty tile; no "what needs action" | P1 |
| 5 | Teacher **material form** | Category and age come last; no earnings breakdown (commission model, K2) | P1 |
| 6 | Android **Langganan** / Admin **Langganan** | The annual plan is shown and sellable against ADR 0010 (C1) | P1 |
| 7 | Admin **material moderation** | Decision and preview not side by side (to confirm visually) | P1 |

## 3. Backend limitations relevant to the vision
1. No child profile, so there is no age-based recommendation and progress is per account (TT-007).
2. No age groups and no learning-objective or guidance fields on materials or learning content (TT-008 / ADR 0011).
3. No collections or bundles (TT-018 Phase 2, ADR 0014).
4. No Learning Journey model, API or Admin authoring.
5. No storage for parent notes or reflections (child-related personal data; ADR 0007 deletion rules apply).
6. No consultation credits and no Premium price rules (both touch payment and commission, which are protected contracts).
7. The annual plan is sellable in code, against D9 (TT-006 never done).

---

## 4. Decision record (human, 2026-11-25)

| # | Decision | Detail |
|---|---|---|
| **K1** | **Premium Yearly is part of the target product.** It changes ADR 0010 (monthly only, annual disabled); it is **not** enabled in code now | Target consultation benefit: Monthly = 1 credit per monthly period; Yearly = **3 credits in total over 12 months** (not 3 per month). Usage rules, validity, teacher compensation, cancellation and no-show must be designed before implementation |
| **K2** | **Keep the commission model.** No markup in this phase | The teacher sets the price; the parent pays the shown price; the platform takes the commission under the current rule; the teacher receives the rest. No change to transaction, refund, payout or commission calculations. Markup may be evaluated later as a separate business decision |
| **K3** | **Three Marketplace offer types**, each distinct | (1) **Materi Satuan**: one material. (2) **Koleksi Guru** (Paket Guru): materials of one teacher; the parent buys items individually or the whole collection at the package price. (3) **Paket TemanTumbuh**: curated by the TemanTumbuh team, may combine several teachers' materials by theme or learning goal. Paket TemanTumbuh must be distinguished from Koleksi Guru in ownership, curation, revenue sharing and commission. A `CURATED` scope is **approved for consideration**, not for implementation, until its business rules and transaction impact are written |
| **K4** | **Free vs Premium.** A child's basic learning needs and a parent's ability to guide are never fully locked behind Premium | **Free:** free materials; buying individual materials at the normal price; basic Learning Journey; parent guidance for activities; activity history and basic progress. **Premium:** catalogue or materials that are explicitly part of the Premium benefit; fuller development reports; insights and advanced learning recommendations; other benefits that are business-validated. Premium never makes every Marketplace material free; individually purchased materials stay accessible after a subscription ends |
| **K5** | **Premium material discounts deferred** | Before any discount: teacher consent, who funds it (teacher or platform subsidy), and its effect on teacher earnings and commission. Teacher earnings are never reduced unilaterally |
| **K6** | **Consultation credits deferred** | Target recorded (K1). Before implementation: eligible teachers, eligible consultation types, validity, cancellation, no-show and credit-return rules, teacher compensation |
| **K7** | **Learning Journey content is created, managed and curated by the TemanTumbuh editorial team through Admin** | Content must fit ages 3–6 and have a clear objective, parent instructions, a sensible activity order, a simple evaluation or reflection, and a next-activity recommendation. The implementer never writes or assumes validated pedagogical content. **System capability** (models, Admin authoring, publishing) is separated from **content production and validation** (editorial process, outside code) |
| **K8** | **TT-007 (Child Profile) and TT-008 (Age Groups & Material Guidance) are foundations** | They may proceed as design and implementation planning. Every schema, migration or data change goes through its own task and approval |
| **K9** | **Finish TT-023 first** as the interim Home | Visual verification, responsive check, consistent components and navigation, no regressions, QA and review documented; not DONE on implementation alone |
| **IA** | **Keep 5 bottom-nav tabs** | See §8. The 5 pillars are product capabilities, not tabs |

## 5. Decision classification

✅ = applies. "Approval" = an implementation approval (task, scope, and for schema or data a separate go-ahead).

| Item | Approved as product direction | Needs business validation | Needs an ADR | Needs implementation approval |
|---|---|---|---|---|
| K1 Premium Yearly | ✅ | ✅ price, renewal, credit rules | ✅ supersedes ADR 0010 in part | ✅ |
| K1/K6 Consultation credits (1/month, 3/year) | ✅ (target benefit) | ✅ eligibility, validity, cancellation, no-show, return, teacher compensation | ✅ new | ✅ |
| K2 Keep commission | ✅ (no change) | — (markup is a possible future evaluation) | — (ADR 0014 §6 stays) | — (no implementation) |
| K2 Teacher price breakdown in the UI (price · platform commission · estimated earnings, read from the backend) | ✅ | — | — | ✅ (UI task; the backend may need a read-only rate field, see §7 C7) |
| K3 Materi Satuan | ✅ (exists) | — | — | — |
| K3 Koleksi Guru | ✅ | — (rules in ADR 0014) | — (ADR 0014 accepted) | ✅ (TT-018 Phase 2a/2b) |
| K3 Paket TemanTumbuh (`CURATED`) | ✅ (concept) | ✅ curation, teacher consent, revenue split, commission rate, refund | ✅ ADR 0014 revision R2 or a new ADR | ✅ |
| K4 Free vs Premium boundary | ✅ (principle and lists) | ✅ concrete feature list for "laporan lengkap" and "insight" | ✅ (in the Premium ADR; CLAUDE.md product rule updated after it) | ✅ |
| K5 Premium discounts | deferred | ✅ | ✅ | ✅ |
| K7 Journey content owned by editorial / Admin | ✅ | ✅ editorial workflow (who reviews, validation criteria) | ✅ (Learning Journey ADR) | ✅ |
| K8 TT-007 Child Profile | ✅ (ADR 0007 accepted) | — | — (ADR 0007), possibly an addendum for progress linking (§7 C5) | ✅ schema, API, migration |
| K8 TT-008 Age groups and material guidance | ✅ (ADR 0011 accepted) | — | — (ADR 0011) | ✅ schema, API, migration |
| K9 Finish TT-023 | ✅ | — | — | ✅ already in progress (UI only) |
| IA: 5 tabs | ✅ | — | — (documented in `docs/architecture/`, Phase B) | ✅ (UI tasks) |

## 6. ADRs affected

| ADR | Effect | Action (each in its own task, after the human approves the text) |
|---|---|---|
| 0010 Monthly subscription only | K1 reverses "annual disabled" as a **target** | New ADR **"Premium plans and benefits"** (Monthly, Yearly, Free vs Premium K4, credits as a target, manual renewal unless decided otherwise). It marks 0010 *partly superseded* in its status line, with the text kept as history (same pattern as ADR 0002 → 0007). Until it is accepted, ADR 0010 stays in force |
| 0014 Access model | K3 adds Paket TemanTumbuh | **Revision R2 of ADR 0014** (or a new ADR referencing it): `CURATED` scope, Admin curation, teacher consent, allocation and commission per material, refund. Keeps §5–§8 unchanged for the existing scopes |
| 0014 §4a "promotions deferred" | K5 confirms the deferral | No change now; a future **Premium discounts** ADR |
| 0003 Midtrans, 0004 holds, 0005 no-show | K6 credits must coexist with paid bookings, holds and no-show release | Future **Consultation credits** ADR; it references 0003/0004/0005 and supersedes nothing in them |
| 0007 Child profile | Progress per child (Phase F) links sessions and reflections to a profile | **Addendum or new ADR "Child progress data"**: placement (reflections and notes in PostgreSQL; sessions stay in MongoDB with a `child_id`), deletion and anonymisation (ADR 0007 rules), Premium reports (K4) |
| 0011 Age groups and guidance | Used by Journey and Marketplace filters | No change; implemented by TT-008 |
| — (new) | Learning Journey (K7) | New **"Learning Journey"** ADR: data model (journey, theme, step, objective, parent guidance, optional material links, reflection prompt, next step, per-child progress), PostgreSQL placement, Admin authoring and publishing workflow (draft → review → published, audit log), free and Premium split (K4), and the rule that a step never requires a paid material to be completed |
| 0016 Warm Nature, 0008 AI, 0009 camera gate, 0015 migration safety | Unaffected | — |
| `CLAUDE.md` product rules | Mentions "monthly only" and "in-app content never gated" | Updated by the main session **after** the Premium and Journey ADRs are accepted, never before |

## 7. Conflicts still open (concept vs current implementation or rules)

| # | Conflict | Proposed handling |
|---|---|---|
| C1 | **The annual plan is sellable in code today** (TT-006 never done), with old benefits and no credits; ADR 0010 says disabled; K1 says it returns later with new benefits | **Decision needed:** (a) do TT-006 now (hide annual until the Premium ADR; history kept), or (b) leave it as is until the Premium ADR. Recommended: (a), so nothing is sold with benefits that do not match the target |
| C2 | CLAUDE.md: "in-app learning content stays free and is never gated by Marketplace purchases". K4 gates **advanced reports and insights** behind Premium | Compatible if content stays free and only reports and insights are Premium. Written in the Premium ADR, then CLAUDE.md is updated |
| C3 | Journey steps may link "supporting materials" (Marketplace, often paid), while the basic journey is Free (K4) | Rule proposal for the Journey ADR: a linked material is optional; every step can be completed without buying anything |
| C4 | Paket TemanTumbuh combines several teachers' materials: does each teacher have to consent to inclusion, and is the commission rate the same as for the teacher's own sales? | Business validation (K3); no implementation until decided |
| C5 | Progress per child: sessions live in MongoDB per Parent, with no `child_id`. ADR 0007 says learning activity belongs to the Parent until TT-007 | Child progress data ADR (§6): how old sessions without a child are shown (e.g. "Belum terhubung ke profil anak"), never reassigned automatically |
| C6 | Premium "insight and advanced recommendation" could be read as automated assessment | Rule for the Journey and Premium ADRs: recommendations follow editorial rules and recorded activity only; no clinical, developmental-diagnosis or intelligence claims; any AI beyond Object Detection stays excluded (ADR 0008) |
| C7 | Teacher price breakdown: the commission rate is a platform setting (`commission_rate_bps`), not exposed to teachers today | Small read-only API addition (rate or estimated net per price) through the contract first (`docs/api/api.md`); it is a contract change, so it needs approval |
| C8 | Learning categories "Warna" and "Bentuk" (vision pillar C) do not exist | Adding them is a reference-content change (seed). The editorial team supplies the content (K7 principle); no invented items |
| C9 | TT-006, TT-007 and TT-008 are referenced in docs but have **no task file and no board row** | Create them in Phase B/C (task files only) before any work |

## 8. Information architecture (Parent app)

| Tab | Contains |
|---|---|
| **Beranda** | Today's activity summary, recommendation, short progress, continue learning (TT-023 interim, then journey-based after Phase D) |
| **Belajar** | Learning Journey, interactive activities, learning guidance |
| **Toko** | Materi Satuan, Koleksi Guru, Paket TemanTumbuh, search, purchase |
| **Konsultasi** | Teacher profiles, services, schedule, booking, payment, consultation history |
| **Akun** | Parent profile, child profiles, Materi Saya, subscription, settings, account information |

Three layers, kept apart in all docs:
- the **5 product pillars** are capabilities;
- the **5 bottom-nav tabs** are navigation;
- **pages and features** live inside the tabs.

Learning progress is reached from Beranda (summary) and Belajar (detail), not as a sixth tab.

## 9. Roadmap with dependencies and acceptance criteria

Order kept as requested. One technical adjustment: **B depends only on A's decisions, not on A's completion**, so B (documents) can run in parallel with A's verification work, because B writes documents only.

### Phase A: existing work stabilization
- **Depends on:** nothing.
- **Work:**
  - TT-023: device screenshots (top, categories, after scroll), fixes, responsive check (small, standard, large font), `tt-qa-runner`, `tt-reviewer`.
  - TT-019: open items, which are the API replacement and migration 0002, both needing approval.
- **Acceptance:**
  - TT-023 meets every one of its acceptance criteria, with actual screenshots in `docs/qa/` and the review in `docs/reviews/`.
  - TT-019's open items are each either approved and done, or recorded as waiting.

### Phase B: product foundation (documents)
- **Depends on:** the K1–K9 decisions (done).
- **Work:**
  - `docs/architecture/product-overview.md` (pillars, roles, principles);
  - IA and user flows (§8);
  - a glossary of materi, bab, Materi Satuan, Koleksi Guru, Paket TemanTumbuh, langganan, journey, langkah, refleksi;
  - ADR drafts for review: Premium plans (K1/K4), ADR 0014 R2 `CURATED` (K3), Learning Journey (K7);
  - task files TT-006, TT-007, TT-008 (C9);
  - the C1 decision.
- **Acceptance:**
  - the human approves each ADR text before it is set to accepted;
  - superseded ADRs get a status note, with their text kept;
  - CLAUDE.md is updated only after acceptance;
  - no code, schema or data changes.

### Phase C: child profile and learning foundation
- **Depends on:** B (glossary, TT-007/008 task files), and a schema approval per task.
- **Work:**
  - TT-007 (ADR 0007): profile CRUD under the Parent, birth year only, age 0–7 rules, deletion and anonymisation.
  - TT-008 (ADR 0011): age groups (Admin), material and learning-content guidance fields (age, objectives, parent instructions), teacher form fields on web, Marketplace age filter.
  - Order: contract (`api.md`), then backend, then web and Android.
- **Acceptance:**
  - migrations are tested on the test harness and `temantumbuh_demo` first (ADR 0015), and applied to `temantumbuh_utf8` only with approval;
  - ownership checks on every profile route;
  - tests for the 8+ age rule and for deletion;
  - QA and review (mandatory: schema, API, authorization).

### Phase D: Learning Journey
- **Depends on:** C (child age, age groups, objectives), and the Learning Journey ADR accepted in B.
- **Work:**
  - data model and API;
  - Admin authoring: draft, review, publish, audit log;
  - Parent app: journey in Belajar, today's step on Beranda, reflection record, next step;
  - the free and Premium split per K4.
- **Acceptance:**
  - journeys come only from Admin-published content (no seeded or invented pedagogy; demo content only in `temantumbuh_demo`, clearly marked);
  - every step can be completed without a purchase;
  - progress is shown only from recorded activity;
  - QA and review.

### Phase E: Marketplace enhancement
- **Depends on:** C (age and topic fields for filters). For Paket TemanTumbuh, also ADR 0014 R2 accepted and C4 decided.
- **Work:**
  - TT-018 Phase 2a/2b (ADR 0014): Koleksi Guru, bundle versions, trial;
  - Paket TemanTumbuh only after R2;
  - Toko UI that clearly separates the three offer types;
  - the teacher price breakdown (C7, after approval).
- **Acceptance:**
  - prices and commissions are computed only by the backend (ADR 0014 §5–§6);
  - existing transactions are unchanged;
  - Midtrans sandbox end to end;
  - QA and review (mandatory: payments, entitlements).

### Phase F: child progress
- **Depends on:** C and D, and the child progress data ADR (C5).
- **Work:**
  - history per child, calendar, parent notes and reflections, next activity;
  - basic reports (Free) and fuller reports (Premium, K4).
- **Acceptance:**
  - no figures without recorded data;
  - no clinical claims (C6);
  - deletion follows ADR 0007;
  - QA and review.

### Phase G: monetization
- **Depends on:** the Premium ADR accepted, business validation of K1/K5/K6, and E (bundle and payment paths verified).
- **Work:**
  - Premium Monthly and Yearly;
  - consultation credits (own ADR);
  - a discount evaluation (own ADR);
  - transaction rules updated before code.
- **Acceptance:**
  - no change to historical transactions;
  - teacher earnings never reduced unilaterally;
  - QA and review (mandatory).

### Phase H: UI/UX improvement and visual consistency
**Scope:**
- Parent app improvements;
- Teacher dashboard improvements;
- Admin panel improvements;
- reusable component consistency;
- responsive behaviour;
- accessibility;
- loading, empty, error, success, disabled and offline states;
- visual QA and usability review.

Rules come from the visual direction (audit §4), which keeps Warm Nature (ADR 0016) and proposes no token change.

**Depends on:** UX-A01 (TT-023) first, and UX-X01 (visual baseline) before each H task is finalised. It does not wait for Phases C–G: H improves existing screens, and each feature phase designs its own new screens (UX-C/J/M/F/G items) with the same rules.

**Split into separate tasks** (one platform and one page group each; never one big redesign task):

| Track | Backlog items | Order |
|---|---|---|
| H-A Parent app | UX-P01 Belajar hub + Login · UX-P02 learning player · UX-P03 Toko naming · UX-P04 Langganan (after C1) · UX-P05 lists · UX-P06 content pictures (editorial assets) | P01 → P02 → P03/P04 → P05 → P06 |
| H-T Teacher | UX-T01 Dashboard · UX-T02 material form · UX-T03 Pendapatan · UX-T04 lists/schedule/profile | T01 → T02 → T03 → T04 |
| H-D Admin | UX-D01 Dashboard · UX-D02 moderation · UX-D03 Langganan (after C1) · UX-D04 long pages | D01 → D02 → D03 → D04 |
| H-S Cross-platform | UX-X01 visual baseline · UX-S01 states · UX-S02 accessibility | X01 first; S01/S02 after each track |

**Acceptance (every H task):**
- tokens unchanged unless approved;
- no emoji in UI chrome;
- no permanently empty or decorative tiles;
- every interactive element works;
- states per audit §4.5;
- WCAG AA;
- screenshots before and after (device; browser at 360 / 768 / 1280);
- relevant tests, lint and build green;
- QA by `tt-qa-runner` and review by `tt-reviewer`;
- no change to API, schema, payments or business logic.

### Backlog ↔ roadmap

| Phase | UX backlog items |
|---|---|
| A | UX-A01 (TT-023), UX-X01 (visual baseline, started here) |
| B | UX-P03 (glossary feeds naming) |
| C | UX-C01 child profiles, UX-C02 guidance fields |
| D | UX-J01 parent journey, UX-J02 admin authoring |
| E | UX-M01 Toko offer types, UX-M02 teacher collections, UX-M03 curated packages |
| F | UX-F01 child progress |
| G | UX-G01 Premium and credits |
| H | UX-P01/P02/P04–P06, UX-T01–T04, UX-D01–D04, UX-S01–S02 |

## 10. Ready next (no new decision needed)
1. **TT-023** (Phase A): visual verification on the phone (it is currently disconnected), then QA and review.
1a. **UX-X01**: Android screenshots of every screen on the device. Web screenshots need test accounts (see §11).
2. **Phase B documents:**
   - product overview, IA, glossary;
   - drafts of the Premium, `CURATED` (ADR 0014 R2) and Learning Journey ADRs, for review only;
   - task files TT-006, TT-007, TT-008.
3. **TT-019:** listing its open items again for approval; nothing is run.

## 11. Still needing the human's decision or approval
1. **C1:** hide the annual plan now (TT-006) or leave it until the Premium ADR. The recommendation is to hide it.
2. Approval to start Phase B (documents and ADR drafts only).
3. Business validation before the related ADRs can be accepted:
   - K1 (price and renewal);
   - K3/C4 (curated consent, revenue, commission);
   - K4 (concrete Premium report and insight features);
   - K5 (discount funding);
   - K6 (credit rules and compensation);
   - the K7 editorial workflow.
4. Each schema, migration or data step in C–G gets its own approval. TT-019 still has its open approvals (API replacement, migration 0002).
5. **Web visual baseline (UX-X01):** provide an existing Teacher and Admin test account, or approve `seed demo` into `temantumbuh_demo` and run the API against that database for screenshots.
6. Approval to turn the Phase H backlog items into tasks, one at a time, in the recommended order (audit §5).

## Work log
| Date | Who | Scope | Result |
|---|---|---|---|
| 2026-11-25 | main session | Revision 1: audit and plan | Delivered; no code, schema or data change |
| 2026-11-25 | main session | Revision 2: human decisions K1–K9 and IA recorded; decision classification; affected ADR list; conflicts C1–C9; roadmap with dependencies and acceptance criteria | Documentation only; no ADR edited; no code, schema, API, migration, seed or data change |
| 2026-11-25 | main session | Revision 3: three-platform UI/UX audit, visual direction and backlog in `docs/ui-ux/UI_UX_AUDIT_TT-024.md`; §2 summary; Phase H widened and split into tracks; backlog ↔ roadmap | Code-based audit, plus one Android device screenshot (Belajar) and the existing web login/register screenshots. The phone was disconnected during the audit; authenticated web pages were not seen. Documentation only |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-25 | main session | Created; audit and plan delivered; IN_REVIEW awaiting decisions |
| 2026-11-25 | main session | Revision 2 after the human's decisions; still IN_REVIEW awaiting the next instruction |
