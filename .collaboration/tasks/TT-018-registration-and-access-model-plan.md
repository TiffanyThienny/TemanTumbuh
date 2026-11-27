# TT-018: Registration hardening and access model (trial, chapters, bundles, subscription) — audit and plan

- **Status:** TODO (plan awaiting human approval; no implementation yet)
- **Assigned:** main session (plan) / later `tt-backend`, `tt-android`, `tt-web`, `tt-qa-runner`, `tt-reviewer`
- **Created:** 2026-11-20

## Objective
Record the human's final decisions of 2026-11-20 (items 1–9), audit the current code, schema, API and docs against them, and plan Phases 1–3. This task changes documentation only. Each phase becomes its own implementation task after approval.

## Scope
In: this plan; draft ADRs 0012 (accepted), 0013 (accepted), 0014 (proposed); the board row.
Out (explicitly): any code, migration, seed, database creation, data change, environment variable, credential, Midtrans transaction, service restart. `CLAUDE.md` product rules and ADR 0010 are updated only after ADR 0014 is accepted.

Note: the human used the label "TT-017" for the read-only admin verification of 2026-11-18. It has no task file or board row; this task is TT-018 to avoid a clash.

## Files allowed to modify
Main session: this file, `.collaboration/TASK_BOARD.md` (TT-018 row), new `docs/adr/0012-phone-numbers-e164.md`, `docs/adr/0013-email-availability-check.md`, `docs/adr/0014-access-model-trial-chapters-bundles.md`; after ADR 0014 acceptance (2026-11-20): status note in `docs/adr/0010-monthly-subscription-only.md` and the purchase rule in `CLAUDE.md`.

## Files NOT allowed to modify
Everything else, in particular `backend/`, `android/`, `web/`, `backend/migrations/`, existing ADRs, `CLAUDE.md`.

---

## 1. Decision matrix (human, 2026-11-20)

| # | Item | Final decision | Status | Implementation note |
|---|---|---|---|---|
| 1 | Phone-number library on Android, Go, web | Approved. libphonenumber-compatible library per platform; E.164 storage; country selector, default Indonesia +62; per-country validation front and back; digits only after the code; no double prefix; length per country | Approved | ADR 0012. Libraries must be downloaded once (none is in the local caches) |
| 2 | Phone required | Required for **new** registrations only. Existing accounts are not forced, their login is unchanged, their stored phone is never rewritten; they can add one later | Approved | `PATCH /me` validates the phone only when it changes (§5) |
| 3 | Email availability check | Approved. Format first, backend is the authority, rate limited, enumeration risk handled, unique index kept | Approved | ADR 0013 |
| 4 | "Lihat Paket" → Marketplace | Approved. Marketplace shows materials and subscription information; the Subscription screen stays for plan details, price, benefits, buy/renew, status | Approved | Android only (Home button + Marketplace banner) |
| 5 | Access model | Four access types: free trial, per-chapter purchase, bundles (collection, category, whole library), monthly subscription. Backend-enforced, multi-source. Q1–Q8 answered 2026-11-20 (§9) | Approved | ADR 0014 (accepted): formulas, examples, entitlement rules |
| 6 | Rating filter | Deferred until a real review system exists. No fake ratings, reviews, sales or purchase counts | Approved (deferred) | Rating filter not built |
| 7 | Midtrans | Sandbox only; no DEMO/fake payment mode; entitlement only after backend verification; idempotent webhook; keys only in backend env; `PAYMENT_NOT_CONFIGURED` without keys | Approved | Existing implementation already meets this (§2); bundles reuse it |
| 8 | Dummy materials | 24 demo materials, only in a separate database `temantumbuh_demo`, never in `temantumbuh_utf8`, seeded only after explicit approval, clearly marked, no fake ratings | Approved with conditions | Design in §8; seed command written in Phase 2, run only after approval |
| 9 | Cart | Phase 3, after Phases 1–2 are reviewed; chapter and bundle design must be cart-compatible | Approved | Phase 2 moves to multi-item orders and per-item commissions so the cart needs no second redesign |

## 2. Current system audit

### Available and working (keep, do not duplicate)
- **Server-side pricing.** `priceItem` (`backend/internal/app/commerce.go:145`) reads the price from PostgreSQL; clients cannot set prices.
- **Duplicate-purchase protection.** `ALREADY_OWNED` check and reuse of an existing PENDING order (`commerce.go:165-177`); a second paid order for an owned material triggers an automatic refund request (`fulfilMaterial`, `commerce.go:547`).
- **Midtrans (ADR 0003).** Sandbox by default (`backend/internal/config/config.go:88-90`, `backend/internal/payment/midtrans.go:39`). Webhook verifies the SHA512 signature, then re-reads the state from the Midtrans Status API (`commerce.go:707`); status changes are monotonic; fulfilment is idempotent; reconciliation worker; `POST /orders/{id}/refresh-status` after the Snap redirect. Without keys: `503 PAYMENT_NOT_CONFIGURED` (`commerce.go:239`). Snap requests already send `item_details` (`midtrans.go:103`).
- **Access control at download.** `materialDownload` (`backend/internal/app/materials.go`) allows the owner teacher, an Admin, a Parent with a non-revoked entitlement, or a Parent with an active subscription for an `APPROVED`, `subscription_eligible` material; everyone else gets 403.
- **Subscription access is dynamic.** It is checked against `subscriptions.ends_at` on every request, so it stops when the period ends; entitlements are untouched by subscription expiry.
- **Refunds.** Admin-approved, full order only (`refunds`, one open refund per order); `onRefunded` revokes the entitlements of that order and cancels its subscription.
- **Catalog API.** `GET /materials` supports `q`, `category_id`, `teacher_id`, `min_price`, `max_price`, `subscription_eligible`, `featured`, `sort=newest|popular|price_asc|price_desc`, pagination, Redis cache-aside (`materials.go:145`). DTO has `cover_url`, `language`, `material_type`, `sales_count` (real counter).
- **Android commerce screens.** Marketplace (search, category chips, sort chips, infinite scroll), material detail (server `access` state), checkout via Custom Tab, order status, order history, Library (Purchased / Subscription), Subscription screen.
- **Registration.** `POST /auth/register/parent|teacher`: email `required,email,max=254`, lower-cased; password 8–72 bytes with a letter and a digit; unique index `users_email_lower_uq` → 409 `EMAIL_TAKEN`; auth rate limiter (`server.go:69`). Double-submit protection on Android and web.

### Not available, or only partly
| Area | Gap | Where |
|---|---|---|
| Registration (Android) | Single page; phone optional and unvalidated; field errors are not cleared when corrected (`update()` keeps `errors`); `EMAIL_TAKEN` shown as a banner, not on the field | `android/.../ui/auth/AuthScreens.kt`, `AuthViewModels.kt` |
| Registration (web, teacher) | Single page; phone regex `^\+?[0-9]{8,15}$` without country rules; stored as typed | `web/src/lib/validation/auth.ts:29`, `web/src/app/(auth)/register/register-form.tsx` |
| Backend phone | Only `omitempty,max=20` on register and `PATCH /me`; "abc" is accepted | `backend/internal/app/users.go:70,290` |
| Profile phone (Android) | Sends the current phone on every save (`phone.trim()`), so a strict validator would reject unchanged legacy values | `android/.../ui/account/AccountScreens.kt:111-126` |
| Email availability | No endpoint | — |
| "Lihat paket" | Opens the Subscription screen | `android/.../ui/home/HomeScreen.kt:115` |
| Marketplace filters | Permanent chip rows; price range supported by the API but unused; no language, type, access or age filter; no result count, active-filter chips or reset (except empty state); cards show no cover | `android/.../ui/marketplace/MarketplaceScreens.kt` |
| Free trial | Not supported. A price of 0 means "subscription only" (`checkPrice`, `materials.go:370`); `NOT_FOR_SALE` at checkout | — |
| Chapters / collections | No concept. A material belongs to one marketplace category; no ordering or grouping | schema |
| Bundles | None | — |
| Multi-source entitlements | Impossible: `UNIQUE (parent_id, material_id)` and `order_id NOT NULL` on `entitlements` | `0001_init.up.sql:292-300` |
| Multi-item orders | `orders.type` is one type; `order_items.quantity = 1`; `commissions.order_id UNIQUE` (one teacher per order); `commissions.source_type` only `MATERIAL`, `CONSULTATION` | `0001_init.up.sql:197-254,346-361` |
| Age filter | ADR 0011 (accepted) defines `age_groups` + `material_age_groups`; not implemented (TT-008) | — |
| Ratings for materials | None (`reviews` are consultation reviews of teachers) | — |
| Library | `EmptyView` and the list render together (cosmetic bug) | `MarketplaceScreens.kt` `LibraryScreen` |
| Local Midtrans | No sandbox keys configured; `localhost` webhook unreachable by Midtrans (state then comes from refresh-status and the reconciliation worker, unless a tunnel is used) | runtime |

### Documentation vs implementation
- `CLAUDE.md` and ADR 0010 describe **two** purchase options (one-time material purchase, monthly subscription). The decision of 2026-11-20 adds free trial and bundles. Both documents are updated after ADR 0014 is accepted.
- ADR 0011 describes age groups as accepted; code has none (already recorded as pending TT-008).
- `docs/api/api.md:126-127,132`: `phone?` optional on registration; changes to required in Phase 1.
- ADR 0010 consequences (annual plan still seeded/active) are partly outdated after TT-016 for new databases; TT-006 still pending for existing ones.

### Affected modules
Backend: `internal/app/users.go`, `server.go`, `materials.go`, `commerce.go`, `finance.go` (refunds), new `catalog`/`bundles` handlers, `internal/seed/` (demo catalog), `migrations/`. Android: `ui/auth`, `ui/account`, `ui/home`, `ui/marketplace`, `ui/commerce`, `data/api/Apis.kt`, `domain/model/Models.kt`, contract fixtures. Web: `(auth)/register`, `lib/validation/auth.ts`, teacher material form (collections, trial request), admin materials/bundles pages. Docs: `docs/api/api.md`, `docs/database/*`, ADRs.

## 3. Business rules (target; ADR 0014 accepted — the ADR is authoritative, this is a summary)

**Scope.** Marketplace materials only. In-app learning content (`learning_contents`, `LEARNING` categories, `/learning/*`) stays free and is not touched by any of the changes below (Q1).

**Offer types (Q6).** Free Trial (`is_trial`, price 0) · Subscription Only (price 0, `subscription_eligible`, not trial) · Paid Individual (price ≥ 1000) · Paid + Subscription Eligible (price ≥ 1000, `subscription_eligible`) · Bundle (separate product). Price 0 alone never means trial.

**Bundle versions (R1, accepted 2026-11-20).** Bundles are sold as Admin-approved versions with frozen items, prices and `B`; any content or price change needs a new version and Admin approval; older buyers do not get new materials automatically; a version with an unavailable material shows "Sedang diperbarui" and cannot be bought, while earlier buyers keep their snapshot access; promotions deferred (not in Phase 2) (ADR 0014 §4a).

**Pricing, allocation, commission.** `F = min(P_R, max(B − P_O, L, 1000))` with `L` = cheapest material still to be bought and `P_R` = their total (R1 with cap; was `max(B − P_O, 1000)` under Q4); always `L ≤ F ≤ P_R`; refused when everything in the version is owned (Q4). `F` is split over the not-owned materials in proportion to list price with largest-remainder rounding; commission per material with the current rate (Q3). Formulas and worked examples: ADR 0014 §5–§7.

**Overlap.** A new order overlapping a `PENDING` order of the same Parent is refused (`PENDING_ORDER_CONFLICT`); the same chapter or bundle reuses its pending order (ADR 0014 §8).

Original summary (2026-11-20, before Q1–Q8; still consistent):

**Free trial**
- A material is a trial material only when flagged `is_trial` (and `APPROVED`). Trial materials have price 0.
- Any logged-in Parent may open/download a trial material. No order, payment or entitlement row is created.
- A trial flag never unlocks any other material, chapter, collection or bundle.
- Trial materials are labelled "Coba gratis" everywhere and are filterable.
- Not every price-0 material is a trial: a non-trial material with price 0 stays "subscription only" (existing rule, kept for existing data).

**Purchase per chapter**
- A chapter is one marketplace material (proposed, Q1). It can be bought alone with the existing one-time purchase flow.
- Access starts only when the backend has verified the payment (ADR 0003); creating an order or opening checkout grants nothing.
- Ownership is permanent and independent of subscriptions. Revocation happens only through an approved refund of that order.
- Buying an owned chapter is refused (`ALREADY_OWNED`); a pending order for the same chapter is reused.

**Category/collection bundle**
- A bundle covers an explicit scope. The scope (the list of materials) is **snapshotted when the order is created** and stored with the order item; the price shown and the materials granted are the same list.
- Paying grants one entitlement per material in the snapshot, with source `BUNDLE`. Materials added to the collection/category later are not included.
- A bundle never grants materials outside its scope (another category or collection).
- Overlap with chapters already owned: policy pending (Q4).

**Whole-library bundle**
- Same mechanics with scope "all approved, purchasable materials at order time". Price and revenue split pending (Q3).

**Monthly subscription**
- Unchanged (ADR 0010): monthly plan, manual repurchase, access to `APPROVED` + `subscription_eligible` materials only while `ends_at > now()`.
- When it ends, only subscription-derived access stops; purchase and bundle entitlements stay.

**Entitlement and access control**
- One backend function decides access: owner teacher, Admin, trial material, a non-revoked entitlement from any source, or an active subscription for an eligible material.
- Every content endpoint (download, files, previews of paid content) uses it; the UI only reflects the server's `access` object.
- One Parent may hold several entitlement rows for the same material (chapter order and bundle order). Access exists while at least one is not revoked. Refunding one order revokes only that order's rows.
- Pending, failed, expired or cancelled payments grant nothing. Webhooks are idempotent through the monotonic order state machine plus `ON CONFLICT DO NOTHING` on `(parent_id, material_id, order_id)`.

## 4. Database impact analysis

### Existing structure used
`users.phone text NULL` (no change needed for E.164); `materials` (`language`, `material_type`, `price`, `subscription_eligible`, `status`, `sales_count`); `material_files` (`COVER`, `PREVIEW`, `MAIN`); `categories` (`MARKETPLACE`/`LEARNING`); `orders`, `order_items`, `payments`, `entitlements`, `subscriptions`, `commissions`, `refunds`.

### Phase 1
No migration. `users.phone` stays free text; new values are E.164; old values are untouched.

### Phase 2: planned migrations — NOT created, NOT applied
Revised 2026-11-20 after Q1–Q8. The first draft lacked a bundle review status (Q2), a per-material allocation (Q3), a commission key per bundle material (Q3: one bundle order pays several teachers) and the trial/price constraints (Q5, Q6). Additive only; no existing row is updated or deleted; `learning_contents` and `LEARNING` categories are not touched.

**`backend/migrations/0002_access_model.up.sql`** (+ `.down.sql`)

| Change | Detail | Old data |
|---|---|---|
| `materials.is_trial` | `boolean NOT NULL DEFAULT false`; CHECK `NOT is_trial OR (price = 0 AND NOT subscription_eligible)` | every existing row is `false` (default) and satisfies the CHECK |
| `materials` price rule | app rule (`checkPrice`): price 0 allowed only when trial or subscription-only; paid ≥ 1000. No DB change (existing CHECK `price BETWEEN 0 AND 10000000` stays) | existing rows unchanged |
| new `collections` | `id`, `teacher_id → users`, `title` (3–150), `description`, `status` (`DRAFT`,`PENDING`,`APPROVED`,`REJECTED`,`UNPUBLISHED`), `rejection_reason`, timestamps | none |
| new `collection_items` | `collection_id → collections ON DELETE CASCADE`, `material_id → materials`, `position`; `UNIQUE(material_id)` (one collection per material), `UNIQUE(collection_id, position)`. Same-teacher rule enforced in the app and tested | none |
| new `bundles` (identity only; R1) | `id`, `scope` (`COLLECTION`,`CATEGORY`,`ALL`), `collection_id NULL → collections`, `category_id NULL → categories`, `title`, `description`, `status` (`ACTIVE`,`UNPUBLISHED`), `created_by → users`, timestamps. **No price** (moved to versions). CHECK: `COLLECTION` ⇔ only `collection_id`; `CATEGORY` ⇔ only `category_id`; `ALL` ⇔ neither. Unique: one bundle per collection. App rule: `category_id` must be a `MARKETPLACE` category | none |
| new `bundle_versions` (R1) | `id`, `bundle_id → bundles` (no cascade), `version_no` ≥ 1, `price` CHECK ≥ 1000, `status` (`DRAFT`,`PENDING`,`APPROVED`,`SUPERSEDED`,`REJECTED`), `rejection_reason`, `proposed_by → users`, `reviewed_by NULL → users`, `reviewed_at`, `approved_at`, `superseded_at`, timestamps; `UNIQUE(bundle_id, version_no)`; partial unique `(bundle_id) WHERE status='APPROVED'` (one sellable version); partial unique `(bundle_id) WHERE status='PENDING'` | none |
| new `bundle_version_items` (R1) | `bundle_version_id → bundle_versions ON DELETE CASCADE` (only `DRAFT` versions can be deleted, app rule), `material_id → materials` (no cascade), `teacher_id → users`, `title`, `list_price` CHECK ≥ 1000, `position`; PK `(bundle_version_id, material_id)`; `UNIQUE(bundle_version_id, position)`. Frozen when the version leaves `DRAFT` (app rule + tests; a guard trigger is optional) | none |
| `orders.type` | CHECK adds `BUNDLE` | unchanged |
| `order_items` | add `bundle_version_id NULL → bundle_versions` (no cascade; R1: orders reference the exact version); `item_type` CHECK adds `BUNDLE`; replace CHECK `num_nonnulls(material_id, plan_id, booking_id) = 1` by `num_nonnulls(material_id, plan_id, booking_id, bundle_version_id) = 1` | existing rows satisfy the new CHECKs |
| new `order_bundle_pricing` (R1) | `order_item_id` PK → `order_items ON DELETE CASCADE`, `bundle_version_id → bundle_versions`, `bundle_price` (`B`), `owned_deduction` (`P_O`), `floor_amount` (`L`), `floor_source` (`CHEAPEST_REMAINING`; `PROMO` reserved), `remaining_list_total` (`P_R`), `decided_by` (`DEDUCTION`,`FLOOR`,`CAP`), `final_price` (`F`) CHECK ≥ 1000, `created_at`; CHECK `floor_amount <= remaining_list_total`; CHECK `final_price = LEAST(remaining_list_total, GREATEST(bundle_price - owned_deduction, floor_amount, 1000))`. Written once at order creation | none |
| new `order_bundle_scope` | `id` PK, `order_item_id → order_items ON DELETE CASCADE`, `material_id → materials` (no cascade), `title` (material title at snapshot time), `teacher_id → users`, `list_price` ≥ 1000, `owned_before boolean`, `allocated_amount` ≥ 0, `created_at`; `UNIQUE(order_item_id, material_id)`; CHECK `NOT owned_before OR allocated_amount = 0`. Written once at order creation, never updated. Stores `S`, `O` and every `a_i` (ADR 0014 §5, §6, §11) | none |
| `entitlements` | add `source text NOT NULL DEFAULT 'PURCHASE'` CHECK IN (`PURCHASE`,`BUNDLE`), `order_item_id NULL → order_items`; drop `UNIQUE(parent_id, material_id)`; add `UNIQUE(parent_id, material_id, order_id)`; index `(parent_id, material_id) WHERE revoked_at IS NULL` | existing rows get `PURCHASE` through the column default; unique under the new key |
| `commissions` (several per order) | **drop** the unique constraint on `order_id` (default name `commissions_order_id_key`; the migration looks it up in `pg_constraint`); add `material_id NULL → materials`, `bundle_scope_id NULL → order_bundle_scope`; partial unique index `(order_id) WHERE bundle_scope_id IS NULL` (keeps one commission per chapter/consultation order); unique index `(bundle_scope_id) WHERE bundle_scope_id IS NOT NULL` (one per bundle material); plain index `(order_id)`; CHECK `(source_type='BUNDLE') = (bundle_scope_id IS NOT NULL)` and `source_type <> 'BUNDLE' OR material_id IS NOT NULL`; `source_type` CHECK adds `BUNDLE`. Traceable to order, material, teacher and snapshot row (ADR 0014 §6) | existing rows keep `material_id`/`bundle_scope_id NULL`, stay unique under the partial index, and satisfy the CHECKs; no backfill |
| moderation history for collections/bundles | no new table: decisions go to `administrative_audit_logs` (`moderation_records` is material-only) | none |

**`backend/migrations/0003_age_groups.up.sql`** (+ `.down.sql`) — ADR 0011, coordinated with TT-008 (Q7)
- `age_groups` (`id`, `name`, `min_age`, `max_age` CHECK 0–7 and `min_age ≤ max_age`, `is_active`, `sort_order`, timestamps); `material_age_groups` (`material_id → materials ON DELETE CASCADE`, `age_group_id → age_groups`, PK both).
- Initial groups 3–4, 4–5, 5–6 inserted by the **reference seed** (G1), not by the migration, so existing databases get them only when the human runs the seed.
- TT-008 keeps the guidance fields (`learning_objectives`, `parent_instructions`, `material_activities`, `learning_focus`) in its own later migration; TT-018 builds only the two age tables, their admin management and the filter, so no work is duplicated.
- Separate file so it can be reviewed and applied independently of 0002.

**Sufficiency check against R1 (versioning):** versions with frozen items and `B` (`bundle_versions`, `bundle_version_items`) ✓ · purchase tied to one version (`order_items.bundle_version_id`) ✓ · new material ⇒ new version + Admin approval (`bundle_versions.status`, one `PENDING`, one `APPROVED`) ✓ · old buyers keep only their version (entitlements per order) ✓ · latest-version quote with deduction (`order_bundle_pricing`, `order_bundle_scope.owned_before`) ✓ · floor = cheapest remaining (`floor_amount`, CHECK on `final_price`) ✓ · promo exception reserved (`floor_source = PROMO`, no table yet) ✓ · old snapshots immutable (write-once rows, no cascade from catalog tables) ✓.

**Sufficiency check against Q1–Q8:** Q1 scope (Marketplace only, learning content untouched) ✓ · Q2 teacher collections + Admin review + price (`collections`, `bundles.status`, audit log) ✓ · Q3 Admin category/all bundles, proportional allocation, per-material commission (`bundles.scope`, `order_bundle_scope.allocated_amount`, `commissions.bundle_scope_id`) ✓ · Q4 owned deduction, minimum 1000, refuse when all owned (`owned_before`, quote) ✓ · Q5 trial request + moderation, price 0 (`is_trial` + CHECK) ✓ · Q6 five offer types distinguishable (`is_trial`, `price`, `subscription_eligible`, bundles) ✓ · Q7 ADR 0011 tables (0003) ✓ · Q8 refund per order (`entitlements` keyed by `order_id`, commissions voided by `order_id`) ✓.

**Risks.** Constraint swaps take short locks (tables are small locally). The backend runs migrations **automatically at startup**, so starting the new code against `temantumbuh_utf8` applies the migration there: Phase 2 code runs only against `temantumbuh_demo` until the human approves the main database separately. *(Updated by ADR 0015, TT-019: the API no longer migrates at startup; a migration reaches a database only through an explicit `seed migrate` on that database. The `temantumbuh_demo`-only rule is unchanged.)*

**Rollback.** The runner has no down step. Before applying anywhere: `pg_dump` of the target database. `0002_access_model.down.sql` drops the new tables/columns and restores the old constraints; restoring `UNIQUE(parent_id, material_id)` fails once multi-source rows exist, so after real bundle sales the rollback is "restore the dump", not the down file.

**Target databases.** First `temantumbuh_demo` (to be created from `template0`, `ENCODING 'UTF8'`, on the devstack 5432, after approval). `temantumbuh_utf8` only after a separate explicit approval. Never production. PostgreSQL 5433 is never touched.

### Phase 3 (cart): likely `0004_cart.up.sql`
Server-side `carts`/`cart_items` (or a client-side cart with a server quote; to be decided in Phase 3). Multi-item orders already work after Phase 2.

## 5. API impact analysis

### Phase 1
| Endpoint | Change | Validation / auth |
|---|---|---|
| `POST /auth/email-availability` (new, public) | `{email}` → `200 {"available": bool}` | format first (`EMAIL_INVALID` field error); dedicated limiter (proposal: 1 request / 3 s, burst 5 per client); normalised lower-case; no account data in the response; email not logged |
| `POST /auth/register/parent`, `/auth/register/teacher` | `phone` becomes **required**, E.164 (`+` and 8–15 digits) and valid for its region (library) | `phone` field error "Nomor HP tidak valid untuk negara yang dipilih"; `EMAIL_TAKEN` stays (race) |
| `PATCH /me` | phone validated only when it differs from the stored value; empty string not allowed to erase a valid phone (proposal) | unchanged auth |
| `GET /me`, login | unchanged; legacy phones returned as stored | — |

Breaking: clients that omit `phone` can no longer register. The installed APK must be replaced together with the backend change.

### Phase 2
| Endpoint | Change |
|---|---|
| `GET /materials` | new filters `language`, `material_type`, `access=trial|paid|subscription`, `collection_id`, `age_group_id` (if Q7); DTO adds `is_trial`, `collection` summary; cache key includes the new filters |
| `GET /materials/{id}` | `access` adds `via_trial`, `sources[]` |
| `GET /collections`, `GET /collections/{id}` (new, public) | chapters in order, with per-chapter access for the calling Parent |
| `GET /bundles`, `GET /bundles/{id}/quote` (new) | bundle info with its current approved version; quote = version items, owned items, `B`, `P_O`, `L`, `F`, deciding term, `P_R` (ADR 0014 §5) — computed server-side, nothing stored |
| `POST /orders` | `type=BUNDLE`, `{bundle_version_id, expected_total?}`; refused with `PRICE_CHANGED` if the version is no longer current or `F` differs; server writes `order_bundle_pricing` and `order_bundle_scope`; reuses a pending order for the same version; `PENDING_ORDER_CONFLICT` on overlap |
| Teacher/Admin bundle versions (new) | teacher: create draft version of a collection bundle, submit; Admin: create category/all versions, approve (supersedes previous) or reject; audited |
| Material download / files | trial materials allowed for logged-in Parents; shared access function |
| `GET /me/library` | lists every source (`PURCHASE`, `BUNDLE`, `SUBSCRIPTION`), one row per material |
| Teacher: `POST/PATCH /teacher/collections`, items ordering; trial request flag on materials (Q5) | owner only |
| Admin: approve collections, `POST/PATCH /admin/bundles`, set `is_trial` | Admin only, audited |
| Webhook / refresh-status | unchanged entry points; `onTransition` gains bundle fulfilment (grant per snapshot row, per-item commission) and bundle refund (revoke that order's rows only) |

### Phase 3
Cart endpoints and multi-item checkout (designed in Phase 3).

## 6. Phase plan

**Recommended order change:** split Phase 2 into **2a** (structure, entitlements, trial, filters, navigation, demo database design) and **2b** (bundle purchase, Midtrans sandbox end-to-end). Bundles depend on Q2–Q4; 2a does not. Also run a **Midtrans sandbox smoke test of the existing single-material flow** right after Phase 1 (needs sandbox keys set by the human), so Phase 2 builds on a verified payment path.

**Phase 1 — Foundation & registration** (no migration)
1. ADR 0012/0013 accepted (done in this task, pending review).
2. Backend (`tt-backend`): phone validation package (Go library), register requires phone, `PATCH /me` rule, email-availability endpoint + limiter, contract in `docs/api/api.md`, tests.
3. Web (`tt-web`): stepped teacher registration (Email → Phone → Profile), country selector, libphonenumber-js, flag icons (Windows browsers do not render flag emoji), tests.
4. Android (`tt-android`): stepped parent registration, country selector (bottom sheet with search), profile phone editing for old accounts, fixtures, tests.
5. QA + review (mandatory: auth and API contract).

Acceptance (Phase 1): empty/invalid email blocks step 1; taken email blocks step 1 and is re-checked at submit; phone invalid for the selected country blocks step 2; changing the country re-validates; stored value is E.164; no double prefix; old accounts log in and save their profile without touching the phone; errors clear when corrected; no double submission; backend rejects the same invalid inputs when called directly.

**Phase 2a — Structure & access foundation**
Migration 0002 (on `temantumbuh_demo` only), collections, trial flag, shared access function, multi-source entitlements, marketplace filters in a bottom sheet (category, price range, trial/paid/subscription, language, type, age if Q7, sort), active-filter chips, reset, result count, covers, "Lihat Paket" → Marketplace + subscription banner, demo catalog seed command (written, not run).

**Phase 2b — Bundles & payments**
Bundles (scope snapshot, quote, order, fulfilment, per-item commissions, refund revocation), Midtrans sandbox end-to-end on `temantumbuh_demo`.

**Phase 3 — Cart & final improvements**
Cart, cart + chapters + bundles, checkout polish, end-to-end tests, UX fixes.

### Required access and money tests (Phase 2a/2b; backend integration harness, port 55432)
Each test calls the API directly (no UI) and checks the database afterwards.

| # | Test | Must prove |
|---|---|---|
| T1 | Trial isolation | Trial material downloads without an order; every other chapter of the same collection, the bundle and other materials still return 403 via the download/file endpoints; no order, payment or entitlement row is created |
| T2 | Permanent after subscription ends | A Parent with a chapter purchase, a bundle purchase and an active subscription: after the subscription's `ends_at` passes, purchased and bundled materials still download; subscription-only and subscription-eligible-not-owned materials return 403 |
| T3 | Refund isolation | Chapter bought twice through different sources (chapter order + bundle order): refunding one order revokes only its entitlement rows and voids only its commissions; access remains through the other order; trial and subscription access unaffected |
| T4 | Webhook replay | Same verified notification (and a concurrent refresh-status) applied 2–3 times: exactly one set of entitlement rows, one commission per allocated material, one notification per dedupe key, `sales_count` +1 per granted material once |
| T5 | Multi-teacher bundle | `ALL`/`CATEGORY` bundle with materials of two teachers: one commission row per allocated material with the right `teacher_id`, `material_id`, `bundle_scope_id`; each teacher's net equals ADR 0014 §7(d) |
| T6 | Sum consistency | For every bundle order in the test (worked examples §7 b–d, `P_O ≥ B`, minimum 1.000, many-item scopes, awkward prices that force remainders): `Σ allocated_amount = F = orders.total_amount = payments.gross_amount`, `Σ gross_amount = F`, `Σ (commission + net) = F`; table-driven unit test of the allocation function plus property-style randomised cases |
| T7 | Pending / failed / expired / cancelled | No access and no commission for any non-`PAID` state |
| T8 | Overlap and price change | `PENDING_ORDER_CONFLICT` for overlapping pending orders; `PRICE_CHANGED` when `expected_total` differs; all-owned bundle refused |
| T9 | Snapshot immutability | Unpublishing/suspending a material or teacher, changing prices, adding a chapter: existing snapshots, totals and commissions unchanged; new quotes reflect the change (ADR 0014 §11) |
| T11 | Bundle versions | Approving v2 supersedes v1 atomically; only one `APPROVED` and one `PENDING` per bundle; items and `B` of a non-draft version cannot change; v1 buyers get no v2 material; an order for v1 created before v2's approval can still be paid at its stored `F`; a new v1 order after v2's approval is refused (`PRICE_CHANGED`) |
| T12 | R1 price formula with cap | Examples ADR 0014 §7 (b)–(k) exactly, including `CAP` (h), `FLOOR` (i, k), `DEDUCTION` (j) and one-material-left (k); `P_O ≥ B` gives `F = L`; property test over random versions/ownership: `L ≤ F ≤ P_R`, `F ≥ 1000`, `Σ a_i = F`, `F = P_R ⇒ a_i = p_i`; `decided_by`, `floor_amount`, `remaining_list_total` stored; DB CHECKs hold |
| T13 | Version availability | A material of the current version unpublished, or its teacher suspended: quote and order refused ("sedang diperbarui"); existing entitlements and paid orders unchanged |
| T10 | Learning content stays free | `/learning/contents` and `/learning/categories` return all content to anonymous users and Parents without subscription before and after the migration |

### Test plan (summary)
- Backend integration tests (existing harness, port 55432): email availability (format, taken, available, rate limit), registration phone matrix (ID/MY/SG/US/GB/AU/JP valid and invalid, wrong country, double prefix, letters), `PATCH /me` legacy phone; access function matrix (trial, chapter, bundle, subscription active/expired, refund of one source, owner, admin, anonymous); webhook replay (same notification twice → one grant set, one commission per item); pending/failed/expired grant nothing; direct API download without entitlement → 403; filters combined + sort + pagination.
- Web vitest: step gating, error clearing, country change, E.164 output.
- Android unit tests: step validation, phone formatting, filter state → query mapping, contract fixtures.
- Midtrans sandbox (manual, human sets keys): settlement, pending → expire, deny, cancel.

## 7. ADR list
| ADR | Status | Content |
|---|---|---|
| 0012 Phone numbers in E.164 with libphonenumber-family libraries | accepted (decisions 1, 2) | library per platform, storage, validation, legacy accounts |
| 0013 Email availability check | accepted (decision 3) | endpoint, rate limit, enumeration trade-off |
| 0014 Access model: trial, chapters, bundles, subscription | accepted (Q1–Q8) | offer types, snapshot, price formula, allocation, commission, examples, entitlements, refunds |
| 0010 | status note added 2026-11-20 | "extended by ADR 0014" |
| 0011 | no change | age filter uses its model |
| 0003 | no change | bundles use the same payment state machine |

## 8. Demo marketplace materials (design only; not seeded)

Target: database `temantumbuh_demo` only. All titles start with `[DEMO]`; two demo teachers named "(Demo)"; `sales_count` 0; no ratings or reviews; covers are generated placeholders with a "DEMO" mark; files are small generated placeholders stored under a separate storage directory (proposal `.tools/devstorage-demo`). **Prices are test values for the demo database only, not business prices** (paid prices ≥ Rp1.000, the Midtrans minimum).

Collections (chapters, in order) and standalone materials. Access: T = trial (free), P = paid per chapter, S = also included in subscription, SO = subscription only (legacy rule).

| # | Collection / group | Chapter title (after `[DEMO]`) | Category | Type | Lang | Age group | Access | Test price |
|---|---|---|---|---|---|---|---|---|
| 1 | A. Belajar Angka (Bu Sari) | Bab 1 — Angka 0–5 | Angka | WORKSHEET | id | 3–4 | T | 0 |
| 2 | A | Bab 2 — Angka 6–10 | Angka | WORKSHEET | id | 3–4, 4–5 | P | 15.000 |
| 3 | A | Bab 3 — Menghitung Benda | Angka | PDF | id | 4–5 | P + S | 15.000 |
| 4 | A | Bab 4 — Penjumlahan Bergambar | Angka | WORKSHEET | id | 5–6 | P | 18.000 |
| 5 | B. Mengenal Huruf (Bu Sari) | Bab 1 — Huruf A–E | Huruf | WORKSHEET | id | 3–4 | T | 0 |
| 6 | B | Bab 2 — Huruf F–J | Huruf | WORKSHEET | id | 4–5 | P | 12.000 |
| 7 | B | Bab 3 — Huruf K–O | Huruf | WORKSHEET | id | 4–5 | P | 12.000 |
| 8 | B | Bab 4 — Huruf P–T | Huruf | WORKSHEET | id | 4–5 | P + S | 12.000 |
| 9 | B | Bab 5 — Huruf U–Z | Huruf | WORKSHEET | id | 5–6 | P | 12.000 |
| 10 | C. Kosakata Dua Bahasa (Pak Budi) | Chapter 1 — Family Words | Kosakata | IMAGE | en | 4–5 | T | 0 |
| 11 | C | Chapter 2 — Food & Drinks | Kosakata | IMAGE | en | 4–5 | P | 10.000 |
| 12 | C | Bab 3 — Kata Sifat Sehari-hari | Kosakata | PDF | id | 5–6 | P + S | 10.000 |
| 13 | C | Chapter 4 — Colours & Shapes | Kosakata | VIDEO | en | 3–4, 4–5 | P | 20.000 |
| 14 | D. Benda di Sekitarku (Pak Budi) | Bab 1 — Benda di Dapur | Benda | IMAGE | id | 3–4 | P | 8.000 |
| 15 | D | Bab 2 — Benda di Kamar | Benda | IMAGE | id | 3–4 | P | 8.000 |
| 16 | D | Bab 3 — Benda di Taman | Benda | VIDEO | id | 4–5 | P + S | 16.000 |
| 17 | Standalone (Bu Sari) | Cerita Bergambar: Kancil dan Buaya | Cerita | PDF | id | 4–5, 5–6 | P | 14.000 |
| 18 | Standalone (Pak Budi) | Picture Story: The Little Seed | Cerita | PDF | en | 5–6 | P + S | 14.000 |
| 19 | Standalone (Bu Sari) | Lagu Anak: Bernyanyi Angka | Lagu & Audio | AUDIO | id | 3–4 | T | 0 |
| 20 | Standalone (Pak Budi) | Songs: ABC Sing-Along | Lagu & Audio | AUDIO | en | 3–4, 4–5 | SO | 0 |
| 21 | Standalone (Pak Budi) | Video: Mengenal Hewan | Video | VIDEO | id | 3–4, 4–5 | P | 25.000 |
| 22 | Standalone (Bu Sari) | Video: Counting with Fingers | Video | VIDEO | en | 4–5 | P + S | 22.000 |
| 23 | Standalone (Bu Sari) | Paket Aktivitas: Rumah Kardus | Paket Aktivitas | PDF | id | 5–6 | P | 30.000 |
| 24 | Standalone (Pak Budi) | Paket Aktivitas: Kebun Mini | Paket Aktivitas | PDF | id | 4–5, 5–6 | P + S | 28.000 |

Coverage: 4 trial, 19 paid per chapter (12 paid only, 7 also in the subscription), 1 subscription-only; Indonesian 18, English 6; types WORKSHEET 8, PDF 6, IMAGE 4, VIDEO 4, AUDIO 2; two teachers so the whole-library bundle exercises the revenue-split rule.

Demo bundles (test prices only): A "Paket Belajar Angka" (collection A, 40.000), B "Paket Mengenal Huruf" (collection B, 45.000), "Paket Kategori Kosakata" (category, 30.000), "Semua Materi Demo" (whole library, 150.000). Exact bundle set follows Q2–Q3.

Test cases enabled: trial opens without an order; chapter 2 stays locked after opening chapter 1; buying chapter 6 then bundle B (overlap Q4); subscription unlocks only "P + S"/"SO" items and only while active; subscription expiry keeps chapter purchases; category bundle does not unlock another category; whole library across two teachers (revenue split Q3).

New marketplace categories needed in the demo database: Angka, Huruf, Kosakata, Benda, Cerita, Lagu & Audio, Video, Paket Aktivitas (only in `temantumbuh_demo`).

## 9. Questions Q1–Q8 — answered 2026-11-20 (all recommendations approved)
| # | Decision |
|---|---|
| Q1 | A chapter is one Marketplace material; chapters group into collections. In-app learning content stays free |
| Q2 | Teachers create collections and propose the collection bundle price; Admin approves both before publication |
| Q3 | Admin prices category and whole-library bundles; paid amount allocated proportionally to snapshot list prices; commission per material with the current rule; totals equal the payment |
| Q4 | Price minus list prices of owned chapters, minimum Rp1.000 while something is not owned; refused when all owned; backend quote |
| Q5 | Teacher requests trial; Admin approves or rejects in moderation; trial price Rp0; no order; unlocks nothing else |
| Q6 | Subscription-only kept; five offer types kept distinct; price 0 alone is not trial |
| Q7 | ADR 0011 `age_groups` + `material_age_groups`, coordinated with TT-008 |
| Q8 | Existing refund policy: Admin-approved, full order, no partial refund, revoke only that order's entitlements |

Details derived by the main session in ADR 0014 for review (not new business decisions): price-0 materials are not part of bundles (§4); a material belongs to at most one collection (§3); overlapping pending orders are refused with `PENDING_ORDER_CONFLICT` (§8); `sales_count` counts each granted material (§8).

Original questions and recommendations (history):
| # | Question | Recommendation | Consequence |
|---|---|---|---|
| Q1 | What is a "bab"? (a) one **marketplace material**, grouped into an ordered collection; or (b) the in-app learning content (Angka/Huruf/Kosakata/Benda modules), which is free for every Parent today | **(a)**; keep the in-app learning content free | (b) would lock content all Parents use today and needs a content-gating design for `learning_contents` |
| Q2 | Who creates collections and sets collection-bundle prices? | Teacher creates the collection and proposes the bundle price; Admin approves (same moderation as materials) | Admin-only is simpler but adds Admin work for every teacher |
| Q3 | Category and whole-library bundles span several teachers. Who sets the price, and how is revenue shared? | Admin sets the price; revenue split **proportional to the list prices in the snapshot**, then the normal commission rate per item | "Platform keeps all" (like subscriptions today) pays teachers nothing for bundle sales. Alternative: postpone category/whole-library bundles and launch collection bundles only |
| Q4 | Bundle when some chapters are already owned | Quote = bundle price − list prices (snapshot) of owned chapters in scope, minimum Rp1.000; if everything is owned, purchase refused | Simpler alternative: fixed price with a clear warning listing owned chapters (Parent pays twice for those) |
| Q5 | Who marks a material as trial? | Teacher requests it in the material form; Admin approves at moderation; price forced to 0 | Admin-only flag is simpler |
| Q6 | Keep "subscription only" materials (price 0, not trial)? | **Keep**, for existing data and existing rule | Dropping it needs a data decision for existing rows |
| Q7 | Age filter needs the ADR 0011 age groups (TT-008, not built) | Include a minimal `age_groups` + `material_age_groups` in Phase 2a | Otherwise the age filter waits for TT-008 |
| Q8 | Bundle refunds | Keep today's rule: Admin-approved, full order only; revokes only that order's entitlements; no partial refunds | Partial refunds need a separate policy and per-item refund amounts |

## 10. Approval checklist
Changes for the next implementation (Phase 1), once approved:
- [ ] Add Go phone library (`github.com/nyaruka/phonenumbers`), Android (`io.michaelrocks:libphonenumber-android`), web (`libphonenumber-js`, `country-flag-icons`) — downloads needed.
- [ ] Backend: register phone required + E.164; `PATCH /me` changed-only validation; `POST /auth/email-availability` + limiter; `docs/api/api.md`; tests.
- [ ] Web: stepped teacher registration, phone input component, validation, tests.
- [ ] Android: stepped registration, country picker, profile phone, contract fixtures, tests; reinstall APK on the test phone.

Migrations that may be needed: Phase 1 none; Phase 2 `0002_access_model` and `0003_age_groups` (§4); Phase 3 `0004_cart` (maybe).

Files to create or change (Phase 1): `backend/internal/app/users.go`, `server.go`, new `backend/internal/phone/phone.go` (+ test), `backend/internal/app/*_test.go`, `backend/go.mod`, `go.sum`, `docs/api/api.md`; `web/package.json`, `package-lock.json`, `web/src/lib/validation/auth.ts`, `web/src/app/(auth)/register/register-form.tsx`, new `web/src/components/ui/phone-field.tsx` (+ test), `web/src/lib/phone.ts`; `android/app/build.gradle.kts` (or version catalog), `ui/auth/AuthScreens.kt`, `AuthViewModels.kt`, `ui/account/AccountScreens.kt`, new `ui/components/PhoneField.kt`, `domain/PhoneNumbers.kt`, tests and fixtures.

Risks still needing approval: dependency downloads; breaking registration contract (old APK); email enumeration (accepted with rate limit); Phase 2 migration and automatic migration at backend startup; creating `temantumbuh_demo`; running the demo seed; Midtrans sandbox keys (set by the human in the backend environment only).

## 11. CP1 preparation: decisions and revised designs (2026-11-21)
> **Updated by ADR 0015 (TT-019 Batch F1, 2026-11-21):** the existing-data check now covers every application object (not only tables), all seed subcommands verify their target, `seed demo` is pinned to `temantumbuh_demo`, `-password` is removed, and `seed admin` needs `-admin-id` to reset. ADR 0015 is authoritative where it differs from this section.
Recorded from the readiness audit and the follow-up review (R1–R5). Planning decisions only; nothing is implemented. CP1 itself still needs a separate human approval.

### Decisions approved for CP1 planning
| # | Decision | Note |
|---|---|---|
| K1 | The four phone-number dependencies may be used: `github.com/nyaruka/phonenumbers` (Go), `libphonenumber-js` and `country-flag-icons` (web), `io.michaelrocks:libphonenumber-android` (Android) | Before installing: verify the exact latest stable version, licence and maintenance status of each; if the Android library is unmaintained, fall back to `com.googlecode.libphonenumber:libphonenumber` and report |
| K2′ | Fail-closed migration gate and a PostgreSQL advisory lock | Design below |
| K8 | A national number sent without `+` and without a country is parsed as Indonesia | Server still stores its own E.164 (ADR 0012) |
| K9 | Materials already owned when the bundle quote/order is created are not granted again by that bundle | ADR 0014 §8; late-payment exception below |

### Migration gate (K2′)
- `cmd/api` never applies migrations. At startup it reads the migration status read-only and **refuses to start** if any embedded migration is pending, or if the database has an applied version the binary does not know.
- `cmd/seed reference|admin|demo` no longer migrate (today they do, `backend/cmd/seed/main.go:37`); they run the same read-only status check and refuse on mismatch.
- `cmd/seed migrate` is the only path that applies migrations. All conditions are required; any missing input refuses with exit code 2 and applies nothing:
  1. `-expect-db <name>` equals `current_database()` reported by the server;
  2. `-expect-port <port>` equals `current_setting('port')`;
  3. `APP_ENV` is set explicitly; **`APP_ENV=production` is always refused** (no override flag in CP1 scope; production migration is a separate future decision);
  4. with `APP_ENV=development` or `test`, the server address is local (`inet_server_addr()` loopback or `NULL` for a socket);
  5. **existing-data check** (below): if the database holds any application data, `-confirm-existing-data <name>` must repeat the database name.
- `-plan` prints database, port, server address, server version, applied and pending versions, and the existing-data result, and applies nothing. The same summary is printed before every apply.
- Tests call `db.Migrate` directly on the embedded PostgreSQL (unchanged).

**Existing-data check (read-only, catalog-driven).** Runs in `BEGIN TRANSACTION READ ONLY` with a short `statement_timeout`, then rolls back:
1. List every ordinary or partitioned table in every non-system schema from `pg_class`/`pg_namespace` (excluding `pg_catalog`, `information_schema`, `pg_toast*`). Only tables that actually exist are listed, so tables a pending migration would create are never queried.
2. Exclude only `public.schema_migrations`.
3. For each listed table run `SELECT EXISTS (SELECT 1 FROM <schema>.<table> LIMIT 1)` with identifiers quoted by the driver (`pgx.Identifier`). Row estimates (`reltuples`) are not used because statistics can be stale.
4. Result: `EMPTY` (no listed table has a row), `HAS_DATA` (names of tables with rows, never their contents), or `UNKNOWN` (any query error, e.g. permission denied) — `UNKNOWN` refuses like `HAS_DATA` without confirmation.
5. A database with tables but without `schema_migrations` is reported as "not a TemanTumbuh database" and always refused.
- Consequence: migration 0001 inserts `platform_settings` rows (`0001_init.up.sql:459`), so every database is `HAS_DATA` after its first migration. Only a brand-new empty database (e.g. a just-created `temantumbuh_demo`) migrates without `-confirm-existing-data`; every later migration of the demo or main database needs it.

**Advisory lock (K2′).** `Migrate` takes one dedicated pooled connection, polls `pg_try_advisory_lock(<constant reserved for migrations, different from 4242 used in admin.go:197>)` until a deadline (proposal 60 s, then error "migration already running"), creates `schema_migrations`, re-reads the applied versions **inside** the lock, applies each pending file in its own transaction on that connection, and unlocks in `defer` (the session lock is also released if the connection closes).

### Registration rollout (R5, revised)
| Stage | Backend behaviour | Clients |
|---|---|---|
| **A** (task 1.4a, non-breaking) | `phone` optional: registration without a phone succeeds (old APK compatible). If sent, it is validated and normalised to E.164 (E.164, or national + optional `phone_country`; without both, Indonesia, K8). `PATCH /me` changed-only rule. Email availability endpoint | Old APK keeps working |
| — | — | New web teacher registration and new Android APK always send a valid phone + country; APK on the test phone replaced; QA records that both register with a phone and that the old APK still registers without one |
| **B** (task 1.4b, breaking) | `phone` required: missing → `422 VALIDATION_ERROR`, `details.phone = "Nomor HP wajib diisi."`; invalid → `details.phone = "Nomor HP tidak valid untuk negara yang dipilih."` | Released only after the row above is verified |

Old accounts in both stages: login never reads the phone; `PATCH /me` treats `NULL` and `''` as "no phone", accepts an unchanged (including legacy non-E.164) value without validation, validates a changed value, treats `""` as no change when nothing is stored, and refuses erasing a valid stored phone with `""`. No stored value is rewritten automatically.

### Late bundle payment (K9 exception, ADR 0014 §8)
Late settlement is allowed by the state machine (`FAILED`/`EXPIRED`/`CANCELLED` → `PAID`, `backend/internal/payment/payment.go:117`). If a bundle order is paid after one of its to-be-granted materials became owned through another order, fulfilment still grants every snapshot row with `owned_before = false` (the Parent paid for it), so that material has two active sources. Each refund revokes only its own order's rows and records `revoked_refund_id`.

### Revised Phase 1 scope (for CP1)
1.1 migration gate + advisory lock (M) · 1.1b upgrade-test infrastructure: separate test databases in the embedded PostgreSQL, `fstest.MapFS` migration subsets, `newEnvOn(t, db)`, 0001 baseline (M) · 1.2 single access function (M) · 1.3 phone package (S) · 1.4a backend stage A (M) · 1.5 email availability (S) · 1.6 web (M) · 1.7 Android (L) · 1.4b backend stage B (S) · 1.8 QA and review (M). Docs updated with the code: `CLAUDE.md` and README commands ("migrations run at startup" no longer true), `docs/api/api.md`, `docs/setup/`.

### Additional tests
| ID | Test |
|---|---|
| G1–G9 | Gate decision (pure function, table-driven): match; database mismatch; port mismatch; each required input missing; `APP_ENV` empty; `APP_ENV=production` always refused; non-local server in development; `HAS_DATA` without/with correct/with wrong confirmation; `UNKNOWN` refused; tables without `schema_migrations` refused |
| G10 | Existing-data check on the embedded PostgreSQL: brand-new database → `EMPTY`; after 0001 → `HAS_DATA` listing `platform_settings`; one row in any single app table (e.g. only `categories`, only `orders`) → `HAS_DATA`; the check leaves the database unchanged (catalog snapshot and `pg_stat_database.xact_commit` unchanged except the read-only transaction; no new objects) |
| G11 | Gate integration: matching inputs on a new empty test database → migrations applied; mismatch → `schema_migrations` does not exist afterwards |
| G12 | `cmd/api` start refused with pending or unknown versions; `seed admin`/`reference` refused likewise |
| C1 | Concurrency: 5 goroutines with separate pools call `Migrate` on one new database; test migrations contain `pg_sleep(0.3)` and one `INSERT`; all succeed, the `INSERT` happened once, `schema_migrations` complete; run with `-race -count=5` |
| PA1–PA9 | Stage A: register without phone → 201, phone `NULL`; valid E.164 stored; `0812…` without country → `+62…`; national + `phone_country=MY` → `+60…`; letters / too short / wrong country → 422 `details.phone`; double prefix never stored twice (result compared with the library's E.164); old account login; `PATCH /me` legacy unchanged / `''` / new valid / invalid / erase valid; email availability (format, taken, available, 429, email not logged) |
| PB1–PB3 | Stage B: register without phone → 422 `VALIDATION_ERROR` with `details.phone` "Nomor HP wajib diisi."; `0812…` without country still accepted (K8, old APK typing a number); PA7–PA8 repeated (old accounts unaffected) |
| E1–E4 | Chapter-then-bundle (K9): bundle grants only Bab 2; refund A revokes Bab 1 only; refund B revokes Bab 2 only; both → no access |
| E5 | **Late bundle payment:** order B (Bab 1 + Bab 2) created while Bab 1 not owned (`owned_before = false`), expires; order A (Bab 1) created and PAID → row e1 (Bab 1, `order_id` A, `source` PURCHASE, `revoked_at` NULL); B late `PAID` → rows e2 (Bab 1, B, BUNDLE) and e3 (Bab 2, B, BUNDLE), Bab 1 has two active rows; refund A → e1 `revoked_at` set, `revoked_refund_id` = refund of A, e2/e3 untouched, Bab 1 and Bab 2 still downloadable; refund B → e2/e3 `revoked_at` set, `revoked_refund_id` = refund of B, Bab 1 and Bab 2 return 403; all three rows still exist with their original `order_id` and `granted_at`; commissions: A's voided only by refund A, B's only by refund B |
| E6 | Repurchase after refund inserts a new row; the revoked row keeps its `order_id`, `granted_at`, `revoked_at` and `revoked_refund_id` (fixes today's overwrite at `commerce.go:549-550`) |

### Remaining risks
Local workflow changes (explicit `seed migrate` before the first start of a new database); `-confirm-existing-data` prevents accidents, not intent (a `pg_dump` before any main-database migration stays mandatory); late payments can make a Parent pay twice for one material (handled by refunds as today); K8 may guess Indonesia wrongly for a foreign old-APK user (only test devices run the old APK); the bigger Phase 1 scope.

## 12. CP1 (Phase 1) task breakdown — final, awaiting CP1 approval (2026-11-21)
> **Execution:** CP1 approved 2026-11-21 and run in TT-019. CP1-01…04 done; review fixes and CP1-05 (docs) done in TT-019 Batch F1 under ADR 0015, which supersedes the target-check scope of CP1-03/04 below.
Planning only; nothing below is implemented. On CP1 approval the main session creates the Phase 1 task file(s) from this section (proposal: one task TT-019 with these sub-tasks), claims the files, and delegates per `.collaboration/HANDOFF_PROTOCOL.md`. Phase 1 adds **no migration file**: every migration test uses the real `0001` or a test-only `fstest.MapFS`.

### Scope boundaries of CP1 (clarified 2026-11-21)
1. **Phase 1 vs Phase 2A/2B.** CP1-06 only builds test helpers, the `0001` baseline and legacy fixtures. Migrations 0002–0004 are **not** written in Phase 1, and the upgrade tests U1–U9 (legacy data through 0002–0004, revenue not doubled, payouts valid) are **not done** in Phase 1. They are Phase 2A (0002, 0003) and Phase 2B (0004) work and are reported as open until then.
2. **API startup is read-only.** `cmd/api` only calls `MigrationStatus` (read-only transaction) and refuses to start unless the status is `MANAGED`. It never calls `Migrate`, never calls any `seed.*` function, and never writes to the database before serving requests.
3. **`seed.Admin()` is never called automatically.** Not at API startup, not by the schema check, not by `seed migrate`, `seed reference` or `seed demo`, not by QA. Today it is called only by the explicit `seed admin` subcommand (`backend/cmd/seed/main.go:62`) and by the test bootstrap on the embedded PostgreSQL (`backend/internal/app/harness_test.go:81`, which stays as is and never reaches a local database). Because `seed.Admin()` resets the password, re-activates and bumps `token_version` of an existing Admin (`backend/internal/seed/seed.go:162-164`), the explicit `seed admin` command gets its own target checks in CP1-04 (`-expect-db`, `-expect-port`, `APP_ENV` not `production`, schema `MANAGED`) and its own confirmation: if the email already exists as Admin, it refuses unless `-confirm-reset-admin <email>` repeats the email; a non-admin email is refused as today.
4. **No change to the local main database or to PostgreSQL 5433.** CP1 code, tests and QA do not write to `temantumbuh_utf8` (5432) and never connect to 5433. All backend tests use the embedded PostgreSQL on port 55432 only. The only CP1 activity that may read `temantumbuh_utf8` is the manual QA start of the gated backend (read-only schema check, then normal request handling for the manual registration test), and only with the separate approval in point 5.
5. **What CP1 approval does not include.** Approving CP1 authorises code and documentation changes in the files claimed below, and running the automated tests on the embedded PostgreSQL. It does **not** authorise any of the following, each of which needs its own explicit approval at the time: downloading or adding a dependency (Go, npm, Gradle); restarting or starting the local backend or any service; installing an APK on a phone; running any seed (`reference`, `admin`, `demo`); running any migration; creating, changing or deleting any database or data.

### Common test environment (all backend commands, from `backend/`)
```powershell
$env:TT_TEST_PG_CACHE = "C:\1.PROJECT\MobileApp\.tools\pgcache"; $env:GOPROXY = "off"
Remove-Item Env:DATABASE_URL, Env:MONGO_URI, Env:REDIS_URL -ErrorAction SilentlyContinue
```
- Database tests run only on the harness's embedded PostgreSQL (port 55432, temp runtime dir, `backend/internal/app/harness_test.go:50-91`). Tests that need a fresh or special database create one inside that instance (`CREATE DATABASE tt_t_<random> TEMPLATE template0 ENCODING ...`) and drop it in `t.Cleanup`. Nothing connects to 5432, 5433, 6379 or 27017; the QA runner checks port 55432 is free before and after.
- DB-backed tests live in `internal/app` (the only package with the embedded PostgreSQL). `go test ./...` runs packages in parallel, so no second embedded PostgreSQL is started elsewhere. For this reason the seed command logic moves to an importable package (`internal/seedcmd`), with `cmd/seed/main.go` reduced to calling it.
- `-race` needs cgo and a C compiler on Windows, which may not be installed. Then C1 runs with `-count=5` without `-race`, and the QA report says so.
- Test names below are proposals; the implementer keeps them or reports the final names.

### Task list
| ID | Task | Owner | Depends on |
|---|---|---|---|
| CP1-01 | `MigrationStatus` (read-only status) | `tt-backend` | — |
| CP1-02 | Advisory lock in `Migrate` (dedicated connection) | `tt-backend` | CP1-01 (same file) |
| CP1-03 | Fail-closed gate + `seed migrate` flags + seed refactor (`internal/seedcmd.Run`) | `tt-backend` | CP1-01, CP1-02 |
| CP1-04 | Schema check before `cmd/api` start and before seed `reference`/`admin`/`demo` | `tt-backend` | CP1-01, CP1-03 |
| CP1-05 | Migration workflow docs (`CLAUDE.md`, README, `docs/setup/`, `e2e/smoke.ps1` comment) | main session | CP1-03, CP1-04 |
| CP1-06 | Upgrade-test infrastructure (helpers + 0001 baseline only) | `tt-backend` | CP1-01 |
| CP1-07 | Single backend access function (behaviour-preserving) | `tt-backend` | — |
| CP1-08 | Go phone package (`internal/phone`) + dependency | `tt-backend` | K1 version/maintenance check |
| CP1-09 | Backend Stage A: phone optional, validated/normalised when sent; `PATCH /me` rule | `tt-backend` | CP1-08 |
| CP1-10 | Email availability endpoint + limiter | `tt-backend` | CP1-09 (same file `users.go`, sequential) |
| CP1-11 | Web: stepped teacher registration, phone field, BFF route | `tt-web` | CP1-09, CP1-10 (contract in `api.md`) |
| CP1-12 | Android: stepped parent registration, country picker, profile phone | `tt-android` | CP1-09, CP1-10 |
| CP1-13 | QA Stage A (automated + manual old/new clients) | `tt-qa-runner` | CP1-01…12 |
| CP1-14 | Review Stage A (auth, API contract, migration safety) | `tt-reviewer` | CP1-13 |
| CP1-15 | Backend Stage B: phone required; harness `e.register` sends a phone | `tt-backend` | CP1-13 and CP1-14 passed, new clients verified |
| CP1-16 | QA + review Stage B, then close Phase 1 | `tt-qa-runner`, `tt-reviewer` | CP1-15 |

Parallel lanes: migration safety (01→02→03→04→05, plus 06) and access refactor (07) run in parallel with the phone lane (08→09→10) only if their file claims are disjoint (`users.go`/`server.go` vs `db.go`/`cmd/*`/`materials.go`); otherwise sequentially in one `tt-backend` delegation each. Web (11) and Android (12) run in parallel after 10. Rollout: **Stage A (01–12) → QA/review (13–14) → Stage B (15) → QA/review (16).**

### CP1-01 — `MigrationStatus` (read-only)
- **Files:** new `backend/internal/platform/migrate_status.go`; `backend/internal/platform/db.go` (shared helpers only).
- **Design:** `MigrationStatus(ctx, db, fs) (Status, error)` runs in `BEGIN TRANSACTION READ ONLY` with a short `statement_timeout`, then rolls back. It uses `to_regclass('public.schema_migrations')`, `SELECT version FROM schema_migrations`, catalog queries (`pg_class`/`pg_namespace`, all non-system schemas) and `SELECT EXISTS (SELECT 1 FROM <table> LIMIT 1)` per table (identifiers quoted with `pgx.Identifier`). Never `CREATE … IF NOT EXISTS`. Returns the state, applied/pending/unknown versions, encoding, the existing-data result (`EMPTY`/`HAS_DATA` with table names/`UNKNOWN`) and server info (`current_database()`, `current_setting('port')`, `inet_server_addr()`, server version).
- **States:** `NEW` (no application tables; `schema_migrations` absent, or present and empty with no other tables) · `MANAGED` (applied = all embedded versions) · `MANAGED_PENDING` (applied is a prefix of the sorted embedded list) · `MISMATCH` (unknown applied version, or a gap) · `FOREIGN` (tables without `schema_migrations`, or empty `schema_migrations` with other tables) · encoding reported separately (`NOT_UTF8` when `pg_encoding_to_char(encoding) <> 'UTF8'`).
- **Acceptance:** each state detected exactly; no object created or changed; any query error ⇒ `UNKNOWN`, treated as refusal by callers.
- **Tests:** G13 (fresh `template0` UTF8 database ⇒ `NEW`; real `0001` applied via `Migrate` ⇒ `MANAGED`), G14 (empty `schema_migrations`, no other table ⇒ `NEW`), G15 (gap ⇒ `MISMATCH`; unknown version ⇒ `MISMATCH`), FOREIGN (a table without `schema_migrations`), G16 (database created with a non-UTF8 encoding that the embedded server supports, e.g. `LATIN1` with `LC_COLLATE/LC_CTYPE 'C'`, ⇒ `NOT_UTF8`), G17 (status check leaves the database unchanged: `pg_class`/`pg_namespace` snapshot identical, `schema_migrations` still absent on `NEW`), G10 (existing data: brand-new ⇒ `EMPTY`; after 0001 ⇒ `HAS_DATA` listing `platform_settings`; one row only in `categories`, or only in `orders` ⇒ `HAS_DATA`).
- **Command:** `go test ./internal/app/ -run 'TestMigrationStatus' -count=1`

### CP1-02 — Advisory lock
- **Files:** `backend/internal/platform/db.go` (`Migrate`).
- **Design:** acquire one pooled connection; poll `pg_try_advisory_lock(<migration constant, ≠ 4242>)` until a deadline (60 s) ⇒ error "migration already running"; inside the lock create `schema_migrations`, re-read applied versions, apply each pending file in its own transaction **on that connection**, record it; `pg_advisory_unlock` in `defer`.
- **Acceptance:** concurrent callers never apply a file twice and all return without error; behaviour for a single caller unchanged (existing suite green).
- **Tests:** C1 — 5 goroutines with separate pools call `Migrate` on one new database with a test FS whose migrations contain `SELECT pg_sleep(0.3)` and one `INSERT`; all succeed, the `INSERT` ran once, `schema_migrations` complete.
- **Command:** `go test ./internal/app/ -run 'TestMigrateConcurrent' -count=5` (add `-race` if cgo is available).

### CP1-03 — Fail-closed gate and seed refactor
- **Files:** new `backend/internal/platform/migrate_gate.go` (pure decision function + preflight printing); new `backend/internal/seedcmd/seedcmd.go` (`Run(ctx, args, getenv, stdout, stderr) int`); `backend/cmd/seed/main.go` (only `os.Exit(seedcmd.Run(...))`).
- **Design:** `seed migrate` requires `-expect-db` = `current_database()`, `-expect-port` = `current_setting('port')`, explicit `APP_ENV` (`development` or `test`; **`production` always refused, no override**), local server address in development/test, encoding UTF8, state `NEW` or `MANAGED_PENDING` (or `MANAGED` ⇒ "up to date", exit 0), and `-confirm-existing-data <name>` when the existing-data result is `HAS_DATA`. `UNKNOWN`, `MISMATCH`, `FOREIGN`, `NOT_UTF8` ⇒ refused. Any missing input ⇒ exit 2, nothing applied. `-plan` prints the preflight and applies nothing; the same preflight is printed before applying.
- **Acceptance:** every refusal applies nothing; a brand-new empty database migrates with `-expect-db`/`-expect-port`/`APP_ENV` only; a migrated database needs the confirmation; production never migrates.
- **Tests:** G1–G9 (pure, table-driven: match; DB mismatch; port mismatch; each required input missing; `APP_ENV` empty; `APP_ENV=production`; non-local address; `HAS_DATA` without/with wrong/with correct confirmation; `UNKNOWN`; `MISMATCH`; `FOREIGN`; `NOT_UTF8`), G11 (integration: matching inputs on a new empty database ⇒ applied; mismatch ⇒ `schema_migrations` absent afterwards; `-plan` ⇒ nothing applied).
- **Commands:** `go test ./internal/platform/ -run 'TestMigrationGate' -count=1`; `go test ./internal/app/ -run 'TestSeedMigrate' -count=1`

### CP1-04 — Schema check before API start and seed commands
- **Files:** `backend/cmd/api/main.go` (`run`: replace `db.Migrate` by `MigrationStatus`; refuse unless `MANAGED`); `backend/internal/seedcmd/seedcmd.go` (`reference`, `admin`, `demo`: status check **before** `flag.Parse` and before any `seed.*` call; refuse unless `MANAGED`).
- **Call chain after the change:** `main → seedcmd.Run → platform.OpenDB (parse + Ping) → platform.MigrationStatus (read-only) → [not MANAGED ⇒ return 1] → flag.Parse → seed.Reference | seed.Admin | seed.Demo`. `migrate → gate → db.Migrate`. No other caller of `Migrate` outside tests (verified 2026-11-21: only `cmd/api/main.go:46`, `cmd/seed/main.go:37`, `harness_test.go:73`).
- **`seed admin` target checks and confirmation:** `-expect-db` = `current_database()`, `-expect-port` = `current_setting('port')`, `APP_ENV` explicit and not `production`, status `MANAGED`; then a read-only lookup of the email: absent ⇒ create; existing Admin ⇒ refused unless `-confirm-reset-admin <same email>`; existing non-admin ⇒ refused (as today). The password still comes only from `SEED_PASSWORD` or the flag and is never printed. *(Superseded by ADR 0015: the `-password` flag is removed and refused; the password comes only from `SEED_PASSWORD`; a reset also needs `-admin-id`.)*
- **Acceptance:** no subcommand except `migrate` can change the schema; `seed.Admin` is invoked only by an explicit `seed admin` with matching target checks, status `MANAGED` and, for an existing Admin, the reset confirmation; the API start path contains no call to `Migrate` or `seed.*`; the API refuses to start with pending/unknown/gap versions and prints the exact `seed migrate` command to run.
- **Tests:** G12 — `seedcmd.Run([admin …])`, `[reference]`, `[demo …]` against `NEW` and `MANAGED_PENDING` databases return non-zero; afterwards `users` row count unchanged, catalog snapshot identical, `schema_migrations` still absent on `NEW`; API start check: `NEW`, `MANAGED_PENDING`, `MISMATCH` refused, `MANAGED` accepted (via the extracted start-check function), and the start check leaves the database unchanged. G18 — `seed admin` on a `MANAGED` test database: wrong `-expect-db`/`-expect-port`, missing `APP_ENV`, `APP_ENV=production` ⇒ refused, no write; existing Admin without `-confirm-reset-admin` ⇒ refused and its `password_hash`, `status` and `token_version` unchanged; with the matching confirmation ⇒ reset; new email ⇒ created.
- **Command:** `go test ./internal/app/ -run 'TestSeedRunRefuses|TestAPISchemaCheck|TestSeedAdminGuard' -count=1`

### CP1-05 — Migration workflow docs
- **Files:** `CLAUDE.md` (commands: "migrations run at startup" replaced by the `seed migrate` workflow), `README.md`, `docs/setup/` (local setup), `e2e/smoke.ps1` (comment only: prerequisites).
- **Acceptance:** documented commands match the implemented flags; no secret in any example.
- **Check:** main session reads the files against `seedcmd` usage output.

### CP1-06 — Upgrade-test infrastructure (Phase 1 part only; no migration 0002–0004, no U1–U9)
- **Files:** `backend/internal/app/harness_test.go` (helpers `newDatabase(t)`, `migrationSubset(versions...)`, `newEnvOn(t, db)`, `tableChecksum(t, db, table, cols...)`); new `backend/internal/app/migrate_upgrade_test.go` (baseline only).
- **Acceptance:** a test can create an isolated database, apply only `0001`, insert legacy fixtures (Parent, Teacher, material, PAID order with entitlement and commission, subscription, payout, refunded order), take checksums and run HTTP flows through `newEnvOn` against it.
- **Tests:** U0 baseline: `0001` only, fixtures inserted, checksums stable across a re-read, existing purchase and refund flows work on that database.
- **Command:** `go test ./internal/app/ -run 'TestUpgradeBaseline' -count=1`
- **Not done in Phase 1:** migrations 0002–0004 are not written, and U1–U9 (0002/0003/0004 over legacy data, revenue not doubled, payouts valid) are **Phase 2A/2B work**, written when those migrations exist. Phase 1 reports must list U1–U9 as open, never as passed. Fixtures are inserted only into the test-created database inside the embedded PostgreSQL.

### CP1-07 — Single access function
- **Files:** `backend/internal/app/materials.go` (`materialDownload`, `materialAccess`, teacher/admin file content handlers use one `accessFor`), new test file `backend/internal/app/access_test.go`.
- **Acceptance:** behaviour identical to today; trial/bundle branches are not added yet.
- **Tests:** access matrix — owning teacher, other teacher, Admin, Parent with entitlement, revoked entitlement, active subscription × eligible/non-eligible/unapproved, expired subscription, anonymous; plus the existing suite.
- **Command:** `go test ./internal/app/ -run 'TestAccess' -count=1` and full `go test ./... -count=1`

### CP1-08 — Go phone package
- **Files:** new `backend/internal/phone/phone.go`, `phone_test.go`; `backend/go.mod`, `go.sum`.
- **Before installing (K1):** verify the latest stable version, licence (MIT) and maintenance of `github.com/nyaruka/phonenumbers`; report the exact version. The one-time download needs network (`GOPROXY` on for `go get` only); tests then run with `GOPROXY=off`.
- **API:** `Normalize(raw, country string) (e164 string, err error)` — accepts E.164, `00`-prefixed international, or national digits with `country` (ISO 3166-1 alpha-2); empty `country` without `+` ⇒ `ID` (K8); must be a *valid* number for the region; output E.164.
- **Tests:** ID/MY/SG/US/GB/AU/JP valid examples; wrong country; letters; too short/long; `08…` ⇒ `+62…`; `+62 0812…`, `0062…` never produce a doubled code (compared with the library's E.164); spaces/dashes accepted, other characters refused.
- **Command:** `go test ./internal/phone/ -count=1`

### CP1-09 — Backend Stage A
- **Files:** `backend/internal/app/users.go` (`registerReq` adds `phone_country`; `register`; `updateMe`), `docs/api/api.md`, new `backend/internal/app/phone_test.go`.
- **Behaviour:** registration without `phone` succeeds (`phone` stored `NULL`); a sent phone is normalised by `internal/phone` and stored as E.164, else `422 VALIDATION_ERROR` `details.phone = "Nomor HP tidak valid untuk negara yang dipilih."`. `PATCH /me`: `NULL` and `''` mean no phone; an unchanged value (including legacy non-E.164) is accepted without validation; `""` with nothing stored is no change; a changed value is validated/normalised; erasing a valid stored phone with `""` ⇒ 422. Login unchanged.
- **Tests:** PA1–PA8 (TT-018 §11).
- **Command:** `go test ./internal/app/ -run 'TestRegisterPhoneStageA|TestUpdateMePhone|TestLoginLegacyAccount' -count=1`

### CP1-10 — Email availability
- **Files:** `backend/internal/app/users.go` (handler), `backend/internal/app/server.go` (route under `/auth` + dedicated limiter, proposal 1 request / 3 s, burst 5, keyed by `clientKey`), `docs/api/api.md`.
- **Behaviour:** `POST /api/v1/auth/email-availability {email}` ⇒ format error `422 details.email`; else `200 {"available": bool}`; `429 RATE_LIMITED` over the limit; the email is never logged; no caching.
- **Tests:** PA9 — format, taken (case-insensitive), available, 429 after burst, response has no account data, a request log line contains no email.
- **Command:** `go test ./internal/app/ -run 'TestEmailAvailability' -count=1`

### CP1-11 — Web
- **Files:** `web/package.json`, `package-lock.json` (`libphonenumber-js`, `country-flag-icons`; version/licence/maintenance verified first, K1); `web/src/app/(auth)/register/register-form.tsx` (steps Email → Phone → Profile), `web/src/app/api/auth/register/route.ts` (forward `phone`, `phone_country`), new `web/src/app/api/auth/email-availability/route.ts` (forwards client IP like the register route; `proxy-core.ts` blocks `auth/*`), new `web/src/components/ui/phone-field.tsx`, new `web/src/lib/phone.ts`, `web/src/lib/validation/auth.ts`, tests.
- **Acceptance:** "Lanjut" disabled until the step is valid; email step calls availability; phone digits only after the selected code, default Indonesia, example per country, re-validation on country change, E.164 sent; errors in Indonesian clear when corrected; correct values kept; double submit prevented; WCAG AA on cream background.
- **Commands (from `web/`):** `npm test`; `npx vitest run src/lib/phone.test.ts src/lib/validation/validation.test.ts`; `npm run lint`; `npm run typecheck`; `npm run build`

### CP1-12 — Android
- **Files:** `android/gradle/libs.versions.toml` and `android/app/build.gradle.kts` (`io.michaelrocks:libphonenumber-android` or fallback, verified first, K1); `ui/auth/AuthScreens.kt`, `ui/auth/AuthViewModels.kt` (stepped `RegisterViewModel`, per-field error clearing, `EMAIL_TAKEN` on the email field), new `ui/components/PhoneField.kt` (country bottom sheet with search; names from `Locale.getDisplayCountry`), new `domain/PhoneNumbers.kt`, `ui/account/AccountScreens.kt` (profile phone; unchanged legacy value sent as-is), `data/api/Apis.kt` (`emailAvailability`), `data/repository/AuthRepository.kt` (`phone_country`), contract fixtures (new `email_availability.json`, updated `me.json` if shape changes), tests under `app/src/test/.../ui/auth/` and `domain/`.
- **Acceptance:** same UX rules as web; APK builds; contract tests green.
- **Commands (from `android/`):** `$env:JAVA_HOME="..\.tools\jdk17"; $env:ANDROID_HOME="..\.tools\android-sdk"; .\gradlew.bat testDebugUnitTest --console=plain`; `.\gradlew.bat testDebugUnitTest --tests "id.temantumbuh.app.ui.auth.*" --console=plain`; `.\gradlew.bat assembleDebug --console=plain`. The first build with the new dependency needs network once (Gradle otherwise runs offline).

### CP1-13 — QA Stage A (`tt-qa-runner`)
- **Automated:** `go vet ./...`; `go test ./... -count=1` (common environment); web `npm test`, `npm run lint`, `npm run typecheck`, `npm run build`; Android `testDebugUnitTest`, `assembleDebug`; port 55432 free before/after.
- **Manual (not covered by CP1 approval; each step needs the human's separate go-ahead at that time, because it restarts the local backend with new code and installs an APK; no seed, no migration, no data change other than the test registrations the human approves):** Phase 1 adds no migration, so `temantumbuh_utf8` stays `MANAGED` and the gated backend starts with its read-only check; (1) old APK registers **without** phone against Stage A ⇒ success; (2) web teacher registration with phone ⇒ E.164 stored; (3) new APK installed, parent registration with phone ⇒ E.164 stored; (4) an existing account logs in and saves its profile without touching the phone.
- **Output:** one report in `docs/qa/`.

### CP1-14 — Review Stage A (`tt-reviewer`)
Mandatory (auth, API contract, startup/migration safety): enumeration and rate limit, E.164 authority, no email/phone/secret in logs, gate fail-closed paths, lock, seed call chain, UI accessibility of the new steps. Output: one report in `docs/reviews/`; verdict Approve or Approve with follow-ups.

### CP1-15 — Backend Stage B
- **Precondition:** CP1-13 manual steps (2) and (3) passed and CP1-14 approved.
- **Files:** `backend/internal/app/users.go` (`phone` required), `backend/internal/app/harness_test.go` (`e.register` sends a valid phone, e.g. `+6281234567890` with unique suffixes, so the suite does not fail on missing phones), `backend/internal/app/phone_test.go`, `docs/api/api.md`.
- **Behaviour:** missing phone ⇒ `422 VALIDATION_ERROR`, `details.phone = "Nomor HP wajib diisi."`; national number without country still accepted as Indonesia (K8); everything else as Stage A.
- **Tests:** PB1–PB3; the whole suite with the updated helper.
- **Command:** `go test ./internal/app/ -run 'TestRegisterPhoneStageB' -count=1` and `go test ./... -count=1`

### CP1-16 — QA + review Stage B, close Phase 1
Automated suite again; manual: old APK without phone ⇒ 422 shown under the phone field; old APK with `0812…` ⇒ success (`+62…` stored); new clients unaffected; existing accounts log in. QA report + short review; main session checks every acceptance criterion, updates `docs/checklist.md`, closes the task.

### Phase 1 acceptance criteria (summary)
- [ ] `cmd/api` and seed `reference`/`admin`/`demo` never migrate and refuse unless `MANAGED`; only `seed migrate` migrates, with the full fail-closed gate; production always refused.
- [ ] Status check is read-only and detects `NEW`, `MANAGED`, `MANAGED_PENDING`, `MISMATCH`, `FOREIGN`, non-UTF8; existing-data check covers all non-system tables.
- [ ] Concurrent `Migrate` is serialised by an advisory lock on a dedicated connection.
- [ ] Upgrade-test infrastructure exists with the 0001 baseline; no migration 0002–0004 written; U1–U9 reported as open (Phase 2A/2B).
- [ ] API startup is read-only (status check only; no `Migrate`, no `seed.*`); `seed.Admin` runs only through an explicit, target-checked `seed admin`, with `-confirm-reset-admin` for an existing Admin (G18).
- [ ] No write to `temantumbuh_utf8` and no connection to PostgreSQL 5433 by any CP1 code path, test or automated QA step.
- [ ] Access logic in one function, behaviour unchanged.
- [ ] Stage A and Stage B behave as specified; old accounts log in and keep legacy phones; the old APK works in Stage A and gets a clear `details.phone` error in Stage B.
- [ ] Email availability is rate limited and logs no email.
- [ ] Web and Android stepped registration meet the UX rules; contract fixtures updated.
- [ ] All tests run on the embedded PostgreSQL 55432 only; QA and review reports exist for Stage A and Stage B.

## Acceptance criteria (this task)
- [ ] Human reviews this plan and ADRs 0012–0014.
- [ ] Q1–Q8 answered; ADR 0014 accepted or revised.
- [ ] Phase 1 task created after approval.

## Review required
Yes for every implementation phase (auth, API contract, payments, entitlements, schema). This planning task: human review.

## Known risks
See §4 (automatic migration at startup) and §10.

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-11-20 | main session | Read-only audit of registration, phone, catalog, commerce, Midtrans, schema, ADRs 0003/0010/0011, API docs | Files read directly; no command changed data |

## Escalation
None.

## Change log
| Date | Who | What |
|---|---|---|
| 2026-11-20 | main session | Created with plan; TODO awaiting approval |
| 2026-11-20 | main session | Q1–Q8 recorded; ADR 0014 accepted with formulas and examples; migration design revised (0002 access model, 0003 age groups, cart → 0004); ADR 0010 status note; `CLAUDE.md` purchase rule updated (target state). Phase 1 still awaiting approval |
| 2026-11-20 | main session | Review round 2: explicit commissions migration (several per order, traceability, idempotency, refund), price edge cases and quote transparency (`PRICE_CHANGED`), catalog-change behaviour (ADR 0014 §11), required tests T1–T10, open point OP-1. Docs only |
| 2026-11-20 | main session | Review round 3: bundle versioning R1 documented (ADR 0014 §4a, §5, §7 e–g, §7a, §11); migration 0002 design: `bundles` identity only, new `bundle_versions`, `bundle_version_items`, `order_bundle_pricing`, `order_items.bundle_version_id`; tests T11–T13. Awaiting confirmation of R1. Docs only |
| 2026-11-20 | main session | Review round 4: R1 accepted with the `P_R` cap (`F = min(P_R, max(B − P_O, L, 1000))`); availability pause and deferred promotions decided; ADR 0014 §5, §7 (h)–(k); `order_bundle_pricing` CHECK and `decided_by` CAP; T12 extended. Docs only |
| 2026-11-21 | main session | Readiness audit follow-up: §11 records K1, K2′, K8, K9; fail-closed migration gate (production always refused, catalog-driven existing-data check), advisory lock, staged registration rollout A/B, late-payment exception, tests G1–G12, C1, PA/PB, E1–E6; ADR 0012 and 0014 notes. Docs only; CP1 not approved yet |
| 2026-11-21 | main session | §12 CP1 (Phase 1) task breakdown CP1-01…CP1-16 with owners, dependencies, files, acceptance criteria and test commands; board row updated. Docs only; CP1 not approved yet |
| 2026-11-21 | main session | §12 clarified: scope boundaries (Phase 1 vs 2A/2B, read-only API startup, no automatic `seed.Admin`, no writes to `temantumbuh_utf8`/5433, what CP1 approval excludes); `seed admin` target checks + `-confirm-reset-admin`, test G18. Docs only; CP1 still awaiting approval |
